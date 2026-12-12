package com.yejin.credi_flow.event

class EventNotFoundException(eventId: Long) : RuntimeException("이벤트를 찾을 수 없습니다. id=$eventId")
