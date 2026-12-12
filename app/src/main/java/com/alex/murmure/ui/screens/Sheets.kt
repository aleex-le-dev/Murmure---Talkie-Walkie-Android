package com.alex.murmure.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PersonRemove
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.alex.murmure.BuildConfig
import com.alex.murmure.data.Nearby
import com.alex.murmure.data.UserProfile
import com.alex.murmure.ui.components.Avatar
import com.alex.murmure.ui.components.PrimaryButton
import com.alex.murmure.ui.theme.ThemeMode
import com.alex.murmure.ui.theme.ThemeSetting

// Panneaux qui montent du bas de l'écran.

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Sheet(onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
            content = content
        )
    }
}

@Composable
private fun SheetHeader(pseudo: String, photoUrl: String, subtitle: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Avatar(pseudo, photoUrl = photoUrl, size = 64.dp)
        Spacer(Modifier.width(16.dp))
        Column {
            Text("@$pseudo", style = MaterialTheme.typography.headlineSmall)
            Text(subtitle, style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    Spacer(Modifier.height(24.dp))
}

@Composable
private fun DangerAction(text: String, icon: ImageVector, onClick: () -> Unit) = TextButton(
    onClick, Modifier.fillMaxWidth().heightIn(min = 54.dp), shape = RoundedCornerShape(14.dp),
    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
) {
    Icon(icon, null, Modifier.size(20.dp))
    Spacer(Modifier.width(12.dp))
    Text(text, style = MaterialTheme.typography.labelLarge)
}

@Composable
fun FriendSheet(
    friend: UserProfile, onDismiss: () -> Unit, onCall: () -> Unit, onRemove: () -> Unit,
) = Sheet(onDismiss) {
    SheetHeader(friend.pseudo, friend.photoUrl, presenceLabel(friend))
    PrimaryButton("Parler", onCall, icon = { Icon(Icons.Default.Mic, null, Modifier.size(20.dp)) })
    Spacer(Modifier.height(8.dp))
    DangerAction("Retirer de ma bande", Icons.Default.PersonRemove, onRemove)
}

@Composable
fun AccountSheet(
    me: UserProfile?, onDismiss: () -> Unit, onRename: () -> Unit, onSignOut: () -> Unit,
) = Sheet(onDismiss) {
    if (me != null) SheetHeader(me.pseudo, me.photoUrl, "Ton nom sur les ondes. Donne-le pour qu'on t'invite.")
    OutlinedButton(
        onRename, Modifier.fillMaxWidth().heightIn(min = 50.dp), enabled = me != null,
        shape = RoundedCornerShape(14.dp)
    ) {
        Icon(Icons.Default.Edit, null, Modifier.size(18.dp))
        Spacer(Modifier.width(10.dp))
        Text("Changer de pseudo", style = MaterialTheme.typography.labelLarge)
    }
    Spacer(Modifier.height(24.dp))
    ThemePicker()
    Spacer(Modifier.height(20.dp))
    VisibilitySwitch()
    Spacer(Modifier.height(16.dp))
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    Spacer(Modifier.height(8.dp))
    DangerAction("Se déconnecter", Icons.AutoMirrored.Filled.Logout, onSignOut)
    Text(
        "Murmure ${BuildConfig.VERSION_NAME}", Modifier.align(Alignment.CenterHorizontally),
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

/** [onRename] rappelle avec un message d'erreur, ou null si le changement est fait. */
@Composable
fun RenameDialog(
    current: String, onDismiss: () -> Unit, onRename: (String, (String?) -> Unit) -> Unit,
) {
    var pseudo by rememberSaveable { mutableStateOf(current) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val canSubmit = !busy && pseudo.isNotBlank() && pseudo.trim() != current
    fun submit() {
        if (!canSubmit) return
        busy = true
        error = null
        onRename(pseudo) { busy = false; error = it }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Changer de pseudo") },
        text = {
            Column {
                Text("Ta bande verra ton nouveau nom tout de suite.")
                Spacer(Modifier.height(16.dp))
                PseudoField(pseudo, { pseudo = it; error = null }, error, ::submit)
            }
        },
        confirmButton = {
            TextButton(::submit, enabled = canSubmit) { Text(if (busy) "Un instant…" else "Enregistrer") }
        },
        dismissButton = { TextButton(onDismiss) { Text("Annuler") } }
    )
}

@Composable
private fun VisibilitySwitch() {
    val context = LocalContext.current
    Row(
        Modifier.fillMaxWidth().toggleable(
            Nearby.visible, role = Role.Switch, onValueChange = { Nearby.setVisible(context, it) }
        ).padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text("Visible sur le Wi-Fi", style = MaterialTheme.typography.titleMedium)
            Text("Les personnes sur le même réseau voient ton pseudo.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(16.dp))
        Switch(Nearby.visible, onCheckedChange = null)
    }
}

@Composable
private fun ThemePicker() {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    Text("Apparence", style = MaterialTheme.typography.titleMedium)
    Spacer(Modifier.height(10.dp))
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        ThemeMode.entries.forEachIndexed { i, mode ->
            SegmentedButton(
                selected = ThemeSetting.mode == mode,
                onClick = { ThemeSetting.set(context, mode) },
                shape = SegmentedButtonDefaults.itemShape(i, ThemeMode.entries.size, RoundedCornerShape(14.dp)),
                colors = SegmentedButtonDefaults.colors(
                    activeContainerColor = colors.primary, activeContentColor = colors.onPrimary,
                    activeBorderColor = colors.outline, inactiveContainerColor = colors.surface
                ),
                icon = {},
                label = { Text(mode.label, style = MaterialTheme.typography.labelLarge, maxLines = 1) }
            )
        }
    }
}
