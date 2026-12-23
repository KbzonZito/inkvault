package dev.martinvergara.pizarra.ui.components

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File

/** Hands [files] (name and content) to another app, through the app's cache. */
fun shareFiles(context: Context, files: List<Pair<String, ByteArray>>, mime: String) {
    if (files.isEmpty()) return
    val dir = File(context.cacheDir, "exports").apply { mkdirs() }
    dir.listFiles()?.forEach { it.delete() }
    val uris = ArrayList<Uri>()
    for ((name, bytes) in files) {
        val clean = name.replace(Regex("""[\\/:*?"<>|]"""), "-")
        var file = File(dir, clean)
        var i = 1
        // Drawings of different folders can have the same name
        while (file.exists()) file = File(dir, clean.substringBeforeLast('.') + " ${i++}." + clean.substringAfterLast('.'))
        file.writeBytes(bytes)
        uris.add(FileProvider.getUriForFile(context, context.packageName + ".exports", file))
    }
    val intent = if (uris.size == 1) Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris[0])
    else Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
    intent.setType(mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    context.startActivity(Intent.createChooser(intent, null))
}
