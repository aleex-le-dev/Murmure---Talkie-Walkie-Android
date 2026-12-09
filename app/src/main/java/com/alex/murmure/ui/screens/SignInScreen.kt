package com.alex.murmure.ui.screens

import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.alex.murmure.ui.theme.Rose
import com.alex.murmure.ui.theme.Violet
import com.alex.murmure.ui.theme.VioletLight

@Composable
fun SignInScreen(
    busy: Boolean,
    error: String?,
    onSignIn: () -> Unit,
) {
    // Petite animation de « respiration » du logo.
    val infinite = rememberInfiniteTransition(label = "pulse")
    val scale by infinite.animateFloat(
        initialValue = 0.96f, targetValue = 1.04f,
        animationSpec = infiniteRepeatable(tween(1600), RepeatMode.Reverse),
        label = "scale"
    )

    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFF1A1630), Color(0xFF0E0B1A)))),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(32.dp)
        ) {
            Box(
                Modifier
                    .size(120.dp)
                    .scale(scale)
                    .background(
                        Brush.linearGradient(listOf(Violet, Rose)),
                        CircleShape
                    ),
                contentAlignment = Alignment.Center
            ) {
                Text("💬", style = MaterialTheme.typography.displaySmall)
            }
            Spacer(Modifier.height(28.dp))
            Text(
                "Murmure",
                style = MaterialTheme.typography.displaySmall,
                color = Color.White
            )
            Spacer(Modifier.height(8.dp))
            Text(
                "Parlez, où que vous soyez.\nUn appui, votre voix arrive.",
                style = MaterialTheme.typography.bodyLarge,
                color = VioletLight,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(48.dp))

            Button(
                onClick = onSignIn,
                enabled = !busy,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
            ) {
                if (busy) {
                    CircularProgressIndicator(
                        Modifier.size(22.dp), color = Color.White, strokeWidth = 2.dp
                    )
                } else {
                    Text("Continuer avec Google", fontWeight = FontWeight.SemiBold)
                }
            }

            if (error != null) {
                Spacer(Modifier.height(16.dp))
                Text(error, color = Rose, textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}
