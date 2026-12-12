package com.alex.murmure.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.alex.murmure.R
import com.alex.murmure.ui.components.PrimaryButton
import com.alex.murmure.ui.components.VoiceMark
import com.alex.murmure.ui.theme.*

@Composable
fun SignInScreen(busy: Boolean, error: String?, onSignIn: () -> Unit) {
    LightSystemIcons()
    Surface(Modifier.fillMaxSize(), color = CallBackground, contentColor = OnCall) {
        Column(Modifier.safeDrawingPadding().padding(28.dp)) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                Spacer(Modifier.height(56.dp))
                VoiceMark(OnCall, Modifier.size(112.dp, 88.dp), animated = true)
                Spacer(Modifier.height(56.dp))
                Text("Murmure", style = MaterialTheme.typography.titleLarge, color = OnCallMuted)
                Spacer(Modifier.height(10.dp))
                Text("Ta bande, à portée de voix.", style = MaterialTheme.typography.displaySmall)
                Spacer(Modifier.height(16.dp))
                Text(
                    "Appuie et parle : ta voix sort aussitôt de leur téléphone.",
                    style = MaterialTheme.typography.bodyLarge, color = OnCallMuted
                )
            }
            if (error != null) {
                Text(error, style = MaterialTheme.typography.bodyMedium, color = Color(0xFFFFC9C0))
                Spacer(Modifier.height(16.dp))
            }
            PrimaryButton(
                "Continuer avec Google", onSignIn, busy = busy,
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color.White, contentColor = Color(0xFF10262A),
                    disabledContainerColor = Color.White.copy(alpha = 0.7f),
                    disabledContentColor = Color(0xFF10262A)
                ),
                icon = { Image(painterResource(R.drawable.ic_google), null, Modifier.size(20.dp)) }
            )
        }
    }
}
