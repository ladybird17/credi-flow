package com.yejin.credi_flow

import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.testcontainers.service.connection.ServiceConnection
import org.testcontainers.containers.GenericContainer
import org.testcontainers.kafka.KafkaContainer
import org.testcontainers.lifecycle.Startables
import org.testcontainers.postgresql.PostgreSQLContainer

// 컨테이너는 JVM당 한 번만 띄워서 모든 테스트 클래스가 같이 씀. 종료는 Ryuk이 처리
@SpringBootTest
abstract class IntegrationTestSupport {

    companion object {
        @JvmField
        @ServiceConnection
        val postgres = PostgreSQLContainer("postgres:16")

        // Redis는 전용 모듈이 없어서 name으로 종류를 알려줌
        @JvmField
        @ServiceConnection(name = "redis")
        val redis = GenericContainer<Nothing>("redis:alpine").apply { withExposedPorts(6379) }

        @JvmField
        @ServiceConnection
        val kafka = KafkaContainer("apache/kafka:3.8.0")

        init {
            Startables.deepStart(postgres, redis, kafka).join()
        }
    }
}
