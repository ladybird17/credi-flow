package com.yejin.credi_flow.credit

import jakarta.validation.Valid
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/api/users/{userId}/credit")
class CreditController(
    private val creditService: CreditService,
) {
    @GetMapping
    fun getCredit(@PathVariable userId: Long) =
        CreditResponse(userId, creditService.getBalance(userId))

    @PostMapping("/charge")
    fun charge(
        @PathVariable userId: Long,
        @Valid @RequestBody request: ChargeRequest,
    ) = CreditResponse(userId, creditService.charge(userId, request.amount))

    @PostMapping("/deduct")
    fun deduct(
        @PathVariable userId: Long,
        @Valid @RequestBody request: DeductRequest,
    ) = CreditResponse(userId, creditService.deduct(userId, request.amount))
}
