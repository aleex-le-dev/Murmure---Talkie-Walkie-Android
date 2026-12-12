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
import com.alex.murmure.data.MessageRepository
import com.alex.murmure.data.Nearby
import com.alex.murmure.data.UserProfile
import com.alex.murmure.data.UserRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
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
                inboxJob?.cancel()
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
                if (inboxJob?.isActive != true) inboxJob = lifecycleScope.launch {
                    launch { announceMessages() }
                    launch { announceAccepted() }
                    launch { signalPresence() }
                    launch { runCatching { UserRepository().claimPseudo() } }
                }
                Nearby.announce(this)
            }
        }
        return START_STICKY
    }

    private var inboxJob: Job? = null

    private suspend fun signalPresence() {
        val repo = UserRepository()
        while (true) {
            repo.setOnline(true)
            delay(UserProfile.PRESENCE_MS)
        }
    }

    /**
     * Prévient quand une de mes invitations est acceptée. Celles en attente sont gardées sur le
     * téléphone : si on accepte pendant qu'il est éteint, je l'apprends au redémarrage.
     */
    private suspend fun announceAccepted() = coroutineScope {
        val repo = UserRepository()
        val prefs = getSharedPreferences("invites", MODE_PRIVATE)
        val key = "pending_${repo.uid ?: return@coroutineScope}"
        var pending = prefs.getStringSet(key, null).orEmpty().toSet()
        var friends = emptySet<String>()
        fun keep(uids: Set<String>) {
            pending = uids
            prefs.edit().putStringSet(key, uids).apply()
        }
        suspend fun announce() {
            val accepted = pending intersect friends
            if (accepted.isEmpty()) return
            keep(pending - accepted)
            repo.watchFriends().map { all -> all.filter { it.uid in accepted } }
                .first { it.size == accepted.size }.forEach {
                notify(Notifications.NOTIF_ACCEPTED, Notifications.accepted(this@CallService, it.pseudo), it.uid)
            }
        }
        launch {
            repo.watchMe().catch {}.collect { friends = it?.friends.orEmpty().toSet(); announce() }
        }
        launch {
            repo.watchSent().catch {}.collectLatest { requests ->
                val sent = requests.map { it.to }.toSet()
                keep(pending + sent)
                announce()
                // Disparue sans nouvel ami : refusée. Le délai laisse arriver les deux nouvelles.
                delay(10_000)
                keep(pending intersect sent)
            }
        }
    }

    /** Une notification par message pas encore écouté, retirée dès qu'il l'est ou qu'il est supprimé. */
    private suspend fun announceMessages() {
        val shown = mutableMapOf<String, String>()
        val manager = NotificationManagerCompat.from(this@CallService)
        try {
            MessageRepository().watch().catch {}.collect { all ->
                val unread = all.filter { !it.read }
                (shown.keys - unread.map { it.id }.toSet()).forEach {
                    manager.cancel(it, Notifications.NOTIF_MESSAGE)
                    shown.remove(it)
                }
                unread.filter { shown[it.id] != it.text }.forEach {
                    shown[it.id] = it.text
                    notify(Notifications.NOTIF_MESSAGE, Notifications.message(this@CallService, it), it.id)
                }
            }
        } finally {
            shown.keys.forEach { manager.cancel(it, Notifications.NOTIF_MESSAGE) }
        }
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

    private fun notify(id: Int, notif: android.app.Notification, tag: String? = null) {
        if (NotificationManagerCompat.from(this).areNotificationsEnabled())
            NotificationManagerCompat.from(this).notify(tag, id, notif)
    }

    override fun onDestroy() {
        CallManager.stopListening()
        Nearby.stopAnnouncing(this)
        super.onDestroy()
    }
}
