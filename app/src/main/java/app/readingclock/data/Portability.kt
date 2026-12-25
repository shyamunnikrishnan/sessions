package app.readingclock.data

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.core.content.FileProvider
import app.readingclock.domain.Export
import app.readingclock.domain.GoodreadsImport
import app.readingclock.domain.ImportPlan
import app.readingclock.domain.SpineColors
import app.readingclock.timer.TimerRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.time.LocalDate
import java.time.ZoneId

/** Backup, CSV export and pictures through the share sheet, copy-as-text, and Goodreads import. */
class Portability(
    private val context: Context,
    private val db: AppDatabase,
    private val prefs: AppPrefs,
    private val timer: TimerRepository,
) {
    enum class Kind { PER_DAY, PER_SESSION }

    val backup = Backup(context, db, prefs, timer)
    val autoBackup = AutoBackup(context, prefs, backup)

    private suspend fun dayRows(): List<Export.DayRow> = Export.dayRows(
        db.sessions().all(), db.adjustments().all(), db.dailyGoals().all(),
        prefs.current().effectiveGoalSeconds, System.currentTimeMillis(),
    )

    suspend fun csv(kind: Kind): String = when (kind) {
        Kind.PER_DAY -> Export.perDayCsv(dayRows())
        Kind.PER_SESSION -> Export.perSessionCsv(
            db.sessions().all(), db.adjustments().all(), db.books().all(), db.reads().all(), db.dailyGoals().all(),
            prefs.current().effectiveGoalSeconds, ZoneId.systemDefault(),
        )
    }

    /** Writes the CSV to the app's cache and returns a share-sheet intent for it. */
    suspend fun shareIntent(kind: Kind): Intent {
        val text = csv(kind)
        val name = when (kind) {
            Kind.PER_DAY -> "sessions-days-${LocalDate.now()}.csv"
            Kind.PER_SESSION -> "sessions-all-${LocalDate.now()}.csv"
        }
        val file = withContext(Dispatchers.IO) {
            val dir = File(context.cacheDir, "exports").apply { mkdirs() }
            dir.listFiles()?.forEach { it.delete() }
            File(dir, name).apply { writeText(text, Charsets.UTF_8) }
        }
        return Intent.createChooser(send(file, "text/csv", name).putExtra(Intent.EXTRA_SUBJECT, name), name)
    }

    /**
     * Writes [picture] to the app's cache as [name].png and returns a share-sheet intent for it. Android has no
     * field for alt text, so [description] goes along as the label of the shared item, where an app can read it.
     */
    suspend fun sharePicture(picture: Bitmap, name: String, description: String): Intent {
        val file = withContext(Dispatchers.IO) {
            val all = File(context.cacheDir, "pictures")
            val now = System.currentTimeMillis()
            // The app that got the last one may still be sending it, so only older ones go. For the same
            // reason each has its own folder: the name can come back.
            all.listFiles()?.forEach { if (now - (it.name.toLongOrNull() ?: 0) !in 0..KEEP_PICTURES_MS) it.deleteRecursively() }
            val dir = File(all, now.toString()).apply { mkdirs() }
            File(dir, "$name.png").apply {
                outputStream().use { if (!picture.compress(Bitmap.CompressFormat.PNG, 100, it)) throw IOException("The picture was not written") }
            }
        }
        return Intent.createChooser(send(file, "image/png", description), null)
    }

    /** Gives the app that is picked read access to [file], and to nothing else. */
    private fun send(file: File, mime: String, label: String): Intent {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        return Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = ClipData(label, arrayOf(mime), ClipData.Item(uri))
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    /** Copies the per-day summary to the clipboard. */
    suspend fun copyPerDayText() {
        val text = Export.perDayText(dayRows())
        context.getSystemService(ClipboardManager::class.java)
            .setPrimaryClip(ClipData.newPlainText("Sessions: daily reading", text))
    }

    /** Imports the `currently-reading` shelf of a Goodreads export, filling in books already here. Returns what it did. */
    suspend fun importGoodreads(uri: Uri): ImportPlan {
        val text = withContext(Dispatchers.IO) {
            context.contentResolver.openInputStream(uri)?.use { it.bufferedReader(Charsets.UTF_8).readText() }
        } ?: throw GoodreadsImport.FormatException("Couldn't open that file.")
        val imported = GoodreadsImport.parse(text)
        val plan = GoodreadsImport.plan(imported, db.books().all())
        var t = System.currentTimeMillis()
        plan.toAdd.forEach {
            timer.addBook(
                Book(
                    title = it.title,
                    author = it.author,
                    isbn = it.isbn,
                    coverUrl = GoodreadsImport.coverUrl(it.isbn),
                    spineColor = SpineColors.forBook(it.title, it.author),
                    createdEpochMs = t++,
                    totalPages = it.totalPages,
                ),
            )
        }
        plan.toRestore.forEach { planned -> timer.editBook(planned.id) { GoodreadsImport.merge(it, planned) } }
        return plan
    }

    private companion object {
        const val KEEP_PICTURES_MS = 60 * 60 * 1000L
    }
}
