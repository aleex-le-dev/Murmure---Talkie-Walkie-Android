package com.alex.murmure.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.alex.murmure.call.CallPhase
import com.alex.murmure.call.CallUiState
import com.alex.murmure.ui.theme.*

@Composable
fun CallScreen(
    state: CallUiState,
    onTalkStart: () -> Unit,
    onTalkStop: () -> Unit,
    onHangUp: () -> Unit,
    onAccept: () -> Unit,
    onDecline: () -> Unit,
) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(NightSurface, NightBg))),
        contentAlignment = Alignment.Center
    ) {
        Column(
            Modifier.fillMaxSize().padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(Modifier.height(64.dp))
            // Avatar initiale
            Box(
                Modifier.size(96.dp)
                    .background(Brush.linearGradient(listOf(Violet, Rose)), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Text(state.peerPseudo.take(1).uppercase(),
                    style = MaterialTheme.typography.displaySmall, color = Color.White)
            }
            Spacer(Modifier.height(16.dp))
            Text("@${state.peerPseudo}", color = Color.White,
                style = MaterialTheme.typography.headlineMedium)
            Spacer(Modifier.height(8.dp))
            Text(phaseLabel(state), color = VioletLight,
                style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)

            Spacer(Modifier.weight(1f))

            when (state.phase) {
                CallPhase.INCOMING -> IncomingControls(onAccept, onDecline)
                CallPhase.ENDED -> Text("Terminé", color = TextLow)
                else -> {
                    PushToTalkButton(
                        enabled = state.phase == CallPhase.CONNECTED,
                        talking = state.isTalking,
                        onStart = onTalkStart, onStop = onTalkStop
                    )
                    Spacer(Modifier.height(32.dp))
                    FilledIconButton(
                        onClick = onHangUp,
                        modifier = Modifier.size(64.dp),
                        colors = IconButtonDefaults.filledIconButtonColors(containerColor = Rose)
                    ) { Icon(Icons.Default.CallEnd, "Raccrocher", tint = Color.White) }
                }
            }
            Spacer(Modifier.height(32.dp))
        }
    }
}

@Composable
private fun PushToTalkButton(
    enabled: Boolean,
    talking: Boolean,
    onStart: () -> Unit,
    onStop: () -> Unit,
) {
    val pulse = rememberInfiniteTransition(label = "ptt")
    val ring by pulse.animateFloat(
        0.9f, 1.15f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "ring"
    )
    val scale = if (talking) ring else 1f
    val color by animateColorAsState(if (talking) Online else Violet, label = "c")

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier
                .size(170.dp)
                .scale(scale)
                .background(
                    Brush.radialGradient(
                        listOf(color, color.copy(alpha = 0.6f))
                    ), CircleShape
                )
                .then(
                    if (enabled) Modifier.pointerInput(Unit) {
                        detectTapGestures(onPress = {
                            onStart()
                            tryAwaitRelease()
                            onStop()
                        })
                    } else Modifier
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Default.Mic, null, tint = Color.White, modifier = Modifier.size(64.dp))
        }
        Spacer(Modifier.height(16.dp))
        Text(
            when {
                !enabled -> "Connexion…"
                talking -> "Parle, elle t'entend 🎙️"
                else -> "Maintiens pour parler"
            },
            color = if (talking) Online else TextLow,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun IncomingControls(onAccept: () -> Unit, onDecline: () -> Unit) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceEvenly
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            FilledIconButton(onClick = onDecline, modifier = Modifier.size(68.dp),
                colors = IconButtonDefaults.filledIconButtonColors(containerColor = Rose)) {
                Icon(Icons.Default.CallEnd, "Refuser", tint = Color.White)
            }
            Spacer(Modifier.height(8.dp)); Text("Refuser", color = TextLow)
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            FilledIconButton(onClick = onAccept, modifier = Modifier.size(68.dp),
                colors = IconButtonDefaults.filledIconButtonColors(containerColor = Online)) {
                Icon(Icons.Default.Mic, "Répondre", tint = Color.White)
            }
            Spacer(Modifier.height(8.dp)); Text("Répondre", color = TextLow)
        }
    }
}

private fun phaseLabel(s: CallUiState): String = when (s.phase) {
    CallPhase.DIALING -> "Appel en cours…"
    CallPhase.INCOMING -> "veut te parler"
    CallPhase.CONNECTING -> "Connexion…"
    CallPhase.CONNECTED -> "En ligne"
    CallPhase.ENDED -> "Appel terminé"
    CallPhase.IDLE -> ""
}
