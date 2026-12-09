package com.alex.murmure.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

private val MurmureColors = darkColorScheme(
    primary = Violet,
    onPrimary = TextHigh,
    secondary = Rose,
    background = NightBg,
    onBackground = TextHigh,
    surface = NightSurface,
    onSurface = TextHigh,
    surfaceVariant = NightCard,
    onSurfaceVariant = TextLow,
)

@Composable
fun MurmureTheme(content: @Composable () -> Unit) {
    val view = LocalView.current
    if (!view.isInEditMode) {
        val window = (view.context as Activity).window
        window.statusBarColor = NightBg.toArgb()
        WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = false
    }
    MaterialTheme(
        colorScheme = MurmureColors,
        typography = MurmureTypography,
        content = content
    )
}
