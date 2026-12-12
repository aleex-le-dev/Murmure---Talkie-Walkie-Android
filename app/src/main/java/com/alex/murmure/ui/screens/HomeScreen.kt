package com.alex.murmure.ui.screens

import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Voicemail
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import com.alex.murmure.data.AppUpdate
import com.alex.murmure.data.Nearby
import com.alex.murmure.data.UserProfile
import com.alex.murmure.ui.components.Avatar

enum class HomeTab(val label: String, val icon: ImageVector) {
    FRIENDS("Ma bande", Icons.Default.Group),
    MESSAGES("Messages", Icons.Default.Voicemail),
    CALLS("Échanges", Icons.Default.History)
}

@Composable
fun HomeScreen(
    onSignOut: () -> Unit,
    onStartCall: (UserProfile) -> Unit,
    openMessages: Boolean = false,
    onMessagesOpened: () -> Unit = {},
    friendsVm: FriendsViewModel = viewModel(),
    historyVm: HistoryViewModel = viewModel(),
    messagesVm: MessagesViewModel = viewModel(),
) {
    val friends by friendsVm.friends.collectAsState()
    val requests by friendsVm.requests.collectAsState()
    val loading by friendsVm.loading.collectAsState()
    val me by friendsVm.me.collectAsState()
    val message by friendsVm.message.collectAsState()
    val calls by historyVm.items.collectAsState()
    val messages by messagesVm.state.collectAsState()
    val callsLoading by historyVm.loading.collectAsState()

    val snackbar = remember { SnackbarHostState() }
    var tab by rememberSaveable { mutableStateOf(HomeTab.FRIENDS) }
    var showSearch by rememberSaveable { mutableStateOf(false) }
    var showAccount by remember { mutableStateOf(false) }
    var showRename by rememberSaveable { mutableStateOf(false) }
    var selected by remember { mutableStateOf<UserProfile?>(null) }
    var toRemove by remember { mutableStateOf<UserProfile?>(null) }

    // Le bandeau n'apparaît que si une version plus récente que celle installée est publiée.
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    var updateUrl by remember { mutableStateOf<String?>(null) }
    // Change à chaque « tirer pour actualiser » : relance toutes les écoutes.
    var refreshCount by remember { mutableIntStateOf(0) }
    var refreshing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    fun refresh() {
        if (refreshing) return
        refreshing = true
        scope.launch {
            coroutineScope {
                launch { withTimeoutOrNull(8_000) { AppUpdate.refresh(force = true) } }
                launch { withTimeoutOrNull(8_000) { historyVm.load().join() } }
                launch { friendsVm.checkServer() }
                // Assez longtemps pour que le geste se voie.
                launch { delay(600) }
            }
            refreshCount++
            refreshing = false
        }
    }
    LaunchedEffect(refreshCount) {
        (context as ComponentActivity).lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            AppUpdate.watch().collect { updateUrl = it }
        }
    }

    LaunchedEffect(refreshCount) {
        (context as ComponentActivity).lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            launch { messagesVm.watch() }
            friendsVm.watch()
        }
    }

    LaunchedEffect(message) {
        message?.let { snackbar.showSnackbar(it); friendsVm.clearMessage() }
    }
    LaunchedEffect(messages.error) {
        messages.error?.let { snackbar.showSnackbar(it); messagesVm.clearError() }
    }
    LaunchedEffect(openMessages) {
        if (openMessages) { showSearch = false; tab = HomeTab.MESSAGES; onMessagesOpened() }
    }
    LaunchedEffect(tab) { if (tab == HomeTab.CALLS) historyVm.load() }
    BackHandler(tab != HomeTab.FRIENDS) { tab = HomeTab.FRIENDS }

    if (showSearch) {
        val sent by friendsVm.sent.collectAsState()
        val found by remember { Nearby.discover(context) }.collectAsState(emptyList())
        SearchScreen(
            nearby = found.filterNot { it.equals(me?.pseudo, ignoreCase = true) },
            friends = friends.map { it.pseudo.lowercase() }.toSet(), sent = sent,
            snackbar = snackbar, onInvite = friendsVm::addFriend, onBack = { showSearch = false }
        )
        return
    }

    HomeScaffold(
        tab = tab, onTab = { tab = it }, me = me, requestCount = requests.size,
        unreadCount = messages.unread, refreshing = refreshing, onRefresh = ::refresh,
        onUpdate = updateUrl?.let { url -> { runCatching { uriHandler.openUri(url) } } },
        onAccount = { showAccount = true }, onSearch = { showSearch = true }, snackbar = snackbar
    ) { modifier ->
        when (tab) {
            HomeTab.FRIENDS -> FriendsContent(
                friends, requests, loading,
                onCall = onStartCall, onOpen = { selected = it },
                onAccept = friendsVm::accept, onDecline = friendsVm::decline, modifier = modifier
            )
            HomeTab.MESSAGES -> {
                LaunchedEffect(messages.items) { messagesVm.onShown(messages.items) }
                DisposableEffect(Unit) { onDispose { messagesVm.stop() } }
                MessagesContent(
                    messages, onToggle = messagesVm::toggle, onDelete = messagesVm::delete,
                    onTranscribe = { messagesVm.transcribe(it, install = true) },
                    onReply = { message ->
                        messagesVm.stop()
                        messagesVm.markRead(message)
                        friends.firstOrNull { it.uid == message.from }?.let(onStartCall)
                            ?: friendsVm.notify("@${message.fromPseudo} ne fait plus partie de ta bande")
                    },
                    modifier = modifier
                )
            }
            HomeTab.CALLS -> HistoryContent(calls, callsLoading, modifier)
        }
    }

    if (showAccount) AccountSheet(
        me, onDismiss = { showAccount = false },
        onRename = { showAccount = false; showRename = true },
        onSignOut = { showAccount = false; onSignOut() }
    )
    val myPseudo = me?.pseudo
    if (showRename && myPseudo != null) RenameDialog(
        // Le pseudo affiché change dès l'enregistrement : le formulaire garde celui d'ouverture.
        current = remember { myPseudo }, onDismiss = { showRename = false },
        onRename = { pseudo, onDone ->
            friendsVm.rename(pseudo) { error ->
                onDone(error)
                if (error == null) {
                    showRename = false
                    // Le Wi-Fi annonce encore l'ancien nom.
                    Nearby.stopAnnouncing(context)
                    Nearby.announce(context)
                }
            }
        }
    )
    selected?.let { friend ->
        FriendSheet(
            friend, onDismiss = { selected = null },
            onCall = { selected = null; onStartCall(friend) },
            onRemove = { selected = null; toRemove = friend }
        )
    }
    toRemove?.let { friend ->
        AlertDialog(
            onDismissRequest = { toRemove = null },
            title = { Text("Retirer ${friend.pseudo} ?") },
            text = { Text("Vous ne pourrez plus vous parler. Il faudra refaire une invitation.") },
            confirmButton = {
                TextButton(
                    onClick = { friendsVm.removeFriend(friend); toRemove = null },
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.error)
                ) { Text("Retirer") }
            },
            dismissButton = { TextButton(onClick = { toRemove = null }) { Text("Annuler") } }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScaffold(
    tab: HomeTab,
    onTab: (HomeTab) -> Unit,
    me: UserProfile?,
    requestCount: Int,
    unreadCount: Int,
    refreshing: Boolean,
    onRefresh: () -> Unit,
    onAccount: () -> Unit,
    onSearch: () -> Unit,
    snackbar: SnackbarHostState,
    /** Null s'il n'y a pas de mise à jour. */
    onUpdate: (() -> Unit)?,
    content: @Composable (Modifier) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Scaffold(
        containerColor = colors.background,
        topBar = {
            TopAppBar(
                title = { Text(tab.label, style = MaterialTheme.typography.headlineMedium) },
                actions = {
                    if (tab == HomeTab.FRIENDS) IconButton(onClick = onSearch) {
                        Icon(Icons.Default.Search, "Rechercher")
                    }
                    Spacer(Modifier.width(4.dp))
                    IconButton(
                        onClick = onAccount,
                        modifier = Modifier.padding(end = 8.dp)
                            .semantics { contentDescription = "Mon compte" }
                    ) { Avatar(me?.pseudo.orEmpty(), photoUrl = me?.photoUrl.orEmpty(), size = 34.dp) }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = colors.background, scrolledContainerColor = colors.background)
            )
        },
        bottomBar = {
            Column {
                HorizontalDivider(color = colors.outlineVariant)
                NavigationBar(containerColor = colors.surface, tonalElevation = 0.dp) {
                    HomeTab.entries.forEach { item ->
                        NavigationBarItem(
                            selected = tab == item, onClick = { onTab(item) },
                            icon = {
                                BadgedBox(badge = {
                                    val count = when (item) {
                                        HomeTab.FRIENDS -> requestCount
                                        HomeTab.MESSAGES -> unreadCount
                                        HomeTab.CALLS -> 0
                                    }
                                    if (count > 0) Badge { Text("$count") }
                                }) { Icon(item.icon, null) }
                            },
                            label = { Text(item.label, style = MaterialTheme.typography.labelMedium) }
                        )
                    }
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbar) }
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            if (onUpdate != null) Box(Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp)) {
                UpdateBanner(onUpdate)
            }
            PullToRefreshBox(refreshing, onRefresh, Modifier.weight(1f).fillMaxWidth()) {
                content(Modifier.fillMaxSize())
            }
        }
    }
}
