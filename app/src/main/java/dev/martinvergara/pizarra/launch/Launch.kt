package dev.martinvergara.pizarra.launch

import android.content.Context
import android.content.Intent
import android.net.Uri
import dev.martinvergara.pizarra.MainActivity
import dev.martinvergara.pizarra.storage.DrawingRef

/** What the app was opened for, besides the gallery. */
sealed interface LaunchRequest {
    data class Open(val uri: String) : LaunchRequest
    data object New : LaunchRequest
    /** Something shared from another app; its content waits in [PendingShare]. */
    data object Shared : LaunchRequest
}

/** Images or text shared into Inkvault, picked up by the next new drawing. */
object PendingShare {
    data class Content(val images: List<ByteArray>, val text: String?)

    @Volatile private var content: Content? = null

    fun put(c: Content) { content = c }
    fun take(): Content? = content.also { content = null }

    /** Reads what an ACTION_SEND / SEND_MULTIPLE intent carries, while the permission to read it lasts. */
    fun read(context: Context, intent: Intent): Content? {
        val uris = buildList {
            @Suppress("DEPRECATION")
            when (intent.action) {
                Intent.ACTION_SEND -> (intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM))?.let { add(it) }
                Intent.ACTION_SEND_MULTIPLE -> intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)?.let { addAll(it) }
            }
        }
        val images = uris.take(10).mapNotNull { u ->
            try { context.contentResolver.openInputStream(u)?.use { it.readBytes() } } catch (_: Exception) { null }
        }
        val text = intent.getStringExtra(Intent.EXTRA_TEXT)?.takeIf { it.isNotBlank() }
        return if (images.isEmpty() && text == null) null else Content(images, text)
    }
}

object Launches {
    const val ACTION_NEW_DRAWING = "dev.martinvergara.pizarra.action.NEW_DRAWING"

    fun newDrawing(context: Context): Intent =
        Intent(context, MainActivity::class.java).setAction(ACTION_NEW_DRAWING).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)

    fun open(context: Context, uri: String): Intent =
        Intent(context, MainActivity::class.java).setAction(Intent.ACTION_VIEW).setData(Uri.parse(uri))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_GRANT_READ_URI_PERMISSION)
}

/** Links that take a drawing into Obsidian. */
object ObsidianLinks {
    /** The vault's name, as Obsidian shows it: the picked folder's name. */
    fun vaultName(vaultUri: String?): String? {
        if (vaultUri == null) return null
        val id = try { android.provider.DocumentsContract.getTreeDocumentId(Uri.parse(vaultUri)) } catch (_: Exception) { return null }
        return id.substringAfter(':').trimEnd('/').substringAfterLast('/').ifEmpty { null }
    }

    /** Path inside the vault, as Obsidian links write it (".md" left out). */
    fun linkPath(ref: DrawingRef): String {
        val file = ref.fileName.removeSuffix(".md")
        return if (ref.folder.isEmpty()) file else "${ref.folder}/$file"
    }

    /** `![[Drawing.excalidraw]]`, ready to paste into a note. */
    fun embed(ref: DrawingRef): String = "![[${linkPath(ref)}]]"

    fun openUri(vaultUri: String?, ref: DrawingRef): Uri? {
        val vault = vaultName(vaultUri) ?: return null
        return Uri.Builder().scheme("obsidian").authority("open")
            .appendQueryParameter("vault", vault)
            .appendQueryParameter("file", if (ref.folder.isEmpty()) ref.fileName else "${ref.folder}/${ref.fileName}")
            .build()
    }

    /** Opens a note or URL from an element's link: `[[Note]]`, `obsidian://…` or a web address. */
    fun forElementLink(vaultUri: String?, link: String): Uri? {
        val t = link.trim()
        val wiki = Regex("""^\[\[([^\]|#]+)""").find(t)?.groupValues?.get(1)
        if (wiki != null) {
            val vault = vaultName(vaultUri) ?: return null
            return Uri.Builder().scheme("obsidian").authority("open")
                .appendQueryParameter("vault", vault).appendQueryParameter("file", wiki.trim()).build()
        }
        return when {
            t.startsWith("http://") || t.startsWith("https://") || t.startsWith("obsidian://") || t.startsWith("mailto:") -> Uri.parse(t)
            t.contains('.') && !t.contains(' ') -> Uri.parse("https://$t")
            else -> null
        }
    }
}
