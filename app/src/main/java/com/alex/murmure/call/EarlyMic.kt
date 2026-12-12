package com.alex.murmure.call

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.util.Log
import kotlin.concurrent.thread

/**
 * Écoute le micro pendant la recherche du signal : WebRTC ne l'ouvre qu'une fois l'autre
 * téléphone trouvé, donc jamais s'il est éteint. À arrêter avant que WebRTC prenne la suite :
 * deux enregistrements à la fois peuvent en rendre un muet.
 */
class EarlyMic(private val recorder: VoiceRecorder) {
    private var record: AudioRecord? = null
    private var reader: Thread? = null

    // L'appel ne démarre qu'une fois l'autorisation du micro accordée.
    @SuppressLint("MissingPermission")
    fun start() {
        val mic = runCatching {
            val size = AudioRecord.getMinBufferSize(RATE, CHANNEL, ENCODING).coerceAtLeast(FRAME * 4)
            AudioRecord(MediaRecorder.AudioSource.VOICE_COMMUNICATION, RATE, CHANNEL, ENCODING, size)
        }.getOrNull() ?: return
        val started = mic.state == AudioRecord.STATE_INITIALIZED &&
            runCatching { mic.startRecording() }.isSuccess
        if (!started) {
            Log.w("MurmureCall", "micro indisponible pendant la recherche")
            mic.release()
            return
        }
        record = mic
        reader = thread(name = "murmure-micro") {
            val buffer = ByteArray(FRAME)
            while (true) {
                val read = mic.read(buffer, 0, FRAME)
                if (read <= 0) break
                recorder.add(buffer.copyOf(read), RATE, channels = 1)
            }
        }
    }

    /** Libère le micro avant de rendre la main. */
    fun stop() {
        val mic = record ?: return
        record = null
        runCatching { mic.stop() }
        reader?.join(500)
        mic.release()
    }

    private companion object {
        const val RATE = 16_000
        const val CHANNEL = AudioFormat.CHANNEL_IN_MONO
        const val ENCODING = AudioFormat.ENCODING_PCM_16BIT
        const val FRAME = RATE / 50 * 2 // 20 ms
    }
}
