package com.yejin.credi_flow.event

import com.yejin.credi_flow.IntegrationTestSupport
import com.yejin.credi_flow.user.User
import com.yejin.credi_flow.user.UserRepository
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.data.repository.findByIdOrNull
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.get
import org.springframework.test.web.servlet.post
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

@AutoConfigureMockMvc
@Transactional
class CreditEventApiTest @Autowired constructor(
    private val mockMvc: MockMvc,
    private val userRepository: UserRepository,
    private val eventRepository: CreditEventRepository,
    private val issuanceRepository: CreditIssuanceRepository,
) : IntegrationTestSupport() {
    private fun newUserId() =
        userRepository.save(User(email = "${UUID.randomUUID()}@test.com", name = "tester")).id!!

    private fun newEventId(totalQuantity: Int = 100, amountPerUser: Long = 1000) =
        eventRepository.save(CreditEvent("오픈 기념", totalQuantity, amountPerUser)).id!!

    private fun issue(eventId: Long, userId: Long) =
        mockMvc.post("/api/events/$eventId/issuances") {
            contentType = MediaType.APPLICATION_JSON
            content = """{"userId": $userId}"""
        }

    @Test
    fun `발급받으면 발급 수량이 1 늘고 잔액이 늘어난다`() {
        val eventId = newEventId(amountPerUser = 1000)
        val userId = newUserId()

        issue(eventId, userId).andExpect {
            status { isOk() }
            jsonPath("$.eventId") { value(eventId) }
            jsonPath("$.userId") { value(userId) }
            jsonPath("$.amount") { value(1000) }
            jsonPath("$.balance") { value(1000) }
        }

        assertThat(eventRepository.findByIdOrNull(eventId)!!.issuedQuantity).isEqualTo(1)
        assertThat(issuanceRepository.countByEventId(eventId)).isEqualTo(1)
        mockMvc.get("/api/users/$userId/credit").andExpect {
            jsonPath("$.balance") { value(1000) }
        }
    }

    @Test
    fun `수량이 다 차면 409 마감 오류를 응답한다`() {
        val eventId = newEventId(totalQuantity = 2)
        issue(eventId, newUserId()).andExpect { status { isOk() } }
        issue(eventId, newUserId()).andExpect { status { isOk() } }
        val lateUserId = newUserId()

        issue(eventId, lateUserId).andExpect {
            status { isConflict() }
            jsonPath("$.code") { value("EVENT_CLOSED") }
            jsonPath("$.message") { exists() }
        }

        assertThat(eventRepository.findByIdOrNull(eventId)!!.issuedQuantity).isEqualTo(2)
        assertThat(issuanceRepository.countByEventId(eventId)).isEqualTo(2)
        mockMvc.get("/api/users/$lateUserId/credit").andExpect {
            jsonPath("$.balance") { value(0) }
        }
    }

    @Test
    fun `같은 사용자가 두 번 요청하면 409를 응답하고 한 번만 발급된다`() {
        val eventId = newEventId(amountPerUser = 1000)
        val userId = newUserId()
        issue(eventId, userId).andExpect { status { isOk() } }

        issue(eventId, userId).andExpect {
            status { isConflict() }
            jsonPath("$.code") { value("ALREADY_ISSUED") }
        }

        assertThat(eventRepository.findByIdOrNull(eventId)!!.issuedQuantity).isEqualTo(1)
        mockMvc.get("/api/users/$userId/credit").andExpect {
            jsonPath("$.balance") { value(1000) }
        }
    }

    @Test
    fun `없는 이벤트나 없는 사용자는 404를 응답한다`() {
        issue(Long.MAX_VALUE, newUserId()).andExpect {
            status { isNotFound() }
            jsonPath("$.code") { value("EVENT_NOT_FOUND") }
        }
        issue(newEventId(), Long.MAX_VALUE).andExpect {
            status { isNotFound() }
            jsonPath("$.code") { value("USER_NOT_FOUND") }
        }
    }

    @Test
    fun `사용자 id가 없거나 0 이하면 400을 응답한다`() {
        val eventId = newEventId()

        mockMvc.post("/api/events/$eventId/issuances") {
            contentType = MediaType.APPLICATION_JSON
            content = "{}"
        }.andExpect {
            status { isBadRequest() }
            jsonPath("$.code") { value("INVALID_REQUEST") }
        }
        issue(eventId, 0).andExpect {
            status { isBadRequest() }
            jsonPath("$.code") { value("INVALID_REQUEST") }
        }
    }
}
