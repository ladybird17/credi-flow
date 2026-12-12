package com.yejin.credi_flow.event

import com.yejin.credi_flow.common.BaseTimeEntity
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id

// 선착순 크레딧 발급 이벤트. 수량 확인과 증가는 issue() 하나로만 함
@Entity
class CreditEvent(
    @Column(nullable = false)
    val name: String,

    @Column(nullable = false)
    val totalQuantity: Int,

    @Column(nullable = false)
    val amountPerUser: Long,
) : BaseTimeEntity() {

    init {
        require(totalQuantity > 0) { "총 수량은 0보다 커야 합니다." }
        require(amountPerUser > 0) { "1인당 금액은 0보다 커야 합니다." }
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long? = null

    @Column(nullable = false)
    var issuedQuantity: Int = 0
        protected set

    val isClosed: Boolean
        get() = issuedQuantity >= totalQuantity

    fun issue() {
        if (isClosed) throw EventClosedException(id)
        issuedQuantity++
    }
}
