package app.readingclock.domain

import app.readingclock.data.Session
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShortSessionTest {
    private val second = 1000L
    private val day = "2026-12-28"
    private val start = 1_000_000L
    private val running = Session(5, day, 1, start)

    private fun kept(
        after: Long, session: Session = running, sessions: List<Session> = emptyList(),
    ) = ShortSession.isKept(session, start + after, sessions + session)

    @Test fun `under a minute isn't kept, a minute is`() {
        assertFalse(kept(0))
        assertFalse(kept(60 * second - 1))
        assertTrue(kept(60 * second))
        assertTrue(kept(3600 * second))
    }

    @Test fun `a page noted on it keeps it`() {
        assertTrue(kept(10 * second, running.copy(endPage = 12)))
        assertTrue(kept(10 * second, running.copy(fromPage = 12)))
    }

    @Test fun `time added or taken off keeps it, and so does a break`() {
        assertTrue(kept(10 * second, running.copy(adjustedSeconds = -5)))
        assertTrue(kept(10 * second, running.copy(adjustedSeconds = 30)))
        assertTrue(kept(30 * second, running.copy(pausedSeconds = 10)))
    }

    @Test fun `the later part of a session that was split is kept`() {
        assertTrue(kept(10 * second, sessions = listOf(Session(4, day, 2, start - 600 * second, start))))
        assertFalse("a pause between", kept(10 * second, sessions = listOf(Session(4, day, 2, start - 600 * second, start - 1))))
    }

    @Test fun `with the phone's clock set back it is kept`() = assertTrue(kept(-1))
}
