package com.yejin.credi_flow.event

import com.yejin.credi_flow.common.lock.DistributedLock
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Component

// 락 방식을 골라 발급을 실행함. 분산 락을 트랜잭션 바깥에서 잡으려고 서비스와 다른 빈으로 둠.
// 같은 클래스 안에서 부르면 @Transactional이 적용되지 않음
@Component
class CreditEventIssuer(
    private val creditEventService: CreditEventService,
    private val distributedLock: DistributedLock,
    @Value("\${crediflow.event.lock-type:PESSIMISTIC}")
    private val defaultLockType: LockType,
) {
    fun issue(eventId: Long, userId: Long, lockType: LockType = defaultLockType): IssuanceResponse =
        when (lockType) {
            LockType.NONE -> creditEventService.issueWithoutLock(eventId, userId)
            LockType.PESSIMISTIC -> creditEventService.issue(eventId, userId)
            // 락 획득 → 트랜잭션 시작 → 커밋 → 락 해제 순서
            LockType.DISTRIBUTED -> distributedLock.withLock(lockKey(eventId)) {
                creditEventService.issueWithoutLock(eventId, userId)
            }
        }

    companion object {
        // 이벤트 단위로 잡아서 다른 이벤트끼리는 서로 기다리지 않음
        fun lockKey(eventId: Long) = "lock:credit-event:$eventId"
    }
}
