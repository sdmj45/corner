package com.thecorner.data.ai

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.thecorner.core.utils.AppClock
import com.thecorner.di.IoDispatcher
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/** Compteurs d'utilisation, présentés dans les réglages. */
data class AiUsage(
    val requestsThisMinute: Int = 0,
    val requestsToday: Int = 0,
    val minuteLimit: Int = AiUsageTracker.MAX_PER_MINUTE,
    val dailyLimit: Int = AiUsageTracker.MAX_PER_DAY,
) {
    val minuteLimitReached: Boolean get() = requestsThisMinute >= minuteLimit
    val dailyLimitReached: Boolean get() = requestsToday >= dailyLimit
    val anyLimitReached: Boolean get() = minuteLimitReached || dailyLimitReached
}

private val Context.aiUsageStore: DataStore<Preferences> by preferencesDataStore(
    name = "corner_ai_usage",
)

/**
 * Plafonnement local des appels à l'assistant.
 *
 * Ces limites sont **les nôtres**, délibérément plus basses que celles de
 * l'offre gratuite de Google. Elles servent deux buts :
 *
 * 1. **empêcher un emballement** — une boucle de réessai mal maîtrisée peut
 *    brûler un quota journalier en quelques secondes ;
 * 2. **rendre la limite prévisible** — mieux vaut un refus local immédiat et
 *    explicable qu'un 429 distant subi au pire moment.
 *
 * Le dépassement ne déclenche évidemment aucun basculement payant : l'appel est
 * simplement refusé, et le reste de l'application continue de fonctionner.
 */
@Singleton
class AiUsageTracker @Inject constructor(
    @ApplicationContext private val context: Context,
    private val clock: AppClock,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) {

    private object Keys {
        val MINUTE_STAMP = longPreferencesKey("minute_stamp")
        val MINUTE_COUNT = intPreferencesKey("minute_count")
        val DAY_STAMP = longPreferencesKey("day_stamp")
        val DAY_COUNT = intPreferencesKey("day_count")
    }

    val usage: Flow<AiUsage> = context.aiUsageStore.data.map { prefs -> read(prefs) }

    suspend fun current(): AiUsage = withContext(ioDispatcher) {
        read(context.aiUsageStore.data.first())
    }

    /** Enregistre un appel effectivement envoyé. */
    suspend fun recordRequest() = withContext(ioDispatcher) {
        val minute = currentMinute()
        val day = currentDay()
        context.aiUsageStore.edit { prefs ->
            prefs[Keys.MINUTE_COUNT] =
                if (prefs[Keys.MINUTE_STAMP] == minute) (prefs[Keys.MINUTE_COUNT] ?: 0) + 1 else 1
            prefs[Keys.MINUTE_STAMP] = minute

            prefs[Keys.DAY_COUNT] =
                if (prefs[Keys.DAY_STAMP] == day) (prefs[Keys.DAY_COUNT] ?: 0) + 1 else 1
            prefs[Keys.DAY_STAMP] = day
        }
    }

    private fun read(prefs: Preferences): AiUsage {
        // Un compteur dont l'horodatage n'est plus le courant est périmé : la
        // fenêtre a changé, il repart de zéro.
        val minuteCount =
            if (prefs[Keys.MINUTE_STAMP] == currentMinute()) prefs[Keys.MINUTE_COUNT] ?: 0 else 0
        val dayCount =
            if (prefs[Keys.DAY_STAMP] == currentDay()) prefs[Keys.DAY_COUNT] ?: 0 else 0
        return AiUsage(requestsThisMinute = minuteCount, requestsToday = dayCount)
    }

    private fun currentMinute(): Long = clock.now().epochSecond / 60
    private fun currentDay(): Long = clock.today().toEpochDay()

    companion object {
        /** Sous la limite de l'offre gratuite, pour la rencontrer avant elle. */
        const val MAX_PER_MINUTE = 8
        const val MAX_PER_DAY = 150
    }
}
