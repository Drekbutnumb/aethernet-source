package com.aethernet.ai

import timber.log.Timber



sealed class VerificationResult {
    object Success : VerificationResult()
    data class Failure(val reason: String, val details: String = "") : VerificationResult()
    
    val isSuccess: Boolean get() = this is Success
    val isFailure: Boolean get() = this is Failure
    
    @Throws(Exception::class)
    fun getFailureReason(): String? = (this as? Failure)?.reason
}

sealed class ValidationResult {
    object Valid : ValidationResult()
    data class Invalid(val reason: String) : ValidationResult()
    
    val isValid: Boolean get() = this is Valid
}

sealed class PolicyResult {
    object Allowed : PolicyResult()
    data class Denied(val reason: String) : PolicyResult()
    
    val isAllowed: Boolean get() = this is Allowed
}

sealed class OperationResult<out T> {
    data class Success<T>(val value: T) : OperationResult<T>()
    data class Failure(val reason: String, val retryable: Boolean = true) : OperationResult<Nothing>()
    
    val isSuccess: Boolean get() = this is Success
    val isFailure: Boolean get() = this is Failure
    
    @Throws(Exception::class)
    fun getOrNull(): T? = (this as? Success)?.value
    @Throws(Exception::class)
    fun getOrThrow(): T = when (this) {
        is Success -> value
        is Failure -> throw IllegalStateException("Operation failed: $reason")
    }
}

inline fun <T> guardOrNull(
    operationName: String,
    noinline onFailure: ((String) -> Unit)? = null,  // ← ADD noinline
    block: () -> T?
): T? {
    return try {
        val result = block()
        if (result == null) {
            val msg = "Guard failed: $operationName returned null"
            Timber.w(msg)
            onFailure?.invoke(msg)
        }
        result
    } catch (e: Exception) {
        val msg = "Guard exception in $operationName: ${e.message}"
        Timber.e(e, msg)
        onFailure?.invoke(msg)
        null
    }
}

inline fun guardOrFalse(
    operationName: String,
    noinline onFailure: ((String) -> Unit)? = null,  // ← ADD noinline
    block: () -> Boolean
): Boolean {
    return try {
        val result = block()
        if (!result) {
            val msg = "Guard failed: $operationName"
            Timber.w(msg)
            onFailure?.invoke(msg)
        }
        result
    } catch (e: Exception) {
        val msg = "Guard exception in $operationName: ${e.message}"
        Timber.e(e, msg)
        onFailure?.invoke(msg)
        false
    }
}

fun VerificationResult.onSuccess(action: () -> Unit): VerificationResult {
    if (this is VerificationResult.Success) action()
    return this
}

fun VerificationResult.onFailure(action: (String) -> Unit): VerificationResult {
    if (this is VerificationResult.Failure) action(reason)
    return this
}

fun <T> OperationResult<T>.onSuccess(action: (T) -> Unit): OperationResult<T> {
    if (this is OperationResult.Success) action(value)
    return this
}

fun <T> OperationResult<T>.onFailure(action: (String, Boolean) -> Unit): OperationResult<T> {
    if (this is OperationResult.Failure) action(reason, retryable)
    return this
}
