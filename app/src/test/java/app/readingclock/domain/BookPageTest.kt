package app.readingclock.domain

import app.readingclock.data.Adjustment
import app.readingclock.data.Book
import app.readingclock.data.BookStatus
import app.readingclock.data.Session
import app.readingclock.data.Settings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class BookPageTest {
    private val zone = ZoneId.of("UTC")
    private val today = LocalDate.parse("2026-12-26")
    private val now = today.atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
    private var next = 1L

    private fun book(total: Int? = 301, words: Int? = null, start: Int? = null, id: Long = 1, status: String = BookStatus.READING) =
        Book(id = id, title = "B$id", spineColor = "#A94F35", createdEpochMs = 0, totalPages = total, startPage = start, wordCount = words, status = status)

    /** An hour, or [minutes], from eight in the morning, [ago] days ago. */
    private fun read(ago: Int, page: Int? = null, bookId: Long = 1, minutes: Int = 60): Session {
        val day = today.minusDays(ago.toLong())
        val start = day.atTime(8, 0).atZone(zone).toInstant().toEpochMilli()
        return Session(next++, day.toString(), bookId, start, start + minutes * 60_000, page)
    }

    private fun page(book: Book, sessions: List<Session>, settings: Settings = Settings(), speed: Int? = null, others: List<Book> = emptyList(), adjustments: List<Adjustment> = emptyList()) =
        BookPage.of(book, others + book, emptyList(), sessions, adjustments, settings, speed, zone, now)

    @Test fun `a date from the book's own pace and time`() {
        // 30 pages an hour, an hour a day, 210 pages to go: seven days.
        val p = page(book(), listOf(read(2, 31), read(1, 61), read(0, 91)))
        assertEquals(7 * 3600L, p.secondsLeft)
        assertEquals(today.plusDays(7), p.finish!!.day)
        assertEquals(7 * 3600L, p.weekSeconds)
        assertNull(p.noDate)
    }

    @Test fun `all reading and hours of the user's own`() {
        val sessions = listOf(read(2, 31), read(1, 61), read(0, 91), read(2, bookId = 2), read(1, bookId = 2), read(0, bookId = 2))
        assertEquals(14 * 3600L, page(book(), sessions, Settings(timeBasis = TimeBasis.ALL)).weekSeconds)
        assertEquals(today.plusDays(4), page(book(), sessions, Settings(timeBasis = TimeBasis.ALL)).finish!!.day)
        assertEquals(today.plusDays(17), page(book(), sessions, Settings(timeBasis = TimeBasis.CUSTOM, minutesAWeek = 180)).finish!!.day)
        // No hours typed yet: as if the book had been chosen.
        assertEquals(TimeBasis.BOOK, page(book(), sessions, Settings(timeBasis = TimeBasis.CUSTOM)).basis)
    }

    @Test fun `no recent reading is time left without a date`() {
        val old = listOf(read(50, 51), read(49, 101))
        val p = page(book(), old)
        assertNotNull(p.secondsLeft)
        assertNull(p.finish)
        assertEquals(NoDate.NOT_RECENT, p.noDate)
        assertNull(p.graph!!.finish)
        assertEquals(NoDate.NOT_RECENT, page(book(), old + read(10, 131), Settings(timeSpan = TimeSpan.SEVEN_DAYS)).noDate)
        assertEquals(NoDate.FAR_OFF, page(book(total = 9000), listOf(read(27, 31, minutes = 60), read(1, 32, minutes = 1))).noDate)
    }

    @Test fun `before any page, words and speed come first, then the usual pace, then nothing`() {
        val other = book(total = 61, id = 2, status = BookStatus.FINISHED)
        val done = read(9, 61, bookId = 2) // 60 pages an hour
        // 90,000 words at 250 a minute are six hours.
        assertEquals(6 * 3600L, page(book(words = 90_000), listOf(done), speed = 250, others = listOf(other)).secondsLeft)
        assertEquals(5 * 3600L, page(book(words = 90_000), listOf(done), speed = null, others = listOf(other)).secondsLeft)
        assertEquals(5 * 3600L, page(book(), listOf(done), speed = 250, others = listOf(other)).secondsLeft)
        assertNull(page(book(), emptyList(), speed = 250).secondsLeft)
        assertNull(page(book(total = null), listOf(done), others = listOf(other)).secondsLeft)
        assertEquals(6 * 3600L, page(book(total = null, words = 90_000), emptyList(), speed = 250).secondsLeft)
        assertEquals(NoDate.NOT_STARTED, page(book(words = 90_000), listOf(done), speed = 250).noDate)
    }

    @Test fun `time already read is taken off an estimate`() {
        val b = book(words = 90_000)
        assertEquals(5 * 3600L, page(b, listOf(read(1)), speed = 250).secondsLeft)
        assertNull(page(b, List(7) { read(it) }, speed = 250).secondsLeft)
        assertEquals(5 * 3600L, page(b.copy(totalPages = null), listOf(read(1)), speed = 250).secondsLeft)
    }

    @Test fun `the book's own pace replaces the estimate`() {
        val b = book(words = 90_000)
        assertEquals(9 * 3600L, page(b, listOf(read(1, 31)), speed = 250).secondsLeft)
        // Too little to tell yet: the rest of the words.
        assertEquals((90_000 * 296.0 / 300 / 250 * 60).toLong(), page(b, listOf(read(1, 5, minutes = 10)), speed = 250).secondsLeft)
    }

    @Test fun `nothing is left at the end`() {
        val p = page(book(words = 90_000), listOf(read(1, 301)), speed = 250)
        assertNull(p.secondsLeft)
        assertNull(p.noDate)
        assertNull(page(book(words = 90_000), listOf(read(1, 400)), speed = 250).secondsLeft)
    }

    @Test fun `pages are asked for only when they are missing`() {
        assertTrue(page(book(total = null), listOf(read(1, 31))).needsPages)
        assertTrue(page(book(), listOf(read(1))).needsPages)
        assertEquals(false, page(book(), listOf(read(1, 31))).needsPages)
        assertEquals(false, page(book(), emptyList()).needsPages)
    }

    @Test fun `the graph runs from the start through the noted pages to now and on to the finish`() {
        val s = listOf(read(3, 31), read(2), read(1, 91))
        val g = page(book(), s).graph!!
        assertEquals(listOf(1.0, 31.0, 91.0, 91.0), g.read.map { it.page })
        assertEquals(listOf(s[0].startEpochMs, s[0].endEpochMs, s[2].endEpochMs, now), g.read.map { it.epochMs })
        assertEquals(301.0, g.finish!!.page, 0.0)
        assertTrue(g.finish!!.epochMs > now)
        assertNull(g.usualFinish)
        // Nothing to draw: timed without a page, or a new book without a date.
        assertNull(page(book(), listOf(read(1))).graph)
        assertNull(page(book(), emptyList()).graph)
        // Without a total there is only what was read.
        page(book(total = null), s).graph!!.let { assertNull(it.finish); assertNull(it.totalPages) }
    }

    @Test fun `a finish at the usual speed, over the same reading time`() {
        // 210 pages to go. Its own pace is 30 pages an hour; 300 words a page at 200 a minute are 40, over an hour a day.
        val b = book(words = 90_000)
        val s = listOf(read(2, 31), read(1, 61), read(0, 91))
        val p = page(b, s, speed = 200)
        assertEquals(today.plusDays(7), p.finish!!.day)
        assertEquals(5.25, p.usualFinish!!.days, 0.01)
        assertEquals(p.finish!!.days * 30 / 40, p.usualFinish!!.days, 0.01)
        assertEquals(301.0, p.graph!!.usualFinish!!.page, 0.0)
        assertTrue(p.graph!!.usualFinish!!.epochMs < p.graph!!.finish!!.epochMs)
        // Slower than this book: later. The reading time counts for both alike.
        assertEquals(10.5, page(b, s, speed = 100).usualFinish!!.days, 0.01)
        assertEquals(10.5, page(b, s, Settings(timeBasis = TimeBasis.CUSTOM, minutesAWeek = 420), speed = 100).usualFinish!!.days, 0.01)
    }

    @Test fun `no finish at the usual speed without all it takes`() {
        val b = book(words = 90_000)
        val s = listOf(read(2, 31), read(1, 61), read(0, 91))
        assertNull(page(b, s).usualFinish)
        assertNull(page(book(), s, speed = 200).usualFinish)
        assertNull(page(book(total = null, words = 90_000), s, speed = 200).usualFinish)
        // Finished reading, not read lately, or no pace yet: then the date itself goes by the usual speed.
        assertNull(page(b, s + read(0, 301), speed = 200).usualFinish)
        assertNull(page(b, listOf(read(50, 51), read(49, 101)), speed = 200).usualFinish)
        page(b, listOf(read(1, 5, minutes = 10)), speed = 200).let { assertNotNull(it.finish); assertNull(it.usualFinish) }
        // More than a year away, while the book's own pace has a date.
        page(b, s, speed = 2).let { assertNotNull(it.finish); assertNull(it.usualFinish) }
    }

    @Test fun `where the usual speed would have led by now`() {
        // 300 words a page at 250 a minute are 50 pages an hour, also for a session without a page.
        val b = book(words = 90_000)
        val s = listOf(read(3, 31), read(2), read(1, 91))
        val usual = page(b, s, speed = 250).graph!!.usualSoFar!!
        assertEquals(listOf(1.0, 51.0, 101.0, 151.0, 151.0), usual.map { it.page })
        assertEquals(listOf(s[0].startEpochMs, s[0].endEpochMs, s[1].endEpochMs, s[2].endEpochMs, now), usual.map { it.epochMs })
        // Time added by hand counts too, and the last page is the end.
        val more = Adjustment(id = 1, dayKey = today.toString(), bookId = 1, deltaSeconds = 1800, createdEpochMs = now - 1000)
        assertEquals(176.0, page(b, s, speed = 250, adjustments = listOf(more)).graph!!.usualSoFar!!.last().page, 0.0)
        assertEquals(301.0, page(b, s, speed = 900).graph!!.usualSoFar!!.last().page, 0.0)
        // None without a word count, a total or a speed.
        assertNull(page(book(), s, speed = 250).graph!!.usualSoFar)
        assertNull(page(b.copy(totalPages = null), s, speed = 250).graph!!.usualSoFar)
        assertNull(page(b, s).graph!!.usualSoFar)
    }

    @Test fun `a word count is asked for only when it would bring the usual speed`() {
        val s = listOf(read(2, 31), read(1, 61))
        assertTrue(page(book(), s, speed = 200).needsWords)
        // Read only in part, with the last page to read known.
        assertTrue(page(book(start = 20), s, speed = 200).needsWords)
        assertFalse(page(book(words = 90_000), s, speed = 200).needsWords)
        // Something else is missing: a speed, the total pages, a page noted, or any reading.
        assertFalse(page(book(), s).needsWords)
        assertFalse(page(book(total = null), s, speed = 200).needsWords)
        assertFalse(page(book(), listOf(read(1)), speed = 200).needsWords)
        assertFalse(page(book(), emptyList(), speed = 200).needsWords)
    }

    @Test fun `a new book asks for pages until there is something to go by`() {
        assertTrue(page(book(), emptyList()).asksForPages)
        assertTrue(page(book(total = null), emptyList()).asksForPages)
        // The page it was begun at will do, and so will an estimate from other reading.
        assertFalse(page(book(start = 40), emptyList()).asksForPages)
        assertFalse(page(book(words = 90_000), emptyList(), speed = 200).asksForPages)
        // Timed, but no page noted: as before, with or without an estimate.
        assertTrue(page(book(), listOf(read(1))).asksForPages)
        assertTrue(page(book(words = 90_000), listOf(read(1)), speed = 200).asksForPages)
        // Under way, or at the end.
        assertFalse(page(book(), listOf(read(2, 31), read(1, 61))).asksForPages)
        assertFalse(page(book(), listOf(read(2, 31), read(1, 301))).asksForPages)
    }

    @Test fun `the usual speed passes over skipped pages`() {
        // Half an hour gets 25 pages on: from page 1 to 20, and six more after the skipped ones.
        val b = book(words = 90_000).copy(skippedPages = "21-120")
        val usual = page(b, listOf(read(1, 15, minutes = 30)), speed = 250).graph!!.usualSoFar!!
        assertEquals(126.0, usual.last().page, 0.0)
        assertEquals(26.0, usual.last().height, 0.0)
    }

    @Test fun `one line for the usual speed at a time, and the other when only that can be told`() {
        val b = book(words = 90_000)
        val both = page(b, listOf(read(2, 31), read(1, 61), read(0, 91)), speed = 200)
        assertEquals(UsualLine.entries, both.usualLines)
        assertEquals(UsualLine.AHEAD, both.usualLine(UsualLine.AHEAD))
        assertEquals(UsualLine.SO_FAR, both.usualLine(UsualLine.SO_FAR))
        // Not read lately: no date, but still where the time read would have led.
        val old = page(b, listOf(read(50, 51), read(49, 101)), speed = 200)
        assertEquals(UsualLine.SO_FAR, old.usualLine(UsualLine.AHEAD))
        assertNull(page(book(), listOf(read(1, 61)), speed = 200).usualLine(UsualLine.AHEAD))
    }

    @Test fun `the line that shows is always one of those to choose from`() {
        val b = book(words = 90_000)
        val both = page(b, listOf(read(2, 31), read(1, 61), read(0, 91)), speed = 200)
        val old = page(b, listOf(read(50, 51), read(49, 101)), speed = 200)
        val none = page(book(), listOf(read(1, 61)), speed = 200)
        assertEquals(listOf(UsualLine.SO_FAR), old.usualLines)
        assertEquals(emptyList<UsualLine>(), none.usualLines)
        for (line in UsualLine.entries) {
            val on = Settings(showUsualSpeed = true, usualLine = line)
            assertEquals(line, both.usualShown(on))
            assertEquals(UsualLine.SO_FAR, old.usualShown(on))
            assertNull(none.usualShown(on))
            for (p in listOf(both, old, none)) assertNull(p.usualShown(on.copy(showUsualSpeed = false)))
        }
    }

    @Test fun `an hour and a half a week`() {
        val p = page(book(), listOf(read(2, 31), read(1, 61), read(0, 91)), Settings(timeBasis = TimeBasis.CUSTOM, minutesAWeek = 90))
        assertEquals(5400L, p.weekSeconds)
        // Seven hours to go: 32 days and a bit.
        assertEquals(32.7, p.finish!!.days, 0.1)
        // Half an hour a week for a long book.
        val long = page(book(total = 1500), listOf(read(2, 31), read(1, 61), read(0, 91)), Settings(timeBasis = TimeBasis.CUSTOM, minutesAWeek = 30))
        assertNull(long.finish)
        assertEquals(NoDate.FAR_OFF, long.noDate)
    }

    @Test fun `tapping the line that shows chooses nothing`() {
        val old = page(book(words = 90_000), listOf(read(50, 51), read(49, 101)), speed = 200)
        val on = Settings(showUsualSpeed = true, usualLine = UsualLine.AHEAD)
        assertFalse(old.isAnotherLine(UsualLine.SO_FAR, on))
        assertTrue(old.isAnotherLine(null, on))
        assertFalse(old.isAnotherLine(null, on.copy(showUsualSpeed = false)))
        assertTrue(old.isAnotherLine(UsualLine.SO_FAR, on.copy(showUsualSpeed = false)))
    }

    @Test fun `the usual speed's page has a number of its own unless it stands there already`() {
        fun graph(speed: Int) = page(book(words = 90_000), listOf(read(1, 41)), speed = speed).graph!!
        // 300 words a page: an hour gets 40 pages on at 200 words a minute.
        assertEquals(41 to null, graph(200).run { usualPage to usualPageApart })
        assertEquals(31 to 31, graph(150).run { usualPage to usualPageApart })
        assertEquals("on the last page", 301 to null, graph(1500).run { usualPage to usualPageApart })
    }
}
