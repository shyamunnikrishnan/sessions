package app.readingclock.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Covers the user picks from their photos. Each is cropped to the 2:3 book shape, scaled to
 * [HEIGHT] pixels and kept as a JPEG in the app's own files, so it works offline and the photo
 * can be deleted from the gallery afterwards.
 */
object LocalCovers {
    private const val HEIGHT = 600
    private const val DIR = "covers"

    suspend fun save(context: Context, bookId: Long, photo: Uri): String = withContext(Dispatchers.IO) {
        val source = ImageDecoder.createSource(context.contentResolver, photo)
        val full = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val scale = (info.size.height / (HEIGHT * 2)).coerceAtLeast(1)
            decoder.setTargetSize(info.size.width / scale, info.size.height / scale)
        }
        // Centre crop to 2:3.
        val targetW = minOf(full.width, full.height * 2 / 3)
        val targetH = minOf(full.height, full.width * 3 / 2)
        val cropped = Bitmap.createBitmap(full, (full.width - targetW) / 2, (full.height - targetH) / 2, targetW, targetH)
        val scaled = Bitmap.createScaledBitmap(cropped, HEIGHT * 2 / 3, HEIGHT, true)
        val dir = File(context.filesDir, DIR).apply { mkdirs() }
        dir.listFiles { f -> f.name.startsWith("book_${bookId}_") }?.forEach { it.delete() }
        val file = File(dir, "book_${bookId}_${System.currentTimeMillis()}.jpg")
        file.outputStream().use { scaled.compress(Bitmap.CompressFormat.JPEG, 85, it) }
        Uri.fromFile(file).toString()
    }

    /** Removes a book's picked cover, if it has one. */
    fun delete(context: Context, bookId: Long) {
        File(context.filesDir, DIR).listFiles { f -> f.name.startsWith("book_${bookId}_") }?.forEach { it.delete() }
    }
}
