package com.thecorner.presentation.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.thecorner.data.ai.AiKeyStore
import com.thecorner.data.ai.AiModelChooser
import com.thecorner.data.ai.AiUsage
import com.thecorner.data.ai.AiUsageTracker
import com.thecorner.data.ai.GeminiClient
import com.thecorner.domain.ai.AiError
import com.thecorner.domain.ai.AiOutcome
import com.thecorner.domain.ai.AiProvider
import com.thecorner.data.local.preferences.UserPreferences
import com.thecorner.data.local.preferences.UserPreferencesRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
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
    val availableModels: List<String> = emptyList(),
    val isLoadingModels: Boolean = false,
    val modelsError: AiError? = null,
) {
    val defaultAiModel: String get() = GeminiClient.DEFAULT_MODEL
}

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val repository: UserPreferencesRepository,
    private val aiKeyStore: AiKeyStore,
    private val aiUsageTracker: AiUsageTracker,
    private val aiProvider: AiProvider,
) : ViewModel() {

    private val models = MutableStateFlow(ModelsState())

    private data class ModelsState(
        val list: List<String> = emptyList(),
        val loading: Boolean = false,
        val error: AiError? = null,
    )

    /** Rafraîchi après chaque écriture : la clé n'est pas dans un flux. */
    private val keyPreview = MutableStateFlow<String?>(null)

    init {
        viewModelScope.launch { keyPreview.value = aiKeyStore.maskedPreview() }
    }

    val uiState = combine(
        repository.preferences,
        keyPreview,
        aiUsageTracker.usage,
        models,
    ) { prefs, preview, usage, modelsState ->
        SettingsUiState(
            isLoading = false,
            preferences = prefs,
            aiKeyPreview = preview,
            aiUsage = usage,
            availableModels = modelsState.list,
            isLoadingModels = modelsState.loading,
            modelsError = modelsState.error,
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
        // Le catalogue de modèles évolue, et aucune valeur écrite en dur ne
        // reste valable. Dès qu'une clé est disponible, on demande la liste
        // réelle et on en retient une entrée utilisable.
        refreshModels()
    }

    fun deleteAiKey() = viewModelScope.launch {
        aiKeyStore.clear()
        keyPreview.update { null }
        models.update { ModelsState() }
    }

    /**
     * Demande au service quels modèles la clé peut utiliser.
     *
     * Plus fiable que n'importe quelle liste figée dans l'application : le
     * catalogue gratuit évolue, et les noms affichés sur le site de Google ne
     * sont pas les identifiants attendus par l'API.
     */
    fun loadAvailableModels() = viewModelScope.launch { refreshModels() }

    /**
     * Récupère le catalogue, puis réconcilie le modèle enregistré avec lui.
     *
     * Le modèle est remplacé uniquement s'il est absent ou si le service
     * déclare ne pas le connaître — un choix valable de l'utilisateur n'est
     * jamais écrasé. Sans cette réconciliation, un identifiant retiré du
     * catalogue resterait enregistré et chaque question échouerait en 404.
     */
    private suspend fun refreshModels() {
        models.update { it.copy(loading = true, error = null) }
        when (val result = aiProvider.listModels()) {
            is AiOutcome.Success -> {
                models.update { ModelsState(list = result.value, loading = false) }
                val current = repository.preferences.first().aiModel
                val known = current.isNotBlank() && result.value.contains(current)
                if (!known) {
                    AiModelChooser.pickDefault(result.value)?.let { repository.setAiModel(it) }
                }
            }

            is AiOutcome.Failure ->
                models.update { ModelsState(loading = false, error = result.error) }
        }
    }
}
