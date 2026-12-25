package app.readingclock.domain

import app.readingclock.data.DailyGoal
import org.junit.Assert.assertEquals
import org.junit.Test

class GoalDaysTest {
    private val goal = 7200L

    /** `daily_goals`, written the way TimerRepository writes it. */
    private class Store(var setting: Long) {
        val rows = sortedMapOf<String, Long>()
        fun read(day: String) = rows.putIfAbsent(day, setting)
        fun change(today: String, goal: Long, shown: String = today) {
            GoalDays.change(list(), shown, today, goal).forEach { rows[it.dayKey] = it.goalSeconds }
            setting = goal
        }
        fun list() = rows.map { DailyGoal(it.key, it.value) }
        fun on(today: String) = GoalDays.of(list(), today, setting)
    }

    private fun consistency(s: Store, today: String, totals: Map<String, Long>) =
        s.on(today).let { History.consistency(today, totals, it.byDay, it.before) }

    @Test fun twoWeeksWithoutGoalsDoNotBreakTheStreak() {
        val s = Store(goal)
        s.read("2026-12-01"); s.read("2026-12-02")
        val totals = mapOf("2026-12-01" to goal, "2026-12-02" to goal)
        s.change("2026-12-03", 0)
        // Nothing read, so nothing stored, until goals come back.
        s.change("2026-12-17", goal)
        val c = consistency(s, "2026-12-17", totals)
        assertEquals(2, c.currentStreak)
        assertEquals(1, c.goalDays)
        assertEquals(0L, s.on("2026-12-17").byDay["2026-12-10"])
        assertEquals(goal, s.on("2026-12-17").byDay["2026-12-17"])
    }

    @Test fun switchingGoalsOffKeepsMissedDaysMissed() {
        val s = Store(goal)
        s.read("2026-12-01"); s.read("2026-12-05")
        val totals = mapOf("2026-12-01" to goal, "2026-12-05" to goal)
        assertEquals(1, consistency(s, "2026-12-06", totals).currentStreak)
        s.change("2026-12-06", 0)
        // The 2nd to 4th had a goal and were missed: still so, both while off and after.
        assertEquals(1, consistency(s, "2026-12-06", totals).currentStreak)
        assertEquals(goal, s.on("2026-12-06").byDay["2026-12-03"])
        s.change("2026-12-08", goal)
        assertEquals(1, consistency(s, "2026-12-08", totals).currentStreak)
    }

    @Test fun aNewAmountLeavesUnreadDaysAsTheyWere() {
        val s = Store(goal)
        s.read("2026-12-01")
        val before = s.on("2026-12-04")
        s.change("2026-12-05", 3600)
        val after = s.on("2026-12-05")
        listOf("2026-11-30", "2026-12-01", "2026-12-02", "2026-12-04").forEach {
            assertEquals(it, before.byDay[it] ?: before.before, after.byDay[it] ?: after.before)
        }
        assertEquals(3600L, after.byDay["2026-12-05"])
        // Later days follow the new amount without a row of their own.
        assertEquals(3600L, s.on("2026-12-09").byDay["2026-12-08"])
    }

    @Test fun flippingOffAndOnTheSameDayChangesNothing() {
        val s = Store(goal)
        s.read("2026-12-01"); s.read("2026-12-04")
        val before = s.on("2026-12-04")
        s.change("2026-12-04", 0)
        s.change("2026-12-04", goal)
        assertEquals(before, s.on("2026-12-04"))
    }

    @Test fun changeCoversTheDayStillBeingReadAndLaterRowsOnly() {
        val rows = listOf(DailyGoal("2026-12-01", goal), DailyGoal("2026-12-04", goal))
        // Reading past the reset hour: the dial still shows the 2nd.
        assertEquals(
            setOf(DailyGoal("2026-12-02", 0), DailyGoal("2026-12-03", 0), DailyGoal("2026-12-04", 0)),
            GoalDays.change(rows, "2026-12-02", "2026-12-03", 0).toSet(),
        )
    }

    @Test fun nothingRecordedYetUsesTheSetting() {
        assertEquals(GoalDays(emptyMap(), goal), GoalDays.of(emptyList(), "2026-12-01", goal))
    }
}
