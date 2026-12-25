package app.readingclock.widget

import app.readingclock.domain.TimerSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ClockFaceTest {

    private val now = 1_000_000_000L
    private val elapsed = 50_000_000L
    private val minute = 60_000L

    private fun snap(loggedMs: Long, runningFor: Long? = null, goal: Long = 7200, countUp: Boolean = false) = TimerSnapshot(
        dayKey = "2026-12-16",
        goalSeconds = goal,
        loggedMs = loggedMs,
        runningSinceEpochMs = runningFor?.let { now - it },
        activeBookId = null,
        activeBookTitle = null,
        activeBookSpineColor = null,
        stepSeconds = 30,
        countUp = countUp,
    )

    @Test
    fun freshDayIsPausedAtTheFullGoal() {
        val f = ClockFace.of(snap(0), now, elapsed)
        assertFalse(f.running)
        assertEquals("2:00:00", f.text)
        assertEquals(0f, f.progress)
        assertFalse(f.accentDigits)
        assertFalse(f.ringIsAccent)
    }

    @Test
    fun pausedMidGoalShowsRemainingInInk() {
        val f = ClockFace.of(snap(42 * minute), now, elapsed)
        assertEquals("1:18:00", f.text)
        assertEquals(0.35f, f.progress, 0.0001f)
        assertFalse(f.ringIsAccent)
    }

    @Test
    fun readingCountsDownToTheGoal() {
        val f = ClockFace.of(snap(30 * minute, runningFor = 12 * minute), now, elapsed)
        assertTrue(f.running)
        assertTrue(f.countDown)
        assertNull(f.format)
        assertEquals(elapsed + 78 * minute, f.baseElapsedMs)
        assertEquals("1:18:00", f.text)
        assertTrue(f.ringIsAccent)
        assertFalse(f.longDigits)
    }

    @Test
    fun underAnHourLeftUsesMinutesAndSeconds() {
        val f = ClockFace.of(snap(75 * minute, runningFor = 0), now, elapsed)
        assertEquals("45:00", f.text)
    }

    @Test
    fun pastGoalReadingCountsUpWithPlusInAccent() {
        val f = ClockFace.of(snap(120 * minute, runningFor = 14 * minute), now, elapsed)
        assertTrue(f.running)
        assertFalse(f.countDown)
        assertEquals("+%s", f.format)
        assertEquals(elapsed - 14 * minute, f.baseElapsedMs)
        assertEquals("+14:00", f.text)
        assertTrue(f.accentDigits)
        assertEquals(1f, f.progress)
        // Counting up can pass +1:00:00 with no redraw, so it is sized as the long form.
        assertTrue(f.longDigits)
    }

    @Test
    fun pastGoalPausedKeepsAccentDigitsButMutedRing() {
        val f = ClockFace.of(snap(120 * minute + 14 * minute), now, elapsed)
        assertFalse(f.running)
        assertEquals("+14:00", f.text)
        assertTrue(f.accentDigits)
        assertFalse(f.ringIsAccent)
        assertFalse(f.longDigits)
    }

    @Test
    fun overAnHourPastGoalReadsPlusHMMSS() {
        val f = ClockFace.of(snap(120 * minute + 65 * minute + 12_000), now, elapsed)
        assertEquals("+1:05:12", f.text)
        assertTrue(f.longDigits)
    }

    @Test
    fun timeReadCountsUpFromTheDaysTotal() {
        val f = ClockFace.of(snap(30 * minute, runningFor = 12 * minute, countUp = true), now, elapsed)
        assertFalse(f.countDown)
        assertNull(f.format)
        assertEquals(elapsed - 42 * minute, f.baseElapsedMs)
        assertEquals("42:00", f.text)
        assertEquals("1:00:00", f.widestText)
        assertEquals(0.35f, f.progress, 0.0001f)
        assertTrue(f.ringIsAccent)
    }

    @Test
    fun timeReadRunsOnPastTheGoalInInk() {
        val running = ClockFace.of(snap(120 * minute, runningFor = 14 * minute, countUp = true), now, elapsed)
        assertFalse(running.countDown)
        assertNull(running.format)
        assertEquals("2:14:00", running.text)
        assertFalse(running.accentDigits)
        assertEquals(1f, running.progress)
        assertEquals("2:14:00", ClockFace.of(snap(134 * minute, countUp = true), now, elapsed).text)
    }

    @Test
    fun noGoalCountsUpOverAnEmptyRing() {
        val running = ClockFace.of(snap(120 * minute, runningFor = 14 * minute, goal = 0), now, elapsed)
        assertFalse(running.countDown)
        assertNull(running.format)
        assertEquals(elapsed - 134 * minute, running.baseElapsedMs)
        assertEquals(0f, running.progress)
        assertFalse(running.accentDigits)
        assertEquals("00:00", ClockFace.of(snap(0, goal = 0), now, elapsed).text)
    }
}
