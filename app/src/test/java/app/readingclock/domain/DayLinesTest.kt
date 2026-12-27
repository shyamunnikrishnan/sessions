package app.readingclock.domain

import app.readingclock.data.Adjustment
import app.readingclock.data.Book
import app.readingclock.data.Session
import org.junit.Assert.assertEquals
import org.junit.Test

class DayLinesTest {
    private val a = Book(id = 1, title = "A", spineColor = "#A94F35", createdEpochMs = 1)
    private val b = Book(id = 2, title = "B", spineColor = "#3E5B6B", createdEpochMs = 2)
    private val books = mapOf(1L to a, 2L to b)
    private val day = "2026-12-15"

    private fun session(at: Long, seconds: Long, book: Long?) = Session(id = at, dayKey = day, bookId = book, startEpochMs = at * 1000, endEpochMs = (at + seconds) * 1000)
    private fun adjustment(at: Long, seconds: Long, book: Long?) = Adjustment(id = at, dayKey = day, bookId = book, deltaSeconds = seconds, createdEpochMs = at * 1000)
    private fun parts(sessions: List<Session>, adjustments: List<Adjustment> = emptyList(), now: Long = 0) =
        DayLines.parts(sessions, adjustments, books, History.dayTotals(sessions, adjustments, now)[day] ?: 0, now)

    @Test fun aDayIsDividedInTheOrderItWasRead() {
        val parts = parts(listOf(session(5000, 300, 1), session(0, 600, 2), session(9000, 60, null), session(9500, 100, 2)))
        assertEquals(listOf(TimePart(b, 700), TimePart(a, 300), TimePart(null, 60)), parts)
    }

    @Test fun aRunningSessionCountsUpToNow() {
        val running = session(100, 0, 1).copy(endEpochMs = null)
        assertEquals(listOf(TimePart(a, 50)), parts(listOf(running), now = 150_000))
    }

    @Test fun timeAddedByHandBelongsToItsBook() {
        assertEquals(listOf(TimePart(a, 630)), parts(listOf(session(0, 600, 1)), listOf(adjustment(700, 30, 1))))
        assertEquals(listOf(TimePart(a, 570)), parts(listOf(session(0, 600, 1)), listOf(adjustment(700, -30, 1))))
    }

    @Test fun thePartsAlwaysAddUpToTheDay() {
        // More taken off B than was read in it: the rest comes off time without a book first, then off the largest.
        val parts = parts(listOf(session(0, 600, 1), session(700, 100, 2), session(900, 50, null)), listOf(adjustment(1000, -200, 2)))
        assertEquals(listOf(TimePart(a, 550)), parts)
        assertEquals(emptyList<TimePart>(), parts(listOf(session(0, 60, 1)), listOf(adjustment(100, -90, 2))))
    }

    @Test fun aBookThatIsGoneIsTimeWithoutOne() {
        assertEquals(listOf(TimePart(null, 90)), parts(listOf(session(0, 60, 9), session(100, 30, null))))
    }

    @Test fun booksOfAWeekMostReadFirstAndTimeWithoutABookLast() {
        val week = listOf(listOf(TimePart(a, 100), TimePart(null, 900)), emptyList(), listOf(TimePart(b, 300), TimePart(a, 100)))
        assertEquals(listOf(TimePart(b, 300), TimePart(a, 200), TimePart(null, 900)), DayLines.books(week))
    }

    @Test fun theScaleLeavesRoomForTheGoal() {
        assertEquals(3600, DayLines.scale(listOf(DayStat(day, 60, 0))))
        assertEquals(7920, DayLines.scale(listOf(DayStat(day, 60, 7200), DayStat(day, 5000, 3600))))
        assertEquals(9000, DayLines.scale(listOf(DayStat(day, 9000, 7200))))
    }
}
