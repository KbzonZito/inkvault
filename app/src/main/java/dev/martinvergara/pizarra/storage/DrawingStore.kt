package dev.martinvergara.pizarra.storage

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileNotFoundException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

const val DRAWING_EXTENSION = ".excalidraw.md"

/** One drawing file. [folder] is its path inside the vault ("" for the root), for display. */
data class DrawingRef(val uri: String, val name: String, val folder: String, val lastModified: Long, val size: Long = 0)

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
    suspend fun delete(ref: DrawingRef)

    /** Moves a drawing into [folder] (a path inside the vault, "" for the root), creating it if needed. */
    suspend fun move(ref: DrawingRef, folder: String): DrawingRef

    /** Every folder seen by the last [list], drawings or not ("" is the root). */
    val folders: List<String>

    /** Writes a sibling file next to a drawing (exports), replacing it if present. */
    suspend fun writeSibling(ref: DrawingRef, fileName: String, mime: String, bytes: ByteArray)

    /** Bytes of a vault file referenced by an `[[link]]` (images), resolved like Obsidian does. */
    suspend fun readLinked(link: String, from: DrawingRef?): ByteArray?

    companion object {
        fun newName(): String = "Drawing " + SimpleDateFormat("yyyy-MM-dd HH.mm.ss", Locale.US).format(Date())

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
    private fun ref(f: File) = DrawingRef(
        Uri.fromFile(f).toString(), f.name.removeSuffix(DRAWING_EXTENSION),
        f.parentFile?.relativeTo(dir)?.path.orEmpty(), f.lastModified(), f.length(),
    )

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
        val dest = unique(target, f.name.removeSuffix(DRAWING_EXTENSION))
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

    override suspend fun lastModified(uri: String) = withContext(Dispatchers.IO) {
        if (isContent(uri)) ContentFiles.lastModified(context, uri) else file(uri).lastModified()
    }

    override suspend fun create(name: String, content: String) = withContext(Dispatchers.IO) {
        val f = unique(dir, DrawingStore.sanitize(name))
        f.writeText(content)
        ref(f)
    }

    private fun unique(parent: File, base: String): File {
        var f = File(parent, base + DRAWING_EXTENSION)
        var i = 1
        while (f.exists()) f = File(parent, "$base ${i++}$DRAWING_EXTENSION")
        return f
    }

    override suspend fun rename(ref: DrawingRef, newName: String) = withContext(Dispatchers.IO) {
        val f = file(ref.uri)
        val target = unique(f.parentFile ?: dir, DrawingStore.sanitize(newName))
        if (!f.renameTo(target)) throw IllegalStateException("Rename failed")
        ref(target)
    }

    override suspend fun delete(ref: DrawingRef) = withContext(Dispatchers.IO) {
        trash.mkdirs()
        val f = file(ref.uri)
        if (!f.renameTo(File(trash, f.name))) f.delete()
        Unit
    }

    override suspend fun writeSibling(ref: DrawingRef, fileName: String, mime: String, bytes: ByteArray) = withContext(Dispatchers.IO) {
        File(file(ref.uri).parentFile, fileName).writeBytes(bytes)
    }

    override suspend fun readLinked(link: String, from: DrawingRef?): ByteArray? = null
}

/**
 * An Obsidian vault through the Storage Access Framework. Listing walks the whole vault with
 * DocumentsContract queries (much faster than DocumentFile), skipping dot folders like .obsidian.
 */
class VaultStore(private val context: Context, private val tree: Uri, private val folder: String) : DrawingStore {
    override val isVault = true
    private val resolver get() = context.contentResolver
    private val rootId = DocumentsContract.getTreeDocumentId(tree)

    /** File name (lowercase) → document ids of images, and path → id, filled while listing. */
    private val imagesByName = HashMap<String, MutableList<Pair<String, String>>>()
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
        val out = ArrayList<DrawingRef>()
        val found = sortedSetOf("")
        imagesByName.clear()
        pathIndex.clear()
        fun walk(id: String, path: String, depth: Int) {
            if (depth > 12) return
            for (c in children(id)) {
                if (c.name.startsWith(".")) continue
                val childPath = if (path.isEmpty()) c.name else "$path/${c.name}"
                if (c.mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                    found.add(childPath)
                    walk(c.id, childPath, depth + 1)
                } else if (c.name.endsWith(DRAWING_EXTENSION)) {
                    out.add(DrawingRef(docUri(c.id).toString(), c.name.removeSuffix(DRAWING_EXTENSION), path, c.modified, c.size))
                } else if (c.name.substringAfterLast('.', "").lowercase() in imageExtensions) {
                    imagesByName.getOrPut(c.name.lowercase()) { ArrayList() }.add(childPath to c.id)
                    pathIndex[childPath.lowercase()] = c.id
                }
            }
        }
        walk(rootId, "", 0)
        folders = found.toList()
        out.sortedByDescending { it.lastModified }
    }

    override suspend fun read(uri: String) = withContext(Dispatchers.IO) { ContentFiles.read(context, uri) }

    override suspend fun write(uri: String, content: String) = withContext(Dispatchers.IO) { ContentFiles.write(context, uri, content) }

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
        val parent = folderId(folder)
        val fileName = uniqueName(parent, DrawingStore.sanitize(name), DRAWING_EXTENSION)
        // A mime type the provider does not map to another extension keeps ".md" as written
        val uri = DocumentsContract.createDocument(resolver, docUri(parent), "application/octet-stream", fileName)
            ?: throw IllegalStateException("Could not create $fileName")
        resolver.openOutputStream(uri, "w")?.use { it.write(content.encodeToByteArray()) }
        val actual = displayName(uri) ?: fileName
        DrawingRef(uri.toString(), actual.removeSuffix(DRAWING_EXTENSION), folder.trim('/'), System.currentTimeMillis())
    }

    private fun displayName(uri: Uri): String? =
        resolver.query(uri, arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }

    override suspend fun rename(ref: DrawingRef, newName: String): DrawingRef = withContext(Dispatchers.IO) {
        val renamed = DocumentsContract.renameDocument(resolver, Uri.parse(ref.uri), DrawingStore.sanitize(newName) + DRAWING_EXTENSION)
            ?: Uri.parse(ref.uri)
        ref.copy(uri = renamed.toString(), name = (displayName(renamed) ?: newName).removeSuffix(DRAWING_EXTENSION))
    }

    /** Moves to the vault's .trash folder, like Obsidian's "Move to Obsidian trash". */
    override suspend fun delete(ref: DrawingRef) = withContext(Dispatchers.IO) {
        val source = Uri.parse(ref.uri)
        val trashId = folderId(".trash")
        val parentId = parentIdOf(ref)
        val moved = try {
            if (parentId != null) DocumentsContract.moveDocument(resolver, source, docUri(parentId), docUri(trashId)) else null
        } catch (_: Exception) {
            null
        }
        if (moved == null) {
            // Provider cannot move: copy into .trash, then delete
            val bytes = resolver.openInputStream(source)?.use { it.readBytes() }
            if (bytes != null) {
                val name = uniqueName(trashId, ref.name, DRAWING_EXTENSION)
                DocumentsContract.createDocument(resolver, docUri(trashId), "application/octet-stream", name)?.let { target ->
                    resolver.openOutputStream(target, "w")?.use { it.write(bytes) }
                }
            }
            DocumentsContract.deleteDocument(resolver, source)
        }
        Unit
    }

    override suspend fun move(ref: DrawingRef, folder: String): DrawingRef = withContext(Dispatchers.IO) {
        val path = folder.trim('/')
        if (path == ref.folder) return@withContext ref
        val targetId = folderId(path)
        val parentId = parentIdOf(ref)
        val source = Uri.parse(ref.uri)
        val fileName = ref.name + DRAWING_EXTENSION
        val taken = children(targetId).any { it.name == fileName }
        val moved = if (!taken && parentId != null) {
            try { DocumentsContract.moveDocument(resolver, source, docUri(parentId), docUri(targetId)) } catch (_: Exception) { null }
        } else null
        val result = moved ?: run {
            // Provider cannot move, or the name is taken there: copy, then delete the original
            val bytes = resolver.openInputStream(source)?.use { it.readBytes() } ?: throw FileNotFoundException(ref.uri)
            val name = uniqueName(targetId, ref.name, DRAWING_EXTENSION)
            val target = DocumentsContract.createDocument(resolver, docUri(targetId), "application/octet-stream", name)
                ?: throw IllegalStateException("Could not create $name")
            resolver.openOutputStream(target, "w")?.use { it.write(bytes) }
            DocumentsContract.deleteDocument(resolver, source)
            target
        }
        val name = (displayName(result) ?: fileName).removeSuffix(DRAWING_EXTENSION)
        DrawingRef(result.toString(), name, path, System.currentTimeMillis(), ref.size)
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
