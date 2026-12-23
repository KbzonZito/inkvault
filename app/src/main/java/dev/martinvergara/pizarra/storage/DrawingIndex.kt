package dev.martinvergara.pizarra.storage

import android.content.Context
import dev.martinvergara.pizarra.excalidraw.DrawingInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * The words and tags of every drawing, kept in the app's own storage so searching does not read
 * the vault again. Only drawings that changed since the last time are read.
 */
class DrawingIndex(context: Context, vault: String) {
    @Serializable
    private class Entry(val modified: Long, val info: DrawingInfo)

    private val file = File(context.filesDir, "text-index-" + Integer.toHexString(vault.hashCode()) + ".json")
    private val entries = ConcurrentHashMap<String, Entry>()
    private val lock = Mutex()
    private var loaded = false

    /** Brings the index up to date with [drawings] and returns it, by uri. */
    suspend fun update(drawings: List<DrawingRef>, store: DrawingStore): Map<String, DrawingInfo> = lock.withLock {
        withContext(Dispatchers.IO) {
            if (!loaded) {
                loaded = true
                if (file.exists()) runCatching { entries.putAll(Json.decodeFromString<Map<String, Entry>>(file.readText())) }
            }
            val stale = drawings.filter { entries[it.uri]?.modified != it.lastModified }
            val gate = Semaphore(4)
            coroutineScope {
                for (ref in stale) launch {
                    gate.withPermit {
                        // One that cannot be read now is tried again the next time
                        val head = try { store.readHead(ref.uri) } catch (_: Exception) { return@withPermit }
                        entries[ref.uri] = Entry(ref.lastModified, DrawingInfo.parse(head))
                    }
                }
            }
            val here = drawings.mapTo(HashSet()) { it.uri }
            val gone = entries.keys.filter { it !in here }
            // An empty list may be a vault that could not be reached: keep what we know
            if (drawings.isNotEmpty()) gone.forEach(entries::remove)
            if (stale.isNotEmpty() || gone.isNotEmpty() && drawings.isNotEmpty()) runCatching {
                val tmp = File(file.parentFile, file.name + ".tmp")
                tmp.writeText(Json.encodeToString<Map<String, Entry>>(HashMap(entries)))
                tmp.renameTo(file)
            }
            entries.mapValues { it.value.info }
        }
    }
}
