package app.readingclock.domain

import app.readingclock.data.Session
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StepTargetTest {
    private val day = "2026-12-29"
    private val first = Session(1, day, 1, 0, 600_000)
    private val second = Session(2, day, 2, 700_000, 900_000)

    @Test fun `the running session, else the last one of the book chosen`() {
        assertEquals(3L, StepTarget.of(listOf(first, second, Session(3, day, 1, 950_000)), 2)?.id)
        assertEquals(2L, StepTarget.of(listOf(second, first), 2)?.id)
        assertNull("another book was chosen since", StepTarget.of(listOf(first, second), 1))
        assertNull("none is chosen", StepTarget.of(listOf(first, second), null))
        assertNull("nothing read yet", StepTarget.of(emptyList(), 1))
        assertNull("it was of an earlier read", StepTarget.of(listOf(first.copy(readId = 5)), 1))
        assertEquals("without a book, twice", 1L, StepTarget.of(listOf(first.copy(bookId = null)), null)?.id)
    }

    @Test fun `no more is taken off than there is`() {
        val s = first.copy(endEpochMs = 40_000)
        assertEquals(-30L, StepTarget.change(s, -30, 3_600_000, 0))
        assertEquals("of the session", -10L, StepTarget.change(s.copy(adjustedSeconds = -30), -30, 3_600_000, 0))
        assertEquals("nothing left", 0L, StepTarget.change(s.copy(adjustedSeconds = -40), -30, 3_600_000, 0))
        assertEquals("of the day, which has less", -5L, StepTarget.change(s, -30, 5_500, 0))
        assertEquals("of one still running", -12L, StepTarget.change(Session(3, day, 1, 100_000), -30, 3_600_000, 112_900))
        assertEquals(30L, StepTarget.change(s.copy(adjustedSeconds = -40), 30, 0, 0))
    }

    @Test fun `edited times leave no room for more than fits`() {
        assertEquals(-60L to 0L, first.copy(endEpochMs = 60_000, adjustedSeconds = -90).fitted(0).let { it.adjustedSeconds to it.pausedSeconds })
        assertEquals(-20L to 40L, first.copy(endEpochMs = 60_000, adjustedSeconds = -90, pausedSeconds = 40).fitted(0).let { it.adjustedSeconds to it.pausedSeconds })
        assertEquals(0L to 60L, first.copy(endEpochMs = 60_000, adjustedSeconds = -90, pausedSeconds = 400).fitted(0).let { it.adjustedSeconds to it.pausedSeconds })
        assertEquals(30L, first.copy(endEpochMs = 60_000, adjustedSeconds = 30).fitted(0).adjustedSeconds)
    }
}
