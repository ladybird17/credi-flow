package com.yejin.credi_flow.lock

import com.yejin.credi_flow.IntegrationTestSupport
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.redisson.api.RedissonClient
import org.springframework.beans.factory.annotation.Autowired
import java.util.UUID
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

// RLock은 스레드 단위로 소유해서, 다른 스레드의 동작은 별도 스레드에서 실행해 확인함
class RedissonLockTest @Autowired constructor(
    private val redisson: RedissonClient,
) : IntegrationTestSupport() {
    private val key = "test:lock:${UUID.randomUUID()}"
    private val other = Executors.newSingleThreadExecutor()

    @AfterEach
    fun tearDown() {
        other.shutdownNow()
        redisson.getLock(key).forceUnlock()
    }

    private fun <T> onOtherThread(action: () -> T): T = other.submit(Callable { action() }).get(10, TimeUnit.SECONDS)

    @Test
    fun `한 스레드가 락을 쥔 동안 다른 스레드의 tryLock은 실패한다`() {
        val lock = redisson.getLock(key)
        lock.lock()

        assertThat(onOtherThread { redisson.getLock(key).tryLock() }).isFalse()

        lock.unlock()
        assertThat(onOtherThread { redisson.getLock(key).tryLock() }).isTrue()
    }

    @Test
    fun `waitTime 동안 기다려도 못 잡으면 false를 돌려준다`() {
        redisson.getLock(key).lock()

        val started = System.nanoTime()
        val acquired = onOtherThread { redisson.getLock(key).tryLock(500, TimeUnit.MILLISECONDS) }
        val elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started)

        assertThat(acquired).isFalse()
        assertThat(elapsedMs).isBetween(400, 2_000)
    }

    @Test
    fun `waitTime 안에 락이 풀리면 기다리던 스레드가 잡는다`() {
        val lock = redisson.getLock(key)
        lock.lock()

        val waiting = other.submit(Callable { redisson.getLock(key).tryLock(5, TimeUnit.SECONDS) })
        Thread.sleep(300)
        lock.unlock()

        assertThat(waiting.get(10, TimeUnit.SECONDS)).isTrue()
    }

    @Test
    fun `leaseTime을 주면 unlock하지 않아도 그 시간 뒤에 풀린다`() {
        val lock = redisson.getLock(key)
        lock.lock(500, TimeUnit.MILLISECONDS)
        assertThat(lock.remainTimeToLive()).isBetween(1, 500)

        Thread.sleep(800)

        assertThat(lock.isLocked).isFalse()
        assertThat(onOtherThread { redisson.getLock(key).tryLock() }).isTrue()
    }

    @Test
    fun `leaseTime을 주지 않으면 워치독이 만료 시간을 계속 늘린다`() {
        val lock = redisson.getLock(key)
        lock.lock()
        val watchdogTimeout = redisson.config.lockWatchdogTimeout

        // 처음에는 워치독 시간만큼 걸리고, 그 1/3마다 다시 채워짐
        assertThat(lock.remainTimeToLive()).isBetween(watchdogTimeout - 2_000, watchdogTimeout)
        Thread.sleep(watchdogTimeout / 3 + 2_000)
        assertThat(lock.remainTimeToLive()).isGreaterThan(watchdogTimeout * 2 / 3)

        lock.unlock()
    }

    @Test
    fun `락을 쥐지 않은 스레드가 unlock하면 예외가 난다`() {
        redisson.getLock(key).lock()

        assertThatThrownBy { onOtherThread { redisson.getLock(key).unlock() } }
            .hasRootCauseInstanceOf(IllegalMonitorStateException::class.java)
    }
}
