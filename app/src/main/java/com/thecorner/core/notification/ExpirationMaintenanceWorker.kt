package com.thecorner.core.notification

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.thecorner.core.utils.AppClock
import com.thecorner.data.local.preferences.UserPreferencesRepository
import com.thecorner.domain.model.ExpirationStatus
import com.thecorner.domain.repository.GiftCardRepository
import com.thecorner.domain.usecase.ArchiveExpiredCardsUseCase
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.time.Duration
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Entretien quotidien : archivage des cartes expirées et rappels d'expiration.
 *
 * Fonctionne entièrement hors ligne — aucune contrainte réseau n'est posée, car
 * cette tâche ne dépend que de la base locale et de l'horloge.
 *
 * Ce worker ne peut archiver une carte que sur la base d'une date d'expiration
 * connue et dépassée. Il n'appelle aucun service distant et ne peut donc pas
 * archiver une carte à cause d'un échec réseau.
 */
@HiltWorker
class ExpirationMaintenanceWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted workerParams: WorkerParameters,
    private val archiveExpiredCards: ArchiveExpiredCardsUseCase,
    private val giftCardRepository: GiftCardRepository,
    private val preferencesRepository: UserPreferencesRepository,
    private val notifier: CornerNotifier,
    private val clock: AppClock,
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result = runCatching {
        val report = archiveExpiredCards()
        val prefs = preferencesRepository.current()

        if (prefs.notificationsEnabled) {
            notifier.notifyExpired(report.expiredArchived.size)
            notifyUpcoming(prefs.expirationReminderDays.toLong())
        }
        Result.success()
    }.getOrElse { throwable ->
        if (throwable is kotlinx.coroutines.CancellationException) throw throwable
        // Une erreur d'entretien n'altère jamais les données : on réessaiera.
        Result.retry()
    }

    private suspend fun notifyUpcoming(withinDays: Long) {
        val today = clock.today()
        val upcoming = giftCardRepository.getLiveCards()
            .mapNotNull { card ->
                (card.expirationStatus(today) as? ExpirationStatus.ExpiresOn)
                    ?.takeIf { it.isWithin(withinDays) }
            }
            .sortedBy { it.daysRemaining }

        if (upcoming.isEmpty()) return
        val soonest = upcoming.first().date.format(
            DateTimeFormatter.ofPattern("dd/MM/yyyy", Locale.FRANCE),
        )
        notifier.notifyExpiringSoon(upcoming.size, soonest)
    }

    companion object {
        const val WORK_NAME = "corner_expiration_maintenance"

        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<ExpirationMaintenanceWorker>(
                repeatInterval = Duration.ofHours(24),
            )
                .setConstraints(
                    Constraints.Builder()
                        .setRequiresBatteryNotLow(true)
                        .build(),
                )
                .setInitialDelay(Duration.ofMinutes(15))
                .build()

            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request,
            )
        }
    }
}
