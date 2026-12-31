package app.readingclock.data

import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.mutablePreferencesOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

/** Up to 2.0.1 the reading time a week was kept in whole hours. */
class MinutesAWeekTest {
    private val hours = intPreferencesKey("hours_a_week")
    private val minutes = intPreferencesKey("minutes_a_week")

    @Test fun hoursSetBeforeCarryOver() {
        assertNull(emptyPreferences().minutesAWeek())
        assertEquals(240, mutablePreferencesOf(hours to 4).minutesAWeek())
    }

    @Test fun theMinutesReplaceThem() {
        val prefs = mutablePreferencesOf(hours to 4)
        prefs.setMinutesAWeek(90)
        assertEquals(90, prefs.minutesAWeek())
        assertEquals(90, prefs[minutes])
        assertFalse(hours in prefs)
    }

    @Test fun clearedStaysCleared() {
        for (prefs in listOf(mutablePreferencesOf(hours to 4), mutablePreferencesOf(minutes to 90), mutablePreferencesOf(hours to 4, minutes to 90))) {
            prefs.setMinutesAWeek(null)
            assertNull(prefs.minutesAWeek())
        }
    }
}
