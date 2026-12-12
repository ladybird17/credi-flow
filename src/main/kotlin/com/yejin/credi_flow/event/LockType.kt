package com.yejin.credi_flow.event

// 발급 로직은 하나고 락만 다름
enum class LockType {
    NONE,
    PESSIMISTIC,
    DISTRIBUTED,
}
