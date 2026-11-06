package com.thecorner.core.security

import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine

/** Résultat d'une demande d'authentification. */
sealed interface AuthOutcome {
    data object Success : AuthOutcome
    data object Cancelled : AuthOutcome
    data object Failed : AuthOutcome

    /** Aucune biométrie ni code de verrouillage n'est configuré sur l'appareil. */
    data object Unavailable : AuthOutcome
}

/**
 * Contrôle d'accès aux informations confidentielles.
 *
 * Utilise la biométrie forte **ou** le code de verrouillage de l'appareil :
 * exiger uniquement la biométrie exclurait les appareils sans capteur, et
 * pousserait l'utilisateur à désactiver la protection.
 *
 * Si aucun moyen d'authentification n'est configuré, le résultat est
 * [AuthOutcome.Unavailable] : c'est à l'appelant de décider quoi faire, jamais à
 * ce composant d'autoriser silencieusement l'accès.
 */
object BiometricGate {

    private const val AUTHENTICATORS =
        BiometricManager.Authenticators.BIOMETRIC_STRONG or
            BiometricManager.Authenticators.DEVICE_CREDENTIAL

    fun isAvailable(activity: FragmentActivity): Boolean =
        BiometricManager.from(activity).canAuthenticate(AUTHENTICATORS) ==
            BiometricManager.BIOMETRIC_SUCCESS

    suspend fun authenticate(
        activity: FragmentActivity,
        title: String,
        subtitle: String,
    ): AuthOutcome {
        if (!isAvailable(activity)) return AuthOutcome.Unavailable

        return suspendCancellableCoroutine { continuation ->
            val executor = ContextCompat.getMainExecutor(activity)
            val prompt = BiometricPrompt(
                activity,
                executor,
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(
                        result: BiometricPrompt.AuthenticationResult,
                    ) {
                        if (continuation.isActive) continuation.resume(AuthOutcome.Success)
                    }

                    override fun onAuthenticationError(
                        errorCode: Int,
                        errString: CharSequence,
                    ) {
                        if (!continuation.isActive) return
                        val outcome = when (errorCode) {
                            BiometricPrompt.ERROR_USER_CANCELED,
                            BiometricPrompt.ERROR_NEGATIVE_BUTTON,
                            BiometricPrompt.ERROR_CANCELED,
                            -> AuthOutcome.Cancelled

                            BiometricPrompt.ERROR_NO_DEVICE_CREDENTIAL,
                            BiometricPrompt.ERROR_HW_NOT_PRESENT,
                            BiometricPrompt.ERROR_NO_BIOMETRICS,
                            -> AuthOutcome.Unavailable

                            else -> AuthOutcome.Failed
                        }
                        continuation.resume(outcome)
                    }
                    // onAuthenticationFailed n'est pas terminal : l'utilisateur peut
                    // réessayer, le prompt reste affiché.
                },
            )

            val info = BiometricPrompt.PromptInfo.Builder()
                .setTitle(title)
                .setSubtitle(subtitle)
                .setAllowedAuthenticators(AUTHENTICATORS)
                .setConfirmationRequired(false)
                .build()

            prompt.authenticate(info)
            continuation.invokeOnCancellation { prompt.cancelAuthentication() }
        }
    }
}
