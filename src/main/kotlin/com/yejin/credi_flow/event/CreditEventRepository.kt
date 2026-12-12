package com.yejin.credi_flow.event

import jakarta.persistence.LockModeType
import jakarta.persistence.QueryHint
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Lock
import org.springframework.data.jpa.repository.Query
import org.springframework.data.jpa.repository.QueryHints
import org.springframework.data.repository.query.Param

interface CreditEventRepository : JpaRepository<CreditEvent, Long> {
    // Hibernate가 이 쿼리 앞뒤로 set local lock_timeout을 걸었다 풀어 줌
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @QueryHints(QueryHint(name = "jakarta.persistence.lock.timeout", value = LOCK_TIMEOUT_MS))
    @Query("select e from CreditEvent e where e.id = :id")
    fun findByIdForUpdate(@Param("id") id: Long): CreditEvent?

    companion object {
        const val LOCK_TIMEOUT_MS = "3000"
    }
}
