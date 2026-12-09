package com.alex.murmure.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CallMade
import androidx.compose.material.icons.filled.CallReceived
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.alex.murmure.data.CallRecord
import com.alex.murmure.data.UserRepository
import com.alex.murmure.ui.theme.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Locale

class HistoryViewModel(private val repo: UserRepository = UserRepository()) : ViewModel() {
    private val _items = MutableStateFlow<List<CallRecord>>(emptyList())
    val items: StateFlow<List<CallRecord>> = _items.asStateFlow()
    private val _loading = MutableStateFlow(true)
    val loading: StateFlow<Boolean> = _loading.asStateFlow()

    init { load() }
    fun load() = viewModelScope.launch {
        _loading.value = true
        runCatching { repo.loadHistory() }.onSuccess { _items.value = it }
        _loading.value = false
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(onBack: () -> Unit, vm: HistoryViewModel = viewModel()) {
    val items by vm.items.collectAsState()
    val loading by vm.loading.collectAsState()

    Scaffold(
        containerColor = NightBg,
        topBar = {
            TopAppBar(
                title = { Text("Historique", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Retour", tint = TextHigh)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = NightBg, titleContentColor = Color.White)
            )
        }
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            when {
                loading -> CircularProgressIndicator(Modifier.align(Alignment.Center), color = Violet)
                items.isEmpty() -> Text("Aucun appel pour l'instant",
                    color = TextLow, modifier = Modifier.align(Alignment.Center))
                else -> LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) { items(items) { HistoryRow(it) } }
            }
        }
    }
}

@Composable
private fun HistoryRow(rec: CallRecord) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 8.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            if (rec.outgoing) Icons.Default.CallMade else Icons.Default.CallReceived,
            null,
            tint = if (rec.connected) Online else Rose,
            modifier = Modifier.size(22.dp)
        )
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text("@${rec.peerPseudo}", color = Color.White,
                style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
            Text(subtitle(rec), color = TextLow, style = MaterialTheme.typography.bodyMedium)
        }
        rec.at?.toDate()?.let {
            Text(SimpleDateFormat("dd/MM HH:mm", Locale.FRANCE).format(it),
                color = TextLow, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

private fun subtitle(rec: CallRecord): String {
    if (!rec.connected) return if (rec.outgoing) "Sans réponse" else "Manqué"
    val m = rec.durationSec / 60; val s = rec.durationSec % 60
    val dir = if (rec.outgoing) "Sortant" else "Entrant"
    return "$dir · ${m}m ${s}s"
}
