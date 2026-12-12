package com.yejin.credi_flow.event

import com.yejin.credi_flow.IntegrationTestSupport
import com.yejin.credi_flow.user.User
import com.yejin.credi_flow.user.UserRepository
import jakarta.persistence.EntityManager
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.data.repository.findByIdOrNull
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionTemplate
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

// 스레드마다 트랜잭션이 따로라서 롤백 대신 직접 지움
class CreditEventConcurrencyTest @Autowired constructor(
    private val creditEventService: CreditEventService,
    private val creditEventIssuer: CreditEventIssuer,
    private val eventRepository: CreditEventRepository,
    private val issuanceRepository: CreditIssuanceRepository,
    private val userRepository: UserRepository,
    private val em: EntityManager,
    transactionManager: PlatformTransactionManager,
) : IntegrationTestSupport() {
    private val tx = TransactionTemplate(transactionManager)
    private val eventIds = mutableListOf<Long>()
    private val userIds = mutableListOf<Long>()

    @AfterEach
    fun cleanUp() {
        tx.executeWithoutResult {
            em.createQuery("delete from CreditIssuance i where i.event.id in :ids")
                .setParameter("ids", eventIds).executeUpdate()
            em.createQuery("delete from Credit c where c.user.id in :ids")
                .setParameter("ids", userIds).executeUpdate()
            em.createQuery("delete from User u where u.id in :ids")
                .setParameter("ids", userIds).executeUpdate()
            em.createQuery("delete from CreditEvent e where e.id in :ids")
                .setParameter("ids", eventIds).executeUpdate()
        }
    }

    private fun newEventId() =
        eventRepository.save(CreditEvent("오픈 기념", QUANTITY, AMOUNT)).id!!.also { eventIds += it }

    private fun newUserIds(count: Int) =
        userRepository.saveAll(List(count) { User(email = "${UUID.randomUUID()}@test.com", name = "tester") })
            .map { it.id!! }
            .also { userIds += it }

    private data class Result(val success: Int, val closed: Int, val otherFailures: Int)

    // 사용자마다 한 번씩 동시에 요청
    private fun issueConcurrently(users: List<Long>, issue: (userId: Long) -> Unit): Result {
        val executor = Executors.newFixedThreadPool(THREADS)
        val start = CountDownLatch(1)
        val done = CountDownLatch(users.size)
        val success = AtomicInteger()
        val closed = AtomicInteger()
        val otherFailures = AtomicInteger()

        users.forEach { userId ->
            executor.submit {
                try {
                    start.await()
                    issue(userId)
                    success.incrementAndGet()
                } catch (e: EventClosedException) {
                    closed.incrementAndGet()
                } catch (e: Exception) {
                    otherFailures.incrementAndGet()
                } finally {
                    done.countDown()
                }
            }
        }
        start.countDown()
        assertThat(done.await(180, TimeUnit.SECONDS)).isTrue()
        executor.shutdown()
        return Result(success.get(), closed.get(), otherFailures.get())
    }

    private fun totalBalance(users: List<Long>) =
        em.createQuery("select coalesce(sum(c.balance), 0) from Credit c where c.user.id in :ids", Long::class.javaObjectType)
            .setParameter("ids", users).singleResult

    private fun report(label: String, eventId: Long, users: List<Long>, result: Result) = println(
        "[$label] 수량=$QUANTITY, 요청=${users.size}, 성공=${result.success}, 마감=${result.closed}, " +
            "기타 실패=${result.otherFailures}, 발급 수량 컬럼=${eventRepository.findByIdOrNull(eventId)!!.issuedQuantity}, " +
            "발급 이력 건수=${issuanceRepository.countByEventId(eventId)}, 지급된 잔액 합계=${totalBalance(users)}",
    )

    @Test
    fun `락 없이 수량 100개에 1000명이 동시에 요청하면 100건 넘게 발급된다`() {
        val eventId = newEventId()
        val users = newUserIds(REQUESTS)

        val result = issueConcurrently(users) { creditEventService.issueWithoutLock(eventId, it) }

        report("락 없는 발급", eventId, users, result)
        val issuedQuantity = eventRepository.findByIdOrNull(eventId)!!.issuedQuantity
        val issuances = issuanceRepository.countByEventId(eventId)

        // 이력은 100건을 넘는데 발급 수량 컬럼은 갱신 유실로 그보다 적게 남음
        assertThat(issuances).isGreaterThan(QUANTITY.toLong())
        assertThat(issuances).isEqualTo(result.success.toLong())
        assertThat(issuedQuantity.toLong()).isLessThan(issuances)
    }

    @Test
    fun `비관적 락으로 수량 100개에 1000명이 동시에 요청하면 정확히 100건만 발급된다`() {
        val eventId = newEventId()
        val users = newUserIds(REQUESTS)

        val result = issueConcurrently(users) { creditEventService.issue(eventId, it) }

        report("비관적 락 발급", eventId, users, result)
        assertThat(result.success).isEqualTo(QUANTITY)
        assertThat(result.closed).isEqualTo(REQUESTS - QUANTITY)
        assertThat(result.otherFailures).isZero()
        assertThat(eventRepository.findByIdOrNull(eventId)!!.issuedQuantity).isEqualTo(QUANTITY)
        assertThat(issuanceRepository.countByEventId(eventId)).isEqualTo(QUANTITY.toLong())
        assertThat(totalBalance(users)).isEqualTo(QUANTITY * AMOUNT)
    }

    @Test
    fun `비관적 락 없이 분산 락만으로 정확히 100건만 발급된다`() {
        val eventId = newEventId()
        val users = newUserIds(REQUESTS)

        val result = issueConcurrently(users) { creditEventIssuer.issueWithDistributedLock(eventId, it) }

        report("분산 락 발급", eventId, users, result)
        assertThat(result.success).isEqualTo(QUANTITY)
        assertThat(result.closed).isEqualTo(REQUESTS - QUANTITY)
        assertThat(result.otherFailures).isZero()
        assertThat(eventRepository.findByIdOrNull(eventId)!!.issuedQuantity).isEqualTo(QUANTITY)
        assertThat(issuanceRepository.countByEventId(eventId)).isEqualTo(QUANTITY.toLong())
        assertThat(totalBalance(users)).isEqualTo(QUANTITY * AMOUNT)
    }

    @Test
    fun `같은 사용자가 동시에 여러 번 요청해도 한 번만 발급된다`() {
        val eventId = newEventId()
        val userId = newUserIds(1).single()

        val result = issueConcurrently(List(50) { userId }) { creditEventService.issue(eventId, it) }

        // 나머지 49건은 중복 발급 오류라 기타 실패로 잡힘
        assertThat(result.success).isEqualTo(1)
        assertThat(result.otherFailures).isEqualTo(49)
        assertThat(eventRepository.findByIdOrNull(eventId)!!.issuedQuantity).isEqualTo(1)
        assertThat(issuanceRepository.countByEventId(eventId)).isEqualTo(1)
        assertThat(totalBalance(listOf(userId))).isEqualTo(AMOUNT)
    }

    companion object {
        private const val THREADS = 32
        private const val REQUESTS = 1000
        private const val QUANTITY = 100
        private const val AMOUNT = 1000L
    }
}
