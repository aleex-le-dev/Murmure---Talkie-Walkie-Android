package com.alex.murmure.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Logout
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.alex.murmure.data.UserProfile
import com.alex.murmure.ui.theme.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FriendsScreen(
    onSignOut: () -> Unit,
    onStartCall: (UserProfile) -> Unit,
    onOpenHistory: () -> Unit,
    vm: FriendsViewModel = viewModel(),
) {
    val friends by vm.friends.collectAsState()
    val loading by vm.loading.collectAsState()
    val message by vm.message.collectAsState()
    val snackbar = remember { SnackbarHostState() }
    var showAdd by remember { mutableStateOf(false) }

    LaunchedEffect(message) {
        message?.let { snackbar.showSnackbar(it); vm.clearMessage() }
    }

    Scaffold(
        containerColor = NightBg,
        topBar = {
            TopAppBar(
                title = { Text("Mes proches", fontWeight = FontWeight.Bold) },
                actions = {
                    IconButton(onClick = onOpenHistory) {
                        Icon(Icons.Default.History, "Historique", tint = TextLow)
                    }
                    IconButton(onClick = onSignOut) {
                        Icon(Icons.Default.Logout, "Déconnexion", tint = TextLow)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = NightBg, titleContentColor = Color.White)
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { showAdd = true },
                containerColor = Violet, contentColor = Color.White,
                icon = { Icon(Icons.Default.PersonAdd, null) },
                text = { Text("Ajouter") }
            )
        },
        snackbarHost = { SnackbarHost(snackbar) }
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            when {
                loading && friends.isEmpty() ->
                    CircularProgressIndicator(Modifier.align(Alignment.Center), color = Violet)
                friends.isEmpty() -> EmptyFriends(Modifier.align(Alignment.Center))
                else -> LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(friends, key = { it.uid }) { FriendRow(it, onStartCall) }
                }
            }
        }
    }

    if (showAdd) {
        AddFriendDialog(
            onDismiss = { showAdd = false },
            onAdd = { vm.addFriend(it); showAdd = false }
        )
    }
}

@Composable
private fun FriendRow(friend: UserProfile, onStartCall: (UserProfile) -> Unit) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = NightCard,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val online = friend.isReallyOnline()
            Box {
                if (friend.photoUrl.isNotBlank()) {
                    AsyncImage(
                        model = friend.photoUrl, contentDescription = null,
                        modifier = Modifier.size(48.dp).background(Violet, CircleShape)
                    )
                } else {
                    Box(
                        Modifier.size(48.dp)
                            .background(Brush.linearGradient(listOf(Violet, Rose)), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(friend.pseudo.take(1).uppercase(),
                            color = Color.White, fontWeight = FontWeight.Bold)
                    }
                }
                // Pastille verte = en ligne
                if (online) {
                    Box(
                        Modifier.size(14.dp).align(Alignment.BottomEnd)
                            .background(NightCard, CircleShape).padding(2.dp)
                            .background(Online, CircleShape)
                    )
                }
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text("@${friend.pseudo}", color = Color.White,
                    style = MaterialTheme.typography.titleLarge)
                Text(if (online) "En ligne" else "Hors ligne",
                    color = if (online) Online else TextLow,
                    style = MaterialTheme.typography.bodyMedium)
            }
            // Bouton « Parler » — lance l'appel talkie-walkie.
            FilledIconButton(
                onClick = { onStartCall(friend) },
                colors = IconButtonDefaults.filledIconButtonColors(containerColor = Online)
            ) {
                Icon(Icons.Default.Mic, "Parler", tint = Color.White)
            }
        }
    }
}

@Composable
private fun EmptyFriends(modifier: Modifier) {
    Column(modifier.padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("👋", style = MaterialTheme.typography.displaySmall)
        Spacer(Modifier.height(12.dp))
        Text("Personne pour l'instant", color = Color.White,
            style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(6.dp))
        Text("Ajoute un proche avec son pseudo pour commencer à vous parler.",
            color = TextLow, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun AddFriendDialog(onDismiss: () -> Unit, onAdd: (String) -> Unit) {
    var pseudo by remember { mutableStateOf("") }
    AlertDialog(
        containerColor = NightSurface,
        onDismissRequest = onDismiss,
        title = { Text("Ajouter un proche", color = Color.White) },
        text = {
            OutlinedTextField(
                value = pseudo, onValueChange = { pseudo = it },
                label = { Text("Pseudo") }, singleLine = true,
                prefix = { Text("@") }, shape = RoundedCornerShape(14.dp)
            )
        },
        confirmButton = {
            TextButton(onClick = { onAdd(pseudo) }, enabled = pseudo.isNotBlank()) {
                Text("Ajouter", color = Violet)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler", color = TextLow) } }
    )
}
