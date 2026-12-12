package com.alex.murmure.call

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.LifecycleService
import com.alex.murmure.data.Nearby
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Service de premier plan. Deux rôles :
 *  - garder l'app « joignable » en arrière-plan (écoute des appels entrants) ;
 *  - maintenir un appel actif vivant quand l'app n'est pas au premier plan.
 *
 * Démarré par MainActivity quand l'utilisateur est connecté et a choisi de rester
 * joignable. Affiche une notification permanente (obligatoire pour un service de
 * premier plan).
 */
class CallService : LifecycleService() {

    companion object {
        const val ACTION_START = "start"
        const val ACTION_STOP = "stop"
        const val ACTION_DECLINE = "decline"
        const val EXTRA_CALL_ID = "callId"

        fun start(context: Context) {
            val i = Intent(context, CallService::class.java).setAction(ACTION_START)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                context.startForegroundService(i) else context.startService(i)
        }
        fun stop(context: Context) {
            context.startService(Intent(context, CallService::class.java).setAction(ACTION_STOP))
        }
    }

    override fun onCreate() {
        super.onCreate()
        Notifications.ensureChannels(this)
        CallManager.init(this)
        observeCall()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        when (intent?.action) {
            ACTION_STOP -> {
                CallManager.stopListening()
                Nearby.stopAnnouncing(this)
                ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
            ACTION_DECLINE ->
                intent.getStringExtra(EXTRA_CALL_ID)?.let(CallManager::declinePending)
            else -> {
                // Reflète l'état courant : un push peut arriver pendant un appel.
                render(CallManager.state.value)
                CallManager.startListening()
                Nearby.announce(this)
            }
        }
        return START_STICKY
    }

    private fun observeCall() {
        lifecycleScope.launch {
            CallManager.state.collectLatest { render(it) }
        }
    }

    private fun render(s: CallUiState) {
        if (s.phase != CallPhase.INCOMING) {
            NotificationManagerCompat.from(this).cancel(Notifications.NOTIF_INCOMING)
        }
        when (s.phase) {
            CallPhase.INCOMING -> {
                // Le signal d'abord, la voix ensuite. Pas de micro tant qu'on n'a pas répondu.
                goForeground("@${s.peerPseudo} te parle", inCall = true, mic = false)
                notify(Notifications.NOTIF_INCOMING, Notifications.incoming(this, s.callId, s.peerPseudo))
            }
            CallPhase.DIALING -> goForeground("Tu contactes @${s.peerPseudo}…", inCall = true)
            CallPhase.CONNECTING, CallPhase.LISTENING, CallPhase.CONNECTED -> goForeground("En liaison avec @${s.peerPseudo}", inCall = true)
            CallPhase.IDLE, CallPhase.ENDED -> goForeground("Tu es en ligne", inCall = false)
        }
    }

    private fun goForeground(text: String, inCall: Boolean, mic: Boolean = inCall) {
        var type = 0
        if (inCall) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                type = ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
            }
            val micGranted = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
            if (mic && micGranted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            }
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            // Attente sans limite de durée (« dataSync » est coupé par Android après 6 h).
            type = ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        }
        val notif = Notifications.ongoing(this, text, inCall)
        try {
            ServiceCompat.startForeground(this, Notifications.NOTIF_ONGOING, notif, type)
        } catch (e: SecurityException) {
            // Android interdit de prendre le micro depuis l'arrière-plan : on garde l'appel
            // sans le déclarer, et on réessaie au prochain changement d'état.
            ServiceCompat.startForeground(
                this, Notifications.NOTIF_ONGOING, notif,
                type and ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE.inv()
            )
        }
    }

    private fun notify(id: Int, notif: android.app.Notification) {
        if (NotificationManagerCompat.from(this).areNotificationsEnabled())
            NotificationManagerCompat.from(this).notify(id, notif)
    }

    override fun onDestroy() {
        CallManager.stopListening()
        Nearby.stopAnnouncing(this)
        super.onDestroy()
    }
}
