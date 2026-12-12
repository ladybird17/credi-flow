package com.yejin.credi_flow.event

import jakarta.validation.Valid
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/api/events/{eventId}")
class CreditEventController(
    private val creditEventService: CreditEventService,
) {
    @PostMapping("/issuances")
    fun issue(
        @PathVariable eventId: Long,
        @Valid @RequestBody request: IssueRequest,
    ) = creditEventService.issue(eventId, request.userId)
}
