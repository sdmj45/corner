package com.thecorner.data.family

import com.google.firebase.FirebaseNetworkException
import com.google.firebase.FirebaseTooManyRequestsException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseAuthWeakPasswordException
import com.google.firebase.auth.FirebaseUser
import com.thecorner.di.IoDispatcher
import com.thecorner.domain.family.SyncError
import com.thecorner.domain.family.SyncResult
import com.thecorner.domain.repository.AuthAccount
import com.thecorner.domain.repository.AuthRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Authentication backed by Firebase, email and password only.
 *
 * No other sign-in method is enabled: email and password needs neither a
 * signing fingerprint nor an OAuth consent screen, and costs nothing at any
 * volume.
 *
 * Signing in is never required to use the application. Everything works
 * offline without an account; an account only unlocks sharing.
 */
@Singleton
class FirebaseAuthRepository @Inject constructor(
    private val auth: FirebaseAuth,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) : AuthRepository {

    override val currentAccount: AuthAccount?
        get() = auth.currentUser?.toAccount()

    override fun observeAccount(): Flow<AuthAccount?> = callbackFlow {
        val listener = FirebaseAuth.AuthStateListener { trySend(it.currentUser?.toAccount()) }
        auth.addAuthStateListener(listener)
        awaitClose { auth.removeAuthStateListener(listener) }
    }

    override suspend fun signUp(email: String, password: String): SyncResult<AuthAccount> =
        attempt { auth.createUserWithEmailAndPassword(email.trim(), password).await().user }

    override suspend fun signIn(email: String, password: String): SyncResult<AuthAccount> =
        attempt { auth.signInWithEmailAndPassword(email.trim(), password).await().user }

    override suspend fun signOut() {
        withContext(ioDispatcher) { auth.signOut() }
    }

    private suspend fun attempt(block: suspend () -> FirebaseUser?): SyncResult<AuthAccount> =
        withContext(ioDispatcher) {
            try {
                val user = block()
                    ?: return@withContext SyncResult.Failure(SyncError.NotSignedIn)
                SyncResult.Success(user.toAccount())
            } catch (e: Exception) {
                SyncResult.Failure(e.toSyncError())
            }
        }

    private fun FirebaseUser.toAccount() = AuthAccount(uid = uid, email = email.orEmpty())
}

/**
 * Translates a Firebase failure into a cause the user can act on.
 *
 * One deliberate conflation: a wrong password and an unknown account both map
 * to [SyncError.InvalidCredentials]. Telling them apart would let anyone test
 * whether a given address has an account here.
 */
internal fun Exception.toSyncError(): SyncError = when (this) {
    is FirebaseAuthWeakPasswordException -> SyncError.WeakPassword

    is FirebaseAuthUserCollisionException -> SyncError.EmailAlreadyInUse

    is FirebaseAuthInvalidCredentialsException ->
        if (errorCode == "ERROR_INVALID_EMAIL") SyncError.InvalidEmail
        else SyncError.InvalidCredentials

    is FirebaseAuthInvalidUserException -> SyncError.InvalidCredentials

    is FirebaseTooManyRequestsException -> SyncError.TooManyAttempts

    // Raised whenever the device cannot reach the service. Not an error to
    // dramatise: the application keeps working, only sharing pauses.
    is FirebaseNetworkException -> SyncError.Offline

    // The class name alone, never the message: a message may echo back part of
    // the request.
    else -> SyncError.Unexpected(this::class.simpleName.orEmpty())
}
