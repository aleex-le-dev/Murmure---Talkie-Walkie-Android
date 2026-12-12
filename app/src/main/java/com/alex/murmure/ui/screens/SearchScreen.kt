package com.alex.murmure.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.alex.murmure.ui.components.Avatar
import com.alex.murmure.ui.components.PrimaryButton
import com.alex.murmure.ui.components.SectionTitle
import com.alex.murmure.ui.components.VoiceMark

/** [friends] et [sent] : pseudos en minuscules, pour savoir qui est déjà ajouté ou invité. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(
    nearby: List<String>,
    friends: Set<String>,
    sent: Set<String>,
    snackbar: SnackbarHostState,
    onInvite: (String) -> Unit,
    onBack: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    var pseudo by rememberSaveable { mutableStateOf("") }
    BackHandler(onBack = onBack)

    Scaffold(
        containerColor = colors.background,
        topBar = {
            TopAppBar(
                title = { Text("Rechercher", style = MaterialTheme.typography.headlineSmall) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Retour")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = colors.background, scrolledContainerColor = colors.background)
            )
        },
        snackbarHost = { SnackbarHost(snackbar, Modifier.imePadding()) }
    ) { pad ->
        Column(
            Modifier.padding(pad).consumeWindowInsets(pad).imePadding().fillMaxSize()
                .verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)
        ) {
            SectionTitle("Sur le même Wi-Fi")
            Surface(Modifier.fillMaxWidth(), RoundedCornerShape(18.dp), colors.surface) {
                Column {
                    nearby.forEachIndexed { i, name ->
                        val key = name.lowercase()
                        NearbyRow(name, key in friends, key in sent) { onInvite(name) }
                        if (i < nearby.lastIndex)
                            HorizontalDivider(Modifier.padding(start = 76.dp), color = colors.outlineVariant)
                    }
                    if (nearby.isEmpty()) Scanning()
                }
            }

            SectionTitle("Par pseudo")
            Surface(Modifier.fillMaxWidth(), RoundedCornerShape(18.dp), colors.surface) {
                Column(Modifier.padding(16.dp)) {
                    val submit = { onInvite(pseudo); pseudo = "" }
                    OutlinedTextField(
                        value = pseudo, onValueChange = { pseudo = it },
                        label = { Text("Son pseudo") }, prefix = { Text("@") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(onSend = { if (pseudo.isNotBlank()) submit() }),
                        shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(14.dp))
                    PrimaryButton("Inviter dans ma bande", submit, enabled = pseudo.isNotBlank())
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun NearbyRow(name: String, isFriend: Boolean, isSent: Boolean, onInvite: () -> Unit) {
    Row(
        Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Avatar(name)
        Spacer(Modifier.width(14.dp))
        Text(name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.width(8.dp))
        if (isFriend || isSent) Text(
            if (isFriend) "Dans ta bande" else "Invitation envoyée",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        ) else Button(onInvite, shape = RoundedCornerShape(12.dp)) { Text("Inviter") }
    }
}

@Composable
private fun Scanning() {
    Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
        VoiceMark(MaterialTheme.colorScheme.primary, Modifier.size(44.dp, 34.dp), animated = true)
        Spacer(Modifier.width(18.dp))
        Column {
            Text("On écoute autour de toi…", style = MaterialTheme.typography.titleMedium)
            Text(
                "Les personnes qui ont Murmure sur ton Wi-Fi apparaîtront ici.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
