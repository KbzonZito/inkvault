package dev.martinvergara.pizarra.ui.gallery

import android.app.Application
import android.graphics.Bitmap
import android.util.LruCache
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.martinvergara.pizarra.excalidraw.DrawingDocument
import dev.martinvergara.pizarra.render.Exporter
import dev.martinvergara.pizarra.render.Fonts
import dev.martinvergara.pizarra.render.SceneRenderer
import dev.martinvergara.pizarra.settings.Paper
import dev.martinvergara.pizarra.storage.DrawingRef
import dev.martinvergara.pizarra.storage.DrawingStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import dev.martinvergara.pizarra.excalidraw.DrawingInfo
import dev.martinvergara.pizarra.render.ImageSource
import dev.martinvergara.pizarra.storage.DrawingIndex
import dev.martinvergara.pizarra.storage.decodeImage
import dev.martinvergara.pizarra.storage.imageBytes
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File

class GalleryViewModel(app: Application) : AndroidViewModel(app) {
    var drawings by mutableStateOf<List<DrawingRef>>(emptyList())
        private set
    var loading by mutableStateOf(true)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    /** Every folder of the vault, for moving drawings ("" is the root). */
    var folders by mutableStateOf<List<String>>(listOf(""))
        private set
    val thumbnails = mutableStateMapOf<String, Bitmap?>()

    /** The words and tags of each drawing, by uri. Fills in after the list does. */
    var infos by mutableStateOf<Map<String, DrawingInfo>>(emptyMap())
        private set
    /** The last delete or move, while it can be undone. */
    var done by mutableStateOf<Done?>(null)
        private set

    /** Drawings [before] and [after] being deleted, or moved to [folder] when it is not null. */
    class Done(val before: List<DrawingRef>, val after: List<DrawingRef>, val folder: String?)

    private var index: DrawingIndex? = null
    private var indexing: Job? = null
    private var store: DrawingStore? = null
    private var storeKey: String? = null
    private val fonts by lazy { Fonts(app) }
    private val memory = LruCache<String, Bitmap>(48)
    private val limiter = Semaphore(2)
    private val thumbDir = File(app.cacheDir, "thumbs").apply { mkdirs() }
    var dark by mutableStateOf(false)

    fun bind(vaultUri: String?, folder: String) {
        val key = "$vaultUri|$folder"
        if (key == storeKey) return
        storeKey = key
        store = DrawingStore.of(getApplication(), vaultUri, folder)
        index = DrawingIndex(getApplication(), vaultUri ?: "local")
        infos = emptyMap()
        done = null
        refresh()
    }

    private var seen = DrawingStore.changes.value

    /** Lists again only if the editor wrote something since the last time. */
    fun refreshIfChanged(version: Int) { if (version != seen) refresh() }

    fun refresh(): Job {
        val st = store ?: return Job().apply { complete() }
        seen = DrawingStore.changes.value
        return viewModelScope.launch {
            loading = true
            error = null
            drawings = try { st.list() } catch (e: Exception) { error = e.message ?: "Error"; emptyList() }
            folders = st.folders
            loading = false
            // Reading the texts can wait: the list is already there
            val list = drawings
            indexing?.cancel()
            indexing = viewModelScope.launch { index?.update(list, st)?.let { infos = it } }
        }
    }

    // Bump the version when rendering changes, so old cached thumbnails are redrawn
    private fun thumbKey(ref: DrawingRef, large: Boolean) = "v3_${ref.uri.hashCode()}_${ref.lastModified}_${if (dark) "d" else "l"}${if (large) "_big" else ""}"

    /** Renders the thumbnail once and keeps it in memory and on disk, keyed by modification time. */
    fun requestThumbnail(ref: DrawingRef, large: Boolean = false) {
        val key = thumbKey(ref, large)
        if (thumbnails.containsKey(key)) return
        memory.get(key)?.let { thumbnails[key] = it; return }
        thumbnails[key] = null
        val st = store ?: return
        viewModelScope.launch {
            val bmp = limiter.withPermit {
                withContext(Dispatchers.IO) {
                    val file = File(thumbDir, "$key.png")
                    if (file.exists()) return@withContext android.graphics.BitmapFactory.decodeFile(file.path)
                    try {
                        val doc = DrawingDocument.parse(st.read(ref.uri))
                        val renderer = SceneRenderer(fonts).also {
                            it.dark = dark
                            // No paper in the picture, so changing papers does not redraw the gallery
                            it.paper = if (dark) Paper.Night else Paper.White
                            it.transparent = true
                        }
                        Exporter.thumbnail(doc.scene, renderer, if (large) 1200 else 480)?.also { b ->
                            file.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
                        }
                    } catch (_: Exception) {
                        null
                    }
                }
            }
            if (bmp != null) memory.put(key, bmp)
            thumbnails[key] = bmp
        }
    }

    fun thumbnail(ref: DrawingRef, large: Boolean = false): Bitmap? =
        // While the large one is being drawn, the small one stands in
        thumbnails[thumbKey(ref, large)] ?: if (large) thumbnails[thumbKey(ref, false)] else null

    /** [onDone] gets each drawing before and after, so pins can follow it. */
    fun rename(ref: DrawingRef, name: String, onDone: (List<Pair<DrawingRef, DrawingRef>>) -> Unit) = mutate { st ->
        onDone(listOf(ref to st.rename(ref, name)))
    }

    fun move(refs: List<DrawingRef>, folder: String, onDone: (List<Pair<DrawingRef, DrawingRef>>) -> Unit) =
        relocate(refs.filter { it.folder != folder.trim('/') }, folder.trim('/'), onDone) { st, ref -> st.move(ref, folder) }

    fun delete(refs: List<DrawingRef>, onDone: (List<Pair<DrawingRef, DrawingRef>>) -> Unit) =
        relocate(refs, null, onDone) { st, ref -> st.delete(ref) }

    private fun relocate(refs: List<DrawingRef>, folder: String?, onDone: (List<Pair<DrawingRef, DrawingRef>>) -> Unit, one: suspend (DrawingStore, DrawingRef) -> DrawingRef) {
        if (refs.isEmpty()) return
        // They leave the list at once; the list is read again when the files have moved
        if (folder == null) { val gone = refs.mapTo(HashSet()) { it.uri }; drawings = drawings.filter { it.uri !in gone } }
        mutate { st ->
            val pairs = ArrayList<Pair<DrawingRef, DrawingRef>>()
            try { for (ref in refs) pairs.add(ref to one(st, ref)) } finally {
                // If one failed, the ones before it can still be undone
                if (pairs.isNotEmpty()) { onDone(pairs); done = Done(pairs.map { it.first }, pairs.map { it.second }, folder) }
            }
        }
    }

    fun undo(onDone: (List<Pair<DrawingRef, DrawingRef>>) -> Unit) {
        val last = done ?: return
        done = null
        mutate { st ->
            val pairs = ArrayList<Pair<DrawingRef, DrawingRef>>()
            try {
                last.after.forEachIndexed { i, now ->
                    val before = last.before[i]
                    // Coming back from a folder is a move too; both give the drawing its old name
                    pairs.add(now to st.restore(now, before))
                }
            } finally { if (pairs.isNotEmpty()) onDone(pairs) }
        }
    }

    fun forgetUndo(which: Done) { if (done === which) done = null }

    fun duplicate(ref: DrawingRef) = mutate { st ->
        val text = st.read(ref.uri)
        // A copy needs new element ids? No: Obsidian treats files separately, same ids are fine.
        st.create(ref.name + " copy", text)
    }

    /** Pictures of [refs], as they look on white, ready to be shared. */
    suspend fun pictures(refs: List<DrawingRef>): List<Pair<String, ByteArray>> {
        val st = store ?: return emptyList()
        return withContext(Dispatchers.IO) {
            refs.mapNotNull { ref ->
                try {
                    val doc = DrawingDocument.parse(st.read(ref.uri))
                    val images = HashMap<String, Bitmap?>()
                    for (id in doc.scene.visible.mapNotNull { it.fileId }.toSet()) images[id] = doc.imageBytes(id, st, ref)?.let(::decodeImage)
                    val renderer = SceneRenderer(fonts).also { r -> r.images = ImageSource { images[it] } }
                    Exporter.png(doc.scene, renderer)?.let { ref.name + ".png" to Exporter.pngBytes(it) }
                } catch (_: Exception) {
                    null
                }
            }
        }
    }

    private fun mutate(block: suspend (DrawingStore) -> Any?) {
        val st = store ?: return
        viewModelScope.launch {
            val failed = try { block(st); null } catch (e: Exception) { e.message ?: "Error" }
            refresh().join()
            if (failed != null) error = failed
        }
    }
}
