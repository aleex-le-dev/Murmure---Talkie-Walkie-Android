package com.alex.murmure.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.alex.murmure.data.FriendRequest
import com.alex.murmure.data.UserProfile
import com.alex.murmure.ui.components.*
import com.alex.murmure.ui.theme.LocalSignals
import kotlinx.coroutines.delay

@Composable
fun FriendsContent(
    friends: List<UserProfile>,
    requests: List<FriendRequest>,
    loading: Boolean,
    onCall: (UserProfile) -> Unit,
    onOpen: (UserProfile) -> Unit,
    onAccept: (FriendRequest) -> Unit,
    onDecline: (FriendRequest) -> Unit,
    modifier: Modifier = Modifier,
) {
    // Quelqu'un qui disparaît n'envoie rien : c'est le temps qui passe qui le met hors ligne.
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(friends) {
        while (true) {
            now = System.currentTimeMillis()
            delay(30_000)
        }
    }
    val sorted = remember(friends, now) {
        friends.sortedWith(compareByDescending<UserProfile> { it.isReallyOnline(now) }
            .thenBy { it.pseudo.lowercase() })
    }
    LazyColumn(
        modifier,
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp)
    ) {
        if (friends.isEmpty() && requests.isEmpty()) item(key = "vide") {
            Box(Modifier.fillParentMaxHeight(0.75f).fillMaxWidth(), Alignment.Center) {
                if (loading) CircularProgressIndicator()
                else EmptyState(
                    "Forme ta bande",
                    "Touche la loupe pour trouver quelqu'un. Vous pourrez vous parler dès l'invitation acceptée."
                )
            }
        }
        if (requests.isNotEmpty()) {
            item(key = "titre-demandes") { SectionTitle("Invitations") }
            items(requests, key = { "demande-" + it.from }) { req ->
                RequestCard(req, { onAccept(req) }, { onDecline(req) }, Modifier.padding(bottom = 8.dp))
            }
            if (sorted.isNotEmpty()) item(key = "titre-proches") { SectionTitle("Ma bande") }
        }
        itemsIndexed(sorted, key = { _, friend -> friend.uid }) { i, friend ->
            FriendRow(
                friend, now, groupShape(i, sorted.size), divider = i < sorted.lastIndex,
                onCall = { onCall(friend) }, onOpen = { onOpen(friend) }
            )
        }
    }
}

/** Lignes réunies dans un même bloc : seuls les coins extérieurs sont arrondis. */
internal fun groupShape(index: Int, count: Int): Shape {
    val top = if (index == 0) 18.dp else 0.dp
    val bottom = if (index == count - 1) 18.dp else 0.dp
    return RoundedCornerShape(top, top, bottom, bottom)
}

@Composable
internal fun UpdateBanner(onUpdate: () -> Unit) {
    val signals = LocalSignals.current
    Surface(
        onClick = onUpdate, color = signals.notice, contentColor = signals.onNotice,
        shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.SystemUpdate, null)
            Spacer(Modifier.width(14.dp))
            Text("Nouvelle version disponible", Modifier.weight(1f),
                style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.width(12.dp))
            Text("Installer", style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
private fun FriendRow(
    friend: UserProfile, now: Long, shape: Shape, divider: Boolean, onCall: () -> Unit, onOpen: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val online = friend.isReallyOnline(now)
    Surface(shape = shape, color = colors.surface, modifier = Modifier.fillMaxWidth()) {
        Column {
            Row(
                Modifier.clickable(onClickLabel = "Voir les options", onClick = onOpen)
                    .padding(start = 14.dp, end = 12.dp, top = 12.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Avatar(friend.pseudo, photoUrl = friend.photoUrl, online = online)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(friend.pseudo, style = MaterialTheme.typography.titleMedium,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        presenceLabel(friend, now), style = MaterialTheme.typography.bodyMedium,
                        color = if (online) LocalSignals.current.online else colors.onSurfaceVariant
                    )
                }
                FilledIconButton(onClick = onCall, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Default.Mic, "Parler à ${friend.pseudo}", Modifier.size(22.dp))
                }
            }
            if (divider) HorizontalDivider(Modifier.padding(start = 76.dp), color = colors.outlineVariant)
        }
    }
}

internal fun presenceLabel(friend: UserProfile, now: Long = System.currentTimeMillis()): String {
    if (friend.isReallyOnline(now)) return "En ligne"
    val seen = friend.lastSeen?.toDate()?.time ?: return "Hors ligne"
    val minutes = (now - seen) / 60_000
    return when {
        minutes < 1 -> "Vu à l'instant"
        minutes < 60 -> "Vu il y a $minutes min"
        minutes < 24 * 60 -> "Vu il y a ${minutes / 60} h"
        minutes < 48 * 60 -> "Vu il y a 1 jour"
        else -> "Vu il y a ${minutes / (24 * 60)} jours"
    }
}

@Composable
private fun RequestCard(
    req: FriendRequest, onAccept: () -> Unit, onDecline: () -> Unit, modifier: Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Surface(modifier.fillMaxWidth(), RoundedCornerShape(18.dp), colors.surface) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Avatar(req.fromPseudo)
                Spacer(Modifier.width(14.dp))
                Column {
                    Text(req.fromPseudo, style = MaterialTheme.typography.titleMedium)
                    Text("Veut rejoindre ta bande", style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant)
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                val shape = RoundedCornerShape(12.dp)
                Button(
                    onDecline, Modifier.weight(1f), shape = shape,
                    colors = ButtonDefaults.buttonColors(colors.surfaceVariant, colors.onSurface)
                ) { Text("Refuser") }
                Button(onAccept, Modifier.weight(1f), shape = shape) { Text("Accepter") }
            }
        }
    }
}
