package app.readingclock.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WeekStatsTest {

    private val goal = 2 * 3600_000L
    private val minute = 60_000L

    @Test
    fun weekEndsTodayWithWeekdayLetters() {
        // 16 Dec 2026 is a Wednesday.
        val w = WeekStats.build("2026-12-16", emptyMap(), emptyMap(), goal, goal)
        assertEquals(listOf("T", "F", "S", "S", "M", "T", "W"), w.days.map { it.letter })
        assertEquals("2026-12-10", w.days.first().dayKey)
        assertTrue(w.days.last().isToday)
    }

    @Test
    fun dayOneIsSevenEmptyDots() {
        val w = WeekStats.build("2026-12-16", emptyMap(), emptyMap(), goal, goal)
        assertTrue(w.days.all { it.kind == BarKind.EMPTY })
        assertEquals(0, w.goalsMet)
        assertEquals("0m", WeekStats.formatTotal(w.totalMs))
        assertNull(w.best)
    }

    @Test
    fun barKindsAndGoalsMetUseEachDaysOwnGoal() {
        val read = mapOf(
            "2026-12-10" to 130 * minute, // met
            "2026-12-11" to 40 * minute, // partial
            "2026-12-12" to 70 * minute, // met against its own 1h goal
            "2026-12-16" to 20 * minute, // today
        )
        val goals = mapOf("2026-12-12" to 3600_000L)
        val w = WeekStats.build("2026-12-16", read, goals, goal, goal)
        assertEquals(
            listOf(BarKind.MET, BarKind.PARTIAL, BarKind.MET, BarKind.EMPTY, BarKind.EMPTY, BarKind.EMPTY, BarKind.TODAY),
            w.days.map { it.kind },
        )
        assertEquals(2, w.goalsMet)
        assertEquals("4h 20m", WeekStats.formatTotal(w.totalMs))
        assertEquals("2026-12-10", w.best?.dayKey)
    }

    @Test
    fun negativeTotalsClampToZero() {
        val w = WeekStats.build("2026-12-16", mapOf("2026-12-15" to -5 * minute), emptyMap(), goal, goal)
        assertEquals(0L, w.days[5].readMs)
    }

    @Test
    fun formatsWeeklyTotals() {
        assertEquals("12h 04m", WeekStats.formatTotal((12 * 60 + 4) * minute + 59_000))
        assertEquals("45m", WeekStats.formatTotal(45 * minute))
    }

    @Test
    fun barsKeyIgnoresSecondsWithinTheSameMinute() {
        val a = WeekStats.build("2026-12-16", mapOf("2026-12-16" to 20 * minute + 1_000), emptyMap(), goal, goal)
        val b = WeekStats.build("2026-12-16", mapOf("2026-12-16" to 20 * minute + 50_000), emptyMap(), goal, goal)
        assertEquals(a.barsKey, b.barsKey)
    }

    @Test
    fun daysWithoutAGoalAreNeitherMetNorPartial() {
        val read = mapOf("2026-12-14" to 130 * minute, "2026-12-15" to 20 * minute, "2026-12-16" to 20 * minute)
        val w = WeekStats.build("2026-12-16", read, mapOf("2026-12-15" to 0L), goal, goal)
        assertEquals(listOf(BarKind.MET, BarKind.NO_GOAL, BarKind.TODAY), w.days.takeLast(3).map { it.kind })
        val off = WeekStats.build("2026-12-16", read, emptyMap(), 0, 0)
        assertEquals(listOf(BarKind.NO_GOAL, BarKind.NO_GOAL, BarKind.TODAY), off.days.takeLast(3).map { it.kind })
        assertEquals(0, off.goalsMet)
        assertTrue(w.barsKey != off.barsKey)
    }

    @Test
    fun withoutAGoalTheStripScalesToAtLeastAnHour() {
        assertEquals(60 * minute, WeekStats.build("2026-12-16", mapOf("2026-12-16" to 5 * minute), emptyMap(), 0, 0).scaleMs)
        assertEquals(90 * minute, WeekStats.build("2026-12-16", mapOf("2026-12-16" to 90 * minute), emptyMap(), 0, 0).scaleMs)
        assertEquals(goal, WeekStats.build("2026-12-16", mapOf("2026-12-16" to 5 * minute), emptyMap(), goal, goal).scaleMs)
    }
}
