package app.readingclock.data

import android.net.Uri
import androidx.room.Room
import app.readingclock.domain.AccentSource
import app.readingclock.domain.PaceFrom
import app.readingclock.domain.TimeBasis
import app.readingclock.domain.TimeSpan
import app.readingclock.domain.UsualLine
import app.readingclock.timer.TimerRepository
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import java.io.ByteArrayOutputStream
import java.io.File

/** Saving to a file and restoring from it, with the real database, settings and covers. */
@RunWith(RobolectricTestRunner::class)
class RestoreTest {
    private val context = RuntimeEnvironment.getApplication()
    private val covers = File(context.filesDir, "covers")
    private val target = Uri.parse("content://test/backup.zip")
    private val replaced = File(context.noBackupFilesDir, "before-restore.zip")
    private val replacing = File(context.noBackupFilesDir, "before-restore.part")
    private val mark = File(context.noBackupFilesDir, "before-restore.mark")
    private lateinit var db: AppDatabase
    private lateinit var prefs: AppPrefs
    private lateinit var backup: Backup

    @Before fun open() = runBlocking {
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        prefs = AppPrefs(context)
        backup = Backup(context, db, prefs, TimerRepository(db, prefs))
        covers.deleteRecursively()
        replaced.deleteRecursively()
        replacing.deleteRecursively()
        mark.delete()
        covers.mkdirs()
        fill()
    }

    @After fun close() = db.close()

    private suspend fun fill() {
        val photo = File(covers, "book_1_100.jpg").apply { writeBytes(byteArrayOf(-1, -40, -1, 1, 2, 3)) }
        db.books().insert(Book(1, "Emma", coverUrl = Uri.fromFile(photo).toString(), spineColor = "#A94F35", createdEpochMs = 5, totalPages = 300, wordCount = 90_000))
        db.books().insert(Book(2, "Dune", spineColor = "#123456", status = BookStatus.FINISHED, createdEpochMs = 6, finishedEpochMs = 9_000))
        db.reads().insert(PastRead(4, 2, 1, 2_000))
        db.sessions().insert(Session(1, "2026-12-26", 1, 1_000_000, 2_000_000, 30, fromPage = 4))
        db.sessions().insert(Session(2, "2026-12-26", 2, 3_000_000, 4_000_000, 90, readId = 4))
        db.adjustments().insert(Adjustment(1, "2026-12-26", 1, 60, 2_500_000))
        db.dailyGoals().upsert(DailyGoal("2026-12-26", 1800))
        prefs.setGoalSeconds(1800)
        prefs.setResetHour(3)
        prefs.setActiveBookId(1)
        prefs.setPaceFrom(PaceFrom.LAST_200)
        prefs.setReadingTime(TimeBasis.CUSTOM, TimeSpan.SEVEN_DAYS, 90)
        prefs.showUsualLine(UsualLine.SO_FAR)
        prefs.setAccent(AccentSource.OWN, "#3E5B6B")
    }

    @Test fun aBackupWithoutHoursClearsThoseOnThePhone() = runBlocking {
        prefs.setReadingTime(TimeBasis.BOOK, TimeSpan.FOUR_WEEKS, null)
        val without = saved()
        prefs.setReadingTime(TimeBasis.CUSTOM, TimeSpan.FOUR_WEEKS, 90)
        restoredOverSomethingElse(without)
        assertNull(prefs.current().minutesAWeek)
    }

    @Test fun switchingTheUsualLineOffKeepsWhichOneItWas() = runBlocking {
        assertEquals(true to UsualLine.SO_FAR, prefs.current().run { showUsualSpeed to usualLine })
        prefs.showUsualLine(null)
        assertEquals(false to UsualLine.SO_FAR, prefs.current().run { showUsualSpeed to usualLine })
        prefs.showUsualLine(UsualLine.AHEAD)
        assertEquals(true to UsualLine.AHEAD, prefs.current().run { showUsualSpeed to usualLine })
    }

    private data class All(val books: List<Book>, val reads: List<PastRead>, val sessions: List<Session>, val adjustments: List<Adjustment>, val goals: List<DailyGoal>, val settings: Settings)

    /** Without the names of the cover files, which are new after a restore. */
    private suspend fun all() = All(
        db.books().all().map { it.copy(coverUrl = it.coverUrl?.let { "a cover" }) }, db.reads().all(), db.sessions().all(), db.adjustments().all(), db.dailyGoals().all(), prefs.current(),
    )

    private suspend fun cover(): ByteArray = File(Uri.parse(db.books().get(1)!!.coverUrl).path!!).readBytes()

    private suspend fun saved(): ByteArray {
        val out = ByteArrayOutputStream()
        shadowOf(context.contentResolver).registerOutputStream(target, out)
        val saved = backup.save(target)
        assertEquals(Backup.Counts(2, 2), saved.holds)
        return out.toByteArray()
    }

    private suspend fun open(file: ByteArray): Backup.Pending {
        shadowOf(context.contentResolver).registerInputStream(target, file.inputStream())
        return backup.open(target)
    }

    private suspend fun somethingElse() {
        db.books().insert(Book(3, "Later", spineColor = "#000000", createdEpochMs = 7))
        db.sessions().insert(Session(3, "2026-12-27", 3, 5_000_000))
        db.sessions().update(db.sessions().get(1)!!.copy(endPage = 77))
        prefs.setGoalSeconds(7200)
        prefs.setActiveBookId(3)
        prefs.setAccent(AccentSource.ORANGE, null)
        File(Uri.parse(db.books().get(1)!!.coverUrl).path!!).writeBytes(byteArrayOf(9))
    }

    @Test fun `a restore brings back everything, and nothing of what came later`() = runBlocking {
        val before = all()
        val file = saved()
        somethingElse()
        val pending = open(file)
        assertTrue(pending.timerRunning)
        assertEquals(Backup.Counts(3, 3), pending.current)
        backup.restore(pending)
        assertEquals(before, all())
        assertArrayEquals(byteArrayOf(-1, -40, -1, 1, 2, 3), cover())
        assertEquals("the old cover is gone", 1, covers.listFiles()!!.size)
    }

    @Test fun `a restore that fails halfway changes nothing`() = runBlocking {
        val file = saved()
        somethingElse()
        val before = all()
        val good = open(file)
        // The goals come last. The same day twice is refused by the database, with everything else already replaced.
        val bad = Backup.Pending(good.data.copy(goals = good.data.goals + good.data.goals), good.current, good.timerRunning)
        assertThrows(Exception::class.java) { runBlocking { backup.restore(bad) } }
        assertEquals(before, all())
        assertArrayEquals(byteArrayOf(9), cover())
        assertEquals(1, covers.listFiles()!!.size)
    }

    @Test fun `a broken file is refused before anything changes`() = runBlocking {
        val file = saved()
        val before = all()
        assertThrows(Exception::class.java) { runBlocking { open(file.copyOf(file.size / 2)) } }
        assertThrows(Exception::class.java) { runBlocking { open(ByteArray(0)) } }
        assertEquals(before, all())
        assertFalse(File(context.noBackupFilesDir, "restore-covers").exists())
    }

    /** Restores [file] over [somethingElse], whose running session is ended so that it can be compared. */
    private suspend fun restoredOverSomethingElse(file: ByteArray): All {
        somethingElse()
        db.sessions().update(db.sessions().get(3)!!.copy(endEpochMs = 6_000_000))
        val before = all()
        backup.restore(open(file))
        return before
    }

    @Test fun `undoing a restore brings everything back, covers and settings too, and can't be undone itself`() = runBlocking {
        val before = restoredOverSomethingElse(saved())
        assertNotNull(backup.undoUntil.value)
        // Read after the restore: it goes.
        db.sessions().insert(Session(9, "2026-12-28", 1, 8_000_000, 8_500_000))
        val undo = backup.openReplaced()
        assertTrue(undo.undoes)
        assertEquals(Backup.Counts(3, 3), undo.holds)
        assertEquals(Backup.Counts(2, 3), undo.current)
        backup.restore(undo)
        assertEquals(before, all())
        assertArrayEquals(byteArrayOf(9), cover())
        assertEquals(1, covers.listFiles()!!.size)
        assertNull(backup.undoUntil.value)
        assertFalse(replaced.exists())
        assertFalse(replacing.exists())
    }

    @Test fun `the time on a running clock comes back as a session`() = runBlocking {
        val file = saved()
        somethingElse()
        backup.restore(open(file))
        backup.restore(backup.openReplaced())
        val session = db.sessions().get(3)!!
        assertEquals(5_000_000, session.startEpochMs)
        assertNotNull(session.endEpochMs)
        assertNull(db.sessions().active())
    }

    @Test fun `a failed restore leaves nothing to undo`() = runBlocking {
        val good = open(saved())
        val bad = Backup.Pending(good.data.copy(goals = good.data.goals + good.data.goals), good.current, good.timerRunning)
        assertThrows(Exception::class.java) { runBlocking { backup.restore(bad) } }
        assertNull(backup.undoUntil.value)
        assertFalse(replaced.exists())
        assertFalse(replacing.exists())
    }

    @Test fun `a failed restore leaves the earlier one to undo`() = runBlocking {
        val file = saved()
        val before = restoredOverSomethingElse(file)
        val good = open(file)
        val bad = Backup.Pending(good.data.copy(goals = good.data.goals + good.data.goals), good.current, good.timerRunning)
        assertThrows(Exception::class.java) { runBlocking { backup.restore(bad) } }
        backup.restore(backup.openReplaced())
        assertEquals(before, all())
    }

    @Test fun `without room for the copy nothing changes, until it is confirmed`() = runBlocking {
        val file = saved()
        val restored = all()
        somethingElse()
        val before = all()
        // A folder in its place: the copy can't be written.
        File(replacing, "x").mkdirs()
        val pending = open(file)
        assertThrows(Backup.NotKeptException::class.java) { runBlocking { backup.restore(pending) } }
        assertEquals(before, all())
        assertArrayEquals(byteArrayOf(9), cover())
        assertNull(backup.undoUntil.value)
        backup.restore(pending, keep = false)
        assertEquals(restored, all())
        assertArrayEquals(byteArrayOf(-1, -40, -1, 1, 2, 3), cover())
        assertNull(backup.undoUntil.value)
    }

    @Test fun `a broken copy changes nothing`() = runBlocking {
        restoredOverSomethingElse(saved())
        val before = all()
        replaced.writeBytes(replaced.readBytes().let { it.copyOf(it.size / 2) })
        assertThrows(Exception::class.java) { runBlocking { backup.openReplaced() } }
        assertEquals(before, all())
        assertArrayEquals(byteArrayOf(-1, -40, -1, 1, 2, 3), cover())
        assertFalse(File(context.noBackupFilesDir, "restore-covers").exists())
    }

    /** A backup with other reading in it, picked by mistake. */
    private suspend fun wrongFile(): ByteArray {
        val file = saved()
        db.sessions().update(db.sessions().get(1)!!.copy(endPage = 12))
        prefs.setGoalSeconds(600)
        val wrong = saved()
        backup.restore(open(file)) // as it was, and with nothing kept from here
        replaced.delete()
        backup.checkUndo()
        return wrong
    }

    @Test fun `after a wrong file and then the right one, undoing leads back to the start`() = runBlocking {
        val wrong = wrongFile()
        val right = saved()
        val start = restoredOverSomethingElse(wrong)
        val made = System.currentTimeMillis() - 60_000
        replaced.setLastModified(made)
        val date = replaced.lastModified()
        // Neither counts as new: the page lookup fills in books by itself.
        db.books().update(db.books().get(2)!!.copy(totalPages = 600))
        prefs.setGoalSeconds(2700)
        repeat(2) {
            val pending = open(right)
            assertTrue(pending.undoStays)
            backup.restore(pending)
            assertEquals("its week isn't prolonged", date, replaced.lastModified())
        }
        assertFalse(replacing.exists())
        backup.restore(backup.openReplaced())
        assertEquals(start, all())
        assertArrayEquals(byteArrayOf(9), cover())
        assertFalse(mark.exists())
    }

    /** After a restore, [change] and another restore, undoing leads back to that change. */
    private fun leadsBackToChange(change: suspend () -> Unit) = runBlocking {
        val wrong = wrongFile()
        val right = saved()
        restoredOverSomethingElse(wrong)
        change()
        val between = all()
        val pending = open(right)
        assertFalse(pending.undoStays)
        backup.restore(pending)
        backup.restore(backup.openReplaced())
        assertEquals(between, all())
    }

    @Test fun `a session logged between two restores comes back`() =
        leadsBackToChange { db.sessions().insert(Session(9, "2026-12-28", 1, 8_000_000, 8_500_000)) }

    @Test fun `a session changed between two restores comes back`() =
        leadsBackToChange { db.sessions().update(db.sessions().get(1)!!.copy(endPage = 50)) }

    @Test fun `an adjustment between two restores comes back`() =
        leadsBackToChange { db.adjustments().insert(Adjustment(9, "2026-12-28", 1, 300, 8_000_000)) }

    @Test fun `a book added between two restores comes back`() =
        leadsBackToChange { db.books().insert(Book(9, "New", spineColor = "#000000", createdEpochMs = 8_000_000)) }

    @Test fun `a book marked finished between two restores comes back`() =
        leadsBackToChange { db.books().update(db.books().get(1)!!.copy(status = BookStatus.FINISHED, finishedEpochMs = 8_000_000)) }

    @Test fun `without its mark the older copy is replaced`() = leadsBackToChange { mark.delete() }

    private suspend fun empty() {
        db.backup().run { clearSessions(); clearAdjustments(); clearGoals(); clearReads(); clearBooks() }
        prefs.setActiveBookId(null)
    }

    @Test fun `an empty app has nothing to undo`() = runBlocking {
        val file = saved()
        empty()
        val pending = open(file)
        assertTrue(pending.nothingHere)
        backup.restore(pending)
        assertNull(backup.undoUntil.value)
        assertFalse(replaced.exists())
    }

    @Test fun `restoring into an emptied app keeps what an earlier restore replaced`() = runBlocking {
        val file = saved()
        val before = restoredOverSomethingElse(file)
        empty()
        backup.restore(open(file))
        backup.restore(backup.openReplaced())
        assertEquals(before, all())
    }

    @Test fun `after a week the copy goes`() = runBlocking {
        restoredOverSomethingElse(saved())
        val week = 7 * 24 * 60 * 60 * 1000L
        replaced.setLastModified(System.currentTimeMillis() - week + 60_000)
        backup.checkUndo()
        assertNotNull(backup.undoUntil.value)
        replaced.setLastModified(System.currentTimeMillis() - week - 60_000)
        backup.checkUndo()
        assertNull(backup.undoUntil.value)
        assertFalse(replaced.exists())
    }
}
