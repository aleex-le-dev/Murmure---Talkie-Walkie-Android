package com.alex.murmure.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.alex.murmure.ui.components.PrimaryButton
import com.alex.murmure.ui.components.VoiceMark

@Composable
fun PseudoScreen(busy: Boolean, error: String?, onValidate: (String) -> Unit) {
    var pseudo by rememberSaveable { mutableStateOf("") }
    val canSubmit = !busy && pseudo.isNotBlank()

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.safeDrawingPadding().padding(28.dp)) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                VoiceMark(MaterialTheme.colorScheme.primary, Modifier.size(44.dp, 36.dp))
                Spacer(Modifier.height(40.dp))
                Text("Choisis ton pseudo", style = MaterialTheme.typography.headlineLarge)
                Spacer(Modifier.height(10.dp))
                Text(
                    "C'est ton nom sur les ondes. Ta bande s'en servira pour te trouver.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(32.dp))
                OutlinedTextField(
                    value = pseudo,
                    onValueChange = { if (it.length <= 20) pseudo = it },
                    label = { Text("Pseudo") },
                    prefix = { Text("@") },
                    singleLine = true,
                    isError = error != null,
                    supportingText = {
                        Row {
                            Text(error ?: "Lettres, chiffres, _ et .", Modifier.weight(1f))
                            Text("${pseudo.length}/20")
                        }
                    },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { if (canSubmit) onValidate(pseudo) }),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            PrimaryButton("Continuer", { onValidate(pseudo) }, enabled = canSubmit, busy = busy)
        }
    }
}
