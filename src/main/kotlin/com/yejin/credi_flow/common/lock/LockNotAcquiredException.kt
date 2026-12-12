package com.yejin.credi_flow.common.lock

class LockNotAcquiredException(key: String) : RuntimeException("락을 잡지 못했습니다. key=$key")
