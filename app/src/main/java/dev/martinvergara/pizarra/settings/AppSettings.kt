package dev.martinvergara.pizarra.settings

import android.content.Context
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dev.martinvergara.pizarra.editor.PenKind
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

enum class ThemeMode { System, Light, Dark }

/** Hand that holds the pen. The tool buttons go on the other side, near the free hand. */
enum class Hand { Right, Left }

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

/** A saved pen: kind, color and width. The first ones stand in the tool bar, the rest in its options. */
data class PenPreset(val kind: PenKind, val color: String, val width: Double) {
    fun encode() = "${codes.getValue(kind)}|$color|$width"

    companion object {
        private val codes = mapOf(PenKind.Pen to "p", PenKind.Pencil to "l", PenKind.Highlighter to "h")

        const val MAX = 8

        /** The widths a pen can have. */
        val widths = listOf(0.5, 1.0, 2.0, 4.0)

        fun decode(s: String): PenPreset? {
            val parts = s.split('|')
            if (parts.size != 3) return null
            val kind = codes.entries.firstOrNull { it.value == parts[0] }?.key ?: PenKind.Pen
            return PenPreset(kind, parts[1], parts[2].toDoubleOrNull() ?: return null)
        }

        val defaults = listOf(
            PenPreset(PenKind.Pen, "#1e1e1e", 1.0),
            PenPreset(PenKind.Pencil, "#1971c2", 1.0),
            PenPreset(PenKind.Highlighter, "#fab005", 4.0),
            PenPreset(PenKind.Pen, "#e03131", 1.0),
            PenPreset(PenKind.Pen, "#2f9e44", 2.0),
        )

        /** What earlier versions stored without anyone choosing it. */
        private const val OLD_DEFAULTS = "p|#1e1e1e|1.0;p|#1971c2|1.0;p|#e03131|1.0;h|#fab005|4.0"

        /** There is always at least one pen: the tool bar needs something to hold. */
        fun decodeList(s: String?): List<PenPreset> =
            if (s == null || s == OLD_DEFAULTS) defaults
            else s.split(';').filter { it.isNotBlank() }.mapNotNull(::decode).ifEmpty { defaults }
    }
}

/** Pens that are used together: some for notes, others for diagrams. */
data class PenSet(val name: String, val pens: List<PenPreset>) {
    companion object {
        const val MAX = 4

        /** The first set is whatever the user already had. */
        val defaults = listOf(
            PenSet("", PenPreset.defaults),
            PenSet("", listOf(
                PenPreset(PenKind.Pencil, "#1e1e1e", 1.0),
                PenPreset(PenKind.Pencil, "#1971c2", 2.0),
                PenPreset(PenKind.Pencil, "#e03131", 2.0),
                PenPreset(PenKind.Highlighter, "#b2f2bb", 4.0),
            )),
        )

        fun encodeAll(sets: List<PenSet>) = sets.joinToString("\n") { s -> plainName(s.name) + "\t" + s.pens.joinToString(";") { it.encode() } }

        fun decodeAll(s: String?): List<PenSet> =
            if (s == null) defaults
            else s.split('\n').filter { '\t' in it }.map { PenSet(it.substringBefore('\t'), PenPreset.decodeList(it.substringAfter('\t'))) }.ifEmpty { defaults }
    }
}

data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.System,
    val ink: Ink = Ink.Blue,
    val dayPaper: Paper = Paper.White,
    val nightPaper: Paper = Paper.Night,
    val pattern: Pattern = Pattern.Dots,
    val corners: Corners = Corners.Soft,
    val titles: Titles = Titles.Clean,
    val galleryView: GalleryView = GalleryView.Featured,
    /** The active tab shows its name, or only its icon. */
    val dockLabels: Boolean = true,
    val dockSide: DockSide = DockSide.Bottom,
    /** Looks saved by the user, newest first. */
    val savedLooks: List<SavedLook> = emptyList(),
    /** The bar steps aside while the gallery scrolls down. */
    val dockAutoHide: Boolean = false,
    val gallerySize: GallerySize = GallerySize.Medium,
    /** Folders with a paper of their own, by path inside the vault. */
    val folderPapers: Map<String, FolderPaper> = emptyMap(),
    val hand: Hand = Hand.Right,
    val haptics: Boolean = true,
    val vaultUri: String? = null,
    val vaultName: String? = null,
    val drawingsFolder: String = "Excalidraw",
    val compress: Boolean = true,
    val stylusMode: StylusMode = StylusMode.Auto,
    val penButton: PenButton = PenButton.Eraser,
    val canvasTheme: CanvasTheme = CanvasTheme.FollowApp,
    val autoHideUi: Boolean = true,
    val exportSvg: Boolean = false,
    val onboarded: Boolean = false,
    val shapeRecognition: Boolean = true,
    val snapToGrid: Boolean = false,
    /** The pens in the bar: those of the set in use. */
    val penPresets: List<PenPreset> = PenPreset.defaults,
    /** Every set. The one in use may be out of date here: [penPresets] has its pens. */
    val penSets: List<PenSet> = PenSet.defaults,
    val penSet: Int = 0,
    /** Shared pictures carry the paper and its pattern. */
    val exportPaper: Boolean = false,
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
) {
    val look get() = Look(ink, dayPaper, nightPaper, pattern, corners, titles, themeMode)

    fun with(l: Look) = copy(
        ink = l.ink, dayPaper = l.dayPaper, nightPaper = l.nightPaper, pattern = l.pattern,
        corners = l.corners, titles = l.titles, themeMode = l.theme,
    )

    /** The paper of a drawing in [folder], or the general one. */
    fun paper(dark: Boolean, folder: String? = null): Paper {
        val own = folder?.let { folderPapers[it] }
        return if (dark) own?.night ?: nightPaper else own?.day ?: dayPaper
    }

    fun pattern(folder: String?): Pattern = folder?.let { folderPapers[it] }?.pattern ?: pattern

    /** [penSets] with the pens in the bar put back in their set. */
    val currentPenSets get() = penSets.mapIndexed { i, s -> if (i == penSet) s.copy(pens = penPresets) else s }

    fun withPenSet(i: Int): AppSettings {
        val sets = currentPenSets
        val next = sets.getOrNull(i) ?: return this
        return copy(penSets = sets, penSet = i, penPresets = next.pens)
    }

    /** A new set starts as a copy of the one in use. */
    fun addPenSet(): AppSettings =
        if (penSets.size >= PenSet.MAX) this else copy(penSets = currentPenSets + PenSet("", penPresets), penSet = penSets.size)

    fun renamePenSet(i: Int, name: String) = copy(penSets = currentPenSets.mapIndexed { j, s -> if (i == j) s.copy(name = plainName(name)) else s })

    fun removePenSet(i: Int): AppSettings {
        if (penSets.size < 2 || i !in penSets.indices) return this
        val left = currentPenSets.filterIndexed { j, _ -> j != i }
        val now = when { penSet > i -> penSet - 1; penSet == i -> 0; else -> penSet }
        return copy(penSets = left, penSet = now, penPresets = left[now].pens)
    }
}

val LocalAppSettings = staticCompositionLocalOf { AppSettings() }

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

class SettingsRepository(private val context: Context) {
    private object Keys {
        val theme = stringPreferencesKey("theme")
        val ink = stringPreferencesKey("ink")
        val dayPaper = stringPreferencesKey("day_paper")
        val nightPaper = stringPreferencesKey("night_paper")
        val pattern = stringPreferencesKey("pattern")
        val corners = stringPreferencesKey("corners")
        val titles = stringPreferencesKey("titles")
        val galleryView = stringPreferencesKey("gallery_view")
        val dockLabels = booleanPreferencesKey("dock_labels")
        val dockSide = stringPreferencesKey("dock_side")
        val savedLooks = stringPreferencesKey("saved_looks")
        val dockAutoHide = booleanPreferencesKey("dock_auto_hide")
        val gallerySize = stringPreferencesKey("gallery_size")
        val folderPapers = stringPreferencesKey("folder_papers")
        val penSets = stringPreferencesKey("pen_sets")
        val penSet = androidx.datastore.preferences.core.intPreferencesKey("pen_set")
        val exportPaper = booleanPreferencesKey("export_paper")

        // Up to 1.0: read once, to choose the ink and the pattern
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
        val penSets = PenSet.decodeAll(p[Keys.penSets])
        return AppSettings(
            themeMode = p[Keys.theme].toEnum(d.themeMode),
            ink = p[Keys.ink].toEnum(LookMigration.ink(p[Keys.dynamicColor], p[Keys.accent])),
            dayPaper = p[Keys.dayPaper].toEnum(d.dayPaper).takeIf { !it.night } ?: d.dayPaper,
            nightPaper = p[Keys.nightPaper].toEnum(d.nightPaper).takeIf { it.night } ?: d.nightPaper,
            pattern = p[Keys.pattern].toEnum(LookMigration.pattern(p[Keys.grid])),
            corners = p[Keys.corners].toEnum(d.corners),
            titles = p[Keys.titles].toEnum(d.titles),
            galleryView = p[Keys.galleryView].toEnum(d.galleryView),
            dockLabels = p[Keys.dockLabels] ?: d.dockLabels,
            dockSide = p[Keys.dockSide].toEnum(d.dockSide),
            savedLooks = p[Keys.savedLooks]?.split(';')?.mapNotNull(SavedLook::decode) ?: d.savedLooks,
            dockAutoHide = p[Keys.dockAutoHide] ?: d.dockAutoHide,
            gallerySize = p[Keys.gallerySize].toEnum(d.gallerySize),
            folderPapers = FolderPaper.decodeAll(p[Keys.folderPapers]),
            penSets = penSets,
            penSet = (p[Keys.penSet] ?: 0).coerceIn(penSets.indices),
            exportPaper = p[Keys.exportPaper] ?: d.exportPaper,
            hand = p[Keys.hand].toEnum(d.hand),
            haptics = p[Keys.haptics] ?: d.haptics,
            vaultUri = p[Keys.vaultUri],
            vaultName = p[Keys.vaultName],
            drawingsFolder = p[Keys.drawingsFolder] ?: d.drawingsFolder,
            compress = p[Keys.compress] ?: d.compress,
            stylusMode = p[Keys.stylusMode].toEnum(d.stylusMode),
            penButton = p[Keys.penButton].toEnum(d.penButton),
            canvasTheme = p[Keys.canvasTheme].toEnum(d.canvasTheme),
            autoHideUi = p[Keys.autoHideUi] ?: d.autoHideUi,
            exportSvg = p[Keys.exportSvg] ?: d.exportSvg,
            onboarded = p[Keys.onboarded] ?: d.onboarded,
            shapeRecognition = p[Keys.shapeRecognition] ?: d.shapeRecognition,
            snapToGrid = p[Keys.snapToGrid] ?: d.snapToGrid,
            penPresets = PenPreset.decodeList(p[Keys.penPresets]),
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
        p[Keys.ink] = s.ink.name
        p[Keys.dayPaper] = s.dayPaper.name
        p[Keys.nightPaper] = s.nightPaper.name
        p[Keys.pattern] = s.pattern.name
        p[Keys.corners] = s.corners.name
        p[Keys.titles] = s.titles.name
        p[Keys.galleryView] = s.galleryView.name
        p[Keys.dockLabels] = s.dockLabels
        p[Keys.dockSide] = s.dockSide.name
        p[Keys.savedLooks] = s.savedLooks.joinToString(";") { it.encode() }
        p[Keys.dockAutoHide] = s.dockAutoHide
        p[Keys.gallerySize] = s.gallerySize.name
        p[Keys.folderPapers] = FolderPaper.encodeAll(s.folderPapers)
        p[Keys.penSets] = PenSet.encodeAll(s.penSets)
        p[Keys.penSet] = s.penSet
        p[Keys.exportPaper] = s.exportPaper
        for (old in listOf(Keys.dynamicColor, Keys.accent, Keys.grid)) p.remove(old)
        p[Keys.hand] = s.hand.name
        p[Keys.haptics] = s.haptics
        if (s.vaultUri != null) p[Keys.vaultUri] = s.vaultUri else p.remove(Keys.vaultUri)
        if (s.vaultName != null) p[Keys.vaultName] = s.vaultName else p.remove(Keys.vaultName)
        p[Keys.drawingsFolder] = s.drawingsFolder
        p[Keys.compress] = s.compress
        p[Keys.stylusMode] = s.stylusMode.name
        p[Keys.penButton] = s.penButton.name
        p[Keys.canvasTheme] = s.canvasTheme.name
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
        val skip = setOf(Keys.vaultUri.name, Keys.vaultName.name, Keys.recent.name, Keys.pinned.name, Keys.folderPapers.name, Keys.firstUse.name, Keys.drawingsCreated.name, Keys.supportCardDone.name, Keys.onboarded.name)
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
            // A file from 1.0 has no ink or pattern: let its accent and grid choose them
            if (Keys.ink.name !in values) p.remove(Keys.ink)
            if (Keys.pattern.name !in values) p.remove(Keys.pattern)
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
