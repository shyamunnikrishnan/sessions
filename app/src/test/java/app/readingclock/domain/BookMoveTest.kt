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
        assertEquals(BookMove(7, from = 1, to = 2, atEpochMs = 20 * minute), move)
    }

    @Test fun nothingToSplit() {
        assertNull("no book before", BookMove.of(session.copy(bookId = null), 2, 20 * minute, null))
        assertNull("the same book", BookMove.of(session, 1, 20 * minute, null))
        assertNull("only just begun", BookMove.of(session, 2, minute - 1, null))
    }

    @Test fun aSlipPutRightAtOnceIsNoMove() {
        val slip = BookMove(7, 1, 2, 20 * minute)
        assertNull(BookMove.of(session.copy(bookId = 2), 1, 20 * minute + 5000, slip))
        // Past the wrong book to the right one: the time still belongs to the first.
        assertEquals(BookMove(7, 1, 3, 20 * minute + 5000), BookMove.of(session.copy(bookId = 2), 3, 20 * minute + 5000, slip))
    }

    @Test fun aLaterTapIsAMoveOfItsOwn() {
        val earlier = BookMove(7, 1, 2, 20 * minute)
        assertEquals(BookMove(7, 2, 3, 30 * minute), BookMove.of(session.copy(bookId = 2), 3, 30 * minute, earlier))
        // Another session altogether.
        assertEquals(BookMove(8, 2, 3, 20 * minute + 5000), BookMove.of(session.copy(id = 8, bookId = 2), 3, 20 * minute + 5000, earlier))
    }

    @Test fun splittingLosesNoTime() {
        val move = BookMove(7, 1, 2, 20 * minute)
        val (before, after) = move.split(session.copy(bookId = 2))!!
        assertEquals(session.copy(id = 0, bookId = 1, endEpochMs = 20 * minute), before)
        assertEquals(session.copy(bookId = 2, startEpochMs = 20 * minute), after)
    }

    @Test fun aSessionStoppedMeanwhileCanStillBeSplit() {
        val move = BookMove(7, 1, 2, 20 * minute)
        val (before, after) = move.split(session.copy(bookId = 2, endEpochMs = 21 * minute, endPage = 40))!!
        assertNull(before.endPage)
        assertEquals(40, after.endPage)
        assertEquals(21 * minute, after.endEpochMs)
    }

    @Test fun aSessionChangedMeanwhileIsLeftAlone() {
        val move = BookMove(7, 1, 2, 20 * minute)
        assertNull("another book", move.split(session.copy(bookId = 3)))
        assertNull("begins later now", move.split(session.copy(bookId = 2, startEpochMs = 20 * minute)))
        assertNull("ends before", move.split(session.copy(bookId = 2, endEpochMs = 19 * minute)))
        assertNull("another session", move.split(session.copy(id = 8, bookId = 2)))
    }
}
