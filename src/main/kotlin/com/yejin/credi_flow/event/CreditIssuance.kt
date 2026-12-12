package com.yejin.credi_flow.event

import com.yejin.credi_flow.common.BaseTimeEntity
import com.yejin.credi_flow.user.User
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.FetchType
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.JoinColumn
import jakarta.persistence.ManyToOne
import jakarta.persistence.Table
import jakarta.persistence.UniqueConstraint

// 발급 이력. 한 사용자가 같은 이벤트에서 두 번 받는 것은 유니크 제약으로 막음
@Entity
@Table(
    uniqueConstraints = [
        UniqueConstraint(name = "uk_credit_issuance_event_user", columnNames = ["event_id", "user_id"]),
    ],
)
class CreditIssuance(
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "event_id", nullable = false)
    val event: CreditEvent,

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    val user: User,

    // 이벤트 금액이 나중에 바뀌어도 발급 당시 금액이 남도록 따로 저장
    @Column(nullable = false)
    val amount: Long,
) : BaseTimeEntity() {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long? = null
}
