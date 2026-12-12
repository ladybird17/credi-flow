package com.yejin.credi_flow.event

import jakarta.persistence.LockModeType
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Lock
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param

interface CreditEventRepository : JpaRepository<CreditEvent, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select e from CreditEvent e where e.id = :id")
    fun findByIdForUpdate(@Param("id") id: Long): CreditEvent?
}
