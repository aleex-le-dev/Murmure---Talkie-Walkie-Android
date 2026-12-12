package com.alex.murmure.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CallMade
import androidx.compose.material.icons.automirrored.filled.CallMissed
import androidx.compose.material.icons.automirrored.filled.CallReceived
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.alex.murmure.data.CallRecord
import com.alex.murmure.data.UserRepository
import com.alex.murmure.ui.components.Avatar
import com.alex.murmure.ui.components.CenteredScroll
import com.alex.murmure.ui.components.EmptyState
import com.alex.murmure.ui.components.SectionTitle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

class HistoryViewModel(private val repo: UserRepository = UserRepository()) : ViewModel() {
    private val _items = MutableStateFlow<List<CallRecord>>(emptyList())
    val items: StateFlow<List<CallRecord>> = _items.asStateFlow()
    private val _loading = MutableStateFlow(true)
    val loading: StateFlow<Boolean> = _loading.asStateFlow()

    private var account: String? = null

    fun load() = viewModelScope.launch {
        if (account != repo.uid) { account = repo.uid; _items.value = emptyList() }
        _loading.value = true
        runCatching { repo.loadHistory() }.onSuccess { _items.value = it }
        _loading.value = false
    }
}

@Composable
fun HistoryContent(items: List<CallRecord>, loading: Boolean, modifier: Modifier = Modifier) {
    if (items.isEmpty()) {
        CenteredScroll(modifier) {
            if (loading) CircularProgressIndicator()
            else EmptyState("Aucun échange", "Tes échanges avec ta bande apparaîtront ici.")
        }
        return
    }
    val days = remember(items) { items.groupBy { it.localTime()?.toLocalDate() } }
    LazyColumn(modifier, contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp)) {
        days.forEach { (day, calls) ->
            item { SectionTitle(dayLabel(day)) }
            itemsIndexed(calls) { i, rec ->
                CallRow(rec, groupShape(i, calls.size), divider = i < calls.lastIndex)
            }
        }
    }
}

@Composable
private fun CallRow(rec: CallRecord, shape: Shape, divider: Boolean) {
    val colors = MaterialTheme.colorScheme
    val missed = !rec.connected && !rec.outgoing
    Surface(shape = shape, color = colors.surface, modifier = Modifier.fillMaxWidth()) {
        Column {
            Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Avatar(rec.peerPseudo, size = 42.dp)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(rec.peerPseudo, style = MaterialTheme.typography.titleMedium,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val tint = if (missed) colors.error else colors.onSurfaceVariant
                        Icon(
                            when {
                                missed -> Icons.AutoMirrored.Filled.CallMissed
                                rec.outgoing -> Icons.AutoMirrored.Filled.CallMade
                                else -> Icons.AutoMirrored.Filled.CallReceived
                            },
                            if (rec.outgoing) "Émis" else "Reçu",
                            Modifier.size(15.dp), tint = tint
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(subtitle(rec), style = MaterialTheme.typography.bodyMedium, color = tint)
                    }
                }
                rec.localTime()?.let {
                    Text(it.format(TimeFormat), style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant)
                }
            }
            if (divider) HorizontalDivider(Modifier.padding(start = 70.dp), color = colors.outlineVariant)
        }
    }
}

private val TimeFormat = DateTimeFormatter.ofPattern("HH:mm", Locale.FRANCE)
private val DayFormat = DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.FRANCE)

private fun CallRecord.localTime() = at?.toDate()?.toInstant()?.atZone(ZoneId.systemDefault())

internal fun dayLabel(day: LocalDate?): String {
    val today = LocalDate.now()
    return when (day) {
        null -> "Date inconnue"
        today -> "Aujourd'hui"
        today.minusDays(1) -> "Hier"
        else -> day.format(DayFormat).replaceFirstChar { it.uppercase() }
    }
}

private fun subtitle(rec: CallRecord): String {
    if (!rec.connected) return if (rec.outgoing) "Sans réponse" else "Tu n'as pas répondu"
    val minutes = rec.durationSec / 60
    val seconds = rec.durationSec % 60
    return when {
        minutes == 0L -> "$seconds s"
        seconds == 0L -> "$minutes min"
        else -> "$minutes min $seconds s"
    }
}
