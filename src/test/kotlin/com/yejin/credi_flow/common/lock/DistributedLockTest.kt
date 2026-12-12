package com.yejin.credi_flow.common.lock

import com.yejin.credi_flow.IntegrationTestSupport
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import org.redisson.api.RedissonClient
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionTemplate
import java.time.Duration
import java.util.UUID
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class DistributedLockTest @Autowired constructor(
    private val distributedLock: DistributedLock,
    private val redisson: RedissonClient,
    transactionManager: PlatformTransactionManager,
) : IntegrationTestSupport() {
    private val tx = TransactionTemplate(transactionManager)
    private val key = "test:lock:${UUID.randomUUID()}"

    @Test
    fun `action을 실행하는 동안 락을 쥐고 끝나면 푼다`() {
        val result = distributedLock.withLock(key) {
            assertThat(redisson.getLock(key).isHeldByCurrentThread).isTrue()
            "done"
        }

        assertThat(result).isEqualTo("done")
        assertThat(redisson.getLock(key).isLocked).isFalse()
    }

    @Test
    fun `action에서 예외가 나도 락을 푼다`() {
        assertThatThrownBy { distributedLock.withLock(key) { error("실패") } }
            .isInstanceOf(IllegalStateException::class.java)

        assertThat(redisson.getLock(key).isLocked).isFalse()
    }

    @Test
    fun `waitTime 안에 락을 못 잡으면 action을 실행하지 않고 예외를 던진다`() {
        val executor = Executors.newSingleThreadExecutor()
        var executed = false

        distributedLock.withLock(key) {
            val waiting = executor.submit(Callable {
                runCatching {
                    distributedLock.withLock(key, Duration.ofMillis(300)) { executed = true }
                }.exceptionOrNull()
            })

            assertThat(waiting.get(10, TimeUnit.SECONDS)).isInstanceOf(LockNotAcquiredException::class.java)
        }
        executor.shutdown()

        assertThat(executed).isFalse()
    }

    @Test
    fun `트랜잭션 안에서는 락을 잡지 못하게 막는다`() {
        assertThatThrownBy { tx.execute { distributedLock.withLock(key) { "done" } } }
            .isInstanceOf(IllegalStateException::class.java)
    }
}
