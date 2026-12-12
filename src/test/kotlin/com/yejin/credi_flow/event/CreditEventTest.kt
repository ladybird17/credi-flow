package com.yejin.credi_flow.event

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test

class CreditEventTest {
    private fun event(totalQuantity: Int = 2) =
        CreditEvent(name = "오픈 기념", totalQuantity = totalQuantity, amountPerUser = 1000)

    @Test
    fun `발급하면 발급 수량이 1 늘어난다`() {
        val event = event()

        event.issue()

        assertThat(event.issuedQuantity).isEqualTo(1)
        assertThat(event.isClosed).isFalse()
    }

    @Test
    fun `수량이 다 차면 마감 예외가 나고 발급 수량은 그대로다`() {
        val event = event(totalQuantity = 2)
        event.issue()
        event.issue()

        assertThat(event.isClosed).isTrue()
        assertThatThrownBy { event.issue() }.isInstanceOf(EventClosedException::class.java)
        assertThat(event.issuedQuantity).isEqualTo(2)
    }

    @Test
    fun `총 수량과 1인당 금액은 0보다 커야 한다`() {
        assertThatThrownBy { CreditEvent("잘못된 수량", totalQuantity = 0, amountPerUser = 1000) }
            .isInstanceOf(IllegalArgumentException::class.java)
        assertThatThrownBy { CreditEvent("잘못된 금액", totalQuantity = 10, amountPerUser = 0) }
            .isInstanceOf(IllegalArgumentException::class.java)
    }
}
