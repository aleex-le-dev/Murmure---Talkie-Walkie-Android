package com.alex.murmure.call

import android.content.Context
import android.media.AudioManager
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.ListenerRegistration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

/**
 * Talkie-walkie : la voix de l'appelant sort dès que la liaison est établie, avant toute
 * réponse. LISTENING = côté appelant, on est entendu mais l'autre n'a pas encore répondu.
 * INCOMING = côté appelé, on entend (si `linked`) sans être entendu.
 */
enum class CallPhase { IDLE, DIALING, INCOMING, CONNECTING, LISTENING, CONNECTED, ENDED }

data class CallUiState(
    val phase: CallPhase = CallPhase.IDLE,
    val peerUid: String = "",
    val peerPseudo: String = "",
    val callId: String = "",
    val amCaller: Boolean = false,
    val linked: Boolean = false,    // liaison audio établie
    val answered: Boolean = false,  // l'appelé a répondu : son micro est ouvert
    val connectedAtMs: Long = 0L,   // pour le chronomètre affiché
    val messageLeft: Boolean = false, // terminé sans réponse : ce que j'ai dit est transmis
)

/**
 * Singleton qui pilote UN appel à la fois. Partagé entre l'écran d'appel et le
 * service d'arrière-plan, pour qu'ils voient le même état.
 */
object CallManager {

    private lateinit var appContext: Context
    private val auth get() = FirebaseAuth.getInstance()
    private val signaling = SignalingClient()
    private val userRepo = com.alex.murmure.data.UserRepository()
    private val messageRepo = com.alex.murmure.data.MessageRepository()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private var webrtc: WebRtcManager? = null
    private var recorder: VoiceRecorder? = null   // ce que je dis tant qu'on ne m'a pas répondu
    private var earlyMic: EarlyMic? = null
    private var callListener: ListenerRegistration? = null
    private var candidateListener: ListenerRegistration? = null
    private var incomingListener: ListenerRegistration? = null
    private var connectedAtMs: Long = 0L    // horodatage de connexion (pour la durée)
    private var everConnected: Boolean = false
    private var linkLostJob: Job? = null    // raccroche si la liaison coupée ne revient pas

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
            // Ignore les vieux appels jamais terminés (appelant planté, réseau coupé…).
            val createdAt = (data["createdAt"] as? com.google.firebase.Timestamp)?.toDate()?.time
            if (createdAt != null && System.currentTimeMillis() - createdAt > 60_000) return@listenIncoming
            @Suppress("UNCHECKED_CAST")
            val offer = (data["offer"] as? Map<String, Any?>)?.get("sdp") as? String ?: return@listenIncoming
            val callerUid = data["caller"] as? String ?: ""
            val callerPseudo = data["callerPseudo"] as? String ?: "?"
            scope.launch {
                // La voix sort sans action de ma part : réservé aux personnes de ma liste.
                val friends = runCatching { userRepo.currentProfile()?.friends }.getOrNull()
                if (friends?.contains(callerUid) == true) {
                    ring(callId, callerUid, callerPseudo, offer)
                } else if (friends != null) {
                    runCatching { signaling.setStatus(callId, "ended") }
                }
            }
        }
    }

    fun stopListening() {
        incomingListener?.remove(); incomingListener = null
    }

    /**
     * Appel entrant : on établit la liaison aussitôt pour entendre l'appelant. Notre micro
     * n'est ouvert que par [reply].
     */
    private fun ring(callId: String, callerUid: String, callerPseudo: String, offerSdp: String) {
        if (_state.value.phase != CallPhase.IDLE) return
        _state.value = CallUiState(
            phase = CallPhase.INCOMING, peerUid = callerUid,
            peerPseudo = callerPseudo, callId = callId, amCaller = false
        )
        // L'appelant peut raccrocher avant qu'on réponde, puis pendant l'appel.
        callListener = signaling.listenCall(callId, onGone = { endIfCurrent(callId) }) { data ->
            if (data["status"] == "ended") endIfCurrent(callId)
        }
        webrtc = buildWebRtc(callId, fromCaller = false).also { it.start(micOpen = false) }
        webrtc?.setRemoteOffer(offerSdp) {
            webrtc?.createAnswer { answerSdp ->
                scope.launch {
                    val s = _state.value
                    if (s.callId != callId) return@launch
                    val status = if (s.answered) "connected" else "listening"
                    runCatching { signaling.setAnswer(callId, answerSdp, status) }
                }
            }
            // Candidats écoutés seulement une fois l'offre appliquée, sinon WebRTC les perd.
            scope.launch {
                if (_state.value.callId == callId && candidateListener == null) {
                    candidateListener =
                        signaling.listenCandidates(callId, fromCaller = true) { addRemote(it) }
                }
            }
        }
        // Une fois la voix reçue, c'est l'appelant qui décide quand arrêter.
        scope.launch {
            kotlinx.coroutines.delay(60_000)
            val s = _state.value
            if (s.callId == callId && s.phase == CallPhase.INCOMING && !s.linked) hangUp()
        }
    }

    private fun endIfCurrent(callId: String) {
        if (_state.value.callId == callId) hangUp()
    }

    /** « Répondre » : ouvre notre micro. [callId] évite de répondre à un autre appel que celui affiché. */
    fun reply(callId: String) {
        val s = _state.value
        if (s.phase != CallPhase.INCOMING || s.callId != callId) return
        _state.value = s.copy(phase = CallPhase.CONNECTING, answered = true)
        setupAudio()
        webrtc?.openMic()
        scope.launch { runCatching { signaling.setStatus(callId, "connected") } }
        hangUpIfStuck(callId, CallPhase.CONNECTING, 30_000)
        connectIfReady()
    }

    fun declinePending(callId: String) {
        val s = _state.value
        if (s.phase == CallPhase.INCOMING && s.callId == callId) hangUp(declined = true)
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
        webrtc = buildWebRtc(callId, fromCaller = true).also { it.start(micOpen = true) }
        recorder = VoiceRecorder().also { voice -> earlyMic = EarlyMic(voice).also { it.start() } }
        giveUpSearching(callId)

        webrtc?.createOffer { offerSdp ->
            scope.launch {
                val myPseudo = runCatching { userRepo.currentProfile()?.pseudo }.getOrNull() ?: "?"
                // « Terminer » touché entre-temps : créer l'appel ferait sonner l'autre pour rien.
                if (_state.value.callId != callId) return@launch
                runCatching { signaling.createCall(callId, me(), myPseudo, friendUid, offerSdp) }
                    .onFailure { endIfCurrent(callId); return@launch }
                // On n'écoute qu'une fois le document créé : avant, les règles Firestore
                // refusent la lecture et l'écoute meurt (la réponse n'arrive jamais).
                if (_state.value.callId == callId) listenAnswer(callId)
            }
        }
    }

    /** Personne au bout de 45 s : on s'arrête, sauf au milieu d'une phrase (3 minutes au plus). */
    private fun giveUpSearching(callId: String) {
        scope.launch {
            var waited = 45_000L
            kotlinx.coroutines.delay(waited)
            while (waited < 180_000 && _state.value.callId == callId && recorder?.isTalking() == true) {
                kotlinx.coroutines.delay(1_000)
                waited += 1_000
            }
            val s = _state.value
            if (s.callId == callId && s.phase == CallPhase.DIALING) hangUp()
        }
    }

    /** Raccroche si l'appel reste bloqué dans [phase] (pas de réponse, réseau bloqué). */
    private fun hangUpIfStuck(callId: String, phase: CallPhase, delayMs: Long) {
        scope.launch {
            kotlinx.coroutines.delay(delayMs)
            val s = _state.value
            if (s.callId == callId && s.phase == phase) hangUp()
        }
    }

    /** Appelant : attend la réponse de l'ami, puis ses candidats ICE. */
    private fun listenAnswer(callId: String) {
        callListener = signaling.listenCall(callId) { data ->
            @Suppress("UNCHECKED_CAST")
            val answer = data["answer"] as? Map<String, Any?>
            val sdp = answer?.get("sdp") as? String
            if (sdp != null && _state.value.phase == CallPhase.DIALING) {
                _state.value = _state.value.copy(phase = CallPhase.CONNECTING)
                hangUpIfStuck(callId, CallPhase.CONNECTING, 30_000)
                // Avant d'appliquer la réponse : c'est là que WebRTC ouvre le micro.
                stopEarlyMic()
                webrtc?.setRemoteAnswer(sdp) {
                    // Un candidat ajouté avant la réponse serait perdu par WebRTC.
                    scope.launch {
                        if (_state.value.callId == callId) {
                            candidateListener =
                                signaling.listenCandidates(callId, fromCaller = false) { addRemote(it) }
                        }
                    }
                }
            }
            // Réponse (une version plus ancienne l'envoie dès la liaison : même effet).
            if (data["status"] == "connected" && _state.value.callId == callId) {
                recorder = null
                _state.value = _state.value.copy(answered = true)
                connectIfReady()
            }
            if (data["declined"] == true) recorder = null
            if (data["status"] == "ended") hangUp()
        }
    }

    /** L'appel commence vraiment quand la liaison est établie ET que l'appelé a répondu. */
    private fun connectIfReady() {
        val s = _state.value
        if (!s.linked || !s.answered || s.phase == CallPhase.CONNECTED) return
        everConnected = true
        connectedAtMs = System.currentTimeMillis()
        _state.value = s.copy(phase = CallPhase.CONNECTED, connectedAtMs = connectedAtMs)
    }

    fun hangUp() = hangUp(declined = false)

    private fun hangUp(declined: Boolean) {
        val s = _state.value
        if (s.phase == CallPhase.IDLE) return
        val duration = if (everConnected) (System.currentTimeMillis() - connectedAtMs) / 1000 else 0
        scope.launch {
            runCatching {
                if (declined) signaling.decline(s.callId) else signaling.setStatus(s.callId, "ended")
            }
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
        stopEarlyMic()
        val recorded = recorder?.takeIf { it.hasVoice() }
        cleanup()
        if (recorded != null) scope.launch { leaveMessage(s, recorded) }
        _state.value = CallUiState(
            phase = CallPhase.ENDED, peerPseudo = s.peerPseudo, messageLeft = recorded != null)
        // Retour à IDLE après un court instant pour laisser l'UI afficher « Terminé ».
        scope.launch {
            kotlinx.coroutines.delay(1200)
            if (_state.value.phase == CallPhase.ENDED) _state.value = CallUiState()
        }
    }

    /** Le message part tout de suite avec le son ; le texte suit dès qu'il est prêt. */
    private suspend fun leaveMessage(s: CallUiState, recorded: VoiceRecorder) {
        runCatching {
            val (voice, audio) = withContext(Dispatchers.IO) {
                val voice = recorded.voice()
                voice to voice.encode(java.io.File(appContext.cacheDir, "${s.callId}.m4a"))
            }
            val pseudo = userRepo.currentProfile()?.pseudo ?: "?"
            messageRepo.leave(s.callId, pseudo, s.peerUid, audio, voice.seconds)
            Transcriber.transcribe(appContext, voice)?.let { messageRepo.setText(s.callId, it) }
        }.onFailure { android.util.Log.w("MurmureCall", "message non laissé", it) }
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
            scope.launch {
                if (_state.value.callId != callId) return@launch
                linkLostJob?.cancel()
                // Côté appelé, pas avant : en mode « communication », Android remplace le
                // signal d'appel par un simple bip et coupe la vibration.
                setupAudio()
                val s = _state.value.copy(linked = true)
                val heard = s.amCaller && !s.answered && s.phase == CallPhase.CONNECTING
                _state.value = if (heard) s.copy(phase = CallPhase.LISTENING) else s
                if (heard) hangUpIfStuck(callId, CallPhase.LISTENING, 180_000)
                connectIfReady()
            }
        },
        onDisconnected = {
            scope.launch {
                if (_state.value.callId != callId) return@launch
                linkLostJob?.cancel()
                linkLostJob = scope.launch {
                    kotlinx.coroutines.delay(15_000)
                    endIfCurrent(callId)
                }
            }
        },
        onFailed = { scope.launch { if (_state.value.callId == callId) hangUp() } },
        // Uniquement ma voix d'appelant, et seulement jusqu'à la réponse.
        onMicSamples = { if (fromCaller) recorder?.add(it.data, it.sampleRate, it.channelCount) }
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
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
            am.availableCommunicationDevices
                .firstOrNull { it.type == android.media.AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
                ?.let { am.setCommunicationDevice(it) }
        } else {
            @Suppress("DEPRECATION")
            am.isSpeakerphoneOn = true
        }
    }

    private fun stopEarlyMic() { earlyMic?.stop(); earlyMic = null }

    private fun cleanup() {
        linkLostJob?.cancel(); linkLostJob = null
        callListener?.remove(); callListener = null
        candidateListener?.remove(); candidateListener = null
        webrtc?.close(); webrtc = null
        recorder = null
        runCatching {
            val am = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                am.clearCommunicationDevice()
            }
            am.mode = AudioManager.MODE_NORMAL
        }
    }
}
