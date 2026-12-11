package com.alex.murmure.call

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.alex.murmure.MainActivity
import com.alex.murmure.R

object Notifications {
    const val CHANNEL_ONGOING = "murmure_ongoing"
    const val CHANNEL_INCOMING = "murmure_incoming"
    const val CHANNEL_IDLE = "murmure_idle"
    const val NOTIF_ONGOING = 1001
    const val NOTIF_INCOMING = 1002

    fun ensureChannels(context: Context) {
        val mgr = context.getSystemService(NotificationManager::class.java)
        mgr.createNotificationChannel(
            NotificationChannel(CHANNEL_ONGOING, "Service Murmure",
                NotificationManager.IMPORTANCE_LOW).apply {
                description = "Indique que Murmure est actif ou en appel."
            }
        )
        // À part et au plus discret : on peut la masquer sans perdre les notifications d'appel.
        mgr.createNotificationChannel(
            NotificationChannel(CHANNEL_IDLE, "En attente (masquable)",
                NotificationManager.IMPORTANCE_MIN).apply {
                description = "Imposée par Android pour rester joignable."
                setShowBadge(false)
            }
        )
        mgr.createNotificationChannel(
            NotificationChannel(CHANNEL_INCOMING, "Appels entrants",
                NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Quelqu'un veut te parler."
                enableVibration(true)
            }
        )
    }

    private fun openAppIntent(context: Context): PendingIntent {
        val intent = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
        return PendingIntent.getActivity(
            context, 0, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun ongoing(context: Context, text: String, inCall: Boolean): Notification =
        NotificationCompat.Builder(context, if (inCall) CHANNEL_ONGOING else CHANNEL_IDLE)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("Murmure")
            .setContentText(text)
            .setOngoing(true)
            .setContentIntent(openAppIntent(context))
            .build()

    fun incoming(context: Context, fromPseudo: String): Notification =
        NotificationCompat.Builder(context, CHANNEL_INCOMING)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("@$fromPseudo veut te parler")
            .setContentText("Ouvre Murmure pour répondre")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setAutoCancel(true)
            .setFullScreenIntent(openAppIntent(context), true)
            .setContentIntent(openAppIntent(context))
            .build()
}
