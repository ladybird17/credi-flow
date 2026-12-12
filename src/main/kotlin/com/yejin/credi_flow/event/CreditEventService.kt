package com.yejin.credi_flow.event

import com.yejin.credi_flow.credit.CreditService
import com.yejin.credi_flow.user.UserNotFoundException
import com.yejin.credi_flow.user.UserRepository
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.data.repository.findByIdOrNull
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class CreditEventService(
    private val eventRepository: CreditEventRepository,
    private val issuanceRepository: CreditIssuanceRepository,
    private val userRepository: UserRepository,
    private val creditService: CreditService,
) {
    // 이벤트 행을 잠가서 같은 이벤트의 발급을 한 줄로 세움. 잠그는 순서는 이벤트 → 사용자
    @Transactional
    fun issue(eventId: Long, userId: Long): IssuanceResponse {
        val event = eventRepository.findByIdForUpdate(eventId) ?: throw EventNotFoundException(eventId)
        return issue(event, userId)
    }

    // 락을 잡지 않는 경로. 초과 발급 재현용이거나, 바깥에서 분산 락을 잡고 부름
    @Transactional
    fun issueWithoutLock(eventId: Long, userId: Long): IssuanceResponse {
        val event = eventRepository.findByIdOrNull(eventId) ?: throw EventNotFoundException(eventId)
        return issue(event, userId)
    }

    // 수량 증가, 이력 저장, 잔액 충전을 호출한 쪽의 트랜잭션 하나로 묶음
    private fun issue(event: CreditEvent, userId: Long): IssuanceResponse {
        val eventId = event.id!!
        val user = userRepository.findByIdOrNull(userId) ?: throw UserNotFoundException(userId)
        if (issuanceRepository.existsByEventIdAndUserId(eventId, userId)) {
            throw AlreadyIssuedException(eventId, userId)
        }

        event.issue()
        try {
            issuanceRepository.saveAndFlush(CreditIssuance(event, user, event.amountPerUser))
        } catch (e: DataIntegrityViolationException) {
            // 위의 확인을 동시에 통과한 같은 사용자의 요청은 유니크 제약에서 걸림
            throw AlreadyIssuedException(eventId, userId)
        }
        val balance = creditService.charge(userId, event.amountPerUser)

        return IssuanceResponse(eventId, userId, event.amountPerUser, balance)
    }
}
