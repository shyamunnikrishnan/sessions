package app.readingclock.domain

import app.readingclock.data.Adjustment
import app.readingclock.data.Book
import app.readingclock.data.BookStatus
import app.readingclock.data.DailyGoal
import app.readingclock.data.Session
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HistoryTest {
    private val goal = 7200L

    private fun session(id: Long, day: String, seconds: Long, book: Long? = null, startMs: Long = 1_000_000L) =
        Session(id, day, book, startMs, startMs + seconds * 1000)

    @Test fun dayTotalsAddAdjustmentsAndNeverGoNegative() {
        val totals = History.dayTotals(
            listOf(session(1, "2026-12-15", 600), session(2, "2026-12-15", 60)),
            listOf(Adjustment(1, "2026-12-15", null, 30, 0), Adjustment(2, "2026-12-14", null, -90, 0)),
            nowEpochMs = 0,
        )
        assertEquals(690L, totals["2026-12-15"])
        assertEquals(0L, totals["2026-12-14"])
    }

    @Test fun runningSessionCountsToNow() {
        val running = Session(1, "2026-12-15", null, 10_000, null)
        assertEquals(50L, History.sessionSeconds(running, 60_000))
    }

    @Test fun weekEndsTodayAndSummarises() {
        val totals = mapOf("2026-12-10" to 7200L, "2026-12-15" to 8640L, "2026-12-16" to 3600L, "2026-12-01" to 9999L)
        val goals = mapOf("2026-12-15" to 7200L, "2026-12-16" to 7200L)
        val week = History.week("2026-12-16", totals, goals, goal)
        assertEquals(listOf("2026-12-10", "2026-12-11", "2026-12-12", "2026-12-13", "2026-12-14", "2026-12-15", "2026-12-16"), week.days.map { it.dayKey })
        assertEquals(2, week.goalsMet)
        assertEquals(7200L + 8640 + 3600, week.totalSeconds)
        assertEquals((7200L + 8640 + 3600) / 7, week.averageSeconds)
        assertEquals(8640L, week.bestSeconds)
    }

    @Test fun pastDaysUseTheirOwnGoal() {
        // A day recorded with a 1h goal stays met after the goal goes up to 2h.
        val week = History.week("2026-12-16", mapOf("2026-12-14" to 3600L), mapOf("2026-12-14" to 3600L), fallbackGoal = 7200)
        assertTrue(week.days.first { it.dayKey == "2026-12-14" }.met)
    }

    @Test fun streakIgnoresAnUnfinishedToday() {
        val totals = mapOf("2026-12-13" to goal, "2026-12-14" to goal, "2026-12-15" to goal, "2026-12-16" to 100L, "2026-12-11" to goal)
        val c = History.consistency("2026-12-16", totals, emptyMap(), goal)
        assertEquals(3, c.currentStreak)
        assertEquals(4, c.metDays)
        assertEquals(14, c.windowDays)

        val metToday = History.consistency("2026-12-16", totals + ("2026-12-16" to goal), emptyMap(), goal)
        assertEquals(4, metToday.currentStreak)
    }

    @Test fun zeroGoalDayWithNoReadingIsNotMet() {
        assertEquals(0, History.consistency("2026-12-16", emptyMap(), emptyMap(), 0).currentStreak)
    }

    @Test fun noGoalDaysNeitherBreakNorAddToTheStreak() {
        val totals = mapOf("2026-12-12" to goal, "2026-12-13" to goal, "2026-12-14" to 9 * goal, "2026-12-15" to goal)
        val goals = mapOf("2026-12-14" to 0L)
        val c = History.consistency("2026-12-16", totals, goals, goal)
        assertEquals(3, c.currentStreak)
        assertEquals(3, c.metDays)
        assertEquals(13, c.goalDays)
        assertEquals(14, c.windowDays)
    }

    @Test fun aNoGoalTodayIsNeutral() {
        val c = History.consistency("2026-12-16", mapOf("2026-12-15" to goal, "2026-12-16" to 60L), mapOf("2026-12-16" to 0L), goal)
        assertEquals(1, c.currentStreak)
        assertEquals(13, c.goalDays)
    }

    @Test fun aMissedGoalStillEndsTheStreakBehindNoGoalDays() {
        val totals = mapOf("2026-12-12" to goal, "2026-12-13" to 60L, "2026-12-14" to 60L, "2026-12-15" to goal)
        assertEquals(1, History.consistency("2026-12-16", totals, mapOf("2026-12-14" to 0L), goal).currentStreak)
    }

    @Test fun goalsOffFallsBackToNoGoalAndEnds() {
        // Unlogged days take the fallback, 0 here; the stored goals still count.
        val goals = mapOf("2026-12-01" to goal, "2026-12-15" to goal)
        val c = History.consistency("2026-12-16", mapOf("2026-12-01" to goal, "2026-12-15" to goal), goals, 0)
        assertEquals(2, c.currentStreak)
        assertEquals(1, c.goalDays)
    }

    @Test fun weekCountsOnlyGoalDays() {
        val totals = mapOf("2026-12-15" to goal, "2026-12-16" to goal)
        val week = History.week("2026-12-16", totals, mapOf("2026-12-16" to 0L), goal)
        assertEquals(1, week.goalsMet)
        assertEquals(6, week.goalDays)
        assertEquals(2, week.daysRead)
        assertEquals(goal, History.goalLine(week.days, goal))
        assertEquals(0, History.goalLine(History.week("2026-12-16", totals, emptyMap(), 0).days, 0))
        // Goals off now, but this week still had one.
        assertEquals(3600L, History.goalLine(History.week("2026-12-16", totals, mapOf("2026-12-15" to 3600L), 0).days, 0))
    }

    @Test fun bookTotalsKeepFinishedBooks() {
        val a = Book(id = 1, title = "A", spineColor = "#A94F35", status = BookStatus.FINISHED, createdEpochMs = 1)
        val b = Book(id = 2, title = "B", spineColor = "#3E5B6B", createdEpochMs = 2)
        val c = Book(id = 3, title = "C", spineColor = "#3E5B6B", createdEpochMs = 3)
        val totals = History.bookTotals(
            listOf(a, b, c),
            listOf(session(1, "2026-12-14", 600, 1), session(2, "2026-12-15", 1200, 1), session(3, "2026-12-15", 300, 2), session(4, "2026-12-15", 999)),
            listOf(Adjustment(1, "2026-12-15", 2, 30, 0)),
            nowEpochMs = 0,
        )
        assertEquals(listOf(1L, 2L, 3L), totals.map { it.book.id })
        assertEquals(1800L, totals[0].seconds)
        assertEquals(2, totals[0].activeDays)
        assertEquals(330L, totals[1].seconds)
        assertEquals(0L, totals[2].seconds)
    }

    @Test fun goalsMap() {
        assertEquals(mapOf("2026-12-15" to 60L), History.goalsMap(listOf(DailyGoal("2026-12-15", 60))))
    }
}
