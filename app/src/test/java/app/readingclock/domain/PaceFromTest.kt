package app.readingclock.domain

import app.readingclock.data.Book
import app.readingclock.data.BookStatus
import app.readingclock.data.PastRead
import app.readingclock.data.Session
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Time left from the last pages read. */
class PaceFromTest {
    private val minute = 60_000L
    private fun book(total: Int? = 1000, start: Int? = null, id: Long = 1, status: String = BookStatus.READING) =
        Book(id = id, title = "B$id", spineColor = "#A94F35", createdEpochMs = 0, totalPages = total, startPage = start, status = status)

    private fun session(n: Int, minutes: Int, page: Int? = null, readId: Long? = null, bookId: Long = 1): Session {
        val start = n * 24 * 60 * minute
        return Session(n.toLong(), "2026-12-01", bookId, start, start + minutes * minute, page, readId)
    }

    private fun left(sessions: List<Session>, from: PaceFrom, book: Book = book()) = Pages.progress(book, sessions, from)!!.secondsLeft

    @Test fun `only the last pages count`() {
        // 100 pages in 100 minutes, then 100 pages in 200.
        val s = listOf(session(1, 100, 101), session(2, 200, 201))
        assertEquals(799 * 120L, left(s, PaceFrom.LAST_100))
        assertEquals(799 * 120L, left(s, PaceFrom.LAST_50))
        assertEquals(799 * 90L, left(s, PaceFrom.LAST_200))
        assertEquals(799 * 90L, left(s, PaceFrom.ALL))
    }

    @Test fun `a stretch across the edge counts in part`() {
        // 200 pages in 200 minutes, then 50 in 100: the last 100 are 50 in 100 minutes and 50 in 50.
        val s = listOf(session(1, 200, 201), session(2, 100, 251))
        assertEquals(749 * 90L, left(s, PaceFrom.LAST_100))
        assertEquals(749 * 120L, left(s, PaceFrom.LAST_50))
        assertEquals(749 * 72L, left(s, PaceFrom.ALL))
    }

    @Test fun `one long stretch has one pace`() {
        val s = listOf(session(1, 300, 301))
        PaceFrom.entries.forEach { assertEquals(699 * 60L, left(s, it)) }
    }

    @Test fun `a short history uses what there is, from the same least`() {
        PaceFrom.entries.forEach {
            assertEquals(970 * 60L, left(listOf(session(1, 30, 30)), it, book(start = 0)))
            assertNull(left(listOf(session(1, 60, 10)), it))
            assertNull(left(listOf(session(1, 19, 60)), it))
        }
    }

    @Test fun `sessions without a page belong to the next one`() {
        val s = listOf(session(1, 100, 101), session(2, 50), session(3, 150, 201))
        assertEquals(799 * 120L, left(s, PaceFrom.LAST_100))
    }

    @Test fun `going back is left out and reading goes on from there`() {
        // Back from 201 to 151, then 50 pages in 100 minutes: with the 50 before going back, in 50.
        val s = listOf(session(1, 200, 201), session(2, 45, 151), session(3, 100, 201))
        assertEquals(799 * 90L, left(s, PaceFrom.LAST_100))
    }

    @Test fun `time without progress counts`() {
        val s = listOf(session(1, 100, 101), session(2, 60, 101), session(3, 100, 151))
        // 50 in 100, none in 60, 50 in 50.
        assertEquals(849 * 126L, left(s, PaceFrom.LAST_100))
    }

    @Test fun `fast pages reach back until there are 20 minutes`() {
        // The last 50 pages took 10 minutes; 10 more minutes come from the 100 pages before, at a minute each.
        val s = listOf(session(1, 100, 101), session(2, 10, 151))
        assertEquals(849 * 20L, left(s, PaceFrom.LAST_50))
        // A page noted without any time must not end in nothing.
        assertEquals(849 * 1200L / 70, left(listOf(session(1, 100, 101), session(2, 0, 151)), PaceFrom.LAST_50))
    }

    @Test fun `an earlier read says nothing about this one`() {
        val s = listOf(session(1, 1000, 901, readId = 7), session(2, 50, 51))
        PaceFrom.entries.forEach { assertEquals(949 * 60L, left(s, it)) }
    }

    @Test fun `the usual pace leaves out the book itself and what was not timed`() {
        val other = book(total = 200, id = 2, status = BookStatus.FINISHED)
        val untimed = book(total = 900, id = 3, status = BookStatus.FINISHED)
        val s = listOf(session(1, 60, 500), session(2, 60, 61, bookId = 2), session(3, 60, 40, bookId = 2, readId = 5), session(4, 30, bookId = 3))
        // The second read of book 2 has 60 pages in an hour, the first 39.
        assertEquals(49.5, Pages.usualPerHour(listOf(book(), other, untimed), listOf(PastRead(5, 2, 0, 1)), s, except = 1)!!, 1e-9)
        assertNull(Pages.usualPerHour(listOf(book(), untimed), emptyList(), s, except = 1))
    }

    // Pace through the book

    /** One session a day of [minutes] and [pages] each. */
    private fun run(vararg minutesAndPages: Pair<Int, Int>): List<Session> {
        var page = 1
        return minutesAndPages.mapIndexed { i, (m, p) -> page += p; session(i + 1, m, page) }
    }

    private fun shown(c: PaceCourse?) = c?.let { listOf(it.every, it.from, it.to, it.perHour.map { n -> n?.let(Math::round)?.toInt() }) }

    @Test fun `a figure for every so many pages, sharing out what lies across an edge`() {
        // 30, 15 and 30 pages an hour, 30 pages each: the second bar has ten pages of either of the first two.
        val course = Pages.paceCourse(book(), run(60 to 30, 120 to 30, 60 to 30))!!
        assertEquals(listOf(20, 1, 91, listOf(30, 20, 15, 30, 30)), shown(course))
    }

    @Test fun `a long history comes down to at most ten bars of a round number of pages`() {
        assertEquals(listOf(200, 1, 2001, List(10) { 20 }), shown(Pages.paceCourse(book(), run(*Array(200) { 30 to 10 }))))
        // 268 pages, as in a book just past a third.
        val course = Pages.paceCourse(book(), run(*Array(89) { 12 to 3 }))!!
        assertEquals(30, course.every)
        assertEquals(268, course.to)
        assertEquals(List(9) { 15.0 }, course.perHour)
        assertEquals(16.0, course.middles.first(), 0.0)
        assertEquals((241 + 268) / 2.0, course.middles.last(), 0.0)
    }

    @Test fun `a fast reader gets bars of at least half an hour`() {
        assertEquals(listOf(50, 1, 201, List(4) { 100 }), shown(Pages.paceCourse(book(), run(*Array(4) { 30 to 50 }))))
    }

    @Test fun `a last bar shows once half of its pages are read`() {
        assertEquals(listOf(10, 1, 61, List(6) { 20 }), shown(Pages.paceCourse(book(), run(60 to 20, 60 to 20, 60 to 20, 12 to 4))))
        assertEquals(listOf(10, 1, 66, List(7) { 20 }), shown(Pages.paceCourse(book(), run(60 to 20, 60 to 20, 60 to 20, 15 to 5))))
    }

    @Test fun `pages without the clock leave a gap, and the others keep their place`() {
        // Pages 41 to 81 took two minutes.
        val course = Pages.paceCourse(book(), run(60 to 20, 60 to 20, 2 to 40, 60 to 20, 120 to 20))
        assertEquals(listOf(20, 1, 121, listOf(20, 20, null, null, 20, 10)), shown(course))
        // At the start they don't count as part of the book's course.
        assertEquals(listOf(10, 401, 461, List(6) { 20 }), shown(Pages.paceCourse(book(), run(2 to 400, 60 to 20, 60 to 20, 60 to 20))))
    }

    @Test fun `pages read twice count both times, and other reads not at all`() {
        val back = listOf(session(1, 60, 21), session(2, 60, 41), session(3, 5, 21), session(4, 120, 41), session(5, 60, 61), session(6, 600, 900, readId = 3))
        // 40 pages in 3 hours from page 21 to 41. Going back itself took no pages, and no pace.
        assertEquals(listOf(10, 1, 61, listOf(20, 20, 13, 13, 20, 20)), shown(Pages.paceCourse(book(), back)))
    }

    @Test fun `time without getting further slows down the page it was spent on`() {
        assertEquals(listOf(10, 1, 61, listOf(20, 20, 20, 20, 7, 20)), shown(Pages.paceCourse(book(), run(60 to 20, 60 to 20, 60 to 0, 60 to 20))))
        assertEquals(listOf(10, 1, 61, listOf(20, 20, 20, 20, 20, 7)), shown(Pages.paceCourse(book(), run(60 to 20, 60 to 20, 60 to 20, 60 to 0))))
    }

    @Test fun `the same in words a minute`() {
        // 300 words a page: 20 pages an hour are 100 words a minute.
        val course = Pages.paceCourse(book(), run(60 to 20, 60 to 20, 2 to 40, 60 to 20, 120 to 20))!!
        assertEquals(listOf(100.0, 100.0, null, null, 100.0, 50.0), course.wordsPerMinute(300.0))
    }

    @Test fun `too few notes show nothing`() {
        assertNull(Pages.paceCourse(book(), emptyList()))
        assertNull(Pages.paceCourse(book(), run(60 to 0)))
        assertNull(Pages.paceCourse(book(), run(60 to 10, 60 to 10)))
        assertNull(Pages.paceCourse(book(), run(5 to 4, 5 to 4, 5 to 4, 5 to 4)))
    }
}
