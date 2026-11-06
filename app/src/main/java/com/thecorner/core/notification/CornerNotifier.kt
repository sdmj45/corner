package com.thecorner.core.notification

import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.thecorner.R
import com.thecorner.presentation.MainActivity
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Émission des notifications.
 *
 * Principes appliqués :
 * - aucune notification ne contient de numéro de carte, de PIN ou de code ;
 * - une seule notification agrégée par type plutôt qu'une par carte, pour ne pas
 *   noyer l'utilisateur ;
 * - l'absence de permission POST_NOTIFICATIONS est gérée silencieusement :
 *   l'application continue de fonctionner normalement.
 */
@Singleton
class CornerNotifier @Inject constructor(
    @ApplicationContext private val context: Context,
) {

    fun notifyExpiringSoon(cardCount: Int, soonestLabel: String?) {
        if (cardCount <= 0) return
        val title = context.resources.getQuantityString(
            R.plurals.notif_expiring_title,
            cardCount,
            cardCount,
        )
        val body = soonestLabel?.let {
            context.getString(R.string.notif_expiring_body_with_date, it)
        } ?: context.getString(R.string.notif_expiring_body)
        show(NotificationChannels.EXPIRATION, ID_EXPIRING, title, body)
    }

    fun notifyExpired(cardCount: Int) {
        if (cardCount <= 0) return
        val title = context.resources.getQuantityString(
            R.plurals.notif_expired_title,
            cardCount,
            cardCount,
        )
        show(
            channelId = NotificationChannels.EXPIRATION,
            notificationId = ID_EXPIRED,
            title = title,
            body = context.getString(R.string.notif_expired_body),
        )
    }

    fun notifyUnusedCards(cardCount: Int) {
        if (cardCount <= 0) return
        val title = context.resources.getQuantityString(
            R.plurals.notif_unused_title,
            cardCount,
            cardCount,
        )
        show(
            channelId = NotificationChannels.UNUSED_CARDS,
            notificationId = ID_UNUSED,
            title = title,
            body = context.getString(R.string.notif_unused_body),
        )
    }

    private fun show(channelId: String, notificationId: Int, title: String, body: String) {
        if (!hasPermission()) return

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            notificationId,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val notification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            // Le contenu reste masqué sur un écran verrouillé.
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .build()

        // hasPermission() a déjà filtré le cas nominal, mais la permission peut être
        // révoquée entre-temps : on traite explicitement le refus plutôt que de
        // laisser une exception remonter. Une notification perdue n'est jamais une
        // raison de faire tomber l'application.
        try {
            NotificationManagerCompat.from(context).notify(notificationId, notification)
        } catch (_: SecurityException) {
            // Notification ignorée : aucune autre fonctionnalité n'en dépend.
        }
    }

    private fun hasPermission(): Boolean =
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            NotificationManagerCompat.from(context).areNotificationsEnabled()
        }

    private companion object {
        const val ID_EXPIRING = 1001
        const val ID_EXPIRED = 1002
        const val ID_UNUSED = 1003
    }
}
