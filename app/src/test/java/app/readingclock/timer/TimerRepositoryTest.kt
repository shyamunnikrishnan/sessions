package app.readingclock.timer

import androidx.room.Room
import app.readingclock.data.Adjustment
import app.readingclock.data.AppDatabase
import app.readingclock.data.AppPrefs
import app.readingclock.data.Book
import app.readingclock.data.BookStatus
import app.readingclock.data.PastRead
import app.readingclock.data.Session
import app.readingclock.domain.PageAsk
import app.readingclock.domain.PageRange
import app.readingclock.domain.SessionPages
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** Everything that writes reading history, on a real database. After each change the rest must be as it was. */
@RunWith(RobolectricTestRunner::class)
class TimerRepositoryTest {
    private var zone = ZoneId.of("Asia/Kolkata")
    private var now = at("2026-12-28T21:00")
    private lateinit var db: AppDatabase
    private lateinit var prefs: AppPrefs
    private lateinit var repo: TimerRepository

    private fun at(text: String) = LocalDateTime.parse(text).atZone(zone).toInstant().toEpochMilli()
    private val minute = 60_000L

    @Before fun open() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        prefs = AppPrefs(context)
        // The settings outlive a test: they are one file for the whole process.
        prefs.setActiveBookId(null)
        prefs.setResetHour(4)
        prefs.setGoalEnabled(true)
        prefs.setGoalSeconds(3600)
        prefs.setShortBreakMinutes(5)
        repo = TimerRepository(db, prefs, { now }, { zone })
    }

    @After fun close() = db.close()

    private suspend fun sessions() = db.sessions().all()
    private suspend fun book(title: String = "Emma", status: String = BookStatus.READING) =
        db.books().insert(Book(title = title, spineColor = "#000000", createdEpochMs = at("2026-12-01T09:00"), status = status, totalPages = 300))
    private suspend fun read(day: String, from: String, to: String, book: Long?, page: Int? = null, readId: Long? = null) =
        db.sessions().insert(Session(dayKey = day, bookId = book, startEpochMs = at(from), endEpochMs = at(to), endPage = page, readId = readId))

    /** Seconds by day, and by book and read: what no edit elsewhere may change. */
    private suspend fun totals() = sessions().groupBy { it.dayKey }.mapValues { (_, s) -> s.sumOf { (it.endEpochMs ?: now) - it.startEpochMs } }

    @Test fun `start and pause make one session of the reading day`() = runBlocking {
        val emma = repo.addBook(Book(title = "Emma", spineColor = "#000000", createdEpochMs = now))
        now = at("2026-12-29T01:00") // still the 28th until 4 AM
        repo.start()
        repo.start() // a second tap changes nothing
        now += 25 * minute
        val stopped = repo.pause()!!.session
        assertEquals(listOf(stopped), sessions())
        assertEquals(Session(stopped.id, "2026-12-28", emma, at("2026-12-29T01:00"), at("2026-12-29T01:25")), stopped)
        assertNull(repo.pause())
        assertEquals(3600L, db.dailyGoals().get("2026-12-28")?.goalSeconds)
    }

    @Test fun `many taps at once never leave two clocks running`() = runBlocking {
        (1..20).map { async(Dispatchers.Default) { repo.start() } }.awaitAll()
        assertEquals(1, sessions().size)
        now += minute
        (1..20).map { async(Dispatchers.Default) { repo.pause() } }.awaitAll()
        assertEquals(1, sessions().count { it.endEpochMs != null })
    }

    @Test fun `toggle returns the session it stopped`() = runBlocking {
        assertNull(repo.toggle())
        now += 5 * minute
        assertEquals(now, repo.toggle()?.session?.endEpochMs)
    }

    @Test fun `a clock set back never makes a session of less than nothing`() = runBlocking {
        repo.start()
        now -= 60 * minute
        val stopped = repo.pause()!!.session
        assertEquals(stopped.startEpochMs, stopped.endEpochMs)
        assertEquals("nobody knows how long it was, so it stays", listOf(stopped), sessions())
    }

    @Test fun `under a minute isn't kept, and Undo puts the same session back`() = runBlocking {
        val emma = book()
        prefs.setActiveBookId(emma)
        val earlier = read("2026-12-28", "2026-12-28T20:00", "2026-12-28T20:30", emma)
        val before = sessions()
        repo.start()
        val id = repo.runningSessionId()!!
        now += minute - 1
        val stopped = repo.pause()!!
        assertEquals(Stopped(Session(id, "2026-12-28", emma, now - minute + 1, now), kept = false), stopped)
        assertEquals(before, sessions())
        assertNull(repo.runningSessionId())
        assertEquals(30 * minute, repo.snapshot().loggedMs)
        // Also with the clock running again.
        now += 5_000
        repo.start()
        repo.putBack(stopped.session)
        repo.putBack(stopped.session)
        assertEquals(stopped.session, db.sessions().get(id))
        assertEquals(3, sessions().size)
        assertNotNull(db.sessions().get(earlier))
        assertNotNull(repo.runningSessionId())
    }

    @Test fun `a session not kept isn't put back over another, nor on a book that is gone`() = runBlocking {
        val emma = book()
        prefs.setActiveBookId(emma)
        suspend fun slip(): Session { repo.start(); now += 30_000; return repo.pause()!!.session }
        val over = slip()
        repo.logSession(now - 10 * minute, now, null, null, null, null)
        repo.putBack(over)
        assertEquals(1, sessions().size)
        now += minute
        val gone = slip()
        repo.deleteBook(emma)
        repo.putBack(gone)
        assertEquals(gone.copy(bookId = null), db.sessions().get(gone.id))
    }

    @Test fun `a minute is kept, from wherever it is stopped`() = runBlocking {
        repo.start()
        now += minute
        assertEquals(true, repo.toggle()?.kept)
        now += 6 * minute
        repo.toggle()
        now += minute - 1
        assertEquals(false, repo.toggle()?.kept)
        assertEquals(listOf(minute), sessions().map { it.endEpochMs!! - it.startEpochMs })
    }

    @Test fun `a short one with a page or a step taken is kept, and the day stays right`() = runBlocking {
        val emma = book()
        prefs.setActiveBookId(emma)
        repo.start()
        val running = sessions().single()
        now += 20_000
        repo.editSession(running.id, running.startEpochMs, null, emma, null, null, 12)
        assertEquals(true, repo.pause()?.kept)
        now += minute
        repo.start()
        now += 40_000
        repo.step(forward = false)
        now += 5_000
        assertEquals(true, repo.pause()?.kept)
        assertEquals(35_000L, repo.snapshot().loggedMs)
        now += 6 * minute
        repo.start()
        now += 5_000
        assertEquals("a step before it began doesn't count", false, repo.pause()?.kept)
    }

    @Test fun `the part after Split here or Read again is never cut off`() = runBlocking {
        val emma = book()
        val dune = book("Dune")
        repo.setActiveBook(emma)
        repo.start()
        now += 30 * minute
        repo.splitAt(repo.setActiveBook(dune)!!)
        now += 10_000
        assertEquals(true, repo.pause()?.kept)
        assertEquals(30 * minute + 10_000, repo.snapshot().loggedMs)
        now += 5 * minute
        repo.start()
        now += 10 * minute
        repo.finishBook(dune, null)
        repo.readAgain(dune)
        now += 10_000
        assertEquals(true, repo.pause()?.kept)
        assertEquals(40 * minute + 20_000, repo.snapshot().loggedMs)
    }

    @Test fun `a slip leaves the question about the session before it`() = runBlocking {
        prefs.setActiveBookId(book())
        repo.start()
        now += 30 * minute
        val ask = PageAsk.of(repo.pause()!!.session)!!
        now += 6 * minute
        repo.start()
        now += 5_000
        repo.pause()
        assertNotNull(repo.sessionToAskAbout(ask))
    }

    @Test fun `adjusting never takes a day below zero`() = runBlocking {
        read("2026-12-28", "2026-12-28T20:00", "2026-12-28T20:01", null)
        repo.adjust(-300)
        assertEquals(-60L, sessions().single().adjustedSeconds)
        repo.adjust(-30)
        assertEquals(-60L, sessions().single().adjustedSeconds)
        assertEquals(0L, repo.snapshot().loggedMs)
        assertEquals("no entry of its own any more", 0, db.adjustments().all().size)
    }

    @Test fun `a step changes the session read now or last, and its times stay`() = runBlocking {
        val emma = book()
        val dune = book("Dune")
        prefs.setActiveBookId(emma)
        repo.adjust(-30) // nothing to change yet
        assertEquals(false, repo.snapshot().canStep)
        repo.start()
        val id = repo.runningSessionId()!!
        now += 10 * minute
        repo.adjust(-30)
        assertEquals(9 * minute + 30_000, repo.snapshot().readMs(now))
        repo.pause()
        repo.adjust(-30)
        val s = db.sessions().get(id)!!
        assertEquals(listOf(now - 10 * minute, now, -60L), listOf(s.startEpochMs, s.endEpochMs, s.adjustedSeconds))
        assertEquals(9 * minute, repo.snapshot().loggedMs)
        assertEquals(listOf(9 * minute), db.sessions().closedMsByDay("2026-12-01", "2026-12-31").map { it.total })
        assertEquals(9 * 60L, app.readingclock.domain.History.dayTotals(sessions(), emptyList(), now)["2026-12-28"])
        repo.setActiveBook(dune)
        assertEquals(false, repo.snapshot().canStep)
        repo.adjust(-30)
        repo.setActiveBook(emma)
        assertEquals(true, repo.snapshot().canStep)
        assertEquals(s, db.sessions().get(id))
    }

    @Test fun `after a short break the same session goes on, and no total jumps`() = runBlocking {
        prefs.setActiveBookId(book())
        repo.start()
        val id = repo.runningSessionId()!!
        now += 20 * minute
        repo.pause()
        for (i in 1..2) {
            val before = repo.snapshot().loggedMs
            now += 2 * minute
            repo.start()
            assertEquals(id, repo.runningSessionId())
            assertEquals(before, repo.snapshot().readMs(now))
            now += 30_000 // a last bit under a minute is part of it
            assertEquals(true, repo.pause()?.kept)
        }
        assertEquals(listOf(240L), sessions().map { it.pausedSeconds })
        assertEquals(21 * minute, repo.snapshot().loggedMs)
        // A page noted ends it.
        repo.notePage(id, null, 40)
        now += minute
        repo.start()
        assertEquals(2, sessions().size)
    }

    @Test fun `splitting and reading again share out breaks and steps`() = runBlocking {
        val emma = book()
        val dune = book("Dune")
        repo.setActiveBook(emma)
        repo.start()
        now += 20 * minute
        repo.pause()
        now += 2 * minute
        repo.start()
        repo.adjust(-30)
        val move = repo.setActiveBook(dune)!!
        now += 10 * minute
        repo.adjust(-60)
        val total = repo.snapshot().readMs(now)
        repo.splitAt(move)
        assertEquals(total, repo.snapshot().readMs(now))
        assertEquals(listOf(-30L to 120L, -60L to 0L), sessions().map { it.adjustedSeconds to it.pausedSeconds })
        repo.finishBook(dune, null)
        repo.readAgain(dune)
        assertEquals(total, repo.snapshot().readMs(now))
        assertEquals(listOf(-30L, -60L, 0L), sessions().map { it.adjustedSeconds })
    }

    @Test fun `an edit keeps what was taken off, as far as it fits`() = runBlocking {
        val id = read("2026-12-28", "2026-12-28T20:00", "2026-12-28T20:10", null)
        repo.adjust(-120)
        repo.editSession(id, at("2026-12-28T20:00"), at("2026-12-28T20:05"), null, null, null, null)
        assertEquals(-120L, db.sessions().get(id)?.adjustedSeconds)
        repo.editSession(id, at("2026-12-28T20:00"), at("2026-12-28T20:01"), null, null, null, null)
        assertEquals(-60L, db.sessions().get(id)?.adjustedSeconds)
        repo.editSession(id, at("2026-12-28T20:00"), at("2026-12-28T20:01"), null, null, null, null, adjustedSeconds = 0)
        assertEquals(minute, repo.snapshot().loggedMs)
    }

    @Test fun `adding a page keeps the times, whatever the reset hour and time zone are by now`() = runBlocking {
        val emma = book()
        val id = read("2026-12-15", "2026-12-15T01:00", "2026-12-15T02:00", emma)
        val other = read("2026-12-15", "2026-12-15T10:00", "2026-12-15T10:30", emma)
        val before = totals()
        prefs.setResetHour(5)
        suspend fun note(page: Int) = db.sessions().get(id)!!.let { repo.editSession(id, it.startEpochMs, it.endEpochMs, emma, null, null, page) }
        note(40)
        assertEquals(40, db.sessions().get(id)?.endPage)
        assertEquals(before, totals())
        val india = zone
        zone = ZoneId.of("America/New_York")
        note(41)
        zone = india
        assertEquals(before, totals())
        assertEquals(41, db.sessions().get(id)?.endPage)
        assertNull(db.sessions().get(other)?.endPage)
    }

    @Test fun `an edit can move the times, but not over another session or past now`() = runBlocking {
        val emma = book()
        read("2026-12-28", "2026-12-28T18:00", "2026-12-28T19:00", emma)
        val id = read("2026-12-28", "2026-12-28T20:00", "2026-12-28T20:30", emma)
        repo.editSession(id, at("2026-12-28T19:30"), at("2026-12-28T20:30"), emma, null, null, null)
        assertEquals(at("2026-12-28T19:30"), db.sessions().get(id)?.startEpochMs)
        repo.editSession(id, at("2026-12-28T18:30"), at("2026-12-28T20:30"), emma, null, null, 12)
        assertEquals(at("2026-12-28T19:30"), db.sessions().get(id)?.startEpochMs)
        assertEquals("the page is kept all the same", 12, db.sessions().get(id)?.endPage)
        repo.editSession(id, at("2026-12-28T19:30"), at("2026-12-28T23:00"), emma, null, null, 12)
        assertEquals(now, db.sessions().get(id)?.endEpochMs)
    }

    @Test fun `a session logged for an earlier day belongs to that day and its goal`() = runBlocking {
        val emma = book()
        db.dailyGoals().upsert(app.readingclock.data.DailyGoal("2026-12-20", 1800))
        db.dailyGoals().upsert(app.readingclock.data.DailyGoal("2026-12-28", 3600))
        repo.logSession(at("2026-12-26T21:40"), at("2026-12-26T22:10"), emma, null, null, 30)
        repo.logSession(at("2026-12-27T01:00"), at("2026-12-27T01:20"), emma, null, null, null)
        assertEquals(mapOf("2026-12-26" to 50 * minute), totals())
        assertEquals(1800L, db.dailyGoals().get("2026-12-26")?.goalSeconds)
        // Over another session, or without a length: nothing.
        repo.logSession(at("2026-12-26T22:00"), at("2026-12-26T22:30"), emma, null, null, null)
        repo.logSession(at("2026-12-26T23:00"), at("2026-12-26T23:00"), emma, null, null, null)
        assertEquals(2, sessions().size)
    }

    @Test fun `the last chapter can be logged on a book finished since`() = runBlocking {
        val emma = book()
        repo.finishBook(emma, null)
        val finished = db.books().get(emma)
        repo.logSession(at("2026-12-27T22:00"), at("2026-12-27T22:40"), emma, null, null, 300)
        assertEquals(finished, db.books().get(emma))
        assertEquals(listOf(emma to 300), sessions().map { it.bookId to it.endPage })
    }

    @Test fun `another book takes the running session, and a split gives the time back`() = runBlocking {
        val emma = book()
        val dune = book("Dune")
        repo.setActiveBook(emma)
        repo.start()
        now += 30 * minute
        val move = repo.setActiveBook(dune)!!
        now += 10 * minute
        val before = totals()
        repo.splitAt(move)
        assertEquals(before, totals())
        assertEquals(listOf(emma to 30L, dune to 10L), sessions().map { it.bookId to ((it.endEpochMs ?: now) - it.startEpochMs) / minute })
        assertEquals("the clock never stopped", 1, sessions().count { it.endEpochMs == null })
    }

    @Test fun `finishing keeps every session and frees the clock's book`() = runBlocking {
        val emma = book()
        prefs.setActiveBookId(emma)
        val id = read("2026-12-27", "2026-12-27T20:00", "2026-12-27T21:00", emma)
        val before = totals()
        repo.finishBook(emma, null, listOf(SessionPages(listOf(id), 1, 300)))
        val done = db.books().get(emma)!!
        assertEquals(BookStatus.FINISHED to now, done.status to done.finishedEpochMs)
        assertEquals(300, db.sessions().get(id)?.endPage)
        assertEquals(before, totals())
        assertNull(prefs.current().activeBookId)
        now += minute
        repo.finishBook(emma, PageRange(1, 200))
        assertEquals("a second finish changes nothing", done, db.books().get(emma))
    }

    @Test fun `reading again and taking it back leaves everything as it was`() = runBlocking {
        val emma = book()
        read("2026-12-27", "2026-12-27T20:00", "2026-12-27T21:00", emma, 300)
        db.adjustments().insert(Adjustment(dayKey = "2026-12-27", bookId = emma, deltaSeconds = 60, createdEpochMs = now))
        repo.finishBook(emma, null)
        val book = db.books().get(emma)
        val entries = sessions() to db.adjustments().all()
        now += 60 * minute
        repo.readAgain(emma)
        val past = db.reads().all().single()
        assertEquals(book?.finishedEpochMs, past.finishedEpochMs)
        assertEquals(listOf<Long?>(past.id), sessions().map { it.readId })
        repo.undoReadAgain(emma)
        assertEquals(book, db.books().get(emma))
        assertEquals(entries, sessions() to db.adjustments().all())
        assertEquals(emptyList<PastRead>(), db.reads().all())
    }

    @Test fun `reading again with the clock running splits the session there`() = runBlocking {
        val emma = book()
        prefs.setActiveBookId(emma)
        repo.start()
        val running = sessions().single().id
        now += 30 * minute
        repo.finishBook(emma, null)
        repo.readAgain(emma)
        now += 10 * minute
        val past = db.reads().all().single().id
        assertEquals(listOf(past to 30L, null to 10L), sessions().map { it.readId to ((it.endEpochMs ?: now) - it.startEpochMs) / minute })
        assertEquals(running, repo.runningSessionId())
        repo.undoReadAgain(emma) // logged since: too late
        assertEquals(1, db.reads().all().size)
    }

    @Test fun `a finish day is corrected within what the sessions allow`() = runBlocking {
        val emma = book()
        read("2026-12-26", "2026-12-26T20:00", "2026-12-26T21:00", emma)
        val entries = sessions()
        repo.finishBook(emma, null)
        suspend fun day() = java.time.Instant.ofEpochMilli(db.books().get(emma)!!.finishedEpochMs!!).atZone(zone).toLocalDate().toString()
        repo.setFinishDay(emma, null, LocalDate.parse("2026-12-26"))
        assertEquals("2026-12-26", day())
        repo.setFinishDay(emma, null, LocalDate.parse("2026-12-25"))
        repo.setFinishDay(emma, null, LocalDate.parse("2026-12-29"))
        assertEquals("2026-12-26", day())
        assertEquals(entries, sessions())
        // An earlier read has a day of its own.
        repo.readAgain(emma)
        val past = db.reads().all().single().id
        repo.setFinishDay(emma, null, LocalDate.parse("2026-12-28"))
        assertNull("the new read isn't finished", db.books().get(emma)?.finishedEpochMs)
        repo.setFinishDay(emma, past, LocalDate.parse("2026-12-27"))
        assertEquals(at("2026-12-27T12:00"), db.reads().get(past)?.finishedEpochMs)
    }

    @Test fun `back to reading and archiving leave the history alone`() = runBlocking {
        val emma = book()
        read("2026-12-27", "2026-12-27T20:00", "2026-12-27T21:00", emma, 120)
        val entries = sessions()
        repo.finishBook(emma, null)
        repo.continueReading(emma)
        assertEquals(BookStatus.READING to null, db.books().get(emma)!!.let { it.status to it.finishedEpochMs })
        assertEquals(emma, prefs.current().activeBookId)
        repo.archiveBook(emma)
        assertEquals(BookStatus.ARCHIVED, db.books().get(emma)?.status)
        assertNull(prefs.current().activeBookId)
        assertEquals(entries, sessions())
    }

    @Test fun `deleting a book keeps its time, without a book or a read`() = runBlocking {
        val emma = book()
        val dune = book("Dune")
        read("2026-12-26", "2026-12-26T20:00", "2026-12-26T21:00", emma)
        repo.finishBook(emma, null)
        repo.readAgain(emma)
        read("2026-12-27", "2026-12-27T20:00", "2026-12-27T21:00", emma)
        val kept = read("2026-12-27", "2026-12-27T22:00", "2026-12-27T22:10", dune, 9)
        val before = totals()
        repo.deleteBook(emma)
        assertEquals(before, totals())
        assertEquals(listOf(null to null, null to null, dune to null), sessions().map { it.bookId to it.readId })
        assertEquals(9, db.sessions().get(kept)?.endPage)
        assertEquals(0, db.reads().all().size)
    }

    @Test fun `deleting a session takes only that one`() = runBlocking {
        val a = read("2026-12-27", "2026-12-27T20:00", "2026-12-27T21:00", null)
        val b = read("2026-12-27", "2026-12-27T22:00", "2026-12-27T22:10", null)
        repo.deleteSession(a)
        repo.deleteSession(999)
        assertEquals(listOf(b), sessions().map { it.id })
    }

    @Test fun `a page goes on the latest session, or on the book before there is one`() = runBlocking {
        val emma = book()
        repo.setCurrentPage(emma, 20)
        assertEquals(20, db.books().get(emma)?.startPage)
        read("2026-12-26", "2026-12-26T20:00", "2026-12-26T21:00", emma)
        val last = read("2026-12-27", "2026-12-27T20:00", "2026-12-27T21:00", emma)
        repo.setCurrentPage(emma, 45)
        assertEquals(listOf(null, 45), sessions().map { it.endPage })
        assertEquals(20, db.books().get(emma)?.startPage)
        repo.notePage(last, 21, 50)
        assertEquals(21 to 50, db.sessions().get(last)!!.let { it.fromPage to it.endPage })
    }

    @Test fun `a new goal leaves past days theirs`() = runBlocking {
        read("2026-12-27", "2026-12-27T20:00", "2026-12-27T21:00", null)
        db.dailyGoals().upsert(app.readingclock.data.DailyGoal("2026-12-27", 3600))
        repo.setGoal(7200)
        assertEquals(mapOf("2026-12-27" to 3600L, "2026-12-28" to 7200L), db.dailyGoals().all().associate { it.dayKey to it.goalSeconds })
        repo.setGoalEnabled(false)
        assertEquals(0L, db.dailyGoals().get("2026-12-28")?.goalSeconds)
        assertEquals(3600L, db.dailyGoals().get("2026-12-27")?.goalSeconds)
    }

    @Test fun `the page is asked for once the clock was stopped elsewhere, until it is pointless`() = runBlocking {
        val emma = book()
        prefs.setActiveBookId(emma)
        repo.start()
        now += 30 * minute
        val stopped = repo.toggle()!!.session
        val ask = PageAsk.of(stopped)!!
        assertEquals(stopped, repo.sessionToAskAbout(ask))
        prefs.setPageAsk(ask)
        now += 6 * minute
        repo.start()
        assertNull(repo.sessionToAskAbout(ask))
        repo.deleteSession(repo.runningSessionId()!!)
        assertNotNull(repo.sessionToAskAbout(ask))
        repo.notePage(stopped.id, null, 60)
        assertNull(repo.sessionToAskAbout(ask))
    }
}
