package com.yejin.credi_flow.credit

import com.yejin.credi_flow.IntegrationTestSupport
import com.yejin.credi_flow.user.User
import com.yejin.credi_flow.user.UserRepository
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

// 스레드마다 트랜잭션이 따로라서 롤백 대신 직접 지움
class CreditConcurrencyTest @Autowired constructor(
    private val creditService: CreditService,
    private val creditRepository: CreditRepository,
    private val userRepository: UserRepository,
) : IntegrationTestSupport() {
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

    private fun chargeConcurrently(userId: Long, count: Int, amount: Long): Int {
        val executor = Executors.newFixedThreadPool(8)
        val start = CountDownLatch(1)
        val done = CountDownLatch(count)
        val failures = AtomicInteger()

        repeat(count) {
            executor.submit {
                try {
                    start.await()
                    creditService.charge(userId, amount)
                } catch (e: Exception) {
                    failures.incrementAndGet()
                } finally {
                    done.countDown()
                }
            }
        }
        start.countDown()
        done.await(30, TimeUnit.SECONDS)
        executor.shutdown()
        return failures.get()
    }

    @Test
    fun `첫 충전이 동시에 들어와도 전부 반영된다`() {
        val userId = newUserId()

        val failures = chargeConcurrently(userId, count = 20, amount = 100)

        assertThat(failures).isZero()
        assertThat(creditService.getBalance(userId)).isEqualTo(2000)
    }

    @Test
    fun `기존 잔액에 동시에 충전해도 갱신이 유실되지 않는다`() {
        val userId = newUserId()
        creditService.charge(userId, 1000)

        val failures = chargeConcurrently(userId, count = 50, amount = 100)

        assertThat(failures).isZero()
        assertThat(creditService.getBalance(userId)).isEqualTo(6000)
    }
}
