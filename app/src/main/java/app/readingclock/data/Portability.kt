package app.readingclock.data

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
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
import java.time.LocalDate
import java.time.ZoneId

/** Backup, CSV export through the share sheet, copy-as-text, and Goodreads import. */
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
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/csv"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, name)
            clipData = ClipData.newRawUri(name, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(send, name)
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
}
