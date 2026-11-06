package com.thecorner.presentation.ai

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.thecorner.core.utils.AppClock
import com.thecorner.domain.ai.AiAvailability
import com.thecorner.domain.ai.AiError
import com.thecorner.domain.ai.AiOutcome
import com.thecorner.domain.ai.AiProvider
import com.thecorner.domain.usecase.AnswerCardQuestionUseCase
import com.thecorner.domain.usecase.CardQuestionAnswer
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import javax.inject.Inject

data class AiAssistantUiState(
    val availability: AiAvailability = AiAvailability.DISABLED,
    val question: String = "",
    val isAsking: Boolean = false,
    val answer: CardQuestionAnswer? = null,
    val error: AiError? = null,
    val today: LocalDate = LocalDate.now(),
) {
    val canAsk: Boolean
        get() = availability == AiAvailability.READY && question.isNotBlank() && !isAsking
}

/**
 * Écran de questions en langage naturel.
 *
 * Le ViewModel ne reçoit jamais de réponse rédigée par le modèle : il reçoit
 * une liste de cartes et des montants, tous produits localement par
 * [AnswerCardQuestionUseCase]. Le seul texte venant du modèle est la
 * reformulation de la question, affichée comme telle.
 */
@HiltViewModel
class AiAssistantViewModel @Inject constructor(
    private val answerCardQuestion: AnswerCardQuestionUseCase,
    private val aiProvider: AiProvider,
    private val clock: AppClock,
) : ViewModel() {

    private val _uiState = MutableStateFlow(AiAssistantUiState())
    val uiState = _uiState.asStateFlow()

    init {
        refreshAvailability()
    }

    fun refreshAvailability() {
        viewModelScope.launch {
            _uiState.update {
                it.copy(availability = aiProvider.availability(), today = clock.today())
            }
        }
    }

    fun onQuestionChange(value: String) =
        _uiState.update { it.copy(question = value, error = null) }

    fun ask() {
        val question = _uiState.value.question
        if (!_uiState.value.canAsk) return

        _uiState.update { it.copy(isAsking = true, error = null, answer = null) }
        viewModelScope.launch {
            when (val result = answerCardQuestion(question)) {
                is AiOutcome.Success ->
                    _uiState.update { it.copy(isAsking = false, answer = result.value) }

                is AiOutcome.Failure ->
                    _uiState.update { it.copy(isAsking = false, error = result.error) }
            }
            // Un plafond a pu être atteint à l'occasion de cet appel.
            refreshAvailability()
        }
    }

    fun useSuggestion(suggestion: String) {
        _uiState.update { it.copy(question = suggestion, error = null) }
        ask()
    }

    fun clear() = _uiState.update {
        it.copy(question = "", answer = null, error = null)
    }
}
