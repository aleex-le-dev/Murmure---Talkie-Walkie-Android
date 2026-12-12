package com.alex.murmure.data

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch

/**
 * Trouve les personnes qui ont Murmure sur le même réseau Wi-Fi (mDNS), sans serveur.
 * Seul le pseudo est annoncé : c'est le nom du service, donc rien d'autre à demander.
 */
object Nearby {
    private const val TAG = "MurmureNearby"
    private const val TYPE = "_murmure._tcp."
    private const val KEY_VISIBLE = "visibleNearby"
    // Android exige un port, mais rien n'écoute dessus : on n'annonce qu'une présence.
    private const val UNUSED_PORT = 9

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var announcing: NsdManager.RegistrationListener? = null
    private var startJob: Job? = null

    /** Réglage « Visible sur le Wi-Fi ». */
    var visible by mutableStateOf(true)
        private set

    private fun nsd(context: Context) = context.applicationContext.getSystemService(NsdManager::class.java)
    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences("settings", Context.MODE_PRIVATE)

    fun setVisible(context: Context, value: Boolean) {
        prefs(context).edit().putBoolean(KEY_VISIBLE, value).apply()
        visible = value
        if (value) announce(context) else stopAnnouncing(context)
    }

    /** Annonce mon pseudo, si je suis connecté et que le réglage le permet. */
    fun announce(context: Context) {
        visible = prefs(context).getBoolean(KEY_VISIBLE, true)
        if (!visible || announcing != null || startJob?.isActive == true) return
        if (FirebaseAuth.getInstance().currentUser == null) return
        startJob = scope.launch {
            val pseudo = runCatching { UserRepository().currentProfile()?.pseudo }.getOrNull()
            if (!pseudo.isNullOrBlank() && visible) register(context, pseudo)
        }
    }

    internal fun register(context: Context, pseudo: String) {
        val listener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(info: NsdServiceInfo) {}
            override fun onServiceUnregistered(info: NsdServiceInfo) {}
            override fun onUnregistrationFailed(info: NsdServiceInfo, code: Int) {}
            override fun onRegistrationFailed(info: NsdServiceInfo, code: Int) {
                Log.w(TAG, "annonce impossible : $code")
                scope.launch { announcing = null }
            }
        }
        val info = NsdServiceInfo().apply {
            serviceName = pseudo
            serviceType = TYPE
            port = UNUSED_PORT
        }
        announcing = listener
        runCatching { nsd(context).registerService(info, NsdManager.PROTOCOL_DNS_SD, listener) }
            .onFailure { announcing = null; Log.w(TAG, "annonce impossible", it) }
    }

    fun stopAnnouncing(context: Context) {
        startJob?.cancel()
        announcing?.let { runCatching { nsd(context).unregisterService(it) } }
        announcing = null
    }

    /** Pseudos présents sur le réseau, mis à jour en continu tant que le flux est écouté. */
    fun discover(context: Context): Flow<List<String>> = callbackFlow {
        val found = linkedSetOf<String>()
        fun update(change: () -> Unit) {
            synchronized(found) { change(); trySend(found.mapNotNull(::pseudoOf).distinct()) }
        }
        val listener = object : NsdManager.DiscoveryListener {
            override fun onServiceFound(info: NsdServiceInfo) = update { found += info.serviceName }
            override fun onServiceLost(info: NsdServiceInfo) = update { found -= info.serviceName }
            override fun onDiscoveryStarted(type: String) {}
            override fun onDiscoveryStopped(type: String) {}
            override fun onStopDiscoveryFailed(type: String, code: Int) {}
            override fun onStartDiscoveryFailed(type: String, code: Int) {
                Log.w(TAG, "recherche impossible : $code")
            }
        }
        runCatching { nsd(context).discoverServices(TYPE, NsdManager.PROTOCOL_DNS_SD, listener) }
            .onFailure { Log.w(TAG, "recherche impossible", it) }
        awaitClose { runCatching { nsd(context).stopServiceDiscovery(listener) } }
    }

    private val Pseudo = Regex("[a-zA-Z0-9_.]{3,20}")

    /** Retire le « (2) » qu'Android ajoute aux noms en double, et ignore tout nom invalide. */
    private fun pseudoOf(serviceName: String): String? =
        serviceName.replace(Regex(" \\(\\d+\\)$"), "").takeIf { it.matches(Pseudo) }
}
