package com.alex.murmure.ui.screens

import android.util.Log
import android.widget.Toast
import androidx.activity.ComponentActivity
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
import androidx.compose.material.icons.filled.PersonRemove
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.google.firebase.appdistribution.FirebaseAppDistribution
import com.alex.murmure.data.FriendRequest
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
    val requests by vm.requests.collectAsState()
    val message by vm.message.collectAsState()
    val snackbar = remember { SnackbarHostState() }
    var showAdd by remember { mutableStateOf(false) }
    var toRemove by remember { mutableStateOf<UserProfile?>(null) }

    val context = LocalContext.current

    // L'icône n'apparaît que s'il y a une version à installer, ou si la connexion testeur
    // reste à faire (sans elle, impossible de savoir si l'app est à jour).
    var showUpdate by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        (context as ComponentActivity).lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            val distribution = FirebaseAppDistribution.getInstance()
            Log.i("MurmureUpdate", "testeur connecté : ${distribution.isTesterSignedIn}")
            if (!distribution.isTesterSignedIn) showUpdate = true
            else distribution.checkForNewRelease()
                .addOnSuccessListener {
                    Log.i("MurmureUpdate", "nouvelle version : ${it?.displayVersion}")
                    showUpdate = it != null
                }
                .addOnFailureListener { Log.w("MurmureUpdate", "vérification impossible", it) }
        }
    }

    // Vérification à la demande : propose la connexion testeur si besoin et dit pourquoi ça échoue.
    fun checkUpdate() {
        fun toast(text: String) {
            Log.i("MurmureUpdate", text)
            Toast.makeText(context, text, Toast.LENGTH_LONG).show()
        }
        val distribution = FirebaseAppDistribution.getInstance()
        distribution.signInTester()
            .onSuccessTask { distribution.checkForNewRelease() }
            .addOnSuccessListener { release ->
                showUpdate = release != null
                if (release == null) toast("Murmure est à jour.")
                else distribution.updateIfNewReleaseAvailable()
                    .addOnFailureListener { toast("Mise à jour impossible : ${it.message}") }
            }
            .addOnFailureListener { toast("Mise à jour impossible : ${it.message}") }
    }

    LaunchedEffect(message) {
        message?.let { snackbar.showSnackbar(it); vm.clearMessage() }
    }

    Scaffold(
        containerColor = NightBg,
        topBar = {
            TopAppBar(
                title = { Text("Mes proches", fontWeight = FontWeight.Bold) },
                actions = {
                    if (showUpdate) {
                        IconButton(onClick = ::checkUpdate) {
                            Icon(Icons.Default.SystemUpdate, "Mise à jour", tint = Violet)
                        }
                    }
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
                loading && friends.isEmpty() && requests.isEmpty() ->
                    CircularProgressIndicator(Modifier.align(Alignment.Center), color = Violet)
                friends.isEmpty() && requests.isEmpty() -> EmptyFriends(Modifier.align(Alignment.Center))
                else -> LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(requests, key = { "demande-" + it.from }) { req ->
                        RequestRow(req, onAccept = { vm.accept(req) }, onDecline = { vm.decline(req) })
                    }
                    items(friends, key = { it.uid }) { friend ->
                        FriendRow(friend, onStartCall, onRemove = { toRemove = friend })
                    }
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

    toRemove?.let { friend ->
        AlertDialog(
            containerColor = NightSurface,
            onDismissRequest = { toRemove = null },
            title = { Text("Supprimer @${friend.pseudo} ?", color = Color.White) },
            text = { Text("Vous ne serez plus dans la liste l'un de l'autre.", color = TextLow) },
            confirmButton = {
                TextButton(onClick = { vm.removeFriend(friend); toRemove = null }) {
                    Text("Supprimer", color = Rose)
                }
            },
            dismissButton = {
                TextButton(onClick = { toRemove = null }) { Text("Annuler", color = TextLow) }
            }
        )
    }
}

@Composable
private fun FriendRow(
    friend: UserProfile,
    onStartCall: (UserProfile) -> Unit,
    onRemove: () -> Unit,
) {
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
            IconButton(onClick = onRemove) {
                Icon(Icons.Default.PersonRemove, "Supprimer", tint = TextLow)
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
private fun RequestRow(req: FriendRequest, onAccept: () -> Unit, onDecline: () -> Unit) {
    Surface(shape = RoundedCornerShape(20.dp), color = NightCard, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("@${req.fromPseudo}", color = Color.White, style = MaterialTheme.typography.titleLarge)
                Text("veut t'ajouter", color = TextLow, style = MaterialTheme.typography.bodyMedium)
            }
            TextButton(onClick = onDecline) { Text("Refuser", color = TextLow) }
            Button(onClick = onAccept, colors = ButtonDefaults.buttonColors(containerColor = Violet)) {
                Text("Accepter")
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
