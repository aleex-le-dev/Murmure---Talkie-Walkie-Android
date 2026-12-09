package com.alex.murmure.call

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.LifecycleService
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
                ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
            else -> {
                goForeground("Tu es joignable", microphone = false)
                CallManager.startListening()
            }
        }
        return START_STICKY
    }

    private fun observeCall() {
        lifecycleScope.launch {
            CallManager.state.collectLatest { s ->
                when (s.phase) {
                    CallPhase.INCOMING ->
                        notify(Notifications.NOTIF_INCOMING, Notifications.incoming(this@CallService, s.peerPseudo))
                    CallPhase.CONNECTING, CallPhase.CONNECTED ->
                        goForeground("En appel avec @${s.peerPseudo}", microphone = true)
                    CallPhase.DIALING ->
                        goForeground("Appel de @${s.peerPseudo}…", microphone = true)
                    CallPhase.IDLE, CallPhase.ENDED -> {
                        NotificationManagerCompat.from(this@CallService)
                            .cancel(Notifications.NOTIF_INCOMING)
                        goForeground("Tu es joignable", microphone = false)
                    }
                }
            }
        }
    }

    private fun goForeground(text: String, microphone: Boolean) {
        val notif = Notifications.ongoing(this, text)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val type = if (microphone)
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE or
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            else ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            ServiceCompat.startForeground(this, Notifications.NOTIF_ONGOING, notif, type)
        } else {
            ServiceCompat.startForeground(this, Notifications.NOTIF_ONGOING, notif, 0)
        }
    }

    private fun notify(id: Int, notif: android.app.Notification) {
        if (NotificationManagerCompat.from(this).areNotificationsEnabled())
            NotificationManagerCompat.from(this).notify(id, notif)
    }

    override fun onDestroy() {
        CallManager.stopListening()
        super.onDestroy()
    }
}
