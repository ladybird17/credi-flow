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
class CreditDeductConcurrencyTest @Autowired constructor(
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

    private data class Result(val success: Int, val insufficient: Int, val otherFailures: Int)

    private fun runConcurrently(count: Int, action: () -> Unit): Result {
        val executor = Executors.newFixedThreadPool(THREADS)
        val start = CountDownLatch(1)
        val done = CountDownLatch(count)
        val success = AtomicInteger()
        val insufficient = AtomicInteger()
        val otherFailures = AtomicInteger()

        repeat(count) {
            executor.submit {
                try {
                    start.await()
                    action()
                    success.incrementAndGet()
                } catch (e: InsufficientBalanceException) {
                    insufficient.incrementAndGet()
                } catch (e: Exception) {
                    otherFailures.incrementAndGet()
                } finally {
                    done.countDown()
                }
            }
        }
        start.countDown()
        assertThat(done.await(120, TimeUnit.SECONDS)).isTrue()
        executor.shutdown()
        return Result(success.get(), insufficient.get(), otherFailures.get())
    }

    @Test
    fun `락 없이 1000건을 동시에 차감하면 성공 건수와 잔액이 맞지 않는다`() {
        val userId = newUserId()
        creditService.charge(userId, INITIAL_BALANCE)

        val result = runConcurrently(REQUESTS) { creditService.deduct(userId, AMOUNT) }

        val balance = creditService.getBalance(userId)
        val deducted = result.success * AMOUNT
        println(
            "[락 없는 차감] 요청=$REQUESTS, 성공=${result.success}, 잔액 부족=${result.insufficient}, " +
                "기타 실패=${result.otherFailures}, 초기 잔액=$INITIAL_BALANCE, 성공 건수×금액=$deducted, " +
                "줄어든 잔액=${INITIAL_BALANCE - balance}, 남은 잔액=$balance",
        )

        // 잔액으로는 100건만 성공해야 하는데 갱신 유실로 더 많이 성공함
        assertThat(result.success).isGreaterThan((INITIAL_BALANCE / AMOUNT).toInt())
        assertThat(deducted).isNotEqualTo(INITIAL_BALANCE - balance)
    }

    companion object {
        private const val THREADS = 32
        private const val REQUESTS = 1000
        private const val AMOUNT = 100L
        private const val INITIAL_BALANCE = 10_000L
    }
}
