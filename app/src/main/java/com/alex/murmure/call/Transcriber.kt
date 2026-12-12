package com.alex.murmure.call

import android.content.Context
import android.content.Intent
import android.media.AudioFormat
import android.os.Build
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.speech.ModelDownloadListener
import android.speech.RecognitionListener
import android.speech.RecognitionSupport
import android.speech.RecognitionSupportCallback
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import androidx.annotation.RequiresApi
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale

/**
 * Transforme une voix en texte sur le téléphone même : rien n'est envoyé à un service de
 * transcription. Il faut Android 13 et un moteur vocal ; sinon, le message reste à écouter.
 */
object Transcriber {
    private const val TAG = "MurmureTranscriber"
    private val oneAtATime = Mutex()

    fun isAvailable(context: Context) = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
        SpeechRecognizer.isOnDeviceRecognitionAvailable(context)

    /**
     * Le texte, ou null si ce téléphone ne sait pas le faire ou n'a rien compris. Si la langue
     * n'est pas installée, Android ouvre une fenêtre pour la télécharger : seulement avec
     * [install], donc quand la personne vient de demander la transcription.
     */
    suspend fun transcribe(context: Context, voice: Voice, install: Boolean = false): String? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || !isAvailable(context)) return null
        return oneAtATime.withLock {
            withTimeoutOrNull(voice.seconds * 1000 + if (install) 600_000 else 60_000) {
                runCatching { recognize(context, voice, install) }
                    .onFailure { Log.w(TAG, "transcription impossible", it) }.getOrNull()
            }?.takeIf { it.isNotBlank() }
        }
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private suspend fun recognize(
        context: Context, voice: Voice, install: Boolean,
    ): String? = withContext(Dispatchers.Main) {
        val recognizer = SpeechRecognizer.createOnDeviceSpeechRecognizer(context.applicationContext)
        try {
            val language = language(context, recognizer, install) ?: return@withContext null
            coroutineScope {
                val (read, write) = ParcelFileDescriptor.createPipe()
                launch(Dispatchers.IO) {
                    // Le moteur peut fermer avant la fin : sans conséquence.
                    runCatching {
                        ParcelFileDescriptor.AutoCloseOutputStream(write).use { out ->
                            // Au rythme de la parole : plus vite, le moteur saute des phrases.
                            val step = voice.rate / 10 * 2
                            for (at in voice.pcm.indices step step) {
                                out.write(voice.pcm, at, minOf(step, voice.pcm.size - at))
                                delay(100)
                            }
                        }
                    }
                }
                val result = CompletableDeferred<String>()
                recognizer.setRecognitionListener(Collector(result))
                recognizer.startListening(
                    intent(language)
                        .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE, read)
                        .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_ENCODING, AudioFormat.ENCODING_PCM_16BIT)
                        .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_SAMPLING_RATE, voice.rate)
                        .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_CHANNEL_COUNT, 1)
                        // Sans ça, le moteur s'arrête à la première pause.
                        .putExtra(RecognizerIntent.EXTRA_SEGMENTED_SESSION, RecognizerIntent.EXTRA_AUDIO_SOURCE)
                )
                try {
                    result.await()
                } finally {
                    // Plus de lecteur : l'écriture ci-dessus se débloque si le moteur n'a pas tout lu.
                    recognizer.cancel()
                    runCatching { read.close() }
                }
            }
        } finally {
            recognizer.destroy()
        }
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun intent(language: String) = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE, language)
        .putExtra(RecognizerIntent.EXTRA_ENABLE_FORMATTING, RecognizerIntent.FORMATTING_OPTIMIZE_QUALITY)

    /** La langue du téléphone, en installant son modèle si [install]. Null si elle est indisponible. */
    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private suspend fun language(
        context: Context, recognizer: SpeechRecognizer, install: Boolean,
    ): String? {
        val wanted = Locale.getDefault()
        val support = CompletableDeferred<RecognitionSupport?>()
        recognizer.checkRecognitionSupport(
            intent(wanted.toLanguageTag()), context.mainExecutor,
            object : RecognitionSupportCallback {
                override fun onSupportResult(result: RecognitionSupport) { support.complete(result) }
                override fun onError(error: Int) {
                    Log.w(TAG, "langues inconnues : $error")
                    support.complete(null)
                }
            }
        )
        val found = support.await() ?: return null
        fun List<String>.best() = firstOrNull { it.equals(wanted.toLanguageTag(), ignoreCase = true) }
            ?: firstOrNull { Locale.forLanguageTag(it).language == wanted.language }

        found.installedOnDeviceLanguages.best()?.let { return it }
        if (!install) return null
        val missing = (found.supportedOnDeviceLanguages + found.pendingOnDeviceLanguages).best()
            ?: return null
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            // Pas moyen de savoir quand c'est prêt : ce sera pour le prochain message.
            recognizer.triggerModelDownload(intent(missing))
            return null
        }
        val ready = CompletableDeferred<Boolean>()
        recognizer.triggerModelDownload(intent(missing), context.mainExecutor, object : ModelDownloadListener {
            override fun onProgress(completedPercent: Int) {}
            override fun onSuccess() { ready.complete(true) }
            override fun onScheduled() { ready.complete(false) }
            override fun onError(error: Int) {
                Log.w(TAG, "modèle $missing non installé : $error")
                ready.complete(false)
            }
        })
        return if (ready.await()) missing else null
    }

    private class Collector(private val result: CompletableDeferred<String>) : RecognitionListener {
        private val parts = mutableListOf<String>()

        private fun keep(results: Bundle) {
            results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()?.trim()?.takeIf { it.isNotEmpty() }?.let { parts += it }
        }
        private fun finish() { result.complete(parts.joinToString(" ")) }

        override fun onSegmentResults(segmentResults: Bundle) = keep(segmentResults)
        override fun onEndOfSegmentedSession() = finish()
        override fun onResults(results: Bundle) { keep(results); finish() }
        override fun onError(error: Int) {
            Log.w(TAG, "erreur du moteur : $error")
            finish()
        }
        override fun onReadyForSpeech(params: Bundle?) {}
        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(rmsdB: Float) {}
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() {}
        override fun onPartialResults(partialResults: Bundle?) {}
        override fun onEvent(eventType: Int, params: Bundle?) {}
    }
}
