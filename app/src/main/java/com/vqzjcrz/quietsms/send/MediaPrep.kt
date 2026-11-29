package com.vqzjcrz.quietsms.send

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.provider.OpenableColumns
import java.io.ByteArrayOutputStream

class AttachmentTooLargeException(val name: String) : Exception("$name is too large to send as MMS")

/** Reads and (for images) re-compresses attachments to fit the carrier's MMS size limit. */
object MediaPrep {

    class Prepared(val mime: String, val data: ByteArray, val fileName: String)

    fun prepare(context: Context, uris: List<Uri>, budgetBytes: Int, mimeTypes: Map<Uri, String> = emptyMap()): List<Prepared> {
        if (uris.isEmpty()) return emptyList()
        val cr = context.contentResolver
        val items = uris.map { it to (mimeTypes[it] ?: cr.getType(it) ?: "application/octet-stream").lowercase() }
        val images = items.count { (_, m) -> isCompressible(m) }
        val passthroughBytes = items.filter { (_, m) -> !isCompressible(m) }.sumOf { (u, _) -> sizeOf(context, u) }
        val imageBudget = if (images == 0) 0 else ((budgetBytes - passthroughBytes) / images).coerceAtLeast(40_000)

        return items.mapIndexed { i, (uri, mime) ->
            val name = displayName(context, uri)
            if (isCompressible(mime)) {
                val raw = if (mime == "image/gif") readAll(context, uri) else null
                if (raw != null && raw.size <= imageBudget) {
                    Prepared(mime, raw, "image_$i.gif")
                } else {
                    Prepared("image/jpeg", compressImage(context, uri, imageBudget), "image_$i.jpg")
                }
            } else {
                val data = readAll(context, uri)
                if (data.size > budgetBytes) throw AttachmentTooLargeException(name)
                Prepared(mime, data, sanitize(name, i, mime))
            }
        }
    }

    private fun isCompressible(mime: String) = mime.startsWith("image/") && mime != "image/svg+xml"

    private fun compressImage(context: Context, uri: Uri, budget: Int): ByteArray {
        val dims = intArrayOf(2048, 1600, 1280, 1024, 800, 640, 480)
        val qualities = intArrayOf(88, 78, 68, 58, 48)
        var best: ByteArray? = null
        for (d in dims) {
            val bmp = decode(context, uri, d)
            try {
                for (q in qualities) {
                    val out = ByteArrayOutputStream()
                    bmp.compress(Bitmap.CompressFormat.JPEG, q, out)
                    val bytes = out.toByteArray()
                    best = bytes
                    if (bytes.size <= budget) return bytes
                }
            } finally {
                bmp.recycle()
            }
        }
        return best ?: throw AttachmentTooLargeException("Image")
    }

    private fun decode(context: Context, uri: Uri, maxDim: Int): Bitmap {
        val src = ImageDecoder.createSource(context.contentResolver, uri)
        return ImageDecoder.decodeBitmap(src) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val w = info.size.width
            val h = info.size.height
            val scale = maxDim.toFloat() / maxOf(w, h)
            if (scale < 1f) decoder.setTargetSize((w * scale).toInt().coerceAtLeast(1), (h * scale).toInt().coerceAtLeast(1))
        }
    }

    fun readAll(context: Context, uri: Uri): ByteArray =
        context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: ByteArray(0)

    private fun sizeOf(context: Context, uri: Uri): Int {
        try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst() && !c.isNull(0)) return c.getLong(0).toInt()
            }
        } catch (e: Exception) {
            // ignore
        }
        return 0
    }

    fun displayName(context: Context, uri: Uri): String {
        try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst() && !c.isNull(0)) return c.getString(0)
            }
        } catch (e: Exception) {
            // ignore
        }
        return uri.lastPathSegment ?: "attachment"
    }

    private fun sanitize(name: String, i: Int, mime: String): String {
        val clean = name.replace(Regex("[^A-Za-z0-9._-]"), "_").take(40)
        if (clean.contains('.')) return clean
        val ext = mime.substringAfter('/', "bin").substringBefore(';').take(5)
        return "${clean.ifBlank { "file_$i" }}.$ext"
    }
}
