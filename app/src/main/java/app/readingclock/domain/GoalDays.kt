package app.readingclock.domain

import app.readingclock.data.DailyGoal
import java.time.LocalDate

/**
 * Which goal each day had, 0 for none.
 *
 * Only days with activity, or on which the goal was changed or switched, have a stored row. A day
 * without one had the goal of the latest row before it, because every change writes a row. So a
 * change never reaches back into days that nothing was read on.
 */
data class GoalDays(
    /** Every day from the first row up to today, plus any later rows. */
    val byDay: Map<String, Long>,
    /** For days before the first row, where nothing was ever recorded. */
    val before: Long,
) {
    companion object {
        /** For showing history with goals switched off: no day has one. The rows are untouched. */
        val None = GoalDays(emptyMap(), 0)

        /** [currentGoal] is the setting now in force, 0 when goals are off. */
        fun of(rows: List<DailyGoal>, todayKey: String, currentGoal: Long): GoalDays {
            val stored = rows.associate { it.dayKey to it.goalSeconds }
            val first = stored.keys.minOrNull() ?: return GoalDays(emptyMap(), currentGoal)
            val all = HashMap(stored)
            var goal = stored.getValue(first)
            var day = LocalDate.parse(first)
            val today = LocalDate.parse(todayKey)
            while (day < today) {
                val key = day.toString()
                goal = stored[key] ?: goal
                all[key] = goal
                day = day.plusDays(1)
            }
            all.getOrPut(todayKey) { currentGoal }
            return GoalDays(all, stored.getValue(first))
        }

        /**
         * The rows to write when the goal becomes [goalSeconds] (0 = switched off): today, any
         * later day already stored (the reset hour can move today back), and [shownDayKey], which
         * is an earlier day while a session runs past the reset hour. That day is still being read,
         * and it is the one on the dial, so it is not a past day yet.
         */
        fun change(rows: List<DailyGoal>, shownDayKey: String, todayKey: String, goalSeconds: Long): List<DailyGoal> =
            (setOf(shownDayKey, todayKey) + rows.map { it.dayKey }.filter { it > todayKey })
                .map { DailyGoal(it, goalSeconds) }
    }
}
