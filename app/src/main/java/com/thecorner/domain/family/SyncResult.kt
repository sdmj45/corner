package com.thecorner.domain.family

/**
 * Outcome of a family-sharing operation.
 *
 * Distinct from `DomainResult`: sync failures form a separate error family
 * ([SyncError]). Merging the two would force every caller to handle impossible
 * cases — a sign-in screen has no business with a "negative balance" error,
 * and a card screen has no business with an "invitation expired" one.
 */
sealed interface SyncResult<out T> {
    data class Success<T>(val value: T) : SyncResult<T>
    data class Failure(val error: SyncError) : SyncResult<Nothing>

    fun getOrNull(): T? = (this as? Success)?.value
    fun errorOrNull(): SyncError? = (this as? Failure)?.error
    val isSuccess: Boolean get() = this is Success
}

inline fun <T, R> SyncResult<T>.map(transform: (T) -> R): SyncResult<R> = when (this) {
    is SyncResult.Success -> SyncResult.Success(transform(value))
    is SyncResult.Failure -> this
}

inline fun <T, R> SyncResult<T>.flatMap(transform: (T) -> SyncResult<R>): SyncResult<R> =
    when (this) {
        is SyncResult.Success -> transform(value)
        is SyncResult.Failure -> this
    }

fun <T> T.asSyncSuccess(): SyncResult<T> = SyncResult.Success(this)

fun SyncError.asSyncFailure(): SyncResult<Nothing> = SyncResult.Failure(this)
