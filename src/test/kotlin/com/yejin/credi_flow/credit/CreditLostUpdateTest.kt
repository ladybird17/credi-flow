package com.yejin.credi_flow.credit

import com.yejin.credi_flow.IntegrationTestSupport
import com.yejin.credi_flow.user.User
import com.yejin.credi_flow.user.UserRepository
import jakarta.persistence.EntityManager
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionTemplate
import java.util.UUID
import java.util.concurrent.CyclicBarrier
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

// 초과 차감 원인 확인용. 두 트랜잭션이 같은 잔액을 읽은 뒤에 쓰도록 순서를 고정함
class CreditLostUpdateTest @Autowired constructor(
    private val creditService: CreditService,
    private val creditRepository: CreditRepository,
    private val userRepository: UserRepository,
    private val em: EntityManager,
    transactionManager: PlatformTransactionManager,
) : IntegrationTestSupport() {
    private val tx = TransactionTemplate(transactionManager)
    private val userIds = mutableListOf<Long>()

    @AfterEach
    fun cleanUp() {
        userIds.forEach { userId ->
            creditRepository.findByUserId(userId)?.let { creditRepository.delete(it) }
            userRepository.deleteById(userId)
        }
    }

    private fun newUserId() =
        userRepository.save(User(email = "${UUID.randomUUID()}@test.com", name = "tester")).id!!
            .also { userIds += it }

    @Test
    fun `PostgreSQL 기본 격리 수준은 READ COMMITTED다`() {
        val isolation = em.createNativeQuery("show transaction_isolation").singleResult

        assertThat(isolation).isEqualTo("read committed")
    }

    @Test
    fun `두 트랜잭션이 같은 잔액을 읽고 각자 차감하면 한 건이 유실된다`() {
        val userId = newUserId()
        creditService.charge(userId, 100)

        val bothRead = CyclicBarrier(2)
        val executor = Executors.newFixedThreadPool(2)
        val readBalances = (1..2).map { n ->
            executor.submit<Long> {
                Thread.currentThread().name = "tx-$n"
                tx.execute {
                    val credit = creditRepository.findByUserId(userId)!!
                    val read = credit.balance
                    // 둘 다 읽을 때까지 기다렸다가 차감. UPDATE는 커밋 시점에 나감
                    bothRead.await(10, TimeUnit.SECONDS)
                    credit.deduct(100)
                    read
                }!!
            }
        }.map { it.get(30, TimeUnit.SECONDS) }
        executor.shutdown()

        val balance = creditService.getBalance(userId)
        println("[갱신 유실] 각 트랜잭션이 읽은 잔액=$readBalances, 차감 성공=2건(200), 남은 잔액=$balance")

        // 잔액 100에서 100씩 두 번 성공했는데 음수도 예외도 없이 0으로 끝남
        assertThat(readBalances).containsExactly(100L, 100L)
        assertThat(balance).isZero()
    }
}
