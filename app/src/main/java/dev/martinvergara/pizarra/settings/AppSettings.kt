package dev.martinvergara.pizarra.settings

import android.content.Context
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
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

/** Who draws: with Auto, fingers draw until a pen touches the screen, then fingers only move the canvas. */
enum class StylusMode { Auto, PenOnly, TouchDraws }

/** What holding the S Pen button does while drawing. */
enum class PenButton { Eraser, Select }

/** Canvas colors: follow the app theme (dark inverts like Excalidraw does), or always light/dark. */
enum class CanvasTheme { FollowApp, Light, Dark }

data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.System,
    val dynamicColor: Boolean = true,
    val accent: Accent = Accent.Ink,
    val hand: Hand = Hand.Right,
    val haptics: Boolean = true,
    val vaultUri: String? = null,
    val vaultName: String? = null,
    val drawingsFolder: String = "Excalidraw",
    val compress: Boolean = true,
    val stylusMode: StylusMode = StylusMode.Auto,
    val penButton: PenButton = PenButton.Eraser,
    val canvasTheme: CanvasTheme = CanvasTheme.FollowApp,
    val grid: Boolean = true,
    val autoHideUi: Boolean = true,
    val exportSvg: Boolean = false,
    val onboarded: Boolean = false,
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
        val vaultUri = stringPreferencesKey("vault_uri")
        val vaultName = stringPreferencesKey("vault_name")
        val drawingsFolder = stringPreferencesKey("drawings_folder")
        val compress = booleanPreferencesKey("compress")
        val stylusMode = stringPreferencesKey("stylus_mode")
        val penButton = stringPreferencesKey("pen_button")
        val canvasTheme = stringPreferencesKey("canvas_theme")
        val grid = booleanPreferencesKey("grid")
        val autoHideUi = booleanPreferencesKey("auto_hide_ui")
        val exportSvg = booleanPreferencesKey("export_svg")
        val onboarded = booleanPreferencesKey("onboarded")
    }

    private fun read(p: Preferences): AppSettings {
        val d = AppSettings()
        return AppSettings(
            themeMode = p[Keys.theme].toEnum(d.themeMode),
            dynamicColor = p[Keys.dynamicColor] ?: d.dynamicColor,
            accent = p[Keys.accent].toEnum(d.accent),
            hand = p[Keys.hand].toEnum(d.hand),
            haptics = p[Keys.haptics] ?: d.haptics,
            vaultUri = p[Keys.vaultUri],
            vaultName = p[Keys.vaultName],
            drawingsFolder = p[Keys.drawingsFolder] ?: d.drawingsFolder,
            compress = p[Keys.compress] ?: d.compress,
            stylusMode = p[Keys.stylusMode].toEnum(d.stylusMode),
            penButton = p[Keys.penButton].toEnum(d.penButton),
            canvasTheme = p[Keys.canvasTheme].toEnum(d.canvasTheme),
            grid = p[Keys.grid] ?: d.grid,
            autoHideUi = p[Keys.autoHideUi] ?: d.autoHideUi,
            exportSvg = p[Keys.exportSvg] ?: d.exportSvg,
            onboarded = p[Keys.onboarded] ?: d.onboarded,
        )
    }

    private fun write(p: MutablePreferences, s: AppSettings) {
        p[Keys.theme] = s.themeMode.name
        p[Keys.dynamicColor] = s.dynamicColor
        p[Keys.accent] = s.accent.name
        p[Keys.hand] = s.hand.name
        p[Keys.haptics] = s.haptics
        if (s.vaultUri != null) p[Keys.vaultUri] = s.vaultUri else p.remove(Keys.vaultUri)
        if (s.vaultName != null) p[Keys.vaultName] = s.vaultName else p.remove(Keys.vaultName)
        p[Keys.drawingsFolder] = s.drawingsFolder
        p[Keys.compress] = s.compress
        p[Keys.stylusMode] = s.stylusMode.name
        p[Keys.penButton] = s.penButton.name
        p[Keys.canvasTheme] = s.canvasTheme.name
        p[Keys.grid] = s.grid
        p[Keys.autoHideUi] = s.autoHideUi
        p[Keys.exportSvg] = s.exportSvg
        p[Keys.onboarded] = s.onboarded
    }

    val settings: Flow<AppSettings> = context.dataStore.data.map(::read)

    suspend fun current(): AppSettings = settings.first()

    suspend fun update(transform: (AppSettings) -> AppSettings) {
        context.dataStore.edit { p -> write(p, transform(read(p))) }
    }
}

private inline fun <reified E : Enum<E>> String?.toEnum(default: E): E =
    this?.let { name -> enumValues<E>().firstOrNull { it.name == name } } ?: default
