package com.alex.murmure.call

import android.content.Context
import android.media.AudioManager
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.ListenerRegistration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.UUID

enum class CallPhase { IDLE, DIALING, INCOMING, CONNECTING, CONNECTED, ENDED }

data class CallUiState(
    val phase: CallPhase = CallPhase.IDLE,
    val peerUid: String = "",
    val peerPseudo: String = "",
    val callId: String = "",
    val isTalking: Boolean = false,
    val amCaller: Boolean = false,
)

/**
 * Singleton qui pilote UN appel à la fois. Partagé entre l'écran « Parler » et le
 * service d'arrière-plan, pour qu'ils voient le même état.
 */
object CallManager {

    private lateinit var appContext: Context
    private val auth get() = FirebaseAuth.getInstance()
    private val signaling = SignalingClient()
    private val userRepo = com.alex.murmure.data.UserRepository()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private var webrtc: WebRtcManager? = null
    private var callListener: ListenerRegistration? = null
    private var candidateListener: ListenerRegistration? = null
    private var incomingListener: ListenerRegistration? = null
    private var pendingOffer: String = ""   // offre SDP d'un appel entrant en attente
    private var connectedAtMs: Long = 0L    // horodatage de connexion (pour la durée)
    private var everConnected: Boolean = false

    private val _state = MutableStateFlow(CallUiState())
    val state: StateFlow<CallUiState> = _state.asStateFlow()

    fun init(context: Context) {
        if (!::appContext.isInitialized) appContext = context.applicationContext
    }

    private fun me() = auth.currentUser?.uid ?: ""

    // ---------- ÉCOUTE DES APPELS ENTRANTS ----------
    fun startListening() {
        if (incomingListener != null || me().isEmpty()) return
        incomingListener = signaling.listenIncoming(me()) { callId, data ->
            // Ignore si déjà occupé.
            if (_state.value.phase != CallPhase.IDLE) return@listenIncoming
            @Suppress("UNCHECKED_CAST")
            val offer = (data["offer"] as? Map<String, Any?>)?.get("sdp") as? String ?: return@listenIncoming
            pendingOffer = offer
            _state.value = CallUiState(
                phase = CallPhase.INCOMING,
                peerUid = data["caller"] as? String ?: "",
                peerPseudo = data["callerPseudo"] as? String ?: "?",
                callId = callId,
                amCaller = false
            )
        }
    }

    fun stopListening() {
        incomingListener?.remove(); incomingListener = null
    }

    /** Marque hors ligne + arrête l'écoute (à la déconnexion). */
    fun goOffline() {
        stopListening()
        scope.launch { runCatching { userRepo.setOnline(false) } }
    }

    /** Accepte l'appel entrant actuellement en attente. */
    fun acceptPending() {
        val s = _state.value
        if (s.phase != CallPhase.INCOMING || pendingOffer.isEmpty()) return
        acceptIncoming(s.callId, s.peerUid, s.peerPseudo, pendingOffer)
        pendingOffer = ""
    }

    fun declinePending() {
        val s = _state.value
        if (s.phase != CallPhase.INCOMING) return
        scope.launch { runCatching { signaling.setStatus(s.callId, "ended") } }
        pendingOffer = ""
        _state.value = CallUiState()
    }

    // ---------- APPELANT ----------
    fun startCall(friendUid: String, friendPseudo: String) {
        if (_state.value.phase != CallPhase.IDLE) return
        val callId = UUID.randomUUID().toString()
        _state.value = CallUiState(
            phase = CallPhase.DIALING, peerUid = friendUid,
            peerPseudo = friendPseudo, callId = callId, amCaller = true
        )
        setupAudio()
        webrtc = buildWebRtc(callId, fromCaller = true).also { it.start() }

        webrtc?.createOffer { offerSdp ->
            scope.launch {
                val myPseudo = runCatching { userRepo.currentProfile()?.pseudo }.getOrNull() ?: "?"
                runCatching { signaling.createCall(callId, me(), myPseudo, friendUid, offerSdp) }
            }
        }
        // Écoute la réponse de l'ami + ses candidats ICE
        callListener = signaling.listenCall(callId) { data ->
            @Suppress("UNCHECKED_CAST")
            val answer = data["answer"] as? Map<String, Any?>
            val sdp = answer?.get("sdp") as? String
            if (sdp != null && _state.value.phase == CallPhase.DIALING) {
                _state.value = _state.value.copy(phase = CallPhase.CONNECTING)
                webrtc?.setRemoteAnswer(sdp)
            }
            if (data["status"] == "ended") hangUp()
        }
        candidateListener = signaling.listenCandidates(callId, fromCaller = false) { c ->
            addRemote(c)
        }
    }

    // ---------- APPELÉ ----------
    fun acceptIncoming(callId: String, callerUid: String, callerPseudo: String, offerSdp: String) {
        // Autorisé depuis IDLE (appel direct) ou INCOMING (on décroche un appel entrant).
        if (_state.value.phase != CallPhase.IDLE && _state.value.phase != CallPhase.INCOMING) return
        _state.value = CallUiState(
            phase = CallPhase.CONNECTING, peerUid = callerUid,
            peerPseudo = callerPseudo, callId = callId, amCaller = false
        )
        setupAudio()
        webrtc = buildWebRtc(callId, fromCaller = false).also { it.start() }

        webrtc?.setRemoteOffer(offerSdp) {
            webrtc?.createAnswer { answerSdp ->
                scope.launch { runCatching { signaling.setAnswer(callId, answerSdp) } }
            }
        }
        candidateListener = signaling.listenCandidates(callId, fromCaller = true) { c ->
            addRemote(c)
        }
        callListener = signaling.listenCall(callId) { data ->
            if (data["status"] == "ended") hangUp()
        }
    }

    /** Bouton « Parler » : émet le micro tant que c'est vrai. */
    fun setTalking(talking: Boolean) {
        webrtc?.setTalking(talking)
        _state.value = _state.value.copy(isTalking = talking)
    }

    fun hangUp() {
        val s = _state.value
        if (s.phase == CallPhase.IDLE) return
        val duration = if (everConnected) (System.currentTimeMillis() - connectedAtMs) / 1000 else 0
        scope.launch {
            runCatching { signaling.setStatus(s.callId, "ended") }
            if (s.amCaller) runCatching { signaling.deleteCall(s.callId) }
            // Journalise l'appel dans l'historique.
            runCatching {
                userRepo.logCall(
                    com.alex.murmure.data.CallRecord(
                        peerUid = s.peerUid, peerPseudo = s.peerPseudo,
                        outgoing = s.amCaller, connected = everConnected, durationSec = duration
                    )
                )
            }
        }
        everConnected = false; connectedAtMs = 0L
        cleanup()
        _state.value = CallUiState(phase = CallPhase.ENDED, peerPseudo = s.peerPseudo)
        // Retour à IDLE après un court instant pour laisser l'UI afficher « Terminé ».
        scope.launch {
            kotlinx.coroutines.delay(1200)
            if (_state.value.phase == CallPhase.ENDED) _state.value = CallUiState()
        }
    }

    private fun buildWebRtc(callId: String, fromCaller: Boolean) = WebRtcManager(
        context = appContext,
        onLocalIceCandidate = { cand ->
            scope.launch {
                runCatching {
                    signaling.addCandidate(callId, fromCaller, mapOf(
                        "sdpMid" to cand.sdpMid,
                        "sdpMLineIndex" to cand.sdpMLineIndex,
                        "candidate" to cand.sdp
                    ))
                }
            }
        },
        onConnected = {
            if (!everConnected) { everConnected = true; connectedAtMs = System.currentTimeMillis() }
            _state.value = _state.value.copy(phase = CallPhase.CONNECTED)
        },
        onClosed = { /* géré par hangUp */ }
    )

    private fun addRemote(c: Map<String, Any?>) {
        val mid = c["sdpMid"] as? String ?: return
        val idx = (c["sdpMLineIndex"] as? Number)?.toInt() ?: return
        val sdp = c["candidate"] as? String ?: return
        webrtc?.addRemoteCandidate(mid, idx, sdp)
    }

    private fun setupAudio() {
        val am = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        am.mode = AudioManager.MODE_IN_COMMUNICATION
        am.isSpeakerphoneOn = true
    }

    private fun cleanup() {
        callListener?.remove(); callListener = null
        candidateListener?.remove(); candidateListener = null
        webrtc?.close(); webrtc = null
        runCatching {
            val am = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            am.mode = AudioManager.MODE_NORMAL
        }
    }
}
