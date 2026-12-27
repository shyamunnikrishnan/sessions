package app.readingclock.data

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.room.withTransaction
import app.readingclock.domain.ReadingSpeed
import app.readingclock.timer.TimerRepository
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Saves everything to one zip, and replaces everything from one. */
class Backup(
    private val context: Context,
    private val db: AppDatabase,
    private val prefs: AppPrefs,
    private val timer: TimerRepository,
) {
    data class Counts(val books: Int, val sessions: Int)

    /** A backup that was written. [fingerprint] is the same as long as nothing in the app changes. */
    class Saved internal constructor(val holds: Counts, val fingerprint: String)

    /** One save or restore at a time: they share temporary files, and a restore deletes the covers a save reads. */
    private val files = Mutex()

    /** A checked backup, waiting for the user to confirm. */
    class Pending internal constructor(internal val data: BackupData, val current: Counts, val timerRunning: Boolean) {
        val createdEpochMs: Long get() = data.createdEpochMs
        val holds: Counts get() = Counts(data.books.size, data.sessions.size)
    }

    private val covers = File(context.filesDir, "covers")

    /** Covers of the backup being looked at. In app files, not the cache, so Android can't clear it midway. */
    private val staging = File(context.noBackupFilesDir, "restore-covers")

    fun suggestedName(): String = "sessions-backup-${LocalDate.now()}.zip"

    /**
     * Writes a backup to [target], but only after checking that it can be read back. With [readBack]
     * the file in [target] is compared too; that is for folders on the phone, as an online one may not
     * have it ready yet.
     */
    suspend fun save(target: Uri, readBack: Boolean = false): Saved = withContext(Dispatchers.IO) { files.withLock { write(target, readBack) } }

    private suspend fun write(target: Uri, readBack: Boolean): Saved {
        val temp = File.createTempFile("backup", ".zip", context.cacheDir)
        val check = File(context.cacheDir, "backup-check").apply { deleteRecursively(); mkdirs() }
        try {
            val data = try {
                pack(temp)
            } catch (e: FileNotFoundException) {
                pack(temp) // a cover was replaced just then; the new one is there now
            }
            if (temp.inputStream().use { BackupArchive.read(it, check) } != data) throw IOException("The backup doesn't match")
            try {
                val out = context.contentResolver.openOutputStream(target, "wt") ?: throw IOException("Couldn't open the file")
                out.use { temp.inputStream().use { input -> input.copyTo(it) } }
                if (readBack && !sameAsWritten(target, temp)) throw IOException("The file doesn't match")
            } catch (e: Exception) {
                // Half a backup is worse than none: it looks like one.
                runCatching { DocumentsContract.deleteDocument(context.contentResolver, target) }
                throw e
            }
            return Saved(Counts(data.books.size, data.sessions.size), fingerprint(data))
        } finally {
            temp.delete()
            check.deleteRecursively()
        }
    }

    private suspend fun pack(temp: File): BackupData {
        val data = snapshot()
        temp.outputStream().use { out -> BackupArchive.write(out, data) { File(covers, it.removePrefix(BackupFormat.COVER_DIR)) } }
        return data
    }

    private fun sameAsWritten(target: Uri, temp: File): Boolean {
        val written = context.contentResolver.openInputStream(target) ?: return false
        return written.use { sha256(it) } == temp.inputStream().use { sha256(it) }
    }

    /** Of what a backup made now would hold. */
    suspend fun fingerprint(): String = withContext(Dispatchers.IO) { fingerprint(snapshot()) }

    /** Covers are only named in the data, but a replaced cover always gets a new name. */
    private fun fingerprint(data: BackupData): String =
        sha256(BackupFormat.encode(data.copy(createdEpochMs = 0)).byteInputStream())

    private fun sha256(input: InputStream): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(16 * 1024)
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            digest.update(buffer, 0, n)
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private suspend fun snapshot(): BackupData = timer.exclusively {
        val settings = prefs.current()
        val raw = db.withTransaction {
            BackupData(
                System.currentTimeMillis(), settings,
                db.books().all(), db.sessions().all(), db.adjustments().all(), db.dailyGoals().all(),
                db.reads().all(),
            )
        }
        BackupFormat.prepare(raw) { uri ->
            Uri.parse(uri).path?.let(::File)
                ?.takeIf { it.parentFile == covers && it.isFile }
                ?.let { BackupFormat.COVER_DIR + it.name }
                ?.takeIf(BackupFormat::isCoverPath)
        }
    }

    /** Reads and checks all of [source]. Changes nothing the user can see. */
    suspend fun open(source: Uri): Pending = withContext(Dispatchers.IO) {
        discard()
        staging.mkdirs()
        try {
            val input = context.contentResolver.openInputStream(source) ?: throw IOException("Couldn't open the file")
            val data = input.use { BackupArchive.read(it, staging) }
            Pending(data, Counts(db.books().all().size, db.sessions().all().size), db.sessions().active() != null)
        } catch (e: Exception) {
            discard()
            throw e
        }
    }

    /** Forgets a backup that was opened but not restored. */
    fun discard() {
        staging.deleteRecursively()
    }

    /**
     * Replaces all books, sessions, adjustments, goals, settings and picked covers. If anything
     * fails, the database rolls back, the settings are put back and the old covers are still there.
     * The caller runs `TimerEffects.refresh()` afterwards.
     */
    suspend fun restore(pending: Pending) = withContext(Dispatchers.IO + NonCancellable) {
        files.withLock { replaceAll(pending) }
    }

    private suspend fun replaceAll(pending: Pending) {
        timer.exclusively {
            val oldFiles = covers.listFiles().orEmpty().toList()
            val oldSettings = prefs.current()
            val speedTold = prefs.speedTold()
            val added = mutableListOf<File>()
            try {
                // New names, so the old covers stay until the restore is final and no image cached
                // under the old name is shown.
                covers.mkdirs()
                var stamp = System.currentTimeMillis()
                val books = pending.data.books.map { book ->
                    val path = book.coverUrl?.takeIf(BackupFormat::isCoverPath) ?: return@map book
                    var file: File
                    do file = File(covers, "book_${book.id}_${stamp++}.jpg") while (file.exists())
                    added += file
                    File(staging, path.removePrefix(BackupFormat.COVER_DIR)).copyTo(file)
                    book.copy(coverUrl = Uri.fromFile(file).toString())
                }
                db.withTransaction {
                    val dao = db.backup()
                    dao.clearSessions()
                    dao.clearAdjustments()
                    dao.clearGoals()
                    dao.clearReads()
                    dao.clearBooks()
                    dao.insertBooks(books)
                    dao.insertReads(pending.data.reads)
                    dao.insertSessions(pending.data.sessions)
                    dao.insertAdjustments(pending.data.adjustments)
                    dao.insertGoals(pending.data.goals)
                    // A speed that comes with a backup is nothing new.
                    if (pending.data.run { ReadingSpeed.workedOut(books, reads, sessions, adjustments) } != null) prefs.setSpeedTold(true)
                    // Last, so that failing to write the settings also rolls back the database.
                    writeSettings(pending.data.settings)
                }
            } catch (e: Throwable) {
                added.forEach { it.delete() }
                runCatching { writeSettings(oldSettings) }
                runCatching { prefs.setSpeedTold(speedTold) }
                throw e
            } finally {
                discard()
            }
            oldFiles.forEach { it.delete() }
        }
    }

    private suspend fun writeSettings(s: Settings) {
        prefs.setGoalSeconds(s.goalSeconds)
        prefs.setResetHour(s.resetHour)
        prefs.setStepSeconds(s.stepSeconds)
        prefs.setTheme(s.theme)
        prefs.setOngoingNotification(s.ongoingNotification)
        prefs.setGoalEnabled(s.goalEnabled)
        prefs.setCountUp(s.countUp)
        prefs.setPagePrompt(s.pagePrompt)
        prefs.setTimeLeftAfterMinutes(s.timeLeftAfterMinutes)
        prefs.setTimeLeftEnabled(s.timeLeftEnabled)
        prefs.setAccent(s.accentSource, s.accentColor)
        prefs.setQuietWhileReading(s.quietWhileReading)
        prefs.setPaceFrom(s.paceFrom)
        prefs.setReadingSpeed(s.readingSpeed, s.ownReadingSpeed)
        prefs.setReadingTime(s.timeBasis, s.timeSpan, s.hoursAWeek)
        prefs.setShowUsualSpeed(s.showUsualSpeed)
        prefs.setUsualLine(s.usualLine)
        prefs.setPaceInWords(s.paceInWords)
        prefs.setActiveBookId(s.activeBookId)
    }
}
