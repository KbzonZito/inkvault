package dev.martinvergara.pizarra.settings

import android.content.Context
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

enum class ThemeMode { System, Light, Dark }

/** Hand that holds the pen. The tool buttons go on the other side, near the free hand. */
enum class Hand { Right, Left }

/** Accent colors offered when wallpaper colors are off (or not available before Android 12). */
enum class Accent(val seed: Color) {
    Ink(Color(0xFF2E3192)),
    Teal(Color(0xFF00897B)),
    Crimson(Color(0xFFC62828)),
    Amber(Color(0xFFF9A825)),
    Violet(Color(0xFF7E57C2)),
    Graphite(Color(0xFF546E7A)),
}

data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.System,
    val dynamicColor: Boolean = true,
    val accent: Accent = Accent.Ink,
    val hand: Hand = Hand.Right,
    val haptics: Boolean = true,
)

val LocalAppSettings = staticCompositionLocalOf { AppSettings() }

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

class SettingsRepository(private val context: Context) {
    private object Keys {
        val theme = stringPreferencesKey("theme")
        val dynamicColor = booleanPreferencesKey("dynamic_color")
        val accent = stringPreferencesKey("accent")
        val hand = stringPreferencesKey("hand")
        val haptics = booleanPreferencesKey("haptics")
    }

    val settings: Flow<AppSettings> = context.dataStore.data.map { p ->
        val defaults = AppSettings()
        AppSettings(
            themeMode = p[Keys.theme].toEnum(defaults.themeMode),
            dynamicColor = p[Keys.dynamicColor] ?: defaults.dynamicColor,
            accent = p[Keys.accent].toEnum(defaults.accent),
            hand = p[Keys.hand].toEnum(defaults.hand),
            haptics = p[Keys.haptics] ?: defaults.haptics,
        )
    }

    suspend fun update(transform: (AppSettings) -> AppSettings) {
        context.dataStore.edit { p ->
            val current = AppSettings(
                themeMode = p[Keys.theme].toEnum(ThemeMode.System),
                dynamicColor = p[Keys.dynamicColor] ?: true,
                accent = p[Keys.accent].toEnum(Accent.Ink),
                hand = p[Keys.hand].toEnum(Hand.Right),
                haptics = p[Keys.haptics] ?: true,
            )
            val next = transform(current)
            p[Keys.theme] = next.themeMode.name
            p[Keys.dynamicColor] = next.dynamicColor
            p[Keys.accent] = next.accent.name
            p[Keys.hand] = next.hand.name
            p[Keys.haptics] = next.haptics
        }
    }
}

private inline fun <reified E : Enum<E>> String?.toEnum(default: E): E =
    this?.let { name -> enumValues<E>().firstOrNull { it.name == name } } ?: default
