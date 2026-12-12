package com.yejin.credi_flow.event

import com.yejin.credi_flow.IntegrationTestSupport
import com.yejin.credi_flow.credit.Credit
import com.yejin.credi_flow.credit.CreditRepository
import com.yejin.credi_flow.user.User
import com.yejin.credi_flow.user.UserRepository
import com.zaxxer.hikari.HikariDataSource
import jakarta.persistence.EntityManager
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.data.repository.findByIdOrNull
import org.springframework.test.context.TestPropertySource
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionTemplate
import java.io.File
import java.util.Locale
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import javax.sql.DataSource
import kotlin.math.ceil

// 락 방식 비교 벤치마크. 일반 test에서는 빠지고 `./gradlew benchmark`로만 돌림.
// 조건은 -Ppools=5,10,30 -Pthreads=16,64,200 -Prounds=5 처럼 바꿈
@Tag("benchmark")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
// SQL 로그 출력이 지연 시간에 섞이지 않게 끔
@TestPropertySource(
    properties = [
        "spring.jpa.show-sql=false",
        "logging.level.org.hibernate.SQL=OFF",
        "logging.level.org.hibernate.orm.jdbc.bind=OFF",
    ],
)
class LockBenchmark @Autowired constructor(
    private val creditEventIssuer: CreditEventIssuer,
    private val eventRepository: CreditEventRepository,
    private val issuanceRepository: CreditIssuanceRepository,
    private val userRepository: UserRepository,
    private val creditRepository: CreditRepository,
    private val em: EntityManager,
    dataSource: DataSource,
    transactionManager: PlatformTransactionManager,
) : IntegrationTestSupport() {
    private val tx = TransactionTemplate(transactionManager)
    private val hikari = dataSource.unwrap(HikariDataSource::class.java)
    private val eventIds = mutableListOf<Long>()
    private val userIds = mutableListOf<Long>()

    private val requests = intProperty("bench.requests", 1000)
    private val quantity = intProperty("bench.quantity", 100)
    private val rounds = intProperty("bench.rounds", 5)
    private val poolSizes = listProperty("bench.pools", listOf(10))
    private val threadCounts = listProperty("bench.threads", listOf(32))

    private data class Round(
        val totalMs: Double,
        val latenciesMs: DoubleArray,
        val success: Int,
        val closed: Int,
        val otherFailures: Int,
        val issuedQuantity: Int,
        val issuances: Long,
    ) {
        val tps get() = latenciesMs.size / (totalMs / 1000)
        val avgMs get() = latenciesMs.average()
        val p95Ms get() = latenciesMs.sorted().let { it[ceil(it.size * 0.95).toInt() - 1] }
        val consistent get() = issuances == success.toLong() && issuedQuantity.toLong() == issuances
    }

    @AfterAll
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

    @Test
    fun `락 방식별 선착순 발급 성능을 잰다`() {
        // 라운드마다 Credit 행 생성 여부가 달라지지 않게 미리 만들어 둠
        val users = userRepository.saveAll(
            List(requests) { User(email = "${UUID.randomUUID()}@test.com", name = "tester") },
        )
        creditRepository.saveAll(users.map { Credit(it) })
        userIds += users.map { it.id!! }

        val lines = mutableListOf(
            "조건: 수량 $quantity, 요청 $requests, 측정 $rounds 회 평균 (워밍업 1회 제외)",
            "",
            "| 풀 크기 | 스레드 | 락 방식 | 정합성 | 발급 이력 건수 | 기타 실패 | 총 소요(ms) | TPS | 평균(ms) | p95(ms) |",
            "| ---: | ---: | :--- | :---: | ---: | ---: | ---: | ---: | ---: | ---: |",
        )

        for (poolSize in poolSizes) {
            resizePool(poolSize)
            for (threads in threadCounts) {
                // JIT, 커넥션 풀, Redisson 구독 준비용. 결과는 버림
                LockType.entries.forEach { runRound(it, threads) }

                // 시간에 따른 흔들림이 한 방식에 몰리지 않게 라운드마다 세 방식을 번갈아 돌림
                val results = LockType.entries.associateWith { mutableListOf<Round>() }
                repeat(rounds) {
                    LockType.entries.forEach { results.getValue(it) += runRound(it, threads) }
                }

                for ((lockType, measured) in results) {
                    val issuances = measured.map { it.issuances }
                    lines += listOf(
                        poolSize.toString(),
                        threads.toString(),
                        lockType.name,
                        if (measured.all { it.consistent && it.issuances == quantity.toLong() }) "O" else "X",
                        if (issuances.min() == issuances.max()) "${issuances.min()}" else "${issuances.min()}~${issuances.max()}",
                        measured.sumOf { it.otherFailures }.toString(),
                        format(measured.map { it.totalMs }.average()),
                        format(measured.map { it.tps }.average()),
                        format(measured.map { it.avgMs }.average()),
                        format(measured.map { it.p95Ms }.average()),
                    ).joinToString(" | ", "| ", " |")
                }
                println("[벤치마크] 풀=$poolSize, 스레드=$threads 완료 (풀 연결 수=${hikari.hikariPoolMXBean.totalConnections})")
            }
        }

        val table = lines.joinToString("\n")
        println("[벤치마크 결과]\n$table")
        File("build/reports/benchmark").apply { mkdirs() }.resolve("lock-benchmark.md").writeText(table + "\n")
    }

    // 요청 하나의 시간은 호출부터 응답(또는 예외)까지. 락과 커넥션을 기다린 시간이 들어감
    private fun runRound(lockType: LockType, threads: Int): Round {
        val eventId = eventRepository.save(CreditEvent("벤치마크", quantity, 1000)).id!!.also { eventIds += it }
        val executor = Executors.newFixedThreadPool(threads)
        val start = CountDownLatch(1)
        val done = CountDownLatch(requests)
        val latencies = LongArray(requests)
        val success = AtomicInteger()
        val closed = AtomicInteger()
        val otherFailures = AtomicInteger()

        userIds.forEachIndexed { index, userId ->
            executor.submit {
                start.await()
                val begin = System.nanoTime()
                try {
                    creditEventIssuer.issue(eventId, userId, lockType)
                    success.incrementAndGet()
                } catch (e: EventClosedException) {
                    closed.incrementAndGet()
                } catch (e: Exception) {
                    otherFailures.incrementAndGet()
                } finally {
                    latencies[index] = System.nanoTime() - begin
                    done.countDown()
                }
            }
        }
        val begin = System.nanoTime()
        start.countDown()
        check(done.await(300, TimeUnit.SECONDS)) { "벤치마크 라운드가 제한 시간 안에 끝나지 않았습니다." }
        val totalNanos = System.nanoTime() - begin
        executor.shutdown()

        return Round(
            totalMs = totalNanos / 1e6,
            latenciesMs = DoubleArray(requests) { latencies[it] / 1e6 },
            success = success.get(),
            closed = closed.get(),
            otherFailures = otherFailures.get(),
            issuedQuantity = eventRepository.findByIdOrNull(eventId)!!.issuedQuantity,
            issuances = issuanceRepository.countByEventId(eventId),
        )
    }

    // 풀 크기는 실행 중에 MXBean으로 바꿈. 기존 연결은 내보내서 새 크기로 다시 채우게 함
    private fun resizePool(size: Int) {
        val config = hikari.hikariConfigMXBean
        if (size >= config.maximumPoolSize) {
            config.maximumPoolSize = size
            config.minimumIdle = size
        } else {
            config.minimumIdle = size
            config.maximumPoolSize = size
        }
        hikari.hikariPoolMXBean.softEvictConnections()
    }

    private fun format(value: Double) = String.format(Locale.ROOT, "%.1f", value)

    private fun intProperty(name: String, default: Int) = System.getProperty(name)?.toIntOrNull() ?: default

    private fun listProperty(name: String, default: List<Int>) =
        System.getProperty(name)?.split(",")?.mapNotNull { it.trim().toIntOrNull() }?.takeIf { it.isNotEmpty() } ?: default
}
