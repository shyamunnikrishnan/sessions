package app.readingclock.data

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.room.withTransaction
import app.readingclock.domain.ReadingSpeed
import app.readingclock.domain.UndoRestore
import app.readingclock.timer.TimerRepository
import java.io.File
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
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

    /**
     * A checked backup, waiting for the user to confirm. [nothingHere]: the app has no books or reading to lose.
     * [undoes]: it is what was there before the last restore. [undoStays]: restoring it leaves the undo
     * of the restore before, as nothing is new since.
     */
    class Pending internal constructor(
        internal val data: BackupData, val current: Counts, val timerRunning: Boolean, val nothingHere: Boolean = false, val undoes: Boolean = false,
        val undoStays: Boolean = false,
    ) {
        val createdEpochMs: Long get() = data.createdEpochMs
        val holds: Counts get() = Counts(data.books.size, data.sessions.size)
    }

    private val covers = File(context.filesDir, "covers")

    /** Covers of the backup being looked at. In app files, not the cache, so Android can't clear it midway. */
    private val staging = File(context.noBackupFilesDir, "restore-covers")

    /** What a restore replaced, as a backup of its own. Its date is when that was. */
    private val replaced = File(context.noBackupFilesDir, "before-restore.zip")
    /** The same while it is written, and until the restore has worked. */
    private val replacing = File(context.noBackupFilesDir, "before-restore.part")

    /** The [fingerprintOfReading] the last restore put in, to tell whether anything was read, added or finished since. */
    private val restoredMark = File(context.noBackupFilesDir, "before-restore.mark")

    private val _undoUntil = MutableStateFlow<Long?>(null)

    /** Until when the last restore can be undone; null when it can't, and until [checkUndo] has looked. */
    val undoUntil: StateFlow<Long?> = _undoUntil.asStateFlow()

    fun suggestedName(): String = "sessions-backup-${LocalDate.now()}.zip"

    /**
     * Writes a backup to [target], but only after checking that it can be read back. With [readBack]
     * the file in [target] is compared too; that is for folders on the phone, as an online one may not
     * have it ready yet.
     */
    suspend fun save(target: Uri, readBack: Boolean = false): Saved = withContext(Dispatchers.IO) { files.withLock { write(target, readBack) } }

    private suspend fun write(target: Uri, readBack: Boolean): Saved {
        val temp = File.createTempFile("backup", ".zip", context.cacheDir)
        try {
            val data = writeChecked(temp) { timer.exclusively { snapshot() } }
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
        }
    }

    /** Writes what [take] gives to [file], a backup, and reads that back. */
    private suspend fun writeChecked(file: File, take: suspend () -> BackupData): BackupData {
        val check = File(context.cacheDir, "backup-check").apply { deleteRecursively(); mkdirs() }
        try {
            val data = try {
                pack(file, take())
            } catch (e: FileNotFoundException) {
                pack(file, take()) // a cover was replaced just then; the new one is there now
            }
            if (file.inputStream().use { BackupArchive.read(it, check) } != data) throw IOException("The backup doesn't match")
            return data
        } finally {
            check.deleteRecursively()
        }
    }

    private fun pack(file: File, data: BackupData): BackupData {
        file.outputStream().use { out -> BackupArchive.write(out, data) { File(covers, it.removePrefix(BackupFormat.COVER_DIR)) } }
        return data
    }

    private fun sameAsWritten(target: Uri, temp: File): Boolean {
        val written = context.contentResolver.openInputStream(target) ?: return false
        return written.use { sha256(it) } == temp.inputStream().use { sha256(it) }
    }

    /** Of what a backup made now would hold. */
    suspend fun fingerprint(): String = withContext(Dispatchers.IO) { fingerprint(timer.exclusively { snapshot() }) }

    /** Covers are only named in the data, but a replaced cover always gets a new name. */
    private fun fingerprint(data: BackupData): String =
        sha256(BackupFormat.encode(data.copy(createdEpochMs = 0)).byteInputStream())

    /**
     * Of the reading, and of which books there are and which are finished. Settings are left out, and the
     * rest of a book, which the page lookup fills in by itself. After an update of the app it may differ
     * for the same reading, which then counts as changed.
     */
    private fun fingerprintOfReading(books: List<Book>, sessions: List<Session>, adjustments: List<Adjustment>, reads: List<PastRead>): String =
        fingerprint(
            BackupData(
                0, Settings(),
                books.sortedBy { it.id }.map { Book(it.id, "", spineColor = "", status = it.status, createdEpochMs = 0, finishedEpochMs = it.finishedEpochMs) },
                sessions.sortedBy { it.id }, adjustments.sortedBy { it.id }, emptyList(), reads.sortedBy { it.id },
            ),
        )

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

    /** Only within [TimerRepository.exclusively]. */
    private suspend fun snapshot(): BackupData {
        val settings = prefs.current()
        val raw = db.withTransaction {
            BackupData(
                System.currentTimeMillis(), settings,
                db.books().all(), db.sessions().all(), db.adjustments().all(), db.dailyGoals().all(),
                db.reads().all(),
            )
        }
        return BackupFormat.prepare(raw) { uri ->
            Uri.parse(uri).path?.let(::File)
                ?.takeIf { it.parentFile == covers && it.isFile }
                ?.let { BackupFormat.COVER_DIR + it.name }
                ?.takeIf(BackupFormat::isCoverPath)
        }
    }

    /** Reads and checks all of [source]. Changes nothing the user can see. */
    suspend fun open(source: Uri): Pending =
        open(undoes = false) { context.contentResolver.openInputStream(source) ?: throw IOException("Couldn't open the file") }

    /** The same with what was there before the last restore, to undo that one. */
    suspend fun openReplaced(): Pending = open(undoes = true) { replaced.inputStream() }

    private suspend fun open(undoes: Boolean, input: () -> InputStream): Pending = withContext(Dispatchers.IO) {
        discard()
        staging.mkdirs()
        try {
            val data = input().use { BackupArchive.read(it, staging) }
            val now = Counts(db.books().all().size, db.sessions().all().size)
            Pending(data, now, db.sessions().active() != null, nothingHere = nothingHere(), undoes = undoes, undoStays = !undoes && nothingNewSinceRestore())
        } catch (e: Exception) {
            discard()
            throw e
        }
    }

    /** Forgets a backup that was opened but not restored. */
    fun discard() {
        staging.deleteRecursively()
    }

    private suspend fun nothingHere() =
        db.books().all().isEmpty() && db.sessions().all().isEmpty() && db.adjustments().all().isEmpty()

    /** What is in the app is then only what the last restore put in, and what that one replaced is still kept. */
    private suspend fun nothingNewSinceRestore(): Boolean {
        if (!replaced.isFile || !restoredMark.isFile) return false
        val now = fingerprintOfReading(db.books().all(), db.sessions().all(), db.adjustments().all(), db.reads().all())
        return runCatching { restoredMark.readText() }.getOrNull() == now
    }

    /** What is there now couldn't be kept for undoing the restore, so nothing was restored. */
    class NotKeptException internal constructor(cause: Throwable) : Exception(cause)

    /**
     * Replaces all books, sessions, adjustments, goals, settings and picked covers. If anything
     * fails, the database rolls back, the settings are put back and the old covers are still there.
     * The caller runs `TimerEffects.refresh()` afterwards.
     *
     * What is there now is kept for a week, to undo this. If it can't be, [NotKeptException] is thrown
     * and [pending] can be restored again with [keep] off. There is one such copy at a time, and none
     * after undoing. An older copy stays, with its own date, when nothing newer is lost: the app is empty,
     * or nothing was read, added or finished since the restore it is from. So after a wrong file and then the right one,
     * undoing still leads back to the start.
     */
    suspend fun restore(pending: Pending, keep: Boolean = true) = withContext(Dispatchers.IO + NonCancellable) {
        files.withLock {
            lookForUndo()
            try {
                // One turn for both, so that nothing can be logged after the copy and lost.
                timer.exclusively {
                    val empty = nothingHere()
                    val olderStays = replaced.isFile && !pending.undoes && (empty || nothingNewSinceRestore())
                    val copy = keep && !pending.undoes && !empty && !olderStays
                    if (copy) keepReplaced()
                    replaceAll(pending) {
                        val kept = olderStays || (copy && runCatching { Files.move(replacing.toPath(), replaced.toPath(), StandardCopyOption.REPLACE_EXISTING) }.isSuccess)
                        if (kept) markRestored(pending.data) else replaced.delete()
                    }
                }
            } finally {
                lookForUndo()
            }
        }
    }

    private suspend fun keepReplaced() {
        try {
            writeChecked(replacing) { snapshot() }
            // It has to be on the disk before the data it was made from goes.
            FileOutputStream(replacing, true).use { it.fd.sync() }
        } catch (e: Exception) {
            throw NotKeptException(e)
        }
    }

    /** The restore is done, so this can't fail it: without the mark, the next one makes a new copy. */
    private fun markRestored(data: BackupData) {
        runCatching { restoredMark.writeText(fingerprintOfReading(data.books, data.sessions, data.adjustments, data.reads)) }
            .onFailure { restoredMark.delete() }
    }

    /** Looks whether the last restore can still be undone. Once its week is over, the copy is deleted. */
    suspend fun checkUndo() = withContext(Dispatchers.IO) { files.withLock { lookForUndo() } }

    private fun lookForUndo() {
        replacing.delete() // of a restore that failed or was cut off
        if (replaced.isFile && UndoRestore.over(replaced.lastModified(), System.currentTimeMillis())) replaced.delete()
        if (!replaced.isFile) restoredMark.delete()
        _undoUntil.value = if (replaced.isFile) UndoRestore.until(replaced.lastModified()) else null
    }

    /** Only within [TimerRepository.exclusively]. [onReplaced] comes the moment it is final. */
    private suspend fun replaceAll(pending: Pending, onReplaced: () -> Unit) {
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
        onReplaced()
        oldFiles.forEach { it.delete() }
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
        prefs.setReadingTime(s.timeBasis, s.timeSpan, s.minutesAWeek)
        prefs.setShowUsualSpeed(s.showUsualSpeed)
        prefs.setUsualLine(s.usualLine)
        prefs.setPaceInWords(s.paceInWords)
        prefs.setShortBreakMinutes(s.shortBreakMinutes)
        prefs.setActiveBookId(s.activeBookId)
    }
}
