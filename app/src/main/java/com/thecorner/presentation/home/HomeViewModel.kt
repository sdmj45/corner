package com.thecorner.presentation.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.thecorner.core.utils.AppClock
import com.thecorner.data.local.preferences.UserPreferencesRepository
import com.thecorner.domain.model.DashboardSummary
import com.thecorner.domain.usecase.GetDashboardSummaryUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import java.time.LocalDate
import javax.inject.Inject

/** État de l'écran d'accueil. */
data class HomeUiState(
    val isLoading: Boolean = true,
    val summary: DashboardSummary = DashboardSummary(),
    val expiringWindowDays: Int = 30,
    val today: LocalDate = LocalDate.now(),
)

/**
 * Tableau de bord.
 *
 * Tous les montants affichés proviennent de [GetDashboardSummaryUseCase], qui les
 * calcule à partir de la base locale. Aucun chiffre n'est produit par un service
 * distant ni par une IA.
 *
 * Le délai d'alerte avant expiration est une préférence utilisateur : le flux est
 * reconstruit quand elle change, sans redémarrer l'écran.
 */
@HiltViewModel
class HomeViewModel @Inject constructor(
    private val getDashboardSummary: GetDashboardSummaryUseCase,
    preferencesRepository: UserPreferencesRepository,
    private val clock: AppClock,
) : ViewModel() {

    @OptIn(ExperimentalCoroutinesApi::class)
    val uiState = preferencesRepository.preferences
        .map { it.expirationReminderDays }
        .distinctUntilChanged()
        .flatMapLatest { days ->
            getDashboardSummary(expiringWithinDays = days.toLong()).map { summary ->
                HomeUiState(
                    isLoading = false,
                    summary = summary,
                    expiringWindowDays = days,
                    today = clock.today(),
                )
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = HomeUiState(),
        )
}
