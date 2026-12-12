package com.alex.murmure.call

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import androidx.core.app.NotificationCompat
import androidx.core.app.Person
import com.alex.murmure.MainActivity
import com.alex.murmure.R
import com.alex.murmure.data.VoiceMessage

object Notifications {
    const val CHANNEL_ONGOING = "murmure_ongoing"
    // Le son d'un canal est figé à sa création : nouvel identifiant à chaque changement de signal.
    const val CHANNEL_INCOMING = "murmure_voice"
    private val OLD_CHANNELS = listOf("murmure_incoming", "murmure_call", "murmure_messages")
    const val CHANNEL_IDLE = "murmure_idle"
    const val CHANNEL_MESSAGES = "murmure_messages_2"
    const val NOTIF_MESSAGE = 1003
    const val CHANNEL_INVITES = "murmure_invites"
    const val NOTIF_ACCEPTED = 1004
    const val NOTIF_ONGOING = 1001
    const val NOTIF_INCOMING = 1002

    fun ensureChannels(context: Context) {
        val mgr = context.getSystemService(NotificationManager::class.java)
        mgr.createNotificationChannel(
            NotificationChannel(CHANNEL_ONGOING, "Service Murmure",
                NotificationManager.IMPORTANCE_LOW).apply {
                description = "Indique que Murmure est actif ou en liaison."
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
            NotificationChannel(CHANNEL_MESSAGES, "Messages en ton absence",
                NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Ce qu'on t'a dit quand tu n'as pas répondu."
            }
        )
        mgr.createNotificationChannel(
            NotificationChannel(CHANNEL_INVITES, "Invitations acceptées",
                NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Quelqu'un a accepté ton invitation."
            }
        )
        OLD_CHANNELS.forEach(mgr::deleteNotificationChannel)
        mgr.createNotificationChannel(
            NotificationChannel(CHANNEL_INCOMING, "On te parle",
                NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Quelqu'un veut te parler."
                enableVibration(true)
                vibrationPattern = longArrayOf(0, 400, 200, 400)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                // Signal court : une sonnerie couvrirait la voix de l'appelant.
                setSound(
                    RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION),
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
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
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(context.getColor(R.color.ic_launcher_background))
            .setContentTitle("Murmure")
            .setContentText(text)
            .setOngoing(true)
            .setContentIntent(openAppIntent(context))
            .build()

    fun accepted(context: Context, pseudo: String): Notification =
        NotificationCompat.Builder(context, CHANNEL_INVITES)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(context.getColor(R.color.ic_launcher_background))
            .setContentTitle("$pseudo a accepté ton invitation")
            .setContentText("Vous pouvez vous parler dès maintenant.")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_SOCIAL)
            .setAutoCancel(true)
            .setContentIntent(openAppIntent(context))
            .build()

    fun message(context: Context, message: VoiceMessage): Notification {
        val open = PendingIntent.getActivity(
            context, 3,
            Intent(context, MainActivity::class.java)
                .setAction(MainActivity.ACTION_MESSAGES)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val text = message.text.ifBlank { "T'a laissé un message de ${message.durationSec} s" }
        return NotificationCompat.Builder(context, CHANNEL_MESSAGES)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(context.getColor(R.color.ic_launcher_background))
            .setContentTitle("@${message.fromPseudo}")
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            // Le texte arrive après le son : on complète sans resonner.
            .setOnlyAlertOnce(true)
            .setAutoCancel(true)
            .setContentIntent(open)
            .build()
    }

    /** Appel entrant : plein écran si le téléphone est verrouillé, sinon bandeau Répondre/Refuser. */
    fun incoming(context: Context, callId: String, fromPseudo: String): Notification {
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        // Répondre ouvre l'écran : Android n'autorise le micro qu'à une app visible.
        val answer = PendingIntent.getActivity(
            context, 1,
            Intent(context, MainActivity::class.java)
                .setAction(MainActivity.ACTION_ANSWER)
                .putExtra(CallService.EXTRA_CALL_ID, callId)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            flags
        )
        val decline = PendingIntent.getService(
            context, 2,
            Intent(context, CallService::class.java)
                .setAction(CallService.ACTION_DECLINE)
                .putExtra(CallService.EXTRA_CALL_ID, callId),
            flags
        )
        val caller = Person.Builder().setName("@$fromPseudo").setImportant(true).build()
        return NotificationCompat.Builder(context, CHANNEL_INCOMING)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(context.getColor(R.color.ic_launcher_background))
            .setContentText("te parle")
            .setStyle(NotificationCompat.CallStyle.forIncomingCall(caller, decline, answer))
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setFullScreenIntent(openAppIntent(context), true)
            .setContentIntent(openAppIntent(context))
            .build()
    }
}
