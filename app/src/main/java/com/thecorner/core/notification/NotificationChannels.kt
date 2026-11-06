package com.thecorner.core.notification

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import androidx.core.content.getSystemService

/**
 * Déclaration des canaux de notification.
 *
 * Trois canaux distincts, pour que l'utilisateur puisse désactiver finement ce qui
 * le dérange sans perdre les alertes importantes. L'application reste volontairement
 * discrète : aucune notification promotionnelle, aucun rappel quotidien.
 */
object NotificationChannels {

    const val EXPIRATION = "corner_expiration"
    const val UNUSED_CARDS = "corner_unused_cards"
    const val SYNC = "corner_sync"

    fun registerAll(context: Context) {
        val manager = context.getSystemService<NotificationManager>() ?: return

        manager.createNotificationChannel(
            NotificationChannel(
                EXPIRATION,
                context.getString(com.thecorner.R.string.notif_channel_expiration_name),
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description =
                    context.getString(com.thecorner.R.string.notif_channel_expiration_desc)
            },
        )

        manager.createNotificationChannel(
            NotificationChannel(
                UNUSED_CARDS,
                context.getString(com.thecorner.R.string.notif_channel_unused_name),
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = context.getString(com.thecorner.R.string.notif_channel_unused_desc)
            },
        )

        manager.createNotificationChannel(
            NotificationChannel(
                SYNC,
                context.getString(com.thecorner.R.string.notif_channel_sync_name),
                NotificationManager.IMPORTANCE_MIN,
            ).apply {
                description = context.getString(com.thecorner.R.string.notif_channel_sync_desc)
            },
        )
    }
}
