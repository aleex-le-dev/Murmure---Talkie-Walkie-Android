package com.alex.murmure.ui.theme

import android.content.Context
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

enum class ThemeMode(val label: String) { SYSTEM("Système"), LIGHT("Clair"), DARK("Sombre") }

/** Thème choisi dans les paramètres, gardé sur le téléphone. */
object ThemeSetting {
    private const val KEY = "theme"

    var mode by mutableStateOf(ThemeMode.SYSTEM)
        private set

    private fun prefs(context: Context) =
        context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    /** À appeler avant le premier affichage, pour ne pas voir passer l'autre thème. */
    fun load(context: Context) {
        val saved = prefs(context).getString(KEY, null)
        mode = ThemeMode.entries.firstOrNull { it.name == saved } ?: ThemeMode.SYSTEM
    }

    fun set(context: Context, value: ThemeMode) {
        mode = value
        prefs(context).edit().putString(KEY, value.name).apply()
    }

    @Composable
    fun isDark(): Boolean = when (mode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
}
