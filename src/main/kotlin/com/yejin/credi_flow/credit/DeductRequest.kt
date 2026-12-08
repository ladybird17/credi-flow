package com.yejin.credi_flow.credit

import jakarta.validation.constraints.Positive

data class DeductRequest(
    @field:Positive(message = "차감 금액은 0보다 커야 합니다.")
    val amount: Long,
)
