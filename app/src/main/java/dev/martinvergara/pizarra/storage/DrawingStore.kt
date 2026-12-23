package dev.martinvergara.pizarra.storage

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileNotFoundException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

const val DRAWING_EXTENSION = ".excalidraw.md"
const val MARKDOWN_EXTENSION = ".md"

/**
 * One drawing file. [folder] is its path inside the vault ("" for the root), for display; [ext] is
 * how its file name ends (".excalidraw.md" or ".md"), kept on rename and move.
 */
data class DrawingRef(
    val uri: String, val name: String, val folder: String, val lastModified: Long, val size: Long = 0,
    val ext: String = DRAWING_EXTENSION,
) {
    val fileName get() = name + ext
}

/** Splits "Plan.excalidraw.md" into ("Plan", ".excalidraw.md") and "Plan.md" into ("Plan", ".md"). */
fun splitDrawingName(fileName: String): Pair<String, String> = when {
    fileName.endsWith(DRAWING_EXTENSION, ignoreCase = true) -> fileName.dropLast(DRAWING_EXTENSION.length) to DRAWING_EXTENSION
    fileName.endsWith(MARKDOWN_EXTENSION, ignoreCase = true) -> fileName.dropLast(MARKDOWN_EXTENSION.length) to MARKDOWN_EXTENSION
    else -> fileName to ""
}

/**
 * Whether the start of a Markdown file is an Excalidraw drawing: the plugin marks its files with
 * `excalidraw-plugin` in the frontmatter, whatever the file is called.
 */
fun isExcalidrawMarkdown(head: String): Boolean {
    val text = head.trimStart('\uFEFF', ' ', '\t', '\r', '\n')
    if (!text.startsWith("---")) return false
    val end = Regex("""\r?\n---\s*(\r?\n|$)""").find(text, 3)
    val front = if (end != null) text.substring(3, end.range.first) else text.substring(3)
    return Regex("""(?m)^\s*excalidraw-plugin\s*:""").containsMatchIn(front)
}

/**
 * Where drawings live: an Obsidian vault picked with the system file picker (SAF), or the app's
 * own storage when no vault is connected.
 */
interface DrawingStore {
    val isVault: Boolean

    suspend fun list(): List<DrawingRef>
    suspend fun read(uri: String): String
    suspend fun write(uri: String, content: String)
    suspend fun lastModified(uri: String): Long
    suspend fun create(name: String, content: String): DrawingRef
    suspend fun rename(ref: DrawingRef, newName: String): DrawingRef

    /** The file down to where its drawing data starts: frontmatter and texts, without the heavy part. */
    suspend fun readHead(uri: String): String

    /** Moves a drawing to the trash and returns it there, so [restore] can bring it back. */
    suspend fun delete(ref: DrawingRef): DrawingRef

    /** Brings [trashed] back to where [original] was. */
    suspend fun restore(trashed: DrawingRef, original: DrawingRef): DrawingRef

    /** Moves a drawing into [folder] (a path inside the vault, "" for the root), creating it if needed. */
    suspend fun move(ref: DrawingRef, folder: String): DrawingRef

    /** Every folder seen by the last [list], drawings or not ("" is the root). */
    val folders: List<String>

    /** Name for a new drawing, following the Excalidraw plugin's settings when the vault has them. */
    suspend fun suggestedName(): String = newName()

    /** Where the next new drawing will go ("" is the root). */
    suspend fun newFolder(): String = ""

    /** Writes a sibling file next to a drawing (exports), replacing it if present. */
    suspend fun writeSibling(ref: DrawingRef, fileName: String, mime: String, bytes: ByteArray)

    /** Bytes of a vault file referenced by an `[[link]]` (images), resolved like Obsidian does. */
    suspend fun readLinked(link: String, from: DrawingRef?): ByteArray?

    /** Notes in the vault (paths without ".md"), for links; empty outside a vault. */
    suspend fun notes(): List<String> = emptyList()

    companion object {
        private val version = MutableStateFlow(0)

        /** Goes up when the editor finishes writing, so the gallery knows its list is old. */
        val changes: StateFlow<Int> get() = version
        fun notifyChanged() = version.update { it + 1 }

        fun newName(): String = "Drawing " + SimpleDateFormat("yyyy-MM-dd HH.mm.ss", Locale.US).format(Date())

        /** Converts a moment.js date format (what the plugin stores) into a [SimpleDateFormat] pattern. */
        fun momentToJava(moment: String): String {
            val out = StringBuilder()
            var i = 0
            val tokens = listOf(
                "YYYY" to "yyyy", "YY" to "yy", "MMMM" to "MMMM", "MMM" to "MMM", "MM" to "MM", "M" to "M",
                "Do" to "d", "DD" to "dd", "D" to "d", "dddd" to "EEEE", "ddd" to "EEE", "HH" to "HH", "H" to "H",
                "hh" to "hh", "h" to "h", "mm" to "mm", "m" to "m", "ss" to "ss", "s" to "s", "A" to "a", "a" to "a",
            )
            while (i < moment.length) {
                if (moment[i] == '[') {
                    val close = moment.indexOf(']', i + 1).takeIf { it > 0 } ?: moment.length
                    out.append('\'').append(moment.substring(i + 1, close).replace("'", "''")).append('\'')
                    i = close + 1
                    continue
                }
                val t = tokens.firstOrNull { moment.startsWith(it.first, i) }
                if (t != null) { out.append(t.second); i += t.first.length; continue }
                val c = moment[i]
                if (c.isLetter()) out.append('\'').append(c).append('\'') else if (c == '\'') out.append("''") else out.append(c)
                i++
            }
            return out.toString()
        }

        fun of(context: Context, vaultUri: String?, folder: String): DrawingStore =
            if (vaultUri != null) VaultStore(context, Uri.parse(vaultUri), folder) else LocalStore(context)

        fun sanitize(name: String) = name.replace(Regex("""[\\/:*?"<>|#^\[\]]"""), "-").trim().ifEmpty { newName() }
    }
}

private val imageExtensions = setOf("png", "jpg", "jpeg", "gif", "webp", "svg", "bmp", "avif")

class LocalStore(private val context: Context) : DrawingStore {
    private val dir = File(context.filesDir, "drawings").apply { mkdirs() }
    private val trash = File(context.filesDir, "trash")
    override val isVault = false

    private fun file(uri: String) = File(Uri.parse(uri).path ?: throw FileNotFoundException(uri))
    private fun ref(f: File): DrawingRef {
        val (name, ext) = splitDrawingName(f.name)
        return DrawingRef(Uri.fromFile(f).toString(), name, f.parentFile?.relativeTo(dir)?.path.orEmpty(), f.lastModified(), f.length(), ext)
    }

    override var folders: List<String> = listOf("")
        private set

    override suspend fun list() = withContext(Dispatchers.IO) {
        val found = sortedSetOf("")
        val out = dir.walkTopDown().onEnter { it == dir || !it.name.startsWith(".") }.filter { f ->
            if (f.isDirectory && f != dir) found.add(f.relativeTo(dir).path)
            f.isFile && f.name.endsWith(DRAWING_EXTENSION)
        }.map(::ref).toList()
        folders = found.toList()
        out.sortedByDescending { it.lastModified }
    }

    override suspend fun move(ref: DrawingRef, folder: String) = withContext(Dispatchers.IO) {
        val target = File(dir, folder.trim('/')).apply { mkdirs() }
        val f = file(ref.uri)
        if (f.parentFile == target) return@withContext ref
        val (base, ext) = splitDrawingName(f.name)
        val dest = unique(target, base, ext)
        if (!f.renameTo(dest)) throw IllegalStateException("Move failed")
        ref(dest)
    }

    private fun isContent(uri: String) = uri.startsWith("content:")

    override suspend fun read(uri: String) = withContext(Dispatchers.IO) {
        if (isContent(uri)) ContentFiles.read(context, uri) else file(uri).readText()
    }

    override suspend fun write(uri: String, content: String) = withContext(Dispatchers.IO) {
        if (isContent(uri)) { ContentFiles.write(context, uri, content); return@withContext }
        val f = file(uri)
        val tmp = File(f.parentFile, f.name + ".tmp")
        tmp.writeText(content)
        if (!tmp.renameTo(f)) { f.writeText(content); tmp.delete() }
    }

    override suspend fun readHead(uri: String) = withContext(Dispatchers.IO) {
        (if (isContent(uri)) context.contentResolver.openInputStream(Uri.parse(uri)) else file(uri).inputStream())?.use(::readDrawingHead) ?: throw FileNotFoundException(uri)
    }

    override suspend fun lastModified(uri: String) = withContext(Dispatchers.IO) {
        if (isContent(uri)) ContentFiles.lastModified(context, uri) else file(uri).lastModified()
    }

    override suspend fun create(name: String, content: String) = withContext(Dispatchers.IO) {
        val f = unique(dir, DrawingStore.sanitize(name))
        f.writeText(content)
        ref(f)
    }

    private fun unique(parent: File, base: String, ext: String = DRAWING_EXTENSION): File {
        var f = File(parent, base + ext)
        var i = 1
        while (f.exists()) f = File(parent, "$base ${i++}$ext")
        return f
    }

    override suspend fun rename(ref: DrawingRef, newName: String) = withContext(Dispatchers.IO) {
        val f = file(ref.uri)
        val target = unique(f.parentFile ?: dir, DrawingStore.sanitize(newName), ref.ext)
        if (!f.renameTo(target)) throw IllegalStateException("Rename failed")
        ref(target)
    }

    override suspend fun delete(ref: DrawingRef) = withContext(Dispatchers.IO) {
        trash.mkdirs()
        val f = file(ref.uri)
        val target = unique(trash, ref.name, ref.ext)
        if (!f.renameTo(target)) throw IllegalStateException("Delete failed")
        ref.copy(uri = Uri.fromFile(target).toString())
    }

    override suspend fun restore(trashed: DrawingRef, original: DrawingRef) = withContext(Dispatchers.IO) {
        val folder = File(dir, original.folder).apply { mkdirs() }
        val target = unique(folder, original.name, original.ext)
        if (!file(trashed.uri).renameTo(target)) throw IllegalStateException("Restore failed")
        ref(target)
    }

    override suspend fun writeSibling(ref: DrawingRef, fileName: String, mime: String, bytes: ByteArray) = withContext(Dispatchers.IO) {
        File(file(ref.uri).parentFile, fileName).writeBytes(bytes)
    }

    override suspend fun readLinked(link: String, from: DrawingRef?): ByteArray? = withContext(Dispatchers.IO) {
        val base = from?.let { file(it.uri).parentFile } ?: dir
        File(base, link.substringBefore('|').substringAfterLast('/').trim()).takeIf { it.isFile }?.readBytes()
    }
}

/**
 * An Obsidian vault through the Storage Access Framework. Listing walks the whole vault with
 * DocumentsContract queries (much faster than DocumentFile), skipping dot folders like .obsidian.
 */
class VaultStore(private val context: Context, private val tree: Uri, private val folder: String) : DrawingStore {
    private val index = MarkdownIndex(context, tree.toString())
    private var plugin: PluginConfig? = null
    private var pluginLoaded = false
    override val isVault = true
    private val resolver get() = context.contentResolver
    private val rootId = DocumentsContract.getTreeDocumentId(tree)

    /** File name (lowercase) → document ids of images, and path → id, filled while listing. */
    private val imagesByName = HashMap<String, MutableList<Pair<String, String>>>()
    private val notePaths = java.util.Collections.synchronizedList(ArrayList<String>())
    private val pathIndex = HashMap<String, String>()

    override var folders: List<String> = listOf("")
        private set

    private data class Child(val id: String, val name: String, val mime: String, val modified: Long, val size: Long)

    private fun children(parentId: String): List<Child> {
        val uri = DocumentsContract.buildChildDocumentsUriUsingTree(tree, parentId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
            DocumentsContract.Document.COLUMN_SIZE,
        )
        val out = ArrayList<Child>()
        resolver.query(uri, projection, null, null, null)?.use { c ->
            while (c.moveToNext()) {
                out.add(Child(c.getString(0), c.getString(1) ?: "", c.getString(2) ?: "", c.getLong(3), c.getLong(4)))
            }
        }
        return out
    }

    private fun docUri(id: String) = DocumentsContract.buildDocumentUriUsingTree(tree, id)

    override suspend fun list(): List<DrawingRef> = withContext(Dispatchers.IO) {
        val out = java.util.Collections.synchronizedList(ArrayList<DrawingRef>())
        val found = sortedSetOf("")
        val unknown = ArrayList<Pair<Child, String>>()
        imagesByName.clear()
        pathIndex.clear()
        notePaths.clear()
        index.load()
        fun walk(id: String, path: String, depth: Int) {
            if (depth > 12) return
            for (c in children(id)) {
                if (c.name.startsWith(".")) continue
                val childPath = if (path.isEmpty()) c.name else "$path/${c.name}"
                if (c.mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                    found.add(childPath)
                    walk(c.id, childPath, depth + 1)
                } else if (c.name.endsWith(DRAWING_EXTENSION, ignoreCase = true)) {
                    out.add(refOf(c, path))
                } else if (c.name.endsWith(MARKDOWN_EXTENSION, ignoreCase = true)) {
                    // Plain notes and drawings share ".md": the frontmatter tells them apart
                    when (index.known(c.id, c.modified)) {
                        true -> out.add(refOf(c, path))
                        false -> notePaths.add(childPath.removeSuffix(MARKDOWN_EXTENSION))
                        null -> unknown.add(c to path)
                    }
                } else if (c.name.substringAfterLast('.', "").lowercase() in imageExtensions) {
                    imagesByName.getOrPut(c.name.lowercase()) { ArrayList() }.add(childPath to c.id)
                    pathIndex[childPath.lowercase()] = c.id
                }
            }
        }
        walk(rootId, "", 0)
        // Read the headers of new or changed notes a few at a time
        val gate = kotlinx.coroutines.sync.Semaphore(8)
        kotlinx.coroutines.coroutineScope {
            for ((c, path) in unknown) launch {
                gate.acquire()
                try {
                    val drawing = isExcalidrawMarkdown(frontmatterOf(c.id))
                    index.put(c.id, c.modified, drawing)
                    if (drawing) out.add(refOf(c, path))
                    else notePaths.add((if (path.isEmpty()) c.name else "$path/${c.name}").removeSuffix(MARKDOWN_EXTENSION))
                } finally {
                    gate.release()
                }
            }
        }
        index.save()
        folders = found.toList()
        out.sortedByDescending { it.lastModified }
    }

    override suspend fun notes(): List<String> {
        if (notePaths.isEmpty()) list()
        return synchronized(notePaths) { notePaths.sortedBy { it.lowercase() } }
    }

    private fun refOf(c: Child, path: String): DrawingRef {
        val (name, ext) = splitDrawingName(c.name)
        return DrawingRef(docUri(c.id).toString(), name, path, c.modified, c.size, ext)
    }

    /** The first few KB of a file: enough for any frontmatter. */
    private fun frontmatterOf(id: String): String = try {
        resolver.openInputStream(docUri(id))?.use { input ->
            val buf = ByteArray(4096)
            var n = 0
            while (n < buf.size) {
                val r = input.read(buf, n, buf.size - n)
                if (r < 0) break
                n += r
            }
            buf.decodeToString(0, n)
        } ?: ""
    } catch (_: Exception) {
        ""
    }

    /** The Excalidraw plugin's settings in `.obsidian`, read once. */
    private fun pluginConfig(): PluginConfig? {
        if (pluginLoaded) return plugin
        pluginLoaded = true
        plugin = try {
            var id = rootId
            for (part in listOf(".obsidian", "plugins", "obsidian-excalidraw-plugin")) {
                id = children(id).firstOrNull { it.name == part && it.mime == DocumentsContract.Document.MIME_TYPE_DIR }?.id ?: return null
            }
            val data = children(id).firstOrNull { it.name == "data.json" } ?: return null
            val text = resolver.openInputStream(docUri(data.id))?.use { it.readBytes().decodeToString() } ?: return null
            PluginConfig.parse(text)
        } catch (_: Exception) {
            null
        }
        return plugin
    }

    override suspend fun newFolder(): String = withContext(Dispatchers.IO) { (pluginConfig()?.folder ?: folder).trim('/') }

    override suspend fun suggestedName(): String = withContext(Dispatchers.IO) {
        pluginConfig()?.newName() ?: DrawingStore.newName()
    }

    override suspend fun read(uri: String) = withContext(Dispatchers.IO) { ContentFiles.read(context, uri) }

    override suspend fun write(uri: String, content: String) = withContext(Dispatchers.IO) { ContentFiles.write(context, uri, content) }

    override suspend fun readHead(uri: String) = withContext(Dispatchers.IO) {
        resolver.openInputStream(Uri.parse(uri))?.use(::readDrawingHead) ?: throw FileNotFoundException(uri)
    }

    override suspend fun lastModified(uri: String): Long = withContext(Dispatchers.IO) { ContentFiles.lastModified(context, uri) }

    /** Finds or creates the folder for new drawings (may be nested, "Excalidraw/Sketches"). */
    private fun folderId(path: String): String {
        var id = rootId
        for (part in path.split('/').map { it.trim() }.filter { it.isNotEmpty() }) {
            val existing = children(id).firstOrNull { it.name == part && it.mime == DocumentsContract.Document.MIME_TYPE_DIR }
            id = existing?.id ?: DocumentsContract.createDocument(resolver, docUri(id), DocumentsContract.Document.MIME_TYPE_DIR, part)
                ?.let { DocumentsContract.getDocumentId(it) } ?: throw IllegalStateException("Could not create $part")
        }
        return id
    }

    private fun uniqueName(parentId: String, base: String, ext: String): String {
        val names = children(parentId).mapTo(HashSet()) { it.name }
        var name = base + ext
        var i = 1
        while (name in names) name = "$base ${i++}$ext"
        return name
    }

    override suspend fun create(name: String, content: String): DrawingRef = withContext(Dispatchers.IO) {
        val config = pluginConfig()
        val folder = config?.folder ?: folder
        val ext = config?.extension ?: MARKDOWN_EXTENSION
        val parent = folderId(folder)
        val fileName = uniqueName(parent, DrawingStore.sanitize(name), ext)
        // A mime type the provider does not map to another extension keeps ".md" as written
        val uri = DocumentsContract.createDocument(resolver, docUri(parent), "application/octet-stream", fileName)
            ?: throw IllegalStateException("Could not create $fileName")
        resolver.openOutputStream(uri, "w")?.use { it.write(content.encodeToByteArray()) }
        val (actual, actualExt) = splitDrawingName(displayName(uri) ?: fileName)
        DrawingRef(uri.toString(), actual, folder.trim('/'), System.currentTimeMillis(), ext = actualExt.ifEmpty { ext })
    }

    private fun displayName(uri: Uri): String? =
        resolver.query(uri, arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }

    override suspend fun rename(ref: DrawingRef, newName: String): DrawingRef = withContext(Dispatchers.IO) {
        val renamed = DocumentsContract.renameDocument(resolver, Uri.parse(ref.uri), DrawingStore.sanitize(newName) + ref.ext)
            ?: Uri.parse(ref.uri)
        ref.copy(uri = renamed.toString(), name = splitDrawingName(displayName(renamed) ?: (newName + ref.ext)).first)
    }

    /** Moves to the vault's .trash folder, like Obsidian's "Move to Obsidian trash". */
    override suspend fun delete(ref: DrawingRef) = move(ref, ".trash")

    override suspend fun restore(trashed: DrawingRef, original: DrawingRef): DrawingRef {
        val back = move(trashed, original.folder)
        // In the trash it may have got a number, if there was another one with its name
        return if (back.name == original.name) back else try { rename(back, original.name) } catch (_: Exception) { back }
    }

    override suspend fun move(ref: DrawingRef, folder: String): DrawingRef = withContext(Dispatchers.IO) {
        val path = folder.trim('/')
        if (path == ref.folder) return@withContext ref
        val targetId = folderId(path)
        val parentId = parentIdOf(ref)
        val source = Uri.parse(ref.uri)
        val fileName = ref.fileName
        val taken = children(targetId).any { it.name == fileName }
        val moved = if (!taken && parentId != null) {
            try { DocumentsContract.moveDocument(resolver, source, docUri(parentId), docUri(targetId)) } catch (_: Exception) { null }
        } else null
        val result = moved ?: run {
            // Provider cannot move, or the name is taken there: copy, then delete the original
            val bytes = resolver.openInputStream(source)?.use { it.readBytes() } ?: throw FileNotFoundException(ref.uri)
            val name = uniqueName(targetId, ref.name, ref.ext)
            val target = DocumentsContract.createDocument(resolver, docUri(targetId), "application/octet-stream", name)
                ?: throw IllegalStateException("Could not create $name")
            resolver.openOutputStream(target, "w")?.use { it.write(bytes) }
            DocumentsContract.deleteDocument(resolver, source)
            target
        }
        val name = splitDrawingName(displayName(result) ?: fileName).first
        DrawingRef(result.toString(), name, path, System.currentTimeMillis(), ref.size, ref.ext)
    }

    private fun parentIdOf(ref: DrawingRef): String? {
        if (ref.folder.isEmpty()) return rootId
        var id = rootId
        for (part in ref.folder.split('/')) {
            id = children(id).firstOrNull { it.name == part && it.mime == DocumentsContract.Document.MIME_TYPE_DIR }?.id ?: return null
        }
        return id
    }

    override suspend fun writeSibling(ref: DrawingRef, fileName: String, mime: String, bytes: ByteArray) = withContext(Dispatchers.IO) {
        val parent = parentIdOf(ref) ?: return@withContext
        val existing = children(parent).firstOrNull { it.name == fileName }
        val uri = existing?.let { docUri(it.id) } ?: DocumentsContract.createDocument(resolver, docUri(parent), mime, fileName) ?: return@withContext
        (try { resolver.openOutputStream(uri, "wt") } catch (_: Exception) { null } ?: resolver.openOutputStream(uri, "w"))?.use { it.write(bytes) }
        Unit
    }

    override suspend fun readLinked(link: String, from: DrawingRef?): ByteArray? = withContext(Dispatchers.IO) {
        if (pathIndex.isEmpty()) list()
        val clean = link.substringBefore('|').substringBefore('#').trim().trimStart('/')
        val id = pathIndex[clean.lowercase()]
            ?: from?.let { pathIndex["${it.folder}/$clean".trimStart('/').lowercase()] }
            ?: imagesByName[clean.substringAfterLast('/').lowercase()]?.let { candidates ->
                // Obsidian prefers the closest file to the note
                candidates.minByOrNull { (path, _) -> if (from != null && path.startsWith(from.folder)) 0 else 1 }?.second
            }
            ?: return@withContext null
        resolver.openInputStream(docUri(id))?.use { it.readBytes() }
    }
}

private val dataHeading = Regex("""(?m)^#{1,2} Drawing[ \t]*\r?\n""")

/** Reads up to the heading of the drawing data, or 1 MB if there is none. */
internal fun readDrawingHead(input: java.io.InputStream): String {
    val out = java.io.ByteArrayOutputStream()
    val buf = ByteArray(16 * 1024)
    while (out.size() < 1024 * 1024) {
        val n = input.read(buf)
        if (n < 0) break
        // The heading is plain ASCII, so it can be looked for before decoding; it may fall between two reads
        val before = out.size()
        out.write(buf, 0, n)
        val tail = String(out.toByteArray(), maxOf(0, before - 64), out.size() - maxOf(0, before - 64), Charsets.ISO_8859_1)
        if (dataHeading.containsMatchIn(tail)) break
    }
    val text = out.toByteArray().decodeToString()
    return dataHeading.find(text)?.let { text.substring(0, it.range.first) } ?: text
}

/**
 * The folder of a document inside its vault, from their ids ("primary:Notes/Vault/Ideas/Plan.md" in
 * "primary:Notes/Vault" is in "Ideas"), or null if the document is somewhere else.
 */
internal fun folderInVault(documentId: String, vaultId: String): String? {
    val root = if (vaultId.endsWith(":")) vaultId else "$vaultId/"
    return if (documentId.startsWith(root)) documentId.removePrefix(root).substringBeforeLast('/', "") else null
}

/** The folder of the drawing at [uri] inside its vault; for files from elsewhere, their own folder. */
fun folderOf(uri: String, vaultUri: String?): String {
    val doc = try { DocumentsContract.getDocumentId(Uri.parse(uri)) } catch (_: Exception) { return "" }
    // Images and links are placed by the path inside the vault, not inside the device's storage
    val vault = try { vaultUri?.let { DocumentsContract.getTreeDocumentId(Uri.parse(it)) } } catch (_: Exception) { null }
    return vault?.let { folderInVault(doc, it) } ?: doc.substringAfter(':', "").substringBeforeLast('/', "")
}

/** Plain content:// file access, for vault documents and files opened from other apps. */
object ContentFiles {
    fun read(context: Context, uri: String): String =
        context.contentResolver.openInputStream(Uri.parse(uri))?.use { it.readBytes().decodeToString() } ?: throw FileNotFoundException(uri)

    fun write(context: Context, uri: String, content: String) {
        val resolver = context.contentResolver
        // "wt" truncates; some providers only know "w", which then also truncates
        val out = try { resolver.openOutputStream(Uri.parse(uri), "wt") } catch (_: Exception) { null }
            ?: resolver.openOutputStream(Uri.parse(uri), "w") ?: throw FileNotFoundException(uri)
        out.use { it.write(content.encodeToByteArray()) }
    }

    fun lastModified(context: Context, uri: String): Long = try {
        context.contentResolver.query(Uri.parse(uri), arrayOf(DocumentsContract.Document.COLUMN_LAST_MODIFIED), null, null, null)?.use { c ->
            if (c.moveToFirst() && !c.isNull(0)) c.getLong(0) else 0L
        } ?: 0L
    } catch (_: Exception) {
        0L
    }

    fun displayName(context: Context, uri: String): String? = try {
        val u = Uri.parse(uri)
        if (u.scheme == "file") {
            u.lastPathSegment
        } else {
            context.contentResolver.query(u, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }
    } catch (_: Exception) {
        null
    }
}

/**
 * The Excalidraw plugin's settings that decide where new drawings go and what they are called,
 * from `.obsidian/plugins/obsidian-excalidraw-plugin/data.json`.
 */
data class PluginConfig(val folder: String, val prefix: String, val dateFormat: String, val extension: String) {
    fun newName(now: Date = Date()): String {
        val date = try {
            if (dateFormat.isBlank()) "" else SimpleDateFormat(DrawingStore.momentToJava(dateFormat), Locale.US).format(now)
        } catch (_: IllegalArgumentException) {
            SimpleDateFormat("yyyy-MM-dd HH.mm.ss", Locale.US).format(now)
        }
        return (prefix + date).trim().ifEmpty { DrawingStore.newName() }
    }

    companion object {
        fun parse(json: String): PluginConfig? = try {
            val o = kotlinx.serialization.json.Json.parseToJsonElement(json) as? kotlinx.serialization.json.JsonObject ?: return null
            fun str(key: String) = (o[key] as? kotlinx.serialization.json.JsonPrimitive)?.takeIf { it.isString }?.content
            fun bool(key: String) = (o[key] as? kotlinx.serialization.json.JsonPrimitive)?.content?.toBooleanStrictOrNull()
            PluginConfig(
                folder = str("folder")?.trim()?.trim('/') ?: "Excalidraw",
                prefix = str("drawingFilenamePrefix") ?: "Drawing ",
                dateFormat = str("drawingFilenameDateTime") ?: "YYYY-MM-DD HH.mm.ss",
                // The plugin's default is ".excalidraw.md"; switched off, drawings are plain ".md"
                extension = if (bool("useExcalidrawExtension") == false) MARKDOWN_EXTENSION else DRAWING_EXTENSION,
            )
        } catch (_: Exception) {
            null
        }
    }
}

/**
 * Which `.md` files of a vault are drawings, by document id and modification time, kept in the
 * app's storage so later listings only read the headers of notes that changed.
 */
class MarkdownIndex(context: Context, vault: String) {
    private val file = File(context.filesDir, "md-index-" + Integer.toHexString(vault.hashCode()) + ".tsv")
    private val entries = java.util.concurrent.ConcurrentHashMap<String, Pair<Long, Boolean>>()
    private var loaded = false
    private var dirty = false

    fun load() {
        if (loaded) return
        loaded = true
        if (!file.exists()) return
        try {
            file.forEachLine { line ->
                val parts = line.split('\t')
                if (parts.size == 3) entries[parts[0]] = parts[1].toLong() to (parts[2] == "1")
            }
        } catch (_: Exception) {
            entries.clear()
        }
    }

    /** True or false when known for this modification time, null when the header must be read. */
    fun known(id: String, modified: Long): Boolean? = entries[id]?.takeIf { it.first == modified }?.second

    fun put(id: String, modified: Long, drawing: Boolean) {
        entries[id] = modified to drawing
        dirty = true
    }

    fun save() {
        if (!dirty) return
        dirty = false
        try {
            val tmp = File(file.parentFile, file.name + ".tmp")
            tmp.bufferedWriter().use { w -> for ((id, v) in entries) w.append(id).append('\t').append(v.first.toString()).append('\t').append(if (v.second) "1" else "0").append('\n') }
            tmp.renameTo(file)
        } catch (_: Exception) {
        }
    }
}
