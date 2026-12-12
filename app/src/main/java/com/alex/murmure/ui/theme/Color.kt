package com.alex.murmure.ui.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

// Palette « Murmure » : bleu pétrole et gris brume, en clair et en sombre.

internal val LightColors = lightColorScheme(
    primary = Color(0xFF0E5A62),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD5E8EA),
    onPrimaryContainer = Color(0xFF08393F),
    secondaryContainer = Color(0xFFD5E8EA),
    onSecondaryContainer = Color(0xFF08393F),
    background = Color(0xFFF3F6F6),
    onBackground = Color(0xFF10262A),
    surface = Color.White,
    onSurface = Color(0xFF10262A),
    surfaceVariant = Color(0xFFE6EDEE),
    onSurfaceVariant = Color(0xFF51666A),
    surfaceContainerLow = Color.White,
    surfaceContainer = Color.White,
    surfaceContainerHigh = Color.White,
    outline = Color(0xFF8CA0A3),
    outlineVariant = Color(0xFFDCE5E6),
    error = Color(0xFFBA3426),
    onError = Color.White,
)

internal val DarkColors = darkColorScheme(
    primary = Color(0xFF86CFD6),
    onPrimary = Color(0xFF06343A),
    primaryContainer = Color(0xFF1B4248),
    onPrimaryContainer = Color(0xFFCDEBEE),
    secondaryContainer = Color(0xFF1B4248),
    onSecondaryContainer = Color(0xFFCDEBEE),
    background = Color(0xFF0C1719),
    onBackground = Color(0xFFE6EFF0),
    surface = Color(0xFF142427),
    onSurface = Color(0xFFE6EFF0),
    surfaceVariant = Color(0xFF1E3236),
    onSurfaceVariant = Color(0xFFA2B5B8),
    surfaceContainerLow = Color(0xFF142427),
    surfaceContainer = Color(0xFF142427),
    surfaceContainerHigh = Color(0xFF1A2D31),
    outline = Color(0xFF6A8084),
    outlineVariant = Color(0xFF24393D),
    error = Color(0xFFFF9D8F),
    onError = Color(0xFF4F0F07),
)

/** Couleurs de sens absentes de Material. */
@Immutable
data class SignalColors(val online: Color, val notice: Color, val onNotice: Color)

internal val LightSignals = SignalColors(
    online = Color(0xFF1B7F4B), notice = Color(0xFFFBE8C4), onNotice = Color(0xFF523600))
internal val DarkSignals = SignalColors(
    online = Color(0xFF5CCB93), notice = Color(0xFF453310), onNotice = Color(0xFFFBE3B5))

val LocalSignals = staticCompositionLocalOf { LightSignals }

// Connexion et appel : même fond pétrole dans les deux thèmes.
val CallBackground = Color(0xFF0A444B)
val OnCall = Color.White
val OnCallMuted = Color(0xFFB9D6D9)
val AnswerGreen = Color(0xFF1F9D5C)
val HangUpRed = Color(0xFFD3402E)

/** Teintes des avatars sans photo, assez foncées pour une initiale blanche. */
val AvatarTints = listOf(
    Color(0xFF2F6F8F), Color(0xFF8A5A2B), Color(0xFF5B6BA8),
    Color(0xFF3F7D5A), Color(0xFF99506A), Color(0xFF6A6F3A),
)
