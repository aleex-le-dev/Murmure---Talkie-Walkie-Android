package com.alex.murmure.call

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.Buffer
import java.nio.ByteBuffer
import kotlin.math.sqrt

/**
 * Garde en mémoire ce que dit l'appelant tant que l'autre n'a pas répondu. Reçoit le son du
 * micro de WebRTC : pas de second enregistrement, qui se disputerait le micro.
 */
class VoiceRecorder {
    private val pcm = ByteArrayOutputStream()
    private var rate = RATE
    private var firstVoice = -1
    private var lastVoice = 0
    private var voicedMs = 0

    /** Vrai si quelqu'un a vraiment parlé : on ne laisse pas de message vide. */
    @Synchronized
    fun hasVoice() = voicedMs >= MIN_VOICE_MS

    /** Vrai si on parlait encore il y a moins de 4 secondes. */
    @Synchronized
    fun isTalking() = hasVoice() && pcm.size() - lastVoice < 4 * 2 * rate

    /** [data] : échantillons 16 bits, petit-boutistes. */
    @Synchronized
    fun add(data: ByteArray, sampleRate: Int, channels: Int) {
        if (pcm.size() >= MAX_SECONDS * RATE * 2) return
        // 48 kHz -> 16 kHz : suffisant pour la voix, et attendu par la transcription.
        val ratio = (sampleRate / RATE).coerceAtLeast(1)
        rate = sampleRate / ratio
        val frame = 2 * channels
        val count = data.size / frame / ratio
        if (count == 0) return
        val start = pcm.size()
        var energy = 0.0
        for (i in 0 until count) {
            var sum = 0
            for (k in 0 until ratio) {
                val at = (i * ratio + k) * frame
                sum += (data[at].toInt() and 0xff) or (data[at + 1].toInt() shl 8)
            }
            val value = sum / ratio
            pcm.write(value)
            pcm.write(value shr 8)
            energy += value.toDouble() * value
        }
        if (sqrt(energy / count) > VOICE_LEVEL) {
            if (firstVoice < 0) firstVoice = start
            lastVoice = pcm.size()
            voicedMs += count * 1000 / rate
        }
    }

    /** La voix seule, sans les blancs du début (recherche du signal) et de la fin. */
    @Synchronized
    fun voice(): Voice {
        val margin = rate / 2 * 2 // une demi-seconde, à 2 octets par échantillon
        val from = (firstVoice - margin).coerceAtLeast(0)
        val to = (lastVoice + margin).coerceAtMost(pcm.size())
        return Voice(pcm.toByteArray().copyOfRange(from, to), rate)
    }

    private companion object {
        const val RATE = 16_000
        const val MAX_SECONDS = 240      // au-delà, le son dépasserait 1 Mo, limite de Firestore
        const val VOICE_LEVEL = 250.0    // un micro silencieux reste bien en dessous
        const val MIN_VOICE_MS = 500
    }
}

/** Son brut mono 16 bits. */
class Voice(val pcm: ByteArray, val rate: Int) {
    val seconds: Long get() = (pcm.size / 2L / rate).coerceAtLeast(1)

    /** Compresse en AAC (.m4a). [temp] sert de brouillon et est supprimé. */
    fun encode(temp: File): ByteArray {
        val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, rate, 1).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, 24_000)
        }
        val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        val muxer = MediaMuxer(temp.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        try {
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            var track = -1
            var sent = 0
            codec.process(
                feed = { buffer ->
                    val size = minOf(buffer.remaining(), pcm.size - sent)
                    buffer.put(pcm, sent, size)
                    val timeUs = sent / 2 * 1_000_000L / rate
                    sent += size
                    Chunk(size, timeUs, last = sent >= pcm.size)
                },
                onFormat = { track = muxer.addTrack(it); muxer.start() },
                onOutput = { buffer, info -> muxer.writeSampleData(track, buffer, info) }
            )
            muxer.stop()
            return temp.readBytes()
        } finally {
            codec.release()
            runCatching { muxer.release() }
            temp.delete()
        }
    }

    companion object {
        fun decode(file: File): Voice {
            val extractor = MediaExtractor()
            try {
                extractor.setDataSource(file.path)
                val format = extractor.getTrackFormat(0)
                extractor.selectTrack(0)
                val codec = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!)
                val out = ByteArrayOutputStream()
                var rate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                try {
                    codec.configure(format, null, null, 0)
                    codec.process(
                        feed = { buffer ->
                            val size = extractor.readSampleData(buffer, 0)
                            val timeUs = extractor.sampleTime.coerceAtLeast(0)
                            extractor.advance()
                            Chunk(size.coerceAtLeast(0), timeUs, last = size < 0)
                        },
                        onFormat = { rate = it.getInteger(MediaFormat.KEY_SAMPLE_RATE) },
                        onOutput = { buffer, info ->
                            out.write(ByteArray(info.size).also { buffer.get(it) })
                        }
                    )
                } finally {
                    codec.release()
                }
                return Voice(out.toByteArray(), rate)
            } finally {
                extractor.release()
            }
        }
    }
}

private class Chunk(val size: Int, val timeUs: Long, val last: Boolean)

/** Fait passer tout le son dans le codec, jusqu'à la fin. */
private fun MediaCodec.process(
    feed: (ByteBuffer) -> Chunk,
    onFormat: (MediaFormat) -> Unit,
    onOutput: (ByteBuffer, MediaCodec.BufferInfo) -> Unit,
) {
    start()
    val info = MediaCodec.BufferInfo()
    var fed = false
    while (true) {
        if (!fed) {
            val i = dequeueInputBuffer(10_000)
            if (i >= 0) {
                val chunk = feed(getInputBuffer(i)!!)
                fed = chunk.last
                queueInputBuffer(i, 0, chunk.size, chunk.timeUs,
                    if (fed) MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0)
            }
        }
        val o = dequeueOutputBuffer(info, 10_000)
        if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) onFormat(outputFormat)
        if (o < 0) continue
        val isConfig = info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0
        if (info.size > 0 && !isConfig) {
            val buffer = getOutputBuffer(o)!!
            // Via Buffer : les versions de ByteBuffer n'existent pas sur les anciens Android.
            (buffer as Buffer).position(info.offset)
            (buffer as Buffer).limit(info.offset + info.size)
            onOutput(buffer, info)
        }
        releaseOutputBuffer(o, false)
        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
    }
    stop()
}
