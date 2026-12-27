package app.readingclock.data

import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.preferencesOf
import org.junit.Assert.assertEquals
import org.junit.Test

/** New phones begin without a goal; whoever had one before keeps it. */
class GoalSwitchTest {
    private val enabled = booleanPreferencesKey("goal_enabled")
    private val goal = longPreferencesKey("goal_seconds")

    @Test fun aNewPhoneBeginsWithoutAGoal() {
        assertEquals(false, emptyPreferences().withGoalSwitch(updated = false)[enabled])
    }

    @Test fun anUpdateKeepsTheGoalEvenIfNoSettingWasEverTouched() {
        assertEquals(true, emptyPreferences().withGoalSwitch(updated = true)[enabled])
    }

    @Test fun settingsBroughtToANewPhoneKeepTheGoal() {
        val prefs = preferencesOf(goal to 2700L).withGoalSwitch(updated = false)
        assertEquals(true, prefs[enabled])
        assertEquals(2700L, prefs[goal])
    }

    @Test fun aSwitchThatWasTouchedStays() {
        assertEquals(false, preferencesOf(enabled to false).withGoalSwitch(updated = true)[enabled])
        assertEquals(true, preferencesOf(enabled to true).withGoalSwitch(updated = false)[enabled])
    }
}
