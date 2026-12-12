package com.yejin.credi_flow.credit

class InsufficientBalanceException(balance: Long, amount: Long) :
    RuntimeException("잔액이 부족합니다. 잔액=$balance, 요청=$amount")
