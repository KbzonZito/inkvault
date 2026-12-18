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
    companion object {
        /** Path of a never-saved drawing brought back from the recovery journal. */
        const val RECOVERY_PREFIX = "recovery:"
        /** Excalidraw's scene format version this app was written for. */
        const val KNOWN_FORMAT = 2
    }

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

    /** Images added here and not yet written to the vault: file id → bytes and extension. */
    private val pendingFiles = LinkedHashMap<String, Pair<ByteArray, String>>()

    // Safety net: local versions, unsaved-work journal and undo kept across reopenings
    private val history = dev.martinvergara.pizarra.storage.LocalHistory(app)
    private val journal = dev.martinvergara.pizarra.storage.RecoveryJournal(app)
    private val session = java.lang.Long.toHexString(System.currentTimeMillis())
    private var journalKey: String? = null
    private var recoveredFrom: String? = null

    /** Unsaved work found from a session that ended before saving: offered to the user. */
    var recoverable by mutableStateOf<dev.martinvergara.pizarra.storage.RecoveryJournal.Entry?>(null)
        private set
    /** The file comes from a newer version of the format than Inkvault knows. */
    var newerFormat by mutableStateOf(false)
        private set
    private var autoTitle: String? = null
    var vaultUri: String? = null
        private set

    val currentRef: DrawingRef? get() = ref

    fun open(uri: String?, shared: Boolean = false) {
        if (started) return
        started = true
        viewModelScope.launch {
            val s = settings.current()
            vaultUri = s.vaultUri
            val st = DrawingStore.of(getApplication(), s.vaultUri, s.drawingsFolder)
            store = st
            val metrics = AndroidTextMetrics(fonts)
            try {
                if (uri != null && uri.startsWith(RECOVERY_PREFIX)) {
                    // A new drawing that was never saved, brought back from the journal
                    val key = uri.removePrefix(RECOVERY_PREFIX)
                    val entry = journal.read(key) ?: throw IllegalStateException("Nothing to recover")
                    document = withContext(Dispatchers.Default) { DrawingDocument.parse(entry.text) }
                    title = entry.name.ifBlank { st.suggestedName() }
                    recoveredFrom = key
                } else if (uri != null) {
                    val text = st.read(uri)
                    document = withContext(Dispatchers.Default) { DrawingDocument.parse(text) }
                    knownModified = st.lastModified(uri)
                    val name = dev.martinvergara.pizarra.storage.ContentFiles.displayName(getApplication(), uri) ?: "Drawing"
                    settings.update { st -> st.copy(recent = (listOf(uri) + st.recent.filter { it != uri }).take(30)) }
                    dev.martinvergara.pizarra.launch.RecentWidget.refresh(getApplication())
                    val (base, ext) = dev.martinvergara.pizarra.storage.splitDrawingName(name)
                    ref = DrawingRef(uri, base, folderOf(uri), knownModified, ext = ext.ifEmpty { dev.martinvergara.pizarra.storage.MARKDOWN_EXTENSION })
                    title = ref!!.name
                    // The file as it was before this session's changes
                    history.snapshot(uri, title, text)
                    journal.read(journal.keyFor(uri, session))?.let { entry ->
                        if (entry.time > knownModified && entry.text != text) recoverable = entry
                        else journal.clear(entry.key)
                    }
                } else {
                    document = DrawingDocument.newDocument(compressed = s.compress)
                    title = st.suggestedName()
                    autoTitle = title
                }
                val state = EditorState(document.scene, metrics)
                ToolMemory.decode(settings.toolMemory())?.applyTo(state)
                newerFormat = (document.scene.raw["version"] as? JsonPrimitive)?.content?.toIntOrNull()?.let { it > KNOWN_FORMAT } == true
                state.readOnly = newerFormat
                ref?.uri?.let { u -> dev.martinvergara.pizarra.storage.UndoCache.take(u)?.let { state.restoreHistory(it) } }
                rememberTools(state)
                restoreCamera(state, document.scene)
                editor = state
                loadImages(document.scene)
                val sharedContent = if (shared) dev.martinvergara.pizarra.launch.PendingShare.take() else null
                startAutosave(state)
                // Shared content counts as a change, so the new drawing gets saved
                if (sharedContent != null) addShared(state, sharedContent)
                if (recoveredFrom != null) save(force = true)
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
        savedRevision = if (recoveredFrom != null) -1 else state.revision
        // A moment after each change, the unsaved work goes to the journal
        viewModelScope.launch {
            snapshotFlow { state.revision }.drop(1).debounce(400).collect { rev ->
                if (rev == savedRevision) return@collect
                val key = journal.keyFor(ref?.uri, session).also { journalKey = it }
                val snapshot = document.withScene(state.scene).withCompression(false)
                val text = withContext(Dispatchers.Default) { snapshot.serialize() }
                try { journal.write(key, title, text) } catch (_: Exception) {}
            }
        }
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
                if (current == null && title == autoTitle) nameFromText(scene)?.let { title = it }
                if (current != null) writeAttachments(st, current)
                document = document.withScene(withCamera(scene, state)).withCompression(s.compress)
                val text = withContext(Dispatchers.Default) { document.serialize() }
                val target = current ?: st.create(title, text).also { ref = it; withContext(Dispatchers.Main) { title = it.name } }
                if (current != null) st.write(target.uri, text)
                else if (pendingFiles.isNotEmpty()) {
                    // A new drawing: its images go next to it, then the links are written
                    writeAttachments(st, target)
                    document = document.withScene(withCamera(scene, state))
                    st.write(target.uri, withContext(Dispatchers.Default) { document.serialize() })
                }
                knownModified = st.lastModified(target.uri).takeIf { it > 0 } ?: System.currentTimeMillis()
                savedRevision = revision
                // Saved: the journal is no longer needed, and a local version is kept now and then
                journal.clear(journal.keyFor(null, session))
                journal.clear(journal.keyFor(target.uri, session))
                recoveredFrom?.let { journal.clear(it); recoveredFrom = null }
                if (current == null) settings.update { it.copy(drawingsCreated = it.drawingsCreated + 1) }
                history.snapshot(target.uri, target.name, text)
                if (s.exportSvg) exportSvgAlongside(scene, target)
                withContext(Dispatchers.Main) { status = if (state.revision == revision) SaveStatus.Saved else SaveStatus.Unsaved }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) { status = SaveStatus.Error }
            }
        }
    }

    /** A new drawing named after its first words, instead of only the date. */
    private fun nameFromText(scene: Scene): String? {
        val first = scene.visible.firstOrNull { it.isText && it.text.isNotBlank() } ?: return null
        val line = first.originalText.ifEmpty { first.text }.lineSequence().firstOrNull { it.isNotBlank() }?.trim() ?: return null
        return DrawingStore.sanitize(line.take(48)).takeIf { it.length >= 2 }
    }

    private suspend fun writeAttachments(st: DrawingStore, target: DrawingRef) {
        if (pendingFiles.isEmpty()) return
        val stamp = java.text.SimpleDateFormat("yyyyMMddHHmmss", java.util.Locale.US).format(java.util.Date())
        var n = 0
        for ((id, file) in pendingFiles.toList()) {
            val (bytes, ext) = file
            val name = "Pasted Image $stamp${if (n > 0) "_$n" else ""}.$ext"
            n++
            st.writeSibling(target, name, "image/$ext".replace("jpg", "jpeg"), bytes)
            val link = if (target.folder.isEmpty() || !st.isVault) name else "${target.folder}/$name"
            document = document.withEmbeddedFile(id, link)
            pendingFiles.remove(id)
        }
    }

    // ---- inserting images and shared content ----

    /** Adds an image at [at] (scene coordinates; the drawing's origin if null). Returns false if it can't be read. */
    fun insertImage(bytes: ByteArray, at: dev.martinvergara.pizarra.scene.Vec? = null, select: Boolean = true): Boolean {
        val state = editor ?: return false
        val prepared = prepareImage(bytes) ?: return false
        val (data, ext, bmp) = prepared
        val id = sha1(data)
        bitmaps[id] = bmp
        if (!document.embeddedFiles.containsKey(id)) pendingFiles[id] = data to ext
        val scale = minOf(1.0, 600.0 / maxOf(bmp.width, bmp.height))
        val w = bmp.width * scale
        val h = bmp.height * scale
        val center = at ?: dev.martinvergara.pizarra.scene.Vec(w / 2, h / 2)
        val element = dev.martinvergara.pizarra.scene.Element(
            id = dev.martinvergara.pizarra.scene.Element.newId(),
            type = dev.martinvergara.pizarra.scene.ElementType.IMAGE,
            x = center.x - w / 2, y = center.y - h / 2, width = w, height = h,
            strokeColor = "transparent", backgroundColor = "transparent",
            fileId = id,
        )
        state.add(element, select = select)
        if (select) state.tool = Tool.Select
        state.onSceneChanged?.invoke()
        return true
    }

    private fun addShared(state: EditorState, content: dev.martinvergara.pizarra.launch.PendingShare.Content) {
        var x = 0.0
        for (bytes in content.images) {
            val before = state.scene.elements.size
            if (insertImage(bytes, select = false)) {
                // Side by side, left to right
                val added = state.scene.elements.drop(before).firstOrNull() ?: continue
                val moved = added.copy(x = x, y = 0.0)
                state.setElements(state.scene.elements.map { if (it.id == added.id) moved else it })
                x += added.width + 40
            }
        }
        content.text?.let { text ->
            val y = if (content.images.isEmpty()) 0.0 else (state.scene.visible.maxOfOrNull { it.y + it.height } ?: 0.0) + 40
            val style = state.style
            val (w, h) = state.metrics.measure(text, style.fontFamily, style.fontSize, 1.25)
            state.add(dev.martinvergara.pizarra.scene.Element(
                id = dev.martinvergara.pizarra.scene.Element.newId(), type = dev.martinvergara.pizarra.scene.ElementType.TEXT,
                x = 0.0, y = y, width = w, height = h, strokeColor = style.strokeColor,
                text = text, originalText = text, fontSize = style.fontSize, fontFamily = style.fontFamily,
            ))
        }
        state.selection = emptySet()
    }

    /** Keeps PNG, JPEG, WebP and GIF as they are; anything else (HEIC…) becomes JPEG. Huge images are scaled down. */
    private fun prepareImage(bytes: ByteArray): Triple<ByteArray, String, Bitmap>? {
        val bmp = decode(bytes) ?: return null
        val ext = when {
            bytes.size > 8 && bytes[0] == 0x89.toByte() && bytes[1] == 'P'.code.toByte() -> "png"
            bytes.size > 3 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte() -> "jpg"
            bytes.size > 12 && String(bytes, 8, 4, Charsets.US_ASCII) == "WEBP" -> "webp"
            bytes.size > 3 && String(bytes, 0, 3, Charsets.US_ASCII) == "GIF" -> "gif"
            else -> null
        }
        if (ext != null && bytes.size <= 8 * 1024 * 1024) return Triple(bytes, ext, bmp)
        val out = java.io.ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.JPEG, 90, out)
        return Triple(out.toByteArray(), "jpg", bmp)
    }

    private fun sha1(bytes: ByteArray): String =
        java.security.MessageDigest.getInstance("SHA-1").digest(bytes).joinToString("") { "%02x".format(it) }

    // ---- Obsidian ----

    /** Saves a new drawing first, so it has a file to link to. */
    suspend fun ensureSaved(): DrawingRef? {
        if (ref == null) saveNow(force = true)
        return ref
    }

    /** Notes in the vault, for linking elements to them. */
    suspend fun notes(): List<String> = store?.notes() ?: emptyList()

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

    // ---- safety net ----

    fun recover() {
        val entry = recoverable ?: return
        val state = editor ?: return
        recoverable = null
        viewModelScope.launch {
            val doc = try { withContext(Dispatchers.Default) { DrawingDocument.parse(entry.text) } } catch (_: Exception) { return@launch }
            state.replaceUndoably(doc.scene.elements)
            loadImages(doc.scene)
            save()
        }
    }

    fun discardRecovery() {
        val entry = recoverable ?: return
        recoverable = null
        viewModelScope.launch { journal.clear(entry.key) }
    }

    fun editAnyway() {
        editor?.readOnly = false
        newerFormat = false
    }

    suspend fun versions(): List<dev.martinvergara.pizarra.storage.LocalHistory.Version> =
        ref?.uri?.let { history.list(it) } ?: emptyList()

    /** Puts an older version back as one undoable change; the current one is kept in the history first. */
    fun restore(version: dev.martinvergara.pizarra.storage.LocalHistory.Version) {
        val state = editor ?: return
        val current = ref ?: return
        viewModelScope.launch {
            val now = withContext(Dispatchers.Default) { document.withScene(state.scene).serialize() }
            history.snapshot(current.uri, current.name, now, force = true)
            val doc = try { withContext(Dispatchers.Default) { DrawingDocument.parse(history.read(version)) } } catch (_: Exception) { return@launch }
            state.replaceUndoably(doc.scene.elements)
            loadImages(doc.scene)
            save()
        }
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
        val state = editor
        val uri = ref?.uri
        if (state != null && uri != null) dev.martinvergara.pizarra.storage.UndoCache.put(uri, state.history())
        editor?.let { state -> val memory = ToolMemory.of(state).encode(); AppScope.scope.launch { settings.saveToolMemory(memory) } }
        super.onCleared()
    }
}
