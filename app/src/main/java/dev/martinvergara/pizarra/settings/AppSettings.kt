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

/** How pen pressure maps to stroke width: soft gets thick with little force, firm needs more. */
enum class PressureCurve(val gamma: Float) { Soft(0.6f), Normal(1f), Firm(1.6f) }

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
    /** Colors picked with the free color picker, newest first (at most 8). */
    val recentColors: List<String> = emptyList(),
    val pressureCurve: PressureCurve = PressureCurve.Normal,
    /** When the app was first opened (ms), for the one-time support card. */
    val firstUse: Long = 0L,
    /** Drawings created in the app, for the one-time support card. */
    val drawingsCreated: Int = 0,
    /** The support card was shown and answered; it never comes back. */
    val supportCardDone: Boolean = false,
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
        val recentColors = stringPreferencesKey("recent_colors")
        val pressureCurve = stringPreferencesKey("pressure_curve")
        val firstUse = androidx.datastore.preferences.core.longPreferencesKey("first_use")
        val drawingsCreated = androidx.datastore.preferences.core.intPreferencesKey("drawings_created")
        val supportCardDone = booleanPreferencesKey("support_card_done")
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
            recentColors = p[Keys.recentColors]?.split(';')?.filter { it.isNotBlank() } ?: d.recentColors,
            pressureCurve = p[Keys.pressureCurve].toEnum(d.pressureCurve),
            firstUse = p[Keys.firstUse] ?: d.firstUse,
            drawingsCreated = p[Keys.drawingsCreated] ?: d.drawingsCreated,
            supportCardDone = p[Keys.supportCardDone] ?: d.supportCardDone,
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
        p[Keys.recentColors] = s.recentColors.joinToString(";")
        p[Keys.pressureCurve] = s.pressureCurve.name
        p[Keys.firstUse] = s.firstUse
        p[Keys.drawingsCreated] = s.drawingsCreated
        p[Keys.supportCardDone] = s.supportCardDone
    }

    /** Settings worth carrying to another device, as JSON (no vault, recents or pins: those are per device). */
    suspend fun exportJson(): String {
        val p = context.dataStore.data.first()
        val skip = setOf(Keys.vaultUri.name, Keys.vaultName.name, Keys.recent.name, Keys.pinned.name, Keys.firstUse.name, Keys.drawingsCreated.name, Keys.supportCardDone.name, Keys.onboarded.name)
        val map = p.asMap().filterKeys { it.name !in skip }.mapNotNull { (k, v) ->
            val value = when (v) {
                is Boolean -> kotlinx.serialization.json.JsonPrimitive(v)
                is Number -> kotlinx.serialization.json.JsonPrimitive(v)
                is String -> kotlinx.serialization.json.JsonPrimitive(v)
                else -> return@mapNotNull null
            }
            k.name to value
        }.toMap()
        return kotlinx.serialization.json.Json { prettyPrint = true }.encodeToString(
            kotlinx.serialization.json.JsonObject.serializer(),
            kotlinx.serialization.json.JsonObject(mapOf("inkvault" to kotlinx.serialization.json.JsonPrimitive(1), "settings" to kotlinx.serialization.json.JsonObject(map))),
        )
    }

    /** Applies settings exported by [exportJson]. Unknown keys are ignored. Returns false if the file isn't one. */
    suspend fun importJson(text: String): Boolean {
        val root = try { kotlinx.serialization.json.Json.parseToJsonElement(text) as? kotlinx.serialization.json.JsonObject } catch (_: Exception) { null } ?: return false
        val values = root["settings"] as? kotlinx.serialization.json.JsonObject ?: return false
        val current = context.dataStore.data.first().asMap().keys.associateBy { it.name }
        context.dataStore.edit { p ->
            for ((name, v) in values) {
                val prim = v as? kotlinx.serialization.json.JsonPrimitive ?: continue
                val known = current[name]
                @Suppress("UNCHECKED_CAST")
                when {
                    prim.isString -> p[stringPreferencesKey(name)] = prim.content
                    prim.content == "true" || prim.content == "false" -> p[booleanPreferencesKey(name)] = prim.content.toBoolean()
                    known != null && p[known] is Long -> p[known as Preferences.Key<Long>] = prim.content.toLongOrNull() ?: continue
                    else -> prim.content.toIntOrNull()?.let { p[androidx.datastore.preferences.core.intPreferencesKey(name)] = it }
                }
            }
        }
        return true
    }

    val settings: Flow<AppSettings> = context.dataStore.data.map(::read)

    suspend fun current(): AppSettings = settings.first()

    suspend fun update(transform: (AppSettings) -> AppSettings) {
        context.dataStore.edit { p -> write(p, transform(read(p))) }
    }
}

private inline fun <reified E : Enum<E>> String?.toEnum(default: E): E =
    this?.let { name -> enumValues<E>().firstOrNull { it.name == name } } ?: default
