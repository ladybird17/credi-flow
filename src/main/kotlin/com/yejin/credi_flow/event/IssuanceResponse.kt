package com.yejin.credi_flow.event

data class IssuanceResponse(
    val eventId: Long,
    val userId: Long,
    val amount: Long,
    val balance: Long,
)
