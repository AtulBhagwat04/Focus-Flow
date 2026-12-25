package com.focusflow.core.common.result

/**
 * Domain-safe result wrapper. Domain functions return this instead of throwing
 * for expected errors — see ARCHITECTURE.md §7 Error handling.
 */
sealed class Result<out T> {
    data class Success<T>(val data: T) : Result<T>()
    data class Error(val exception: Throwable) : Result<Nothing>()
    data object Loading : Result<Nothing>()
}

inline fun <T> Result<T>.onSuccess(action: (T) -> Unit): Result<T> {
    if (this is Result.Success) action(data)
    return this
}

inline fun <T> Result<T>.onError(action: (Throwable) -> Unit): Result<T> {
    if (this is Result.Error) action(exception)
    return this
}

inline fun <T> Result<T>.onLoading(action: () -> Unit): Result<T> {
    if (this is Result.Loading) action()
    return this
}

fun <T> Result<T>.getOrNull(): T? = if (this is Result.Success) data else null

/**
 * Executes [block] returning Kotlin [kotlin.Result], always rethrowing [kotlinx.coroutines.CancellationException]
 * so structured coroutine cancellation is never swallowed.
 */
@Suppress("TooGenericExceptionCaught")
inline fun <T> runSuspendCatching(block: () -> T): kotlin.Result<T> = try {
    kotlin.Result.success(block())
} catch (e: kotlinx.coroutines.CancellationException) {
    throw e
} catch (e: Exception) {
    kotlin.Result.failure(e)
}
