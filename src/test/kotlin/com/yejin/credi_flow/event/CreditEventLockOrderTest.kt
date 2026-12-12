package com.yejin.credi_flow.event

import com.yejin.credi_flow.IntegrationTestSupport
import com.yejin.credi_flow.user.User
import com.yejin.credi_flow.user.UserRepository
import jakarta.persistence.EntityManager
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.redisson.api.RedissonClient
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.data.repository.findByIdOrNull
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionTemplate
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

// 분산 락을 트랜잭션 안에서 잡을 때와 바깥에서 잡을 때를 같은 조건으로 비교
class CreditEventLockOrderTest @Autowired constructor(
    private val creditEventService: CreditEventService,
    private val creditEventIssuer: CreditEventIssuer,
    private val eventRepository: CreditEventRepository,
    private val issuanceRepository: CreditIssuanceRepository,
    private val userRepository: UserRepository,
    private val redisson: RedissonClient,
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

    private fun newUserIds() =
        userRepository.saveAll(List(REQUESTS) { User(email = "${UUID.randomUUID()}@test.com", name = "tester") })
            .map { it.id!! }
            .also { userIds += it }

    // 잘못된 순서: 트랜잭션 시작 → 락 획득 → 발급 → 락 해제 → 커밋
    private fun issueWithLockInsideTransaction(eventId: Long, userId: Long) {
        tx.executeWithoutResult {
            val lock = redisson.getLock(CreditEventIssuer.lockKey(eventId))
            lock.lock()
            try {
                creditEventService.issueWithoutLock(eventId, userId)
            } finally {
                lock.unlock()
            }
        }
    }

    private fun issueConcurrently(users: List<Long>, issue: (userId: Long) -> Unit): Int {
        val executor = Executors.newFixedThreadPool(THREADS)
        val start = CountDownLatch(1)
        val done = CountDownLatch(users.size)
        val unexpected = AtomicInteger()

        users.forEach { userId ->
            executor.submit {
                try {
                    start.await()
                    issue(userId)
                } catch (e: EventClosedException) {
                    // 마감은 정상 흐름
                } catch (e: Exception) {
                    unexpected.incrementAndGet()
                } finally {
                    done.countDown()
                }
            }
        }
        start.countDown()
        assertThat(done.await(180, TimeUnit.SECONDS)).isTrue()
        executor.shutdown()
        return unexpected.get()
    }

    private fun report(label: String, eventId: Long, unexpected: Int) = println(
        "[$label] 수량=$QUANTITY, 요청=$REQUESTS, " +
            "발급 수량 컬럼=${eventRepository.findByIdOrNull(eventId)!!.issuedQuantity}, " +
            "발급 이력 건수=${issuanceRepository.countByEventId(eventId)}, 기타 실패=$unexpected",
    )

    @Test
    fun `락을 트랜잭션 안에서 잡으면 초과 발급이 난다`() {
        val eventId = newEventId()

        val unexpected = issueConcurrently(newUserIds()) { issueWithLockInsideTransaction(eventId, it) }

        report("락을 트랜잭션 안에서", eventId, unexpected)
        // 락은 풀렸는데 아직 커밋 전이라, 다음 스레드가 늘어나기 전 수량을 읽음
        assertThat(issuanceRepository.countByEventId(eventId)).isGreaterThan(QUANTITY.toLong())
    }

    @Test
    fun `락을 트랜잭션 바깥에서 잡으면 초과 발급이 나지 않는다`() {
        val eventId = newEventId()

        val unexpected = issueConcurrently(newUserIds()) { creditEventIssuer.issue(eventId, it, LockType.DISTRIBUTED) }

        report("락을 트랜잭션 바깥에서", eventId, unexpected)
        assertThat(unexpected).isZero()
        assertThat(issuanceRepository.countByEventId(eventId)).isEqualTo(QUANTITY.toLong())
        assertThat(eventRepository.findByIdOrNull(eventId)!!.issuedQuantity).isEqualTo(QUANTITY)
    }

    companion object {
        private const val THREADS = 32
        private const val REQUESTS = 1000
        private const val QUANTITY = 100
        private const val AMOUNT = 1000L
    }
}
