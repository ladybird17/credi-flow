package com.yejin.credi_flow.common.lock

import org.redisson.api.RedissonClient
import org.springframework.stereotype.Component
import org.springframework.transaction.support.TransactionSynchronizationManager
import java.time.Duration
import java.util.concurrent.TimeUnit

@Component
class DistributedLock(
    private val redisson: RedissonClient,
) {
    // leaseTime을 주지 않아서 action이 끝날 때까지 워치독이 락을 연장함
    fun <T> withLock(key: String, waitTime: Duration = DEFAULT_WAIT_TIME, action: () -> T): T {
        // 트랜잭션 안에서 잡으면 커밋보다 락 해제가 먼저 일어나 다음 스레드가 커밋 전 값을 읽음
        check(!TransactionSynchronizationManager.isActualTransactionActive()) {
            "분산 락은 트랜잭션 바깥에서 잡아야 합니다. key=$key"
        }

        val lock = redisson.getLock(key)
        val acquired = try {
            lock.tryLock(waitTime.toMillis(), TimeUnit.MILLISECONDS)
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            false
        }
        if (!acquired) throw LockNotAcquiredException(key)

        try {
            return action()
        } finally {
            if (lock.isHeldByCurrentThread) lock.unlock()
        }
    }

    companion object {
        val DEFAULT_WAIT_TIME: Duration = Duration.ofSeconds(3)
    }
}
