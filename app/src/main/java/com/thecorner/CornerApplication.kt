package com.thecorner

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import com.thecorner.core.debug.CrashReporter
import com.thecorner.core.notification.ExpirationMaintenanceWorker
import com.thecorner.core.notification.NotificationChannels
import com.thecorner.di.ApplicationScope
import com.thecorner.domain.usecase.ArchiveExpiredCardsUseCase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class CornerApplication : Application(), Configuration.Provider {

    @Inject lateinit var workerFactory: HiltWorkerFactory

    @Inject lateinit var archiveExpiredCards: ArchiveExpiredCardsUseCase

    @Inject @ApplicationScope lateinit var applicationScope: CoroutineScope

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .setMinimumLoggingLevel(if (BuildConfig.DEBUG) android.util.Log.INFO else android.util.Log.ERROR)
            .build()

    override fun onCreate() {
        super.onCreate()
        // Uniquement en développement : permet de récupérer une pile d'appels
        // depuis l'appareil sans adb.
        if (BuildConfig.DEBUG) {
            CrashReporter.install(this, BuildConfig.VERSION_NAME)
        }
        NotificationChannels.registerAll(this)
        ExpirationMaintenanceWorker.schedule(this)

        // Le travail d'entretien ne passe qu'une fois par jour. Une carte saisie
        // avec une date déjà dépassée resterait donc marquée ACTIVE jusqu'au
        // lendemain. On rattrape à chaque démarrage : l'opération ne lit que les
        // cartes vivantes et n'écrit que s'il y a réellement un changement.
        applicationScope.launch { archiveExpiredCards() }
    }
}
