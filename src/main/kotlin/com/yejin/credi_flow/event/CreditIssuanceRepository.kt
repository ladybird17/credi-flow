package com.yejin.credi_flow.event

import org.springframework.data.jpa.repository.JpaRepository

interface CreditIssuanceRepository : JpaRepository<CreditIssuance, Long> {
    fun existsByEventIdAndUserId(eventId: Long, userId: Long): Boolean

    fun countByEventId(eventId: Long): Long
}
