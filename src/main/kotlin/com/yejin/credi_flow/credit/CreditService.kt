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

    @Transactional
    fun deduct(userId: Long, amount: Long): Long {
        val user = userRepository.findById(userId).orElseThrow { UserNotFoundException(userId) }
        val credit = creditRepository.findByUserId(userId)
            ?: creditRepository.save(Credit(user))

        credit.deduct(amount)
        return credit.balance
    }
}
