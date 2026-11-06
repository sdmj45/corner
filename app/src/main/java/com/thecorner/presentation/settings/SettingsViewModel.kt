package com.thecorner.presentation.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.thecorner.data.local.preferences.UserPreferences
import com.thecorner.data.local.preferences.UserPreferencesRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class SettingsUiState(
    val isLoading: Boolean = true,
    val preferences: UserPreferences = UserPreferences(familyId = "", memberId = ""),
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val repository: UserPreferencesRepository,
) : ViewModel() {

    val uiState = repository.preferences
        .map { SettingsUiState(isLoading = false, preferences = it) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = SettingsUiState(),
        )

    fun setNotificationsEnabled(enabled: Boolean) = viewModelScope.launch {
        repository.setNotificationsEnabled(enabled)
    }

    fun setExpirationReminderDays(days: Int) = viewModelScope.launch {
        repository.setExpirationReminderDays(days)
    }

    fun setUnusedReminderEnabled(enabled: Boolean) = viewModelScope.launch {
        repository.setUnusedCardReminderEnabled(enabled)
    }

    fun setRequireAuthForSecrets(required: Boolean) = viewModelScope.launch {
        repository.setRequireAuthForSecrets(required)
    }

    fun setHideContentInRecents(hide: Boolean) = viewModelScope.launch {
        repository.setHideContentInRecents(hide)
    }

    fun setMemberDisplayName(name: String) = viewModelScope.launch {
        repository.setMemberDisplayName(name)
    }
}
