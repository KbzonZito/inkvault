package dev.martinvergara.pizarra.editor

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Paint
import android.util.Base64
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.martinvergara.pizarra.AppScope
import dev.martinvergara.pizarra.excalidraw.DrawingDocument
import dev.martinvergara.pizarra.render.Exporter
import dev.martinvergara.pizarra.render.Fonts
import dev.martinvergara.pizarra.render.ImageSource
import dev.martinvergara.pizarra.render.SceneRenderer
import dev.martinvergara.pizarra.scene.Scene
import dev.martinvergara.pizarra.settings.SettingsRepository
import dev.martinvergara.pizarra.storage.DrawingRef
import dev.martinvergara.pizarra.storage.DrawingStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonPrimitive

enum class SaveStatus { Saved, Unsaved, Saving, Error }

class AndroidTextMetrics(private val fonts: Fonts) : TextMetrics {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    override fun width(line: String, fontFamily: Int, fontSize: Double): Double {
        paint.typeface = fonts.typeface(fontFamily)
        paint.textSize = fontSize.toFloat()
        return paint.measureText(line).toDouble()
    }
}

/**
 * Loads a drawing, autosaves it (debounced, and when leaving), notices when Obsidian Sync or
 * another app changed the file meanwhile, and exports it.
 */
class EditorViewModel(app: Application) : AndroidViewModel(app) {
    val fonts = Fonts(app)
    val renderer = SceneRenderer(fonts)
    private val settings = SettingsRepository(app)

    var editor by mutableStateOf<EditorState?>(null)
        private set
    var title by mutableStateOf("")
        private set
    var status by mutableStateOf(SaveStatus.Saved)
        private set
    var conflict by mutableStateOf(false)
        private set
    var loadError by mutableStateOf<String?>(null)
        private set

    private var store: DrawingStore? = null
    private var ref: DrawingRef? = null
    private var document: DrawingDocument = DrawingDocument.newDocument()
    private var knownModified = 0L
    private var savedRevision = 0
    private val saveLock = Mutex()
    private var started = false
    private var autosave: Job? = null
    private val bitmaps = HashMap<String, Bitmap>()

    fun open(uri: String?) {
        if (started) return
        started = true
        viewModelScope.launch {
            val s = settings.current()
            val st = DrawingStore.of(getApplication(), s.vaultUri, s.drawingsFolder)
            store = st
            val metrics = AndroidTextMetrics(fonts)
            try {
                if (uri != null) {
                    val text = st.read(uri)
                    document = withContext(Dispatchers.Default) { DrawingDocument.parse(text) }
                    knownModified = st.lastModified(uri)
                    val name = dev.martinvergara.pizarra.storage.ContentFiles.displayName(getApplication(), uri) ?: "Drawing"
                    settings.update { st -> st.copy(recent = (listOf(uri) + st.recent.filter { it != uri }).take(30)) }
                    val (base, ext) = dev.martinvergara.pizarra.storage.splitDrawingName(name)
                    ref = DrawingRef(uri, base, folderOf(uri), knownModified, ext = ext.ifEmpty { dev.martinvergara.pizarra.storage.MARKDOWN_EXTENSION })
                    title = ref!!.name
                } else {
                    document = DrawingDocument.newDocument(compressed = s.compress)
                    title = st.suggestedName()
                }
                val state = EditorState(document.scene, metrics)
                ToolMemory.decode(settings.toolMemory())?.applyTo(state)
                rememberTools(state)
                restoreCamera(state, document.scene)
                editor = state
                loadImages(document.scene)
                startAutosave(state)
            } catch (e: Exception) {
                loadError = e.message ?: e.javaClass.simpleName
            }
        }
    }

    /** Saves the tools and their options whenever they change, for the next drawing or app start. */
    @OptIn(FlowPreview::class)
    private fun rememberTools(state: EditorState) {
        viewModelScope.launch {
            snapshotFlow { ToolMemory.of(state) }.drop(1).debounce(400).collect { settings.saveToolMemory(it.encode()) }
        }
    }

    private fun folderOf(uri: String): String {
        val doc = try { android.provider.DocumentsContract.getDocumentId(android.net.Uri.parse(uri)) } catch (_: Exception) { return "" }
        val path = doc.substringAfter(':', "")
        return path.substringBeforeLast('/', "")
    }

    private fun restoreCamera(state: EditorState, scene: Scene) {
        // Opened at the same view as last time is nice, but framing the content is more reliable
        // across screen sizes, so the canvas view fits to content on first layout.
        state.scrollX = 0.0
        state.scrollY = 0.0
    }

    @OptIn(FlowPreview::class)
    private fun startAutosave(state: EditorState) {
        savedRevision = state.revision
        autosave = viewModelScope.launch {
            snapshotFlow { state.revision }.drop(1).also {
                launch { it.collect { if (it != savedRevision) status = SaveStatus.Unsaved } }
            }.debounce(1500).collect { save() }
        }
    }

    /** Saves if there are changes. Runs in the app scope so leaving the screen cannot cut it short. */
    fun save(force: Boolean = false) = AppScope.scope.launch { saveNow(force) }

    suspend fun saveNow(force: Boolean = false) {
        val state = editor ?: return
        val st = store ?: return
        saveLock.withLock {
            val revision = state.revision
            if (!force && revision == savedRevision) return
            val scene = state.scene
            // Nothing drawn in a new drawing: don't litter the vault with empty files
            if (ref == null && scene.visible.isEmpty()) return
            withContext(Dispatchers.Main) { status = SaveStatus.Saving }
            try {
                val current = ref
                if (current != null && !force) {
                    val modified = st.lastModified(current.uri)
                    if (modified > knownModified + 1500 && knownModified > 0) {
                        withContext(Dispatchers.Main) { conflict = true; status = SaveStatus.Unsaved }
                        return
                    }
                }
                val s = settings.current()
                document = document.withScene(withCamera(scene, state)).withCompression(s.compress)
                val text = withContext(Dispatchers.Default) { document.serialize() }
                val target = current ?: st.create(title, text).also { ref = it; withContext(Dispatchers.Main) { title = it.name } }
                if (current != null) st.write(target.uri, text)
                knownModified = st.lastModified(target.uri).takeIf { it > 0 } ?: System.currentTimeMillis()
                savedRevision = revision
                if (s.exportSvg) exportSvgAlongside(scene, target)
                withContext(Dispatchers.Main) { status = if (state.revision == revision) SaveStatus.Saved else SaveStatus.Unsaved }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) { status = SaveStatus.Error }
            }
        }
    }

    private fun withCamera(scene: Scene, state: EditorState): Scene {
        val app = LinkedHashMap(scene.appState)
        app["scrollX"] = JsonPrimitive(state.scrollX)
        app["scrollY"] = JsonPrimitive(state.scrollY)
        app["zoom"] = JsonObject(mapOf("value" to JsonPrimitive(state.zoom)))
        return scene.copy(appState = JsonObject(app))
    }

    private suspend fun exportSvgAlongside(scene: Scene, target: DrawingRef) {
        val st = store ?: return
        val r = SceneRenderer(fonts).also { it.images = renderer.images }
        val svg = withContext(Dispatchers.Default) { Exporter.svg(scene, r) }
        st.writeSibling(target, target.name + ".svg", "image/svg+xml", svg.encodeToByteArray())
    }

    /** Checks for outside changes when coming back to the app. */
    fun onResume() {
        val st = store ?: return
        val current = ref ?: return
        viewModelScope.launch {
            val modified = try { st.lastModified(current.uri) } catch (_: Exception) { return@launch }
            if (knownModified > 0 && modified > knownModified + 1500) {
                if (status == SaveStatus.Saved) reload() else conflict = true
            }
        }
    }

    fun reload() {
        val st = store ?: return
        val current = ref ?: return
        viewModelScope.launch {
            conflict = false
            val text = st.read(current.uri)
            document = withContext(Dispatchers.Default) { DrawingDocument.parse(text) }
            knownModified = st.lastModified(current.uri)
            editor?.let {
                it.replaceScene(document.scene)
                savedRevision = it.revision
            }
            loadImages(document.scene)
            status = SaveStatus.Saved
        }
    }

    fun overwrite() {
        conflict = false
        save(force = true)
    }

    fun saveAsCopy() {
        conflict = false
        val st = store ?: return
        val state = editor ?: return
        AppScope.scope.launch {
            val text = document.withScene(state.scene).serialize()
            val copy = st.create("$title (conflict)", text)
            ref = copy
            knownModified = st.lastModified(copy.uri)
            savedRevision = state.revision
            withContext(Dispatchers.Main) { title = copy.name; status = SaveStatus.Saved }
        }
    }

    fun rename(newName: String) {
        val st = store ?: return
        val current = ref
        if (current == null) { title = DrawingStore.sanitize(newName); return }
        viewModelScope.launch {
            try {
                val renamed = st.rename(current, newName)
                ref = renamed
                title = renamed.name
                knownModified = st.lastModified(renamed.uri)
            } catch (_: Exception) {
                status = SaveStatus.Error
            }
        }
    }

    // ---- images ----

    private fun loadImages(scene: Scene) {
        renderer.images = ImageSource { id -> bitmaps[id] }
        val ids = scene.visible.mapNotNull { it.fileId }.toSet()
        if (ids.isEmpty()) return
        viewModelScope.launch {
            for (id in ids) {
                if (bitmaps.containsKey(id)) continue
                val bytes = imageBytes(id) ?: continue
                val bmp = withContext(Dispatchers.Default) { decode(bytes) } ?: continue
                bitmaps[id] = bmp
                editor?.onSceneChanged?.invoke()
            }
        }
    }

    suspend fun imageBytes(id: String): ByteArray? {
        val file = document.scene.files[id] as? JsonObject
        val dataUrl = file?.get("dataURL")?.jsonPrimitive?.content
        if (dataUrl != null && dataUrl.startsWith("data:")) {
            return try { Base64.decode(dataUrl.substringAfter(','), Base64.DEFAULT) } catch (_: Exception) { null }
        }
        val link = document.embeddedFiles[id] ?: return null
        return try { store?.readLinked(link, ref) } catch (_: Exception) { null }
    }

    private fun decode(bytes: ByteArray): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sample = 1
        while (bounds.outWidth / sample > 2048 || bounds.outHeight / sample > 2048) sample *= 2
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
    }

    // ---- export ----

    suspend fun exportPng(dark: Boolean): ByteArray? {
        val state = editor ?: return null
        val r = SceneRenderer(fonts).also { it.images = renderer.images; it.dark = dark }
        return withContext(Dispatchers.Default) { Exporter.png(state.scene, r)?.let(Exporter::pngBytes) }
    }

    suspend fun exportSvg(): String? {
        val state = editor ?: return null
        val r = SceneRenderer(fonts)
        val cache = HashMap<String, ByteArray?>()
        for (id in state.scene.visible.mapNotNull { it.fileId }.toSet()) cache[id] = imageBytes(id)
        return withContext(Dispatchers.Default) { Exporter.svg(state.scene, r) { cache[it] } }
    }

    override fun onCleared() {
        // Last chance to keep unsaved strokes
        save()
        editor?.let { state -> val memory = ToolMemory.of(state).encode(); AppScope.scope.launch { settings.saveToolMemory(memory) } }
        super.onCleared()
    }
}
