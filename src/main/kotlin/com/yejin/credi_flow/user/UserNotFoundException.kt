package com.yejin.credi_flow.user

class UserNotFoundException(userId: Long) : RuntimeException("사용자를 찾을 수 없습니다. id=$userId")
