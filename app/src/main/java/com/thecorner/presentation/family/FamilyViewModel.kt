package com.thecorner.presentation.family

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.thecorner.data.family.FamilySyncEngine
import com.thecorner.data.family.SyncStatus
import com.thecorner.domain.family.Family
import com.thecorner.domain.family.FamilyInvite
import com.thecorner.domain.family.FamilyMember
import com.thecorner.domain.family.SyncError
import com.thecorner.domain.family.SyncResult
import com.thecorner.domain.repository.AuthAccount
import com.thecorner.domain.repository.AuthRepository
import com.thecorner.domain.repository.FamilyRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** What the family screen is doing, beyond what is already on display. */
data class FamilyUiState(
    val account: AuthAccount? = null,
    val family: Family? = null,
    val members: List<FamilyMember> = emptyList(),
    val syncStatus: SyncStatus = SyncStatus.Idle,
    val busy: Boolean = false,
    val error: SyncError? = null,
    /** The invitation just produced, held until the user dismisses it. */
    val invite: FamilyInvite? = null,
) {
    val signedIn: Boolean get() = account != null
    val inFamily: Boolean get() = family != null
    val isOwner: Boolean get() = family != null && family.createdBy == account?.uid
}

@HiltViewModel
class FamilyViewModel @Inject constructor(
    private val auth: AuthRepository,
    private val family: FamilyRepository,
    private val syncEngine: FamilySyncEngine,
) : ViewModel() {

    private val transient = MutableStateFlow(Transient())

    private data class Transient(
        val busy: Boolean = false,
        val error: SyncError? = null,
        val invite: FamilyInvite? = null,
    )

    @OptIn(ExperimentalCoroutinesApi::class)
    private val members = family.observeCurrentFamily()
        .flatMapLatest { current ->
            if (current == null) flowOf(emptyList()) else family.observeMembers(current.id)
        }

    val uiState = combine(
        auth.observeAccount(),
        family.observeCurrentFamily(),
        members,
        syncEngine.status,
        transient,
    ) { account, currentFamily, memberList, status, extra ->
        FamilyUiState(
            account = account,
            family = currentFamily,
            members = memberList,
            syncStatus = status,
            busy = extra.busy,
            error = extra.error,
            invite = extra.invite,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = FamilyUiState(),
    )

    // --- Account ---

    fun signUp(email: String, password: String) = run { auth.signUp(email, password) }

    fun signIn(email: String, password: String) = run { auth.signIn(email, password) }

    /**
     * Signs out without erasing anything.
     *
     * The cards stay on the device. Signing out stops the sharing; it is not
     * a way to delete data, and must never look like one.
     */
    fun signOut() = viewModelScope.launch { auth.signOut() }

    // --- Family ---

    fun createFamily(name: String, passphrase: String) =
        run { family.createFamily(name, passphrase) }

    fun joinFamily(code: String, passphrase: String, displayName: String) =
        run { family.joinFamily(code, passphrase, displayName) }

    fun createInvite() = viewModelScope.launch {
        transient.update { it.copy(busy = true, error = null) }
        when (val result = family.createInvite()) {
            is SyncResult.Success ->
                transient.update { Transient(invite = result.value) }

            is SyncResult.Failure ->
                transient.update { Transient(error = result.error) }
        }
    }

    fun dismissInvite() = transient.update { it.copy(invite = null) }

    fun leaveFamily() = run { family.leaveFamily() }

    fun removeMember(uid: String) = run { family.removeMember(uid) }

    fun syncNow() = viewModelScope.launch { syncEngine.syncNow() }

    fun dismissError() = transient.update { it.copy(error = null) }

    /** Runs an operation, surfacing only its failure: success shows in the state. */
    private fun run(block: suspend () -> SyncResult<*>) = viewModelScope.launch {
        transient.update { it.copy(busy = true, error = null) }
        val result = block()
        transient.update {
            it.copy(busy = false, error = (result as? SyncResult.Failure)?.error)
        }
    }
}
