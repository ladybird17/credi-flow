package com.yejin.credi_flow.event

import com.yejin.credi_flow.IntegrationTestSupport
import com.yejin.credi_flow.user.User
import com.yejin.credi_flow.user.UserRepository
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.catchThrowable
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.dao.PessimisticLockingFailureException
import org.springframework.data.repository.findByIdOrNull
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.post
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionTemplate
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

@AutoConfigureMockMvc
class CreditEventLockTimeoutTest @Autowired constructor(
    private val creditEventService: CreditEventService,
    private val eventRepository: CreditEventRepository,
    private val issuanceRepository: CreditIssuanceRepository,
    private val userRepository: UserRepository,
    private val mockMvc: MockMvc,
    transactionManager: PlatformTransactionManager,
) : IntegrationTestSupport() {
    private val tx = TransactionTemplate(transactionManager)
    private var eventId = 0L
    private var userId = 0L

    @AfterEach
    fun cleanUp() {
        userRepository.deleteById(userId)
        eventRepository.deleteById(eventId)
    }

    @Test
    fun `락을 오래 쥔 트랜잭션이 있으면 뒤 요청은 제한 시간 뒤 오류로 끝난다`() {
        eventId = eventRepository.save(CreditEvent("오픈 기념", 100, 1000)).id!!
        userId = userRepository.save(User(email = "${UUID.randomUUID()}@test.com", name = "tester")).id!!

        val locked = CountDownLatch(1)
        val release = CountDownLatch(1)
        val executor = Executors.newSingleThreadExecutor()
        val holder = executor.submit {
            tx.executeWithoutResult {
                eventRepository.findByIdForUpdate(eventId)
                locked.countDown()
                release.await(15, TimeUnit.SECONDS)
            }
        }
        assertThat(locked.await(10, TimeUnit.SECONDS)).isTrue()

        val started = System.nanoTime()
        val thrown = catchThrowable { creditEventService.issue(eventId, userId) }
        val elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started)

        // 락이 아직 잡혀 있는 동안 API로도 같은 상황을 확인
        mockMvc.post("/api/events/$eventId/issuances") {
            contentType = MediaType.APPLICATION_JSON
            content = """{"userId": $userId}"""
        }.andExpect {
            status { isServiceUnavailable() }
            jsonPath("$.code") { value("LOCK_TIMEOUT") }
        }

        release.countDown()
        holder.get(20, TimeUnit.SECONDS)
        executor.shutdown()

        println("[락 대기 제한] 대기 시간=${elapsedMs}ms, 예외=${thrown?.javaClass?.simpleName}, 원인=${thrown?.cause?.cause?.message}")

        assertThat(thrown).isInstanceOf(PessimisticLockingFailureException::class.java)
        val timeoutMs = CreditEventRepository.LOCK_TIMEOUT_MS.toLong()
        assertThat(elapsedMs).isBetween(timeoutMs - 500, timeoutMs + 3_000)
        assertThat(eventRepository.findByIdOrNull(eventId)!!.issuedQuantity).isZero()
        assertThat(issuanceRepository.countByEventId(eventId)).isZero()
    }
}
