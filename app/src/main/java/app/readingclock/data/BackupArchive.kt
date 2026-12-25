package app.readingclock.data

import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipException
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** The backup zip: `backup.json` plus the picked covers under `covers/`. */
object BackupArchive {
    private const val JSON = "backup.json"

    /** Sizes are counted while unpacking, so a zip that lies about them is still caught. */
    private const val MAX_JSON_BYTES = 16L * 1024 * 1024
    private const val MAX_COVER_BYTES = 10L * 1024 * 1024
    private const val MAX_TOTAL_BYTES = 512L * 1024 * 1024
    private const val MAX_ENTRIES = 20_000

    /** [coverFile] gives the image for a path such as "covers/book_3_1734.jpg". */
    fun write(out: OutputStream, data: BackupData, coverFile: (String) -> File) {
        val zip = ZipOutputStream(out)
        zip.putNextEntry(ZipEntry(JSON))
        zip.write(BackupFormat.encode(data).toByteArray(Charsets.UTF_8))
        zip.closeEntry()
        data.coverPaths().forEach { path ->
            zip.putNextEntry(ZipEntry(path))
            coverFile(path).inputStream().use { it.copyTo(zip) }
            zip.closeEntry()
        }
        zip.finish()
        zip.flush()
    }

    /**
     * Reads and checks a whole backup, unpacking its covers into the empty folder [coversTo] under
     * their plain file names. Nothing else is written. Throws [BackupException] for a file that
     * can't be restored.
     */
    fun read(input: InputStream, coversTo: File): BackupData {
        var json: String? = null
        val covers = HashSet<String>()
        try {
            val zip = ZipInputStream(input)
            var budget = MAX_TOTAL_BYTES
            var entries = 0
            while (true) {
                val entry = zip.nextEntry ?: break
                if (++entries > MAX_ENTRIES) throw BackupException.damaged()
                val name = entry.name
                val used = when {
                    name == JSON -> {
                        if (json != null) throw BackupException.damaged()
                        val bytes = ByteArrayOutputStream()
                        val n = zip.copyAtMost(bytes, minOf(MAX_JSON_BYTES, budget))
                        json = bytes.toString("UTF-8")
                        n
                    }
                    // Only plain names LocalCovers makes match, so no path can leave the folder.
                    BackupFormat.isCoverPath(name) -> {
                        if (!covers.add(name)) throw BackupException.damaged()
                        File(coversTo, name.removePrefix(BackupFormat.COVER_DIR)).outputStream()
                            .use { zip.copyAtMost(it, minOf(MAX_COVER_BYTES, budget)) }
                    }
                    // Files a zip tool added are skipped, but still count towards the limit.
                    else -> zip.copyAtMost(null, budget)
                }
                budget -= used
            }
        } catch (e: ZipException) {
            throw BackupException.damaged(e)
        } catch (e: EOFException) {
            throw BackupException.damaged(e)
        } catch (e: IllegalArgumentException) { // an entry name that isn't valid text
            throw BackupException.damaged(e)
        }
        val data = BackupFormat.decode(json ?: throw BackupException.notABackup())
        if (!covers.containsAll(data.coverPaths())) throw BackupException.damaged()
        return data
    }

    private fun InputStream.copyAtMost(out: OutputStream?, limit: Long): Long {
        val buffer = ByteArray(16 * 1024)
        var total = 0L
        while (true) {
            val n = read(buffer)
            if (n < 0) return total
            total += n
            if (total > limit) throw BackupException.damaged()
            out?.write(buffer, 0, n)
        }
    }
}

/** The picked covers a backup refers to, as paths in the zip. */
fun BackupData.coverPaths(): Set<String> = books.mapNotNull { it.coverUrl }.filter(BackupFormat::isCoverPath).toSet()
