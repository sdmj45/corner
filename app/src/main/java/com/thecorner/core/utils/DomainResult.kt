package com.thecorner.core.utils

/**
 * Erreur métier identifiée. Chaque cas correspond à un message utilisateur
 * traduisible ; aucune de ces erreurs ne contient de donnée confidentielle.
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

    // --- Analyse d'image (phase 2) ---
    /** L'image n'a pas pu être lue ou décodée (fichier absent, format inconnu). */
    data object ImageUnreadable : DomainError

    /** L'analyse a réussi mais n'a rien trouvé d'exploitable dans l'image. */
    data object NothingRecognized : DomainError

    /** L'accès à la caméra a été refusé. */
    data object CameraPermissionDenied : DomainError

    /** La prise de vue a échoué. */
    data object CaptureFailed : DomainError
    data class Unexpected(val cause: Throwable) : DomainError
}

/** Résultat d'une opération métier : succès typé ou erreur typée. */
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
 * Exécute un bloc en convertissant toute exception inattendue en
 * [DomainError.Unexpected]. Les exceptions ne traversent jamais la couche domaine.
 */
inline fun <T> domainCatching(block: () -> T): DomainResult<T> =
    try {
        DomainResult.Success(block())
    } catch (e: Throwable) {
        if (e is kotlinx.coroutines.CancellationException) throw e
        DomainResult.Failure(DomainError.Unexpected(e))
    }
