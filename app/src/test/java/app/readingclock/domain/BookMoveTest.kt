package app.readingclock.domain

import app.readingclock.data.Session
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BookMoveTest {
    private val minute = 60_000L
    private val session = Session(id = 7, dayKey = "2026-12-15", bookId = 1, startEpochMs = 0)

    @Test fun aSwitchCanBeSplit() {
        val move = BookMove.of(session, to = 2, atEpochMs = 20 * minute, last = null)
        assertEquals(BookMove(7, from = 1, to = 2, atEpochMs = 20 * minute, readMs = 20 * minute), move)
    }

    @Test fun nothingToSplit() {
        assertNull("no book before", BookMove.of(session.copy(bookId = null), 2, 20 * minute, null))
        assertNull("the same book", BookMove.of(session, 1, 20 * minute, null))
        assertNull("only just begun", BookMove.of(session, 2, minute - 1, null))
    }

    @Test fun aSlipPutRightAtOnceIsNoMove() {
        val slip = BookMove(7, 1, 2, 20 * minute, 20 * minute)
        assertNull(BookMove.of(session.copy(bookId = 2), 1, 20 * minute + 5000, slip))
        // Past the wrong book to the right one: the time still belongs to the first.
        assertEquals(BookMove(7, 1, 3, 20 * minute + 5000, 20 * minute + 5000), BookMove.of(session.copy(bookId = 2), 3, 20 * minute + 5000, slip))
    }

    @Test fun aLaterTapIsAMoveOfItsOwn() {
        val earlier = BookMove(7, 1, 2, 20 * minute, 20 * minute)
        assertEquals(BookMove(7, 2, 3, 30 * minute, 30 * minute), BookMove.of(session.copy(bookId = 2), 3, 30 * minute, earlier))
        // Another session altogether.
        assertEquals(BookMove(8, 2, 3, 20 * minute + 5000, 20 * minute + 5000), BookMove.of(session.copy(id = 8, bookId = 2), 3, 20 * minute + 5000, earlier))
    }

    @Test fun afterFiveMinutesTheMessageWaits() {
        fun isLong(at: Long) = BookMove.of(session.copy(startEpochMs = 3 * minute), 2, at, null)!!.isLong
        assertEquals(false, isLong(8 * minute - 1))
        assertEquals(true, isLong(8 * minute))
    }

    @Test fun splittingLosesNoTime() {
        val move = BookMove(7, 1, 2, 20 * minute, 20 * minute)
        val (before, after) = move.split(session.copy(bookId = 2), 30 * minute)!!
        assertEquals(session.copy(id = 0, bookId = 1, endEpochMs = 20 * minute), before)
        assertEquals(session.copy(bookId = 2, startEpochMs = 20 * minute), after)
    }

    @Test fun breaksAndStepsGoWithTheirPart() {
        fun split(adjusted: Long, paused: Long, adjustedBefore: Long, pausedBefore: Long, now: Long): Pair<Session, Session> {
            val whole = session.copy(bookId = 2, adjustedSeconds = adjusted, pausedSeconds = paused)
            val (a, b) = BookMove(7, 1, 2, 20 * minute, 20 * minute, adjustedBefore, pausedBefore).split(whole, now)!!
            assertEquals("no time is lost or won", whole.lengthMs(now), a.lengthMs(now) + b.lengthMs(now))
            return a to b
        }
        fun of(s: Session) = s.adjustedSeconds to s.pausedSeconds
        split(-90, 100, -30, 100, 40 * minute).let { (a, b) -> assertEquals(listOf(-30L to 100L, -60L to 0L), listOf(of(a), of(b))) }
        split(30, 60, 0, 0, 40 * minute).let { (a, b) -> assertEquals(listOf(0L to 0L, 30L to 60L), listOf(of(a), of(b))) }
        // Ten seconds after the move, sixty were taken off: fifty of them were from before.
        split(-60, 0, 0, 0, 20 * minute + 10_000).let { (a, b) -> assertEquals(listOf(-50L to 0L, -10L to 0L), listOf(of(a), of(b))) }
        // The move remembers them.
        assertEquals(-30L to 45L, BookMove.of(session.copy(adjustedSeconds = -30, pausedSeconds = 45), 2, 20 * minute, null)!!.let { it.adjustedSeconds to it.pausedSeconds })
    }

    @Test fun aSessionStoppedMeanwhileCanStillBeSplit() {
        val move = BookMove(7, 1, 2, 20 * minute, 20 * minute)
        val (before, after) = move.split(session.copy(bookId = 2, endEpochMs = 21 * minute, endPage = 40), 30 * minute)!!
        assertNull(before.endPage)
        assertEquals(40, after.endPage)
        assertEquals(21 * minute, after.endEpochMs)
    }

    @Test fun aSessionChangedMeanwhileIsLeftAlone() {
        val move = BookMove(7, 1, 2, 20 * minute, 20 * minute)
        assertNull("another book", move.split(session.copy(bookId = 3), 30 * minute))
        assertNull("begins later now", move.split(session.copy(bookId = 2, startEpochMs = 20 * minute), 30 * minute))
        assertNull("ends before", move.split(session.copy(bookId = 2, endEpochMs = 19 * minute), 30 * minute))
        assertNull("another session", move.split(session.copy(id = 8, bookId = 2), 30 * minute))
    }
}
