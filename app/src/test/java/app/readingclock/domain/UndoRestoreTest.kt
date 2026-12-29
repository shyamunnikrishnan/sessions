package app.readingclock.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UndoRestoreTest {
    private val day = 24 * 60 * 60 * 1000L
    private val kept = 1_766_900_000_000

    @Test fun `it lasts seven days, to the moment`() {
        assertEquals(kept + 7 * day, UndoRestore.until(kept))
        assertFalse(UndoRestore.over(kept, kept))
        assertFalse(UndoRestore.over(kept, kept + 7 * day - 1))
        assertTrue(UndoRestore.over(kept, kept + 7 * day))
    }

    @Test fun `a clock put back does not end it`() = assertFalse(UndoRestore.over(kept, kept - 30 * day))
}
