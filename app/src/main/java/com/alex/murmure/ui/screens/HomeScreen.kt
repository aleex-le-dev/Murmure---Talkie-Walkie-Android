package com.alex.murmure.ui.screens

import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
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
import com.alex.murmure.data.AppUpdate
import com.alex.murmure.data.Nearby
import com.alex.murmure.data.UserProfile
import com.alex.murmure.ui.components.Avatar

enum class HomeTab(val label: String, val icon: ImageVector) {
    FRIENDS("Ma bande", Icons.Default.Group),
    CALLS("Échanges", Icons.Default.History)
}

@Composable
fun HomeScreen(
    onSignOut: () -> Unit,
    onStartCall: (UserProfile) -> Unit,
    friendsVm: FriendsViewModel = viewModel(),
    historyVm: HistoryViewModel = viewModel(),
) {
    val friends by friendsVm.friends.collectAsState()
    val requests by friendsVm.requests.collectAsState()
    val loading by friendsVm.loading.collectAsState()
    val me by friendsVm.me.collectAsState()
    val message by friendsVm.message.collectAsState()
    val calls by historyVm.items.collectAsState()
    val callsLoading by historyVm.loading.collectAsState()

    val snackbar = remember { SnackbarHostState() }
    var tab by rememberSaveable { mutableStateOf(HomeTab.FRIENDS) }
    var showSearch by rememberSaveable { mutableStateOf(false) }
    var showAccount by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<UserProfile?>(null) }
    var toRemove by remember { mutableStateOf<UserProfile?>(null) }

    // Le bandeau n'apparaît que si une version plus récente que celle installée est publiée.
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    var updateUrl by remember { mutableStateOf(AppUpdate.availableUrl()) }
    LaunchedEffect(Unit) {
        (context as ComponentActivity).lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            AppUpdate.refresh()
            updateUrl = AppUpdate.availableUrl()
        }
    }

    LaunchedEffect(message) {
        message?.let { snackbar.showSnackbar(it); friendsVm.clearMessage() }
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
        onAccount = { showAccount = true }, onSearch = { showSearch = true }, snackbar = snackbar
    ) { modifier ->
        when (tab) {
            HomeTab.FRIENDS -> FriendsContent(
                friends, requests, loading, updateAvailable = updateUrl != null,
                onUpdate = { updateUrl?.let { url -> runCatching { uriHandler.openUri(url) } } },
                onCall = onStartCall, onOpen = { selected = it },
                onAccept = friendsVm::accept, onDecline = friendsVm::decline, modifier = modifier
            )
            HomeTab.CALLS -> HistoryContent(calls, callsLoading, modifier)
        }
    }

    if (showAccount) AccountSheet(
        me, onDismiss = { showAccount = false },
        onSignOut = { showAccount = false; onSignOut() }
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
    onAccount: () -> Unit,
    onSearch: () -> Unit,
    snackbar: SnackbarHostState,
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
                                    if (item == HomeTab.FRIENDS && requestCount > 0)
                                        Badge { Text("$requestCount") }
                                }) { Icon(item.icon, null) }
                            },
                            label = { Text(item.label, style = MaterialTheme.typography.labelMedium) }
                        )
                    }
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbar) }
    ) { pad -> content(Modifier.padding(pad).fillMaxSize()) }
}
