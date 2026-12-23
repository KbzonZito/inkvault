package dev.martinvergara.pizarra.storage

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import dev.martinvergara.pizarra.excalidraw.DrawingDocument
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive

/** Bytes of an image of the drawing: written inside it, or in the vault file it links to. */
suspend fun DrawingDocument.imageBytes(id: String, store: DrawingStore, from: DrawingRef?): ByteArray? {
    val file = scene.files[id] as? JsonObject
    val dataUrl = file?.get("dataURL")?.jsonPrimitive?.content
    if (dataUrl != null && dataUrl.startsWith("data:")) {
        return try { Base64.decode(dataUrl.substringAfter(','), Base64.DEFAULT) } catch (_: Exception) { null }
    }
    val link = embeddedFiles[id] ?: return null
    return try { store.readLinked(link, from) } catch (_: Exception) { null }
}

/** Decodes an image, at most about 2048 pixels a side. */
fun decodeImage(bytes: ByteArray): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    var sample = 1
    while (bounds.outWidth / sample > 2048 || bounds.outHeight / sample > 2048) sample *= 2
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
}
