package com.alex.murmure.ui.theme

import android.app.Activity
import android.view.View
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

@Composable
fun MurmureTheme(dark: Boolean = ThemeSetting.isDark(), content: @Composable () -> Unit) {
    // Le thème choisi peut différer de celui du téléphone : les icônes système suivent l'app.
    val view = LocalView.current
    DisposableEffect(view, dark) {
        setSystemIcons(view, onDark = dark)
        onDispose {}
    }
    CompositionLocalProvider(LocalSignals provides if (dark) DarkSignals else LightSignals) {
        MaterialTheme(
            colorScheme = if (dark) DarkColors else LightColors,
            typography = MurmureTypography,
            content = content
        )
    }
}

/** Icônes système claires tant qu'un écran au fond pétrole est affiché. */
@Composable
fun LightSystemIcons() {
    val view = LocalView.current
    val dark = ThemeSetting.isDark()
    DisposableEffect(view, dark) {
        setSystemIcons(view, onDark = true)
        onDispose { setSystemIcons(view, onDark = dark) }
    }
}

private fun setSystemIcons(view: View, onDark: Boolean) {
    val window = (view.context as? Activity)?.window ?: return
    WindowCompat.getInsetsController(window, view).apply {
        isAppearanceLightStatusBars = !onDark
        isAppearanceLightNavigationBars = !onDark
    }
}
