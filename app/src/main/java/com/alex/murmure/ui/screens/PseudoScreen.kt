package com.alex.murmure.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.alex.murmure.ui.theme.NightBg
import com.alex.murmure.ui.theme.Rose
import com.alex.murmure.ui.theme.VioletLight

@Composable
fun PseudoScreen(
    busy: Boolean,
    error: String?,
    onValidate: (String) -> Unit,
) {
    var pseudo by remember { mutableStateOf("") }

    Column(
        Modifier
            .fillMaxSize()
            .background(NightBg)
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text("Choisis ton pseudo",
            style = MaterialTheme.typography.headlineMedium, color = Color.White)
        Spacer(Modifier.height(8.dp))
        Text("C'est le nom que tes proches utiliseront pour t'ajouter.",
            style = MaterialTheme.typography.bodyMedium, color = VioletLight,
            textAlign = TextAlign.Center)
        Spacer(Modifier.height(32.dp))

        OutlinedTextField(
            value = pseudo,
            onValueChange = { if (it.length <= 20) pseudo = it },
            label = { Text("Pseudo") },
            singleLine = true,
            prefix = { Text("@", color = VioletLight) },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        )
        Text("${pseudo.length}/20", color = VioletLight,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.align(Alignment.End).padding(top = 4.dp, end = 4.dp))

        if (error != null) {
            Spacer(Modifier.height(12.dp))
            Text(error, color = Rose, style = MaterialTheme.typography.bodyMedium)
        }

        Spacer(Modifier.height(28.dp))
        Button(
            onClick = { onValidate(pseudo) },
            enabled = !busy && pseudo.isNotBlank(),
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth().height(56.dp)
        ) {
            if (busy) CircularProgressIndicator(Modifier.size(22.dp),
                color = Color.White, strokeWidth = 2.dp)
            else Text("C'est parti")
        }
    }
}
