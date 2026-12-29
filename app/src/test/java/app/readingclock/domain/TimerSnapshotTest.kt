package app.readingclock.domain

import app.readingclock.ui.formatClock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TimerSnapshotTest {
    @Test fun theLineOnOtherScreensCountsFullMinutes() {
        assertEquals("Reading", runningLine(1_000, 60_999))
        assertEquals("Reading · 1m", runningLine(1_000, 61_000))
        assertEquals("Reading · 24m", runningLine(0, 24 * 60_000L + 59_999))
        assertEquals("Reading · 1h 05m", runningLine(0, 65 * 60_000L))
        assertEquals("the phone's clock was set back", "Reading", runningLine(60_000, 0))
    }


    private val minute = 60_000L
    private val goal = 2 * 60 * 60L

    private fun snap(loggedMs: Long, runningSince: Long? = null, goal: Long = this.goal, countUp: Boolean = false) = TimerSnapshot(
        dayKey = "2026-12-15",
        goalSeconds = goal,
        loggedMs = loggedMs,
        runningSinceEpochMs = runningSince,
        activeBookId = null,
        activeBookTitle = null,
        activeBookSpineColor = null,
        stepSeconds = 30,
        countUp = countUp,
    )

    @Test
    fun freshDayShowsTheWholeGoal() {
        val s = snap(0)
        assertEquals(goal * 1000, s.remainingMs(0))
        assertEquals(0f, s.progress(0))
        assertFalse(s.isRunning)
        assertNull(s.goalReachedEpochMs())
    }

    @Test
    fun runningTimeAddsToLoggedTime() {
        val s = snap(loggedMs = 42 * minute, runningSince = 1_000_000)
        val now = 1_000_000 + 10 * minute
        assertEquals(52 * minute, s.readMs(now))
        assertEquals(68 * minute, s.remainingMs(now))
    }

    @Test
    fun pastTheGoalCountsOvertime() {
        val s = snap(loggedMs = 134 * minute)
        assertTrue(s.isPastGoal(0))
        assertEquals(0, s.remainingMs(0))
        assertEquals(14 * minute, s.overtimeMs(0))
        assertEquals(1f, s.progress(0))
    }

    @Test
    fun whatWasTakenOffTheRunningSessionCountsFromTheStart() {
        // Nothing logged before, two minutes running, half a minute taken off.
        val s = snap(loggedMs = -30_000, runningSince = 5_000_000).copy(runningAdjustedMs = -30_000)
        assertEquals(90_000, s.readMs(5_000_000 + 2 * minute))
        assertEquals(5_000_000 + goal * 1000 + 30_000, s.goalReachedEpochMs())
        assertEquals(5_030_000L, s.runningCountsFromEpochMs)
        assertEquals("Reading · 1m", runningLine(s.runningCountsFromEpochMs!!, 5_000_000 + 2 * minute))
    }

    @Test
    fun goalReachedTimeAccountsForLoggedTime() {
        val start = 5_000_000L
        val s = snap(loggedMs = 100 * minute, runningSince = start)
        assertEquals(start + 20 * minute, s.goalReachedEpochMs())
    }

    @Test
    fun readTimeNeverGoesBelowZero() {
        assertEquals(0, snap(loggedMs = -5 * minute).readMs(0))
    }

    @Test
    fun clockTextMatchesChronometer() {
        assertEquals("2:00:00", formatClock(goal * 1000))
        assertEquals("1:18:00", formatClock(78 * minute))
        assertEquals("45:00", formatClock(45 * minute))
        assertEquals("1:05:12", formatClock(65 * minute + 12_000))
        assertEquals("00:00", formatClock(0))
    }

    @Test
    fun mainNumberFollowsTheSetting() {
        assertEquals(MainNumber(MainNumber.Kind.TIME_LEFT, 78 * minute), snap(42 * minute).mainNumber(0))
        assertEquals(MainNumber(MainNumber.Kind.PAST_GOAL, 14 * minute), snap(134 * minute).mainNumber(0))
        assertEquals(MainNumber(MainNumber.Kind.TIME_READ, 42 * minute), snap(42 * minute, countUp = true).mainNumber(0))
        // Counting up runs on through the goal, while the ring stays full.
        val past = snap(134 * minute, countUp = true)
        assertEquals(MainNumber(MainNumber.Kind.TIME_READ, 134 * minute), past.mainNumber(0))
        assertEquals(1f, past.progress(0))
    }

    @Test
    fun withoutAGoalItCountsUpAndNothingIsMet() {
        listOf(false, true).forEach { countUp ->
            val s = snap(134 * minute, runningSince = 0, goal = 0, countUp = countUp)
            assertEquals(MainNumber(MainNumber.Kind.TIME_READ, 135 * minute), s.mainNumber(minute))
            assertFalse(s.isPastGoal(minute))
            assertEquals(0, s.overtimeMs(minute))
            assertEquals(0f, s.progress(minute))
            assertNull(s.goalReachedEpochMs())
        }
    }

    @Test
    fun redrawsAreOnlyPlannedWhenSomethingWillChange() {
        val tick = 10 * minute
        val none = RedrawPlan(null, null)
        assertEquals(RedrawPlan(tick, 78 * minute), snap(42 * minute, 0).redrawPlan(0, tick))
        assertEquals(RedrawPlan(null, 5 * minute), snap(115 * minute, 0).redrawPlan(0, tick))
        // Counting up: ring ticks only, the last one at the goal.
        assertEquals(RedrawPlan(tick, null), snap(42 * minute, 0, countUp = true).redrawPlan(0, tick))
        assertEquals(RedrawPlan(5 * minute, null), snap(115 * minute, 0, countUp = true).redrawPlan(0, tick))
        assertEquals(none, snap(120 * minute, 0).redrawPlan(0, tick))
        assertEquals(none, snap(120 * minute, 0, countUp = true).redrawPlan(0, tick))
        assertEquals(none, snap(42 * minute).redrawPlan(0, tick))
        assertEquals(none, snap(42 * minute, 0, goal = 0).redrawPlan(0, tick))
    }

    @Test
    fun nothingIsPausedBeforeTheFirstReadingOfTheDay() {
        assertEquals("", snap(0).status(noBook = false))
        assertEquals("No book chosen", snap(0).status(noBook = true))
        assertEquals("Reading", snap(0, runningSince = 0).status(noBook = false))
        assertEquals("Reading, no book", snap(0, runningSince = 0).status(noBook = true))
        assertEquals("Paused", snap(minute).status(noBook = false))
        assertEquals("Paused, no book", snap(minute).status(noBook = true))
    }
}
