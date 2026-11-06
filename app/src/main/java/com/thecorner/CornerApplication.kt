package com.thecorner

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import com.thecorner.core.debug.CrashReporter
import com.thecorner.core.notification.ExpirationMaintenanceWorker
import com.thecorner.core.notification.NotificationChannels
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class CornerApplication : Application(), Configuration.Provider {

    @Inject lateinit var workerFactory: HiltWorkerFactory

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
    }
}
