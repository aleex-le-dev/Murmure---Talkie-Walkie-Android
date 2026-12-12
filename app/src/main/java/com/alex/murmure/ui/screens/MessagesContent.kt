package com.alex.murmure.ui.screens

import android.app.Application
import android.media.MediaPlayer
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.alex.murmure.call.Transcriber
import com.alex.murmure.call.Voice
import com.alex.murmure.data.MessageRepository
import com.alex.murmure.data.VoiceMessage
import com.alex.murmure.ui.components.Avatar
import com.alex.murmure.ui.components.CenteredScroll
import com.alex.murmure.ui.components.EmptyState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

data class MessagesState(
    val items: List<VoiceMessage> = emptyList(),
    val loading: Boolean = true,
    val transcribing: Set<String> = emptySet(),
    val playing: String? = null,
    val error: String? = null,
    /** Ce téléphone sait transcrire (Android 13 et plus). */
    val canTranscribe: Boolean = false,
) {
    val unread get() = items.count { !it.read }
}

class MessagesViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = MessageRepository()
    private val _state = MutableStateFlow(MessagesState(canTranscribe = Transcriber.isAvailable(app)))
    val state: StateFlow<MessagesState> = _state.asStateFlow()
    private var player: MediaPlayer? = null
    private val tried = mutableSetOf<String>()
    private var account: String? = null

    private fun update(change: MessagesState.() -> MessagesState) { _state.value = _state.value.change() }

    suspend fun watch() {
        // Un autre compte sur ce téléphone : ne pas lui montrer les messages du précédent.
        if (account != repo.uid) {
            account = repo.uid
            tried.clear()
            update { MessagesState(canTranscribe = canTranscribe) }
        }
        repo.watch()
            .catch { update { copy(loading = false) } }
            .collect { update { copy(items = it, loading = false) } }
    }

    /** L'écran est affiché avec ces messages. */
    fun onShown(items: List<VoiceMessage>) {
        // Le téléphone de l'autre n'a pas su (ou pas encore) transcrire : on essaie ici.
        items.filter { it.text.isBlank() && tried.add(it.id) }.forEach { transcribe(it, install = false) }
    }

    /** Écouté ou répondu : voir l'onglet ne suffit pas, la notification et le numéro restent. */
    fun markRead(message: VoiceMessage) {
        if (!message.read) viewModelScope.launch { runCatching { repo.markRead(message.id) } }
    }

    /** [install] : demandé par un bouton, Android peut alors proposer d'installer la langue. */
    fun transcribe(message: VoiceMessage, install: Boolean) {
        if (message.id in _state.value.transcribing) return
        viewModelScope.launch {
            update { copy(transcribing = transcribing + message.id) }
            val text = runCatching {
                val file = soundFile(message.id)
                val voice = withContext(Dispatchers.IO) { Voice.decode(file) }
                Transcriber.transcribe(getApplication(), voice, install)?.also { repo.setText(message.id, it) }
            }.getOrNull()
            update { copy(transcribing = transcribing - message.id) }
            if (text == null && install) update {
                copy(error = "Pas de texte pour l'instant. Réessaie plus tard ou écoute le message.")
            }
        }
    }

    private fun cached(id: String) = MessageRepository.soundFile(getApplication(), id)

    private suspend fun soundFile(id: String): File = withContext(Dispatchers.IO) {
        cached(id).apply { if (!exists()) writeBytes(repo.audio(id)) }
    }

    fun toggle(message: VoiceMessage) {
        val wasPlaying = _state.value.playing == message.id
        stop()
        if (wasPlaying) return
        update { copy(playing = message.id) }
        viewModelScope.launch {
            runCatching {
                val file = soundFile(message.id)
                if (_state.value.playing != message.id) return@launch
                player = MediaPlayer().apply {
                    setDataSource(file.path)
                    setOnCompletionListener { stop() }
                    prepare()
                    start()
                }
                markRead(message)
            }.onFailure {
                stop()
                update { copy(error = "Impossible d'écouter ce message. Vérifie ton réseau.") }
            }
        }
    }

    fun stop() {
        player?.release()
        player = null
        update { copy(playing = null) }
    }

    fun delete(message: VoiceMessage) {
        if (_state.value.playing == message.id) stop()
        viewModelScope.launch {
            cached(message.id).delete()
            runCatching { repo.delete(message.id) }
                .onFailure { update { copy(error = "Suppression impossible.") } }
        }
    }

    fun clearError() = update { copy(error = null) }

    override fun onCleared() { player?.release() }
}

@Composable
fun MessagesContent(
    state: MessagesState,
    onToggle: (VoiceMessage) -> Unit,
    onReply: (VoiceMessage) -> Unit,
    onDelete: (VoiceMessage) -> Unit,
    onTranscribe: (VoiceMessage) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (state.items.isEmpty()) {
        CenteredScroll(modifier) {
            if (state.loading) CircularProgressIndicator()
            else EmptyState("Aucun message",
                "Si on te parle en ton absence, tu retrouveras ici ce qui a été dit.")
        }
        return
    }
    LazyColumn(
        modifier, verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp)
    ) {
        items(state.items, key = { it.id }) { message ->
            MessageCard(
                message, playing = message.id == state.playing,
                transcribing = message.id in state.transcribing,
                onTranscribe = { onTranscribe(message) }.takeIf { state.canTranscribe },
                onToggle = { onToggle(message) }, onReply = { onReply(message) },
                onDelete = { onDelete(message) }
            )
        }
    }
}

@Composable
private fun MessageCard(
    message: VoiceMessage, playing: Boolean, transcribing: Boolean,
    onToggle: () -> Unit, onReply: () -> Unit, onDelete: () -> Unit, onTranscribe: (() -> Unit)?,
) {
    val colors = MaterialTheme.colorScheme
    Surface(Modifier.fillMaxWidth(), RoundedCornerShape(18.dp), colors.surface) {
        Column(Modifier.padding(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Avatar(message.fromPseudo, size = 42.dp)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(message.fromPseudo, style = MaterialTheme.typography.titleMedium,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(message.whenLabel(), style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant)
                }
                if (!message.read) Box(
                    Modifier.size(10.dp).background(colors.primary, CircleShape)
                        .semantics { contentDescription = "Pas encore écouté" }
                )
            }
            Spacer(Modifier.height(12.dp))
            if (message.text.isNotBlank()) Text(message.text, style = MaterialTheme.typography.bodyLarge)
            else if (onTranscribe != null && !transcribing)
                OutlinedButton(onTranscribe, shape = RoundedCornerShape(12.dp)) { Text("Transcrire en texte") }
            else Text(
                if (transcribing) "Transcription en cours…" else "Ce téléphone ne sait pas transcrire : écoute le message.",
                style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant
            )
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onToggle, contentPadding = PaddingValues(horizontal = 8.dp)) {
                    Icon(if (playing) Icons.Default.Stop else Icons.Default.PlayArrow, null, Modifier.size(20.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (playing) "Arrêter" else "Écouter (${message.durationSec} s)")
                }
                TextButton(onReply, contentPadding = PaddingValues(horizontal = 8.dp)) {
                    Icon(Icons.Default.Mic, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Répondre")
                }
                Spacer(Modifier.weight(1f))
                IconButton(onDelete) {
                    Icon(Icons.Default.DeleteOutline, "Supprimer", tint = colors.onSurfaceVariant)
                }
            }
        }
    }
}

private val HourFormat = DateTimeFormatter.ofPattern("HH:mm", Locale.FRANCE)

private fun VoiceMessage.whenLabel(): String {
    val at = createdAt?.toDate()?.toInstant()?.atZone(ZoneId.systemDefault()) ?: return "À l'instant"
    return "${dayLabel(at.toLocalDate())}, ${at.format(HourFormat)}"
}
