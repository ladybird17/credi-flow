package com.yejin.credi_flow.event

class EventClosedException(eventId: Long?) : RuntimeException("선착순 발급이 마감되었습니다. id=$eventId")
