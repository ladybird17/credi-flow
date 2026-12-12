package com.yejin.credi_flow.event

import com.yejin.credi_flow.IntegrationTestSupport
import com.yejin.credi_flow.user.User
import com.yejin.credi_flow.user.UserRepository
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

@Transactional
class CreditIssuanceRepositoryTest @Autowired constructor(
    private val userRepository: UserRepository,
    private val eventRepository: CreditEventRepository,
    private val issuanceRepository: CreditIssuanceRepository,
) : IntegrationTestSupport() {
    private fun newUser() = userRepository.save(User(email = "${UUID.randomUUID()}@test.com", name = "tester"))

    private fun newEvent() =
        eventRepository.save(CreditEvent(name = "오픈 기념", totalQuantity = 100, amountPerUser = 1000))

    @Test
    fun `발급 이력을 이벤트와 사용자로 찾고 센다`() {
        val event = newEvent()
        val user = newUser()
        issuanceRepository.saveAndFlush(CreditIssuance(event, user, event.amountPerUser))
        issuanceRepository.saveAndFlush(CreditIssuance(event, newUser(), event.amountPerUser))

        assertThat(issuanceRepository.existsByEventIdAndUserId(event.id!!, user.id!!)).isTrue()
        assertThat(issuanceRepository.existsByEventIdAndUserId(event.id!!, newUser().id!!)).isFalse()
        assertThat(issuanceRepository.countByEventId(event.id!!)).isEqualTo(2)
    }

    @Test
    fun `같은 이벤트에서 같은 사용자의 이력은 두 번 저장되지 않는다`() {
        val event = newEvent()
        val user = newUser()
        issuanceRepository.saveAndFlush(CreditIssuance(event, user, event.amountPerUser))

        assertThatThrownBy { issuanceRepository.saveAndFlush(CreditIssuance(event, user, event.amountPerUser)) }
            .isInstanceOf(DataIntegrityViolationException::class.java)
    }

    @Test
    fun `같은 사용자가 다른 이벤트에서는 받을 수 있다`() {
        val user = newUser()

        issuanceRepository.saveAndFlush(CreditIssuance(newEvent(), user, 1000))
        issuanceRepository.saveAndFlush(CreditIssuance(newEvent(), user, 1000))
    }
}
