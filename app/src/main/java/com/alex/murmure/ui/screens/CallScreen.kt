package com.alex.murmure.ui.screens

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.alex.murmure.call.CallPhase
import com.alex.murmure.call.CallUiState
import com.alex.murmure.ui.components.Avatar
import com.alex.murmure.ui.components.VoiceMark
import com.alex.murmure.ui.theme.*
import kotlinx.coroutines.delay

@Composable
fun CallScreen(
    state: CallUiState,
    onHangUp: () -> Unit,
    onAccept: () -> Unit,
    onDecline: () -> Unit,
) {
    LightSystemIcons()
    // Surface et non Box : elle bloque les touches vers l'écran du dessous.
    Surface(Modifier.fillMaxSize(), color = CallBackground, contentColor = OnCall) {
        Column(
            Modifier.safeDrawingPadding().padding(horizontal = 28.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                val waiting = !state.linked &&
                    (state.phase == CallPhase.INCOMING || state.phase == CallPhase.DIALING)
                if (waiting) Ripples(Modifier.fillMaxSize())
                Avatar(state.peerPseudo, size = 136.dp)
            }
            Text(
                state.peerPseudo, style = MaterialTheme.typography.headlineLarge,
                textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(8.dp))
            Text(phaseLabel(state), color = OnCallMuted, style = MaterialTheme.typography.bodyLarge)
            Box(Modifier.height(112.dp), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    if (state.linked)
                        VoiceMark(OnCallMuted, Modifier.size(64.dp, 48.dp), animated = true)
                    val waiting = state.phase == CallPhase.DIALING || state.phase == CallPhase.CONNECTING ||
                        state.phase == CallPhase.LISTENING
                    if (state.amCaller && !state.answered && waiting) Text(
                        "Sans réponse, ${state.peerPseudo} recevra ce que tu dis en message.",
                        Modifier.padding(top = 10.dp), color = OnCallMuted, textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
            // Hauteur réservée : rien ne saute quand les boutons changent.
            Row(
                Modifier.fillMaxWidth().heightIn(min = 124.dp),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                when (state.phase) {
                    CallPhase.INCOMING -> {
                        CallButton(Icons.Default.Close, "Couper", HangUpRed, onDecline)
                        CallButton(Icons.Default.Mic, "Répondre", AnswerGreen, onAccept)
                    }
                    CallPhase.ENDED, CallPhase.IDLE -> {}
                    else -> CallButton(Icons.Default.Close, "Terminer", HangUpRed, onHangUp)
                }
            }
        }
    }
}

/** Ondes qui partent de l'avatar tant que la voix ne passe pas. */
@Composable
private fun Ripples(modifier: Modifier) {
    val progress by rememberInfiniteTransition(label = "ondes").animateFloat(
        0f, 1f, infiniteRepeatable(tween(3600, easing = LinearEasing)), label = "progression"
    )
    Canvas(modifier) {
        val start = 68.dp.toPx()
        val travel = 110.dp.toPx()
        repeat(3) { i ->
            val p = (progress + i / 3f) % 1f
            drawCircle(
                OnCall.copy(alpha = 0.35f * (1f - p)), radius = start + travel * p,
                style = Stroke(2.dp.toPx())
            )
        }
    }
}

@Composable
private fun CallButton(icon: ImageVector, label: String, color: Color, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        FilledIconButton(
            onClick = onClick, modifier = Modifier.size(84.dp),
            colors = IconButtonDefaults.filledIconButtonColors(
                containerColor = color, contentColor = Color.White)
        ) { Icon(icon, label, Modifier.size(36.dp)) }
        Spacer(Modifier.height(10.dp))
        Text(label, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun phaseLabel(s: CallUiState): String = when (s.phase) {
    CallPhase.DIALING -> "Recherche du signal…"
    CallPhase.INCOMING -> if (s.linked) "te parle, tu n'es pas entendu" else "cherche à te parler"
    CallPhase.CONNECTING -> "Ouverture du canal…"
    CallPhase.LISTENING -> "On t'entend, tu peux parler"
    CallPhase.CONNECTED -> elapsed(s.connectedAtMs)
    CallPhase.ENDED -> if (s.messageLeft) "Message laissé" else "Échange terminé"
    CallPhase.IDLE -> ""
}

@Composable
private fun elapsed(sinceMs: Long): String {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(sinceMs) {
        while (true) {
            now = System.currentTimeMillis()
            delay(500)
        }
    }
    val seconds = ((now - sinceMs) / 1000).coerceAtLeast(0)
    return "%02d:%02d".format(seconds / 60, seconds % 60)
}
