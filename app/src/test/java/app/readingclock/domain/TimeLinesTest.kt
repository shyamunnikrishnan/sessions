package app.readingclock.domain

import app.readingclock.data.Adjustment
import app.readingclock.data.Book
import app.readingclock.data.Session
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.YearMonth

class TimeLinesTest {
    private fun book(id: Long) = Book(id, "B$id", spineColor = "#A94F35", createdEpochMs = 0)
    private fun part(id: Long?, seconds: Long) = TimePart(id?.let(::book), seconds)
    private fun total(id: Long, seconds: Long) = BookTotal(book(id), seconds, 1)
    private fun month(seconds: Long, vararg books: Pair<Long, Long>, number: Int = 1) = MonthTime(YearMonth.of(2026, number), seconds, books.map { part(it.first, it.second) })
    private fun List<LinePiece>.ids() = map { it.book?.id }
    private val width = 904f

    /** The line ends where it should, with [gap] between its pieces. */
    private fun assertLine(pieces: List<LinePiece>, length: Float, gap: Float = 0f) {
        assertEquals(0f, pieces.first().left)
        pieces.zipWithNext { a, b -> assertEquals(a.left + a.width + gap, b.left, 0.01f) }
        assertEquals(length, pieces.last().let { it.left + it.width }, 0.05f)
    }

    /** No sliver at a round end, and whole pixels. */
    private fun assertSeen(pieces: List<LinePiece>) = pieces.forEachIndexed { i, p ->
        assertTrue("$pieces", p.width >= if (i == 0 || i == pieces.lastIndex) 28 else 16)
        assertEquals(0f, p.left % 1 + p.width % 1)
    }

    // A month

    @Test fun `finished books in their order, the most read, and the rest`() {
        val books = listOf(total(9, 500), total(1, 300), total(2, 100), total(3, 60))
        assertEquals(listOf(part(2, 100), part(1, 300), part(9, 500), part(null, 100)), TimeLines.partsOfMonth(listOf(book(2), book(1)), book(9), books, 1000))
        // The most read is among them, one was finished twice, and one has no time in the month.
        assertEquals(listOf(part(2, 100), part(1, 300)), TimeLines.partsOfMonth(listOf(book(2), book(1), book(2), book(7)), book(1), books, 400))
        assertEquals(emptyList<TimePart>(), TimeLines.partsOfMonth(listOf(book(1)), null, listOf(total(1, 300)), 300))
        assertEquals(2, TimeLines.partsOfMonth(listOf(book(1)), null, listOf(total(1, 300)), 301).size)
    }

    @Test fun `a month's pieces share the whole line by time`() {
        val pieces = TimeLines.ofMonth(listOf(part(1, 300), part(2, 100), part(null, 100)), width)
        assertLine(pieces, width, TimeLines.GAP)
        assertEquals(listOf(535.2f, 178.4f, 178.4f), pieces.map { it.width })
    }

    @Test fun `a tiny piece still shows, and the others make room`() {
        val pieces = TimeLines.ofMonth(listOf(part(1, 10_000), part(2, 1), part(3, 175), part(4, 10_000)), width)
        assertLine(pieces, width, TimeLines.GAP)
        assertEquals(listOf(16f, 16f), pieces.drop(1).take(2).map { it.width })
        assertEquals(pieces[0].width, pieces[3].width, 0.01f)
    }

    @Test fun `with too many books for one line the least read are the rest`() {
        val pieces = TimeLines.ofMonth((1L..60).map { part(it, 100 + it) }, width)
        assertLine(pieces, width, TimeLines.GAP)
        assertEquals(41, pieces.size)
        assertEquals(null, pieces.last().book)
        assertEquals((21L..60).toList(), pieces.dropLast(1).ids())
        assertTrue(pieces.all { it.width >= TimeLines.LEAST - 0.01f })
    }

    // A year

    @Test fun `a line is as long as its month, in the order the books were begun`() {
        val pieces = TimeLines.ofYear(month(500, 3L to 100, 1L to 300, 2L to 100), 1000, width)
        assertEquals(listOf<Long?>(3, 1, 2), pieces.ids())
        assertLine(pieces, 452f)
        assertEquals(emptyList<LinePiece>(), TimeLines.ofYear(month(0), 1000, width))
    }

    @Test fun `at most four pieces`() {
        val four = arrayOf(1L to 100L, 2L to 200L, 3L to 300L, 4L to 400L)
        assertEquals(listOf<Long?>(1, 2, 3, 4), TimeLines.ofYear(month(1000, *four), 1000, width).ids())
        // Four books and time without one, or five books: the three most read, and the rest.
        assertEquals(listOf<Long?>(2, 3, 4, null), TimeLines.ofYear(month(1100, *four), 1100, width).ids())
        assertEquals(listOf<Long?>(2, 3, 4, null), TimeLines.ofYear(month(1150, *four, 5L to 150L), 1150, width).ids())
        assertLine(TimeLines.ofYear(month(1150, *four, 5L to 150L), 1150, width), width)
    }

    @Test fun `no sliver, and no line longer than its time`() {
        // 200 wide: 20 are enough in the middle, but not at an end.
        assertEquals(listOf<Long?>(1, 2, 3), TimeLines.ofYear(month(200, 1L to 80, 2L to 20, 3L to 100), 904, width).ids())
        val joined = TimeLines.ofYear(month(200, 1L to 80, 3L to 100, 2L to 20), 904, width)
        assertEquals(listOf<Long?>(1, 3), joined.ids())
        assertLine(joined, 200f)
        // Two such books make a rest that can be seen.
        assertEquals(listOf<Long?>(1, 3, null), TimeLines.ofYear(month(200, 1L to 72, 2L to 14, 3L to 100, 4L to 14), 904, width).ids())
        // A month of a few minutes, or of many short reads, has the colour of the book read most.
        assertEquals(listOf(LinePiece(book(2), 0f, 28f)), TimeLines.ofYear(month(3, 1L to 1, 2L to 2), 904, width))
        assertEquals(listOf(LinePiece(book(4), 0f, 60f)), TimeLines.ofYear(month(60, 1L to 15, 2L to 15, 3L to 14, 4L to 16), 904, width))
        // Only, or nearly only, time without a book.
        assertEquals(listOf(LinePiece(null, 0f, 452f)), TimeLines.ofYear(month(100), 200, width))
        assertEquals(listOf(LinePiece(null, 0f, 452f)), TimeLines.ofYear(month(100, 1L to 1), 200, width))
        for (seconds in 11L..300) for (first in listOf(2, 9, 30)) {
            val pieces = TimeLines.ofYear(month(seconds, 1L to maxOf(1, seconds / first), 2L to seconds / 3, 3L to seconds / 9, 4L to seconds / 11), 300, width)
            assertLine(pieces, Math.round(904.0 * seconds / 300).toFloat())
            assertSeen(pieces)
            assertTrue(pieces.size <= 4)
        }
    }

    // Bars and switches

    @Test fun `bars go by the best month`() {
        val months = listOf(month(100), month(0), month(1), month(50))
        assertEquals(listOf(64f, 0f, 8f, 32f), TimeLines.bars(months, 64f))
        assertTrue(TimeLines.hasBars(2, months))
        assertFalse(TimeLines.hasBars(1, months))
        assertFalse(TimeLines.hasBars(5, months.take(2)))
    }

    @Test fun `a year stands without covers from the third month read`() {
        assertFalse(TimeLines.canStandAlone(listOf(month(5), month(0), month(5))))
        assertTrue(TimeLines.canStandAlone(listOf(month(5), month(0), month(5), month(1))))
    }

    @Test fun `the months of a year by reading day, up to today`() {
        val minute = 60_000L
        fun session(id: Long, day: String, book: Long?, minutes: Int, at: Long = 0) = Session(id, day, book, at, at + minutes * minute)
        val sessions = listOf(
            // Begun on New Year's Eve and still belonging to it.
            session(1, "2025-12-31", 1, 60), session(2, "2026-01-05", 2, 30, at = 9), session(3, "2026-01-05", 1, 10, at = 3),
            session(4, "2026-01-02", 3, 5), session(5, "2026-03-01", null, 20),
        )
        val adjustments = listOf(Adjustment(1, "2026-01-01", 2, -60, 0), Adjustment(2, "2026-03-01", 1, 600, 0))
        val totals = History.dayTotals(sessions, adjustments, 0)
        val months = TimeLines.months(2026, "2026-04-02", totals, listOf(book(1), book(2), book(3)), sessions, adjustments, 0)
        assertEquals((1..4).map { YearMonth.of(2026, it) }, months.map { it.month })
        assertEquals(totals.filterKeys { it.startsWith("2026") }.values.sum(), months.sumOf { it.seconds })
        assertEquals(listOf(part(2, 29 * 60), part(3, 300), part(1, 600)), months[0].books)
        assertEquals(listOf(1800L, listOf(part(1, 600))), months[2].let { listOf(it.seconds, it.books) })
        assertEquals(12, TimeLines.months(2025, "2026-04-02", totals, emptyList(), sessions, adjustments, 0).size)
    }

    /** The bars end on 393; a wall fitted between the headline and the figures stays under them. */
    @Test fun `no wall of covers reaches the bars`() {
        for (count in 2..80) {
            val wall = CoverWall.fit(count, 904, 1212 - 94 - 56 - 333 - 23, 60)
            val top = 1112 - wall.height - if (wall.more > 0) 60 else 0
            assertTrue("$count books: $top", top >= 393 + 14)
        }
    }
}
