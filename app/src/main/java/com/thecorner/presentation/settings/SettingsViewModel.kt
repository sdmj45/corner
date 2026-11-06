package com.thecorner.presentation.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.thecorner.data.ai.AiKeyStore
import com.thecorner.data.ai.AiUsage
import com.thecorner.data.ai.AiUsageTracker
import com.thecorner.data.ai.GeminiClient
import com.thecorner.data.local.preferences.UserPreferences
import com.thecorner.data.local.preferences.UserPreferencesRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class SettingsUiState(
    val isLoading: Boolean = true,
    val preferences: UserPreferences = UserPreferences(familyId = "", memberId = ""),
    /** Aperçu masqué de la clé enregistrée, ou null s'il n'y en a pas. */
    val aiKeyPreview: String? = null,
    val aiUsage: AiUsage = AiUsage(),
) {
    val defaultAiModel: String get() = GeminiClient.DEFAULT_MODEL
}

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val repository: UserPreferencesRepository,
    private val aiKeyStore: AiKeyStore,
    private val aiUsageTracker: AiUsageTracker,
) : ViewModel() {

    /** Rafraîchi après chaque écriture : la clé n'est pas dans un flux. */
    private val keyPreview = MutableStateFlow<String?>(null)

    init {
        viewModelScope.launch { keyPreview.value = aiKeyStore.maskedPreview() }
    }

    val uiState = combine(
        repository.preferences,
        keyPreview,
        aiUsageTracker.usage,
    ) { prefs, preview, usage ->
        SettingsUiState(
            isLoading = false,
            preferences = prefs,
            aiKeyPreview = preview,
            aiUsage = usage,
        )
    }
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

    // --- Assistant ---

    fun setAiEnabled(enabled: Boolean) = viewModelScope.launch {
        repository.setAiEnabled(enabled)
    }

    fun setAiModel(model: String) = viewModelScope.launch { repository.setAiModel(model) }

    fun saveAiKey(key: String) = viewModelScope.launch {
        if (key.isBlank()) return@launch
        aiKeyStore.store(key)
        keyPreview.update { aiKeyStore.maskedPreview() }
    }

    fun deleteAiKey() = viewModelScope.launch {
        aiKeyStore.clear()
        keyPreview.update { null }
    }
}
