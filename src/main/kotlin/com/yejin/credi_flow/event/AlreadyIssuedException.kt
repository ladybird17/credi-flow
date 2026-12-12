package com.yejin.credi_flow.event

class AlreadyIssuedException(eventId: Long, userId: Long) :
    RuntimeException("이미 발급받은 이벤트입니다. eventId=$eventId, userId=$userId")
