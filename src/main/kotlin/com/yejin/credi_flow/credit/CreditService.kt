package com.yejin.credi_flow.credit

import com.yejin.credi_flow.user.UserNotFoundException
import com.yejin.credi_flow.user.UserRepository
import org.springframework.data.repository.findByIdOrNull
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
@Transactional(readOnly = true)
class CreditService(
    private val creditRepository: CreditRepository,
    private val userRepository: UserRepository,
) {
    fun getBalance(userId: Long): Long {
        val credit = creditRepository.findByUserId(userId)
        if (credit != null) return credit.balance

        if (!userRepository.existsById(userId)) throw UserNotFoundException(userId)
        return 0
    }

    //동시 충전 예방: 사용자 행을 먼저 잠가서 동시 충전 갱신 유실, Credit 중복 생성 방지
    @Transactional
    fun charge(userId: Long, amount: Long): Long {
        val user = userRepository.findByIdForUpdate(userId) ?: throw UserNotFoundException(userId)
        val credit = creditRepository.findByUserId(userId)
            ?: creditRepository.save(Credit(user))

        credit.charge(amount)
        return credit.balance
    }

    // 충전과 같은 사용자 행을 잠가서 차감끼리, 충전과 차감이 섞이지 않게 함
    @Transactional
    fun deduct(userId: Long, amount: Long): Long {
        userRepository.findByIdForUpdate(userId) ?: throw UserNotFoundException(userId)
        // 충전한 적이 없으면 잔액 0으로 보고 행을 만들지 않음
        val credit = creditRepository.findByUserId(userId)
            ?: throw InsufficientBalanceException(0, amount)

        credit.deduct(amount)
        return credit.balance
    }

    // 초과 차감 재현과 락 비교용. API에서는 쓰지 않음
    @Transactional
    fun deductWithoutLock(userId: Long, amount: Long): Long {
        if (!userRepository.existsById(userId)) throw UserNotFoundException(userId)
        // 충전한 적이 없으면 잔액 0으로 보고 행을 만들지 않음
        val credit = creditRepository.findByUserId(userId)
            ?: throw InsufficientBalanceException(0, amount)

        credit.deduct(amount)
        return credit.balance
    }
}
