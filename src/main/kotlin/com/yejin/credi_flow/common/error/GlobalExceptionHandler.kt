package com.yejin.credi_flow.common.error

import com.yejin.credi_flow.common.lock.LockNotAcquiredException
import com.yejin.credi_flow.credit.InsufficientBalanceException
import com.yejin.credi_flow.event.AlreadyIssuedException
import com.yejin.credi_flow.event.EventClosedException
import com.yejin.credi_flow.event.EventNotFoundException
import com.yejin.credi_flow.user.UserNotFoundException
import org.springframework.dao.PessimisticLockingFailureException
import org.springframework.http.HttpStatus
import org.springframework.http.converter.HttpMessageNotReadableException
import org.springframework.web.bind.MethodArgumentNotValidException
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestControllerAdvice
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException

@RestControllerAdvice
class GlobalExceptionHandler {

    @ExceptionHandler(MethodArgumentNotValidException::class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    fun handleValidation(e: MethodArgumentNotValidException): ErrorResponse {
        val message = e.bindingResult.fieldErrors.firstOrNull()?.defaultMessage ?: "잘못된 요청입니다."
        return ErrorResponse("INVALID_REQUEST", message)
    }

    @ExceptionHandler(HttpMessageNotReadableException::class, MethodArgumentTypeMismatchException::class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    fun handleBadRequest(e: Exception) = ErrorResponse("INVALID_REQUEST", "잘못된 요청입니다.")

    @ExceptionHandler(IllegalArgumentException::class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    fun handleIllegalArgument(e: IllegalArgumentException) =
        ErrorResponse("INVALID_REQUEST", e.message ?: "잘못된 요청입니다.")

    @ExceptionHandler(UserNotFoundException::class)
    @ResponseStatus(HttpStatus.NOT_FOUND)
    fun handleUserNotFound(e: UserNotFoundException) =
        ErrorResponse("USER_NOT_FOUND", e.message ?: "사용자를 찾을 수 없습니다.")

    // 요청 형식은 맞고 현재 잔액과 충돌하는 것이라 400이 아닌 409
    @ExceptionHandler(InsufficientBalanceException::class)
    @ResponseStatus(HttpStatus.CONFLICT)
    fun handleInsufficientBalance(e: InsufficientBalanceException) =
        ErrorResponse("INSUFFICIENT_BALANCE", e.message ?: "잔액이 부족합니다.")

    @ExceptionHandler(EventNotFoundException::class)
    @ResponseStatus(HttpStatus.NOT_FOUND)
    fun handleEventNotFound(e: EventNotFoundException) =
        ErrorResponse("EVENT_NOT_FOUND", e.message ?: "이벤트를 찾을 수 없습니다.")

    @ExceptionHandler(EventClosedException::class)
    @ResponseStatus(HttpStatus.CONFLICT)
    fun handleEventClosed(e: EventClosedException) =
        ErrorResponse("EVENT_CLOSED", e.message ?: "선착순 발급이 마감되었습니다.")

    @ExceptionHandler(AlreadyIssuedException::class)
    @ResponseStatus(HttpStatus.CONFLICT)
    fun handleAlreadyIssued(e: AlreadyIssuedException) =
        ErrorResponse("ALREADY_ISSUED", e.message ?: "이미 발급받은 이벤트입니다.")

    // 락 대기 제한을 넘긴 경우. 요청 잘못이 아니라 잠시 뒤 다시 보내면 되는 상황이라 503
    @ExceptionHandler(PessimisticLockingFailureException::class, LockNotAcquiredException::class)
    @ResponseStatus(HttpStatus.SERVICE_UNAVAILABLE)
    fun handleLockTimeout(e: Exception) =
        ErrorResponse("LOCK_TIMEOUT", "요청이 몰려 처리하지 못했습니다. 잠시 후 다시 시도해 주세요.")

    @ExceptionHandler(IllegalStateException::class)
    @ResponseStatus(HttpStatus.CONFLICT)
    fun handleConflict(e: IllegalStateException) =
        ErrorResponse("INVALID_STATE", e.message ?: "요청이 현재 상태와 충돌합니다.")
}
