package com.yejin.credi_flow.credit

import com.yejin.credi_flow.IntegrationTestSupport
import com.yejin.credi_flow.user.User
import com.yejin.credi_flow.user.UserRepository
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.get
import org.springframework.test.web.servlet.post
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

@AutoConfigureMockMvc
@Transactional
class CreditApiTest @Autowired constructor(
    private val mockMvc: MockMvc,
    private val userRepository: UserRepository,
) : IntegrationTestSupport() {
    private fun newUserId() =
        userRepository.save(User(email = "${UUID.randomUUID()}@test.com", name = "tester")).id!!

    //충전
    private fun charge(userId: Long, amount: Long) =
        mockMvc.post("/api/users/$userId/credit/charge") {
            contentType = MediaType.APPLICATION_JSON
            content = """{"amount": $amount}"""
        }

    //차감
    private fun deduct(userId: Long, amount: Long) =
        mockMvc.post("/api/users/$userId/credit/deduct") {
            contentType = MediaType.APPLICATION_JSON
            content = """{"amount": $amount}"""
        }

    @Test
    fun `충전한 적 없는 사용자의 잔액은 0이다`() {
        val userId = newUserId()

        mockMvc.get("/api/users/$userId/credit").andExpect {
            status { isOk() }
            jsonPath("$.userId") { value(userId) }
            jsonPath("$.balance") { value(0) }
        }
    }

    @Test
    fun `충전하면 조회한 잔액이 그만큼 늘어난다`() {
        val userId = newUserId()

        charge(userId, 1000).andExpect {
            status { isOk() }
            jsonPath("$.balance") { value(1000) }
        }
        charge(userId, 500).andExpect { status { isOk() } }

        mockMvc.get("/api/users/$userId/credit").andExpect {
            status { isOk() }
            jsonPath("$.balance") { value(1500) }
        }
    }

    @Test
    fun `0 이하 금액을 충전하면 400을 응답한다`() {
        val userId = newUserId()

        for (amount in listOf(0L, -100L)) {
            charge(userId, amount).andExpect {
                status { isBadRequest() }
                jsonPath("$.code") { value("INVALID_REQUEST") }
                jsonPath("$.message") { exists() }
            }
        }
    }

    @Test
    fun `금액이 없으면 400을 응답한다`() {
        val userId = newUserId()

        mockMvc.post("/api/users/$userId/credit/charge") {
            contentType = MediaType.APPLICATION_JSON
            content = "{}"
        }.andExpect {
            status { isBadRequest() }
            jsonPath("$.code") { value("INVALID_REQUEST") }
        }
    }

    @Test
    fun `없는 사용자는 조회와 충전 모두 404를 응답한다`() {
        val unknownId = Long.MAX_VALUE

        mockMvc.get("/api/users/$unknownId/credit").andExpect {
            status { isNotFound() }
            jsonPath("$.code") { value("USER_NOT_FOUND") }
        }
        charge(unknownId, 1000).andExpect {
            status { isNotFound() }
            jsonPath("$.code") { value("USER_NOT_FOUND") }
        }
    }

    @Test
    fun `차감하면 조회한 잔액이 그만큼 줄어든다`() {
        val userId = newUserId()

        charge(userId, 1000).andExpect {
            status { isOk() }
            jsonPath("$.balance") { value(1000) }
        }
        deduct(userId, 200).andExpect { status { isOk() } }

        mockMvc.get("/api/users/$userId/credit").andExpect {
            status { isOk() }
            jsonPath("$.balance") { value(800) }
        }
    }

    @Test
    fun `잔액보다 많이 차감하면 409를 응답하고 잔액은 그대로다`() {
        val userId = newUserId()
        charge(userId, 1000).andExpect { status { isOk() } }

        deduct(userId, 1001).andExpect {
            status { isConflict() }
            jsonPath("$.code") { value("INSUFFICIENT_BALANCE") }
            jsonPath("$.message") { exists() }
        }

        mockMvc.get("/api/users/$userId/credit").andExpect {
            status { isOk() }
            jsonPath("$.balance") { value(1000) }
        }
    }

    @Test
    fun `충전한 적 없는 사용자가 차감하면 409를 응답한다`() {
        val userId = newUserId()

        deduct(userId, 100).andExpect {
            status { isConflict() }
            jsonPath("$.code") { value("INSUFFICIENT_BALANCE") }
        }
    }

    @Test
    fun `없는 사용자가 차감하면 404를 응답한다`() {
        deduct(Long.MAX_VALUE, 100).andExpect {
            status { isNotFound() }
            jsonPath("$.code") { value("USER_NOT_FOUND") }
        }
    }

    @Test
    fun `0 이하 금액을 차감하면 400을 응답한다`() {
        val userId = newUserId()

        for (amount in listOf(0L, -100L)) {
            deduct(userId, amount).andExpect {
                status { isBadRequest() }
                jsonPath("$.code") { value("INVALID_REQUEST") }
                jsonPath("$.message") { exists() }
            }
        }
    }
}
