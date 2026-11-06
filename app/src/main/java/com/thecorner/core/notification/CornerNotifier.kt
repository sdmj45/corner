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
 * Posts notifications.
 *
 * Principles applied:
 * - no notification ever contains a card number, a PIN or a code;
 * - one aggregated notification per type rather than one per card, so the user
 *   is not drowned;
 * - a missing POST_NOTIFICATIONS permission is handled silently: the app keeps
 *   working normally.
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
            // Content stays hidden on a locked screen.
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .build()

        // hasPermission() already filtered the nominal case, but the permission can
        // be revoked in between: we handle the refusal explicitly rather than let an
        // exception propagate. A lost notification is never a reason to bring the
        // application down.
        try {
            NotificationManagerCompat.from(context).notify(notificationId, notification)
        } catch (_: SecurityException) {
            // Notification dropped: no other feature depends on it.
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
