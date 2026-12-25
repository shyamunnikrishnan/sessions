package app.readingclock.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.time.LocalDateTime

class AutoCopiesTest {
    private val at = LocalDateTime.of(2026, 12, 25, 9, 5, 59)
    private fun auto(day: Int) = "sessions-auto-2026-12-%02d-090000.zip".format(day)

    @Test fun namesAreTheirOwn() {
        assertEquals("sessions-auto-2026-12-25-090559.zip", AutoCopies.name(at, emptyList()))
        assertTrue(AutoCopies.isName(AutoCopies.name(at, emptyList())))
        for (other in listOf(
            "sessions-backup-2026-12-25.zip", "sessions-auto-2026-12-25-090559 (1).zip", "sessions-auto-2026-12-25.zip",
            "my sessions-auto-2026-12-25-090559.zip", "sessions-auto-2026-12-25-090559.zip.bak", "",
        )) assertFalse(other, AutoCopies.isName(other))
    }

    @Test fun copiesFromBeforeTheRenameStillCount() {
        val old = "reading-clock-auto-2026-12-%02d-090000.zip"
        val present = mapOf("1" to old.format(1), "2" to old.format(2)) + (3..5).associate { "$it" to auto(it) }
        assertEquals(listOf("1"), AutoCopies.toDelete(listOf("1", "2", "3", "4", "5"), present))
    }

    @Test fun aTakenNameMovesOnASecond() = assertEquals(
        "sessions-auto-2026-12-25-090601.zip",
        AutoCopies.name(at, listOf("sessions-auto-2026-12-25-090559.zip", "sessions-auto-2026-12-25-090600.zip")),
    )

    @Test fun dueOnlyWhenChangedOrGone() {
        assertTrue(AutoCopies.due(emptyList(), emptySet(), null, "a"))
        assertFalse(AutoCopies.due(listOf("1", "2"), setOf("2"), "a", "a"))
        assertTrue(AutoCopies.due(listOf("1", "2"), setOf("1", "2"), "a", "b"))
        assertTrue(AutoCopies.due(listOf("1", "2"), setOf("1"), "a", "a"))
    }

    @Test fun keepsTheNewestFour() {
        val present = (1..6).associate { "$it" to auto(it) }
        assertEquals(emptyList<String>(), AutoCopies.toDelete(listOf("1", "2", "3", "4"), present))
        assertEquals(listOf("1"), AutoCopies.toDelete(listOf("1", "2", "3", "4", "5"), present))
        assertEquals(listOf("1", "2"), AutoCopies.toDelete((1..6).map { "$it" }, present))
    }

    /** The order they were written counts, not the date in the name. */
    @Test fun aWrongClockNeverCostsTheNewestCopy() {
        val present = mapOf("a" to auto(20), "b" to auto(21), "c" to auto(22), "d" to auto(23), "new" to auto(1))
        assertEquals(listOf("a"), AutoCopies.toDelete(listOf("a", "b", "c", "d", "new"), present))
    }

    @Test fun otherFilesAreNeitherDeletedNorCounted() {
        val present = mapOf(
            "1" to "Keep this one.zip", // written by the app, renamed since
            "hand" to "sessions-backup-2026-12-25.zip",
            "foreign" to auto(9), // right name, not written by this app
            "2" to auto(2), "3" to auto(3), "4" to auto(4), "5" to auto(5),
        )
        assertEquals(emptyList<String>(), AutoCopies.toDelete(listOf("1", "2", "3", "4", "5"), present))
        // A copy the user deleted doesn't count towards the four.
        assertEquals(emptyList<String>(), AutoCopies.toDelete(listOf("gone", "2", "3", "4", "5"), present))
    }

    @Test fun failuresAreToldApart() {
        assertEquals(BackupFailure.SPACE, BackupFailure.of(IOException("x", IOException("write failed: ENOSPC (No space left on device)")), true))
        assertEquals(BackupFailure.FOLDER, BackupFailure.of(SecurityException("Permission Denial"), false))
        assertEquals(BackupFailure.OTHER, BackupFailure.of(IOException(), true))
    }
}
