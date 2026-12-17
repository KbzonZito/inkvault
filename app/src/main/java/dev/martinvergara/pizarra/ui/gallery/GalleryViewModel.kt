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
import dev.martinvergara.pizarra.storage.DrawingRef
import dev.martinvergara.pizarra.storage.DrawingStore
import kotlinx.coroutines.Dispatchers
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

    private var store: DrawingStore? = null
    private var storeKey: String? = null
    private val fonts by lazy { Fonts(app) }
    private val memory = LruCache<String, Bitmap>(48)
    private val limiter = Semaphore(2)
    private val thumbDir = File(app.cacheDir, "thumbs").apply { mkdirs() }
    var dark = false

    fun bind(vaultUri: String?, folder: String) {
        val key = "$vaultUri|$folder"
        if (key == storeKey) return
        storeKey = key
        store = DrawingStore.of(getApplication(), vaultUri, folder)
        refresh()
    }

    fun refresh() {
        val st = store ?: return
        viewModelScope.launch {
            loading = true
            error = null
            drawings = try { st.list() } catch (e: Exception) { error = e.message ?: "Error"; emptyList() }
            folders = st.folders
            loading = false
        }
    }

    // Bump the version when rendering changes, so old cached thumbnails are redrawn
    private fun thumbKey(ref: DrawingRef) = "v2_${ref.uri.hashCode()}_${ref.lastModified}_${if (dark) "d" else "l"}"

    /** Renders the thumbnail once and keeps it in memory and on disk, keyed by modification time. */
    fun requestThumbnail(ref: DrawingRef) {
        val key = thumbKey(ref)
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
                        val renderer = SceneRenderer(fonts).also { it.dark = dark }
                        Exporter.thumbnail(doc.scene, renderer, 480)?.also { b ->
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

    fun thumbnail(ref: DrawingRef): Bitmap? = thumbnails[thumbKey(ref)]

    /** [onDone] gets the drawing's new reference, so pins can follow it. */
    fun rename(ref: DrawingRef, name: String, onDone: (DrawingRef) -> Unit = {}) = mutate { st -> st.rename(ref, name).also { withContext(Dispatchers.Main) { onDone(it) } } }
    fun move(ref: DrawingRef, folder: String, onDone: (DrawingRef) -> Unit = {}) = mutate { st -> st.move(ref, folder).also { withContext(Dispatchers.Main) { onDone(it) } } }
    fun delete(ref: DrawingRef) = mutate { it.delete(ref) }
    fun duplicate(ref: DrawingRef) = mutate { st ->
        val text = st.read(ref.uri)
        // A copy needs new element ids? No: Obsidian treats files separately, same ids are fine.
        st.create(ref.name + " copy", text)
    }

    private fun mutate(block: suspend (DrawingStore) -> Any?) {
        val st = store ?: return
        viewModelScope.launch {
            try { block(st) } catch (e: Exception) { error = e.message }
            refresh()
        }
    }
}
