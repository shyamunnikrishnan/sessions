package app.readingclock.data

import android.net.Uri
import androidx.room.Room
import app.readingclock.domain.AccentSource
import app.readingclock.domain.PaceFrom
import app.readingclock.timer.TimerRepository
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
    private lateinit var db: AppDatabase
    private lateinit var prefs: AppPrefs
    private lateinit var backup: Backup

    @Before fun open() = runBlocking {
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        prefs = AppPrefs(context)
        backup = Backup(context, db, prefs, TimerRepository(db, prefs))
        covers.deleteRecursively()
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
        prefs.setAccent(AccentSource.OWN, "#3E5B6B")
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
}
