package com.alex.murmure.call

import android.content.Context
import com.alex.murmure.BuildConfig
import org.webrtc.*
import org.webrtc.audio.JavaAudioDeviceModule

/**
 * Enveloppe WebRTC : crée la connexion pair-à-pair, la piste micro, et gère offre/réponse/candidats. Audio uniquement, pas de vidéo.
 *
 * L'appelant émet dès la liaison ; l'appelé seulement après [openMic].
 */
class WebRtcManager(
    context: Context,
    private val onLocalIceCandidate: (IceCandidate) -> Unit,
    private val onConnected: () -> Unit,
    private val onDisconnected: () -> Unit,
    private val onFailed: () -> Unit,
    /** Son du micro, pour garder un message si personne ne répond. */
    private val onMicSamples: ((JavaAudioDeviceModule.AudioSamples) -> Unit)? = null,
) {
    private val eglBase: EglBase = EglBase.create()
    private val factory: PeerConnectionFactory
    private val audioDevice: JavaAudioDeviceModule
    private var peerConnection: PeerConnection? = null
    private var localAudioTrack: AudioTrack? = null
    private var audioSource: AudioSource? = null

    private val iceServers = buildList {
        add(PeerConnection.IceServer.builder("stun:stun.l.google.com:19302").createIceServer())
        add(PeerConnection.IceServer.builder("stun:stun1.l.google.com:19302").createIceServer())
        // Relais TURN : indispensable en 4G/5G, où une liaison directe est souvent impossible.
        if (BuildConfig.TURN_HOST.isNotEmpty()) {
            val host = BuildConfig.TURN_HOST
            add(
                PeerConnection.IceServer
                    .builder(listOf("turn:$host?transport=udp", "turn:$host?transport=tcp"))
                    .setUsername(BuildConfig.TURN_USER)
                    .setPassword(BuildConfig.TURN_PASSWORD)
                    .createIceServer()
            )
        }
    }

    init {
        PeerConnectionFactory.initialize(
            PeerConnectionFactory.InitializationOptions.builder(context)
                .createInitializationOptions()
        )
        val encoder = DefaultVideoEncoderFactory(eglBase.eglBaseContext, true, true)
        val decoder = DefaultVideoDecoderFactory(eglBase.eglBaseContext)
        audioDevice = JavaAudioDeviceModule.builder(context)
            .setSamplesReadyCallback { onMicSamples?.invoke(it) }
            .createAudioDeviceModule()
        factory = PeerConnectionFactory.builder()
            .setAudioDeviceModule(audioDevice)
            .setVideoEncoderFactory(encoder)
            .setVideoDecoderFactory(decoder)
            .createPeerConnectionFactory()
    }

    /**
     * Crée la connexion + la piste micro locale. Avec [micOpen] = false, double verrou
     * jusqu'à [openMic] : WebRTC n'enregistre pas, et la piste est coupée. Ne pas se contenter
     * de détacher la piste (sender.setTrack(null)) : le micro s'ouvrait quand même parfois.
     */
    fun start(micOpen: Boolean) {
        val rtcConfig = PeerConnection.RTCConfiguration(iceServers).apply {
            sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
            continualGatheringPolicy =
                PeerConnection.ContinualGatheringPolicy.GATHER_CONTINUALLY
        }
        peerConnection = factory.createPeerConnection(rtcConfig, pcObserver)

        // Source + piste audio (micro)
        val audioConstraints = MediaConstraints().apply {
            mandatory.add(MediaConstraints.KeyValuePair("googEchoCancellation", "true"))
            mandatory.add(MediaConstraints.KeyValuePair("googNoiseSuppression", "true"))
            mandatory.add(MediaConstraints.KeyValuePair("googAutoGainControl", "true"))
        }
        audioSource = factory.createAudioSource(audioConstraints)
        localAudioTrack = factory.createAudioTrack("mic0", audioSource)
        setMic(micOpen)
        peerConnection?.addTrack(localAudioTrack, listOf("stream0"))
    }

    fun openMic() = setMic(true)

    private fun setMic(open: Boolean) {
        localAudioTrack?.setEnabled(open)
        peerConnection?.setAudioRecording(open)
    }

    fun createOffer(onSdp: (String) -> Unit) {
        val constraints = MediaConstraints()
        peerConnection?.createOffer(object : SdpObserverAdapter() {
            override fun onCreateSuccess(desc: SessionDescription) {
                peerConnection?.setLocalDescription(SdpObserverAdapter(), desc)
                onSdp(desc.description)
            }
        }, constraints)
    }

    fun createAnswer(onSdp: (String) -> Unit) {
        val constraints = MediaConstraints()
        peerConnection?.createAnswer(object : SdpObserverAdapter() {
            override fun onCreateSuccess(desc: SessionDescription) {
                peerConnection?.setLocalDescription(SdpObserverAdapter(), desc)
                onSdp(desc.description)
            }
        }, constraints)
    }

    fun setRemoteOffer(sdp: String, onDone: () -> Unit = {}) =
        setRemote(SessionDescription(SessionDescription.Type.OFFER, sdp), onDone)

    fun setRemoteAnswer(sdp: String, onDone: () -> Unit = {}) =
        setRemote(SessionDescription(SessionDescription.Type.ANSWER, sdp), onDone)

    private fun setRemote(desc: SessionDescription, onDone: () -> Unit) {
        peerConnection?.setRemoteDescription(object : SdpObserverAdapter() {
            override fun onSetSuccess() = onDone()
        }, desc)
    }

    fun addRemoteCandidate(sdpMid: String, sdpMLineIndex: Int, sdp: String) {
        peerConnection?.addIceCandidate(IceCandidate(sdpMid, sdpMLineIndex, sdp))
    }

    fun close() {
        val pc = peerConnection ?: return
        peerConnection = null
        runCatching { localAudioTrack?.dispose() }
        runCatching { pc.dispose() }
        runCatching { audioSource?.dispose() }
        runCatching { factory.dispose() }
        runCatching { audioDevice.release() }
        runCatching { eglBase.release() }
    }

    private val pcObserver = object : PeerConnection.Observer {
        override fun onIceCandidate(candidate: IceCandidate) = onLocalIceCandidate(candidate)
        override fun onConnectionChange(newState: PeerConnection.PeerConnectionState) {
            when (newState) {
                PeerConnection.PeerConnectionState.CONNECTED -> onConnected()
                // Peut être passager (changement de réseau), mais FAILED n'arrive pas toujours ensuite.
                PeerConnection.PeerConnectionState.DISCONNECTED -> onDisconnected()
                PeerConnection.PeerConnectionState.FAILED -> onFailed()
                else -> {}
            }
        }
        override fun onIceCandidatesRemoved(candidates: Array<out IceCandidate>?) {}
        override fun onSignalingChange(state: PeerConnection.SignalingState?) {}
        override fun onIceConnectionChange(state: PeerConnection.IceConnectionState?) {}
        override fun onIceConnectionReceivingChange(receiving: Boolean) {}
        override fun onIceGatheringChange(state: PeerConnection.IceGatheringState?) {}
        override fun onAddStream(stream: MediaStream?) {}
        override fun onRemoveStream(stream: MediaStream?) {}
        override fun onDataChannel(channel: DataChannel?) {}
        override fun onRenegotiationNeeded() {}
        override fun onTrack(transceiver: RtpTransceiver?) {}
    }
}

/** Adaptateur pour n'implémenter que les callbacks utiles de SdpObserver. */
open class SdpObserverAdapter : SdpObserver {
    override fun onCreateSuccess(desc: SessionDescription) {}
    override fun onSetSuccess() {}
    override fun onCreateFailure(error: String?) {}
    override fun onSetFailure(error: String?) {}
}
