package app.readingclock.widget

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionEndTest {
    @Test
    fun aChangeAroundTheEndMayBeMissed() {
        assertTrue(SessionEnd.mayHaveMissed(changedAtMs = 99_000, endedAtMs = 100_000))
        assertTrue(SessionEnd.mayHaveMissed(changedAtMs = 100_000, endedAtMs = 100_000))
        assertTrue(SessionEnd.mayHaveMissed(changedAtMs = 100_400, endedAtMs = 100_000))
    }

    @Test
    fun anOrdinaryEndDrawsNothing() {
        assertFalse(SessionEnd.mayHaveMissed(changedAtMs = 55_000, endedAtMs = 100_000))
        assertFalse(SessionEnd.mayHaveMissed(changedAtMs = Long.MIN_VALUE, endedAtMs = 100_000))
    }
}
