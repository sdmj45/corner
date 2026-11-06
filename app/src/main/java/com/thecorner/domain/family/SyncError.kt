package com.thecorner.domain.family

/**
 * Family-sharing failures, expressed in terms the user can understand and
 * that can be translated.
 *
 * Two principles govern this list:
 *
 * 1. **A sync failure is never data loss.** Cards stay readable and editable
 *    offline; the only consequence is that other members do not see the
 *    change yet.
 * 2. **No message carries confidential data**: these values may end up in a
 *    log.
 */
sealed interface SyncError {

    // --- Authentication ---

    /** No account is signed in on this device. */
    data object NotSignedIn : SyncError

    data object EmailAlreadyInUse : SyncError
    data object InvalidEmail : SyncError
    data object WeakPassword : SyncError

    /** Credentials refused. Deliberately indistinguishable from "no such
     *  account": saying which of the two is wrong would help enumerate accounts. */
    data object InvalidCredentials : SyncError

    /** Too many attempts: the service is imposing a pause. */
    data object TooManyAttempts : SyncError

    // --- Family ---

    /** This device belongs to no family. */
    data object NoFamily : SyncError

    /** The signed-in account is not a member of the target family. */
    data object NotAMember : SyncError

    data object InviteNotFound : SyncError
    data object InviteExpired : SyncError

    /** Already a member of this family: joining again makes no sense. */
    data object AlreadyMember : SyncError

    /** The owner cannot leave their own family. */
    data object OwnerCannotLeave : SyncError

    // --- Family key ---

    /** The family is encrypted, but the key is not unlocked on this device. */
    data object FamilyKeyLocked : SyncError

    data object WrongPassphrase : SyncError

    /** Encryption parameters outside acceptable bounds: we refuse to derive. */
    data class UnsafeKeyParameters(val reason: String) : SyncError

    // --- Transport ---

    data object Offline : SyncError

    /**
     * Refused by the server's security rules.
     *
     * Distinct from [NotAMember]: it reports a rule violated server-side,
     * which means either rules that were never deployed or an anomaly worth
     * investigating — not a normal situation to paper over.
     */
    data object PermissionDenied : SyncError

    /**
     * Write refused because a newer version already exists on the server.
     *
     * Not an error to show: sync re-reads, merges and writes again. It is in
     * this list so it gets handled explicitly instead of being confused with a
     * network failure.
     */
    data object StaleWrite : SyncError

    /** Today's free quota is used up. Sync will resume on its own. */
    data object QuotaExhausted : SyncError

    data class Unexpected(val reason: String) : SyncError
}
