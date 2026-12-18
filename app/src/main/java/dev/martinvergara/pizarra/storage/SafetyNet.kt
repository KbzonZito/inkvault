package dev.martinvergara.pizarra.storage

import android.content.Context
import dev.martinvergara.pizarra.editor.EditorState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest

private fun keyOf(uri: String): String =
    MessageDigest.getInstance("SHA-1").digest(uri.toByteArray()).joinToString("") { "%02x".format(it) }.take(20)

/** Writes through a temporary file, so a crash mid-write never leaves half a file. */
private fun File.writeAtomically(text: String) {
    parentFile?.mkdirs()
    val tmp = File(parentFile, "$name.tmp")
    tmp.writeText(text)
    if (!tmp.renameTo(this)) { writeText(text); tmp.delete() }
}

/**
 * Local copies of each drawing, kept in the app (never in the vault): the file as it was when
 * opened, then one at most every [SPACING_MS] while editing. Complements Obsidian Sync's history.
 */
class LocalHistory(context: Context) {
    private val root = File(context.filesDir, "history")

    data class Version(val time: Long, val size: Long, val file: File)

    private fun dir(uri: String) = File(root, keyOf(uri))

    suspend fun list(uri: String): List<Version> = withContext(Dispatchers.IO) {
        dir(uri).listFiles { f -> f.name.endsWith(".md") }.orEmpty()
            .mapNotNull { f -> f.name.removeSuffix(".md").toLongOrNull()?.let { Version(it, f.length(), f) } }
            .sortedByDescending { it.time }
    }

    suspend fun read(v: Version): String = withContext(Dispatchers.IO) { v.file.readText() }

    /** Keeps [text] unless the last copy is the same or newer than [SPACING_MS] (ignored with [force]). */
    suspend fun snapshot(uri: String, name: String, text: String, force: Boolean = false) = withContext(Dispatchers.IO) {
        val d = dir(uri)
        val versions = list(uri)
        val last = versions.firstOrNull()
        val now = System.currentTimeMillis()
        if (last != null && !force && now - last.time < SPACING_MS) return@withContext
        if (last != null && last.size == text.length.toLong() && last.file.readText() == text) return@withContext
        File(d, "$now.md").writeAtomically(text)
        File(d, "name.txt").writeText(name)
        for (old in (versions + Version(now, 0, File(d, "$now.md"))).sortedByDescending { it.time }.drop(KEEP)) old.file.delete()
        prune()
    }

    /** Keeps the whole history under [MAX_BYTES], dropping the oldest copies first. */
    private fun prune() {
        val all = root.walkTopDown().filter { it.isFile && it.name.endsWith(".md") }.sortedByDescending { it.lastModified() }.toList()
        var total = 0L
        for (f in all) {
            total += f.length()
            if (total > MAX_BYTES) f.delete()
        }
    }

    companion object {
        const val SPACING_MS = 10 * 60 * 1000L
        const val KEEP = 30
        const val MAX_BYTES = 200L * 1024 * 1024
    }
}

/**
 * Unsaved work, written a moment after every change and removed once the drawing is saved. If
 * the app is closed by force or crashes before saving, the drawing offers to bring it back.
 */
class RecoveryJournal(context: Context) {
    private val root = File(context.filesDir, "recovery")

    data class Entry(val key: String, val time: Long, val text: String, val name: String)

    /** Key for a drawing file, or for a new drawing not saved yet ("new-…"). */
    fun keyFor(uri: String?, session: String) = if (uri == null) "new-$session" else keyOf(uri)

    suspend fun write(key: String, name: String, text: String) = withContext(Dispatchers.IO) {
        File(root, "$key.md").writeAtomically(text)
        File(root, "$key.name").writeText(name)
    }

    suspend fun read(key: String): Entry? = withContext(Dispatchers.IO) {
        val f = File(root, "$key.md")
        if (!f.isFile) null else Entry(key, f.lastModified(), f.readText(), File(root, "$key.name").takeIf { it.isFile }?.readText().orEmpty())
    }

    suspend fun clear(key: String) = withContext(Dispatchers.IO) {
        File(root, "$key.md").delete()
        File(root, "$key.name").delete()
        Unit
    }

    /** New drawings that were never saved: shown in the gallery to open or discard. */
    suspend fun orphans(): List<Entry> = withContext(Dispatchers.IO) {
        root.listFiles { f -> f.name.startsWith("new-") && f.name.endsWith(".md") }.orEmpty()
            .mapNotNull { read(it.name.removeSuffix(".md")) }
            .sortedByDescending { it.time }
    }
}

/** Undo steps of drawings closed in this session, so reopening one can still undo. */
object UndoCache {
    private val map = object : LinkedHashMap<String, EditorState.History>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, EditorState.History>?) = size > 6
    }

    @Synchronized fun put(uri: String, h: EditorState.History) { map[uri] = h }
    @Synchronized fun take(uri: String): EditorState.History? = map.remove(uri)
}
