package com.yejin.credi_flow.event

import org.springframework.data.jpa.repository.JpaRepository

interface CreditEventRepository : JpaRepository<CreditEvent, Long>
