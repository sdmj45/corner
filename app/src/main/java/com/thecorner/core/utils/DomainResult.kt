package com.thecorner.core.utils

/**
 * An identified business error. Each case maps to a translatable user-facing
 * message; none of them carries confidential data.
 */
sealed interface DomainError {
    data object CardNotFound : DomainError
    data object TransactionNotFound : DomainError
    data object MerchantNameRequired : DomainError
    data object InvalidAmount : DomainError
    data object NegativeBalance : DomainError
    data class BalanceAboveOriginal(val balanceMinor: Long, val originalMinor: Long) : DomainError
    data object CurrencyMismatch : DomainError
    data object UnchangedBalance : DomainError
    data object CardAlreadyArchived : DomainError
    data object CardNotArchived : DomainError
    data object ActivationDateRequired : DomainError
    data object InvalidValidityRule : DomainError

    // --- Image analysis (phase 2) ---
    /** The image could not be read or decoded: missing file, unknown format. */
    data object ImageUnreadable : DomainError

    /** Analysis succeeded but found nothing usable in the image. */
    data object NothingRecognized : DomainError

    /** Camera access was denied. */
    data object CameraPermissionDenied : DomainError

    /** Capture failed. */
    data object CaptureFailed : DomainError
    data class Unexpected(val cause: Throwable) : DomainError
}

/** Outcome of a business operation: a typed success or a typed error. */
sealed interface DomainResult<out T> {
    data class Success<T>(val value: T) : DomainResult<T>
    data class Failure(val error: DomainError) : DomainResult<Nothing>

    val isSuccess: Boolean get() = this is Success

    fun getOrNull(): T? = (this as? Success)?.value

    fun errorOrNull(): DomainError? = (this as? Failure)?.error
}

inline fun <T, R> DomainResult<T>.map(transform: (T) -> R): DomainResult<R> = when (this) {
    is DomainResult.Success -> DomainResult.Success(transform(value))
    is DomainResult.Failure -> this
}

inline fun <T, R> DomainResult<T>.flatMap(
    transform: (T) -> DomainResult<R>,
): DomainResult<R> = when (this) {
    is DomainResult.Success -> transform(value)
    is DomainResult.Failure -> this
}

fun <T> T.asSuccess(): DomainResult<T> = DomainResult.Success(this)

fun DomainError.asFailure(): DomainResult<Nothing> = DomainResult.Failure(this)

/**
 * Runs a block, converting any unexpected exception into
 * [DomainError.Unexpected]. Exceptions never cross the domain layer.
 */
inline fun <T> domainCatching(block: () -> T): DomainResult<T> =
    try {
        DomainResult.Success(block())
    } catch (e: Throwable) {
        if (e is kotlinx.coroutines.CancellationException) throw e
        DomainResult.Failure(DomainError.Unexpected(e))
    }
