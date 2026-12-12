package com.yejin.credi_flow.event

import jakarta.validation.constraints.Positive

data class IssueRequest(
    @field:Positive(message = "사용자 id는 0보다 커야 합니다.")
    val userId: Long,
)
