package com.yejin.credi_flow.credit

import com.yejin.credi_flow.user.User
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test

// 엔티티 규칙만 보는 테스트라 Spring, DB 없이 돌림
class CreditTest {
    private fun credit(balance: Long = 0) =
        Credit(User(email = "tester@test.com", name = "tester"), balance)

    @Test
    fun `차감하면 잔액이 그만큼 줄어든다`() {
        val credit = credit(1000)

        credit.deduct(300)

        assertThat(credit.balance).isEqualTo(700)
    }

    @Test
    fun `잔액 전부를 차감할 수 있다`() {
        val credit = credit(1000)

        credit.deduct(1000)

        assertThat(credit.balance).isZero()
    }

    @Test
    fun `잔액보다 많이 차감하면 예외가 나고 잔액은 그대로다`() {
        val credit = credit(1000)

        assertThatThrownBy { credit.deduct(1001) }
            .isInstanceOf(InsufficientBalanceException::class.java)
        assertThat(credit.balance).isEqualTo(1000)
    }

    @Test
    fun `0 이하 금액은 차감할 수 없다`() {
        val credit = credit(1000)

        assertThatThrownBy { credit.deduct(0) }.isInstanceOf(IllegalArgumentException::class.java)
        assertThatThrownBy { credit.deduct(-100) }.isInstanceOf(IllegalArgumentException::class.java)
        assertThat(credit.balance).isEqualTo(1000)
    }
}
