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
 * Daily maintenance: archives expired cards and raises expiration reminders.
 *
 * Runs entirely offline — no network constraint is declared, because this task
 * depends only on the local database and the clock.
 *
 * This worker can archive a card only on the basis of a known, passed
 * expiration date. It calls no remote service, and therefore cannot archive a
 * card because of a network failure.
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
        // A maintenance error never alters data: we will simply retry.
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
