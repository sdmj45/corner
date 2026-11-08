package com.thecorner.presentation.family

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.thecorner.R
import com.thecorner.data.family.SyncStatus
import com.thecorner.data.family.SyncStep
import com.thecorner.domain.family.SyncError

/**
 * Turns a sharing failure into a sentence the user can act on.
 *
 * Two rules govern these texts. None of them blames the user for something
 * they cannot fix, and none of them suggests their data is at risk — because
 * it never is: a sync failure pauses sharing and leaves every card on the
 * device untouched.
 */
@Composable
fun SyncError.userMessage(): String = when (this) {
    SyncError.NotSignedIn -> stringResource(R.string.family_error_signed_out)
    SyncError.EmailAlreadyInUse -> stringResource(R.string.family_error_email_taken)
    SyncError.InvalidEmail -> stringResource(R.string.family_error_email_invalid)
    SyncError.WeakPassword -> stringResource(R.string.family_error_weak_password)
    SyncError.InvalidCredentials -> stringResource(R.string.family_error_credentials)
    SyncError.TooManyAttempts -> stringResource(R.string.family_error_too_many)

    SyncError.NoFamily -> stringResource(R.string.family_error_no_family)
    SyncError.NotAMember -> stringResource(R.string.family_error_not_member)
    SyncError.InviteNotFound -> stringResource(R.string.family_error_invite_unknown)
    SyncError.InviteExpired -> stringResource(R.string.family_error_invite_expired)
    SyncError.AlreadyMember -> stringResource(R.string.family_error_already_member)
    SyncError.OwnerCannotLeave -> stringResource(R.string.family_error_owner_leave)

    SyncError.FamilyKeyLocked -> stringResource(R.string.family_error_key_locked)
    SyncError.WrongPassphrase -> stringResource(R.string.family_error_wrong_passphrase)
    is SyncError.UnsafeKeyParameters ->
        stringResource(R.string.family_error_unsafe_key, reason)

    SyncError.Offline -> stringResource(R.string.family_error_offline)
    // Named rather than hidden: nothing the user does in the app will fix
    // undeployed security rules, so saying "try again" would waste their time.
    SyncError.PermissionDenied -> stringResource(R.string.family_error_permission)
    SyncError.StaleWrite -> stringResource(R.string.family_error_stale)
    SyncError.QuotaExhausted -> stringResource(R.string.family_error_quota)
    is SyncError.Unexpected -> stringResource(R.string.family_error_unexpected, reason)
}

@Composable
fun syncStatusText(status: SyncStatus): String = when (status) {
    SyncStatus.Idle -> stringResource(R.string.family_sync_idle)
    SyncStatus.Syncing -> stringResource(R.string.family_sync_running)
    is SyncStatus.UpToDate -> stringResource(R.string.family_sync_done)

    // The cause is always shown. "Paused" on its own gives the user nothing
    // to act on and nothing to report — and the reason has already been
    // worked out by this point, so dropping it is pure loss.
    is SyncStatus.Paused -> buildString {
        append(stringResource(R.string.family_sync_paused))
        append("\n\n")
        append(status.error.userMessage())
        status.step?.let {
            append("\n(")
            append(stepLabel(it))
            append(")")
        }
    }
}

/** Which stage failed. Untranslated on purpose: it is a diagnostic, not prose. */
@Composable
private fun stepLabel(step: SyncStep): String = when (step) {
    SyncStep.DOWNLOAD_TOMBSTONES -> stringResource(R.string.family_step_download_deletions)
    SyncStep.UPLOAD_TOMBSTONES -> stringResource(R.string.family_step_upload_deletions)
    SyncStep.DOWNLOAD_CARDS -> stringResource(R.string.family_step_download_cards)
    SyncStep.DOWNLOAD_LEDGER -> stringResource(R.string.family_step_download_ledger)
    SyncStep.UPLOAD_CARDS -> stringResource(R.string.family_step_upload_cards)
    SyncStep.UPLOAD_LEDGER -> stringResource(R.string.family_step_upload_ledger)
}
