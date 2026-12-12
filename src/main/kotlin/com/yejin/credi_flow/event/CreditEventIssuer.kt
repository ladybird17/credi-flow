package com.yejin.credi_flow.event

import com.yejin.credi_flow.common.lock.DistributedLock
import org.springframework.stereotype.Component

// 락을 트랜잭션 바깥에서 잡으려고 서비스와 다른 빈으로 둠.
// 같은 클래스 안에서 부르면 @Transactional이 적용되지 않음
@Component
class CreditEventIssuer(
    private val creditEventService: CreditEventService,
    private val distributedLock: DistributedLock,
) {
    // 락 획득 → 트랜잭션 시작 → 커밋 → 락 해제 순서
    fun issueWithDistributedLock(eventId: Long, userId: Long): IssuanceResponse =
        distributedLock.withLock(lockKey(eventId)) {
            creditEventService.issueWithoutLock(eventId, userId)
        }

    companion object {
        // 이벤트 단위로 잡아서 다른 이벤트끼리는 서로 기다리지 않음
        fun lockKey(eventId: Long) = "lock:credit-event:$eventId"
    }
}
