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

/** Gallery order. */
enum class GallerySort { Recent, Opened, Name, Oldest }

/** A saved pen: kind (pen or highlighter), color and width, one tap away in the pen options. */
data class PenPreset(val highlighter: Boolean, val color: String, val width: Double) {
    fun encode() = "${if (highlighter) "h" else "p"}|$color|$width"

    companion object {
        fun decode(s: String): PenPreset? {
            val parts = s.split('|')
            if (parts.size != 3) return null
            return PenPreset(parts[0] == "h", parts[1], parts[2].toDoubleOrNull() ?: return null)
        }

        val defaults = listOf(
            PenPreset(false, "#1e1e1e", 1.0),
            PenPreset(false, "#1971c2", 1.0),
            PenPreset(false, "#e03131", 1.0),
            PenPreset(true, "#fab005", 4.0),
        )
    }
}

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
    val shapeRecognition: Boolean = true,
    val snapToGrid: Boolean = false,
    val penPresets: List<PenPreset> = PenPreset.defaults,
    val gallerySort: GallerySort = GallerySort.Recent,
    /** Drawings pinned to the top of the gallery, by uri. */
    val pinned: Set<String> = emptySet(),
    /** Two presses of the pen's button in the air undo. */
    val penDoubleUndo: Boolean = true,
    /** Drawings opened most recently first, by uri (at most 30). */
    val recent: List<String> = emptyList(),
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
        val shapeRecognition = booleanPreferencesKey("shape_recognition")
        val snapToGrid = booleanPreferencesKey("snap_to_grid")
        val penPresets = stringPreferencesKey("pen_presets")
        val gallerySort = stringPreferencesKey("gallery_sort")
        val pinned = androidx.datastore.preferences.core.stringSetPreferencesKey("pinned")
        val toolMemory = stringPreferencesKey("tool_memory")
        val penDoubleUndo = booleanPreferencesKey("pen_double_undo")
        val recent = stringPreferencesKey("recent")
    }

    /** Tools and their options as last used (JSON), kept apart from [AppSettings] so changing them does not redraw the app. */
    suspend fun toolMemory(): String? = context.dataStore.data.first()[Keys.toolMemory]

    suspend fun saveToolMemory(json: String) {
        context.dataStore.edit { it[Keys.toolMemory] = json }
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
            shapeRecognition = p[Keys.shapeRecognition] ?: d.shapeRecognition,
            snapToGrid = p[Keys.snapToGrid] ?: d.snapToGrid,
            penPresets = p[Keys.penPresets]?.let { v -> v.split(';').filter { it.isNotBlank() }.mapNotNull(PenPreset::decode) } ?: d.penPresets,
            gallerySort = p[Keys.gallerySort].toEnum(d.gallerySort),
            pinned = p[Keys.pinned] ?: d.pinned,
            penDoubleUndo = p[Keys.penDoubleUndo] ?: d.penDoubleUndo,
            recent = p[Keys.recent]?.split('\n')?.filter { it.isNotBlank() } ?: d.recent,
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
        p[Keys.shapeRecognition] = s.shapeRecognition
        p[Keys.snapToGrid] = s.snapToGrid
        p[Keys.penPresets] = s.penPresets.joinToString(";") { it.encode() }
        p[Keys.gallerySort] = s.gallerySort.name
        p[Keys.pinned] = s.pinned
        p[Keys.penDoubleUndo] = s.penDoubleUndo
        p[Keys.recent] = s.recent.joinToString("\n")
    }

    val settings: Flow<AppSettings> = context.dataStore.data.map(::read)

    suspend fun current(): AppSettings = settings.first()

    suspend fun update(transform: (AppSettings) -> AppSettings) {
        context.dataStore.edit { p -> write(p, transform(read(p))) }
    }
}

private inline fun <reified E : Enum<E>> String?.toEnum(default: E): E =
    this?.let { name -> enumValues<E>().firstOrNull { it.name == name } } ?: default
