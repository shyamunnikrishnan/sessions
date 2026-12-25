package app.readingclock.domain

import app.readingclock.data.Adjustment
import app.readingclock.data.Book
import app.readingclock.data.BookStatus
import app.readingclock.data.Session
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZonedDateTime

class LongHistoryTest {
    private val goal = 7200L
    private val dec = YearMonth.of(2026, 12)

    private fun session(id: Long, day: String, seconds: Long, book: Long? = null) =
        Session(id, day, book, 1_000_000L, 1_000_000L + seconds * 1000)

    private fun allTime(
        sessions: List<Session>,
        adjustments: List<Adjustment> = emptyList(),
        books: List<Book> = emptyList(),
        today: String = "2026-12-24",
    ) = LongHistory.allTime(today, History.dayTotals(sessions, adjustments, 0), books, sessions, adjustments, 0)

    // Calendar

    @Test fun calendarFollowsTheWeekStart() {
        // 1 Dec 2026 is a Tuesday.
        val sunday = LongHistory.calendar(dec, DayOfWeek.SUNDAY)
        assertEquals(listOf(null, null, "2026-12-01", "2026-12-02", "2026-12-03", "2026-12-04", "2026-12-05"), sunday.first())
        val monday = LongHistory.calendar(dec, DayOfWeek.MONDAY)
        assertEquals(listOf(null, "2026-12-01"), monday.first().take(2))
        val saturday = LongHistory.calendar(dec, DayOfWeek.SATURDAY)
        assertEquals("2026-12-01", saturday.first()[3])
        listOf(sunday, monday, saturday).forEach { weeks ->
            assertTrue(weeks.all { it.size == 7 })
            assertEquals(31, weeks.flatten().count { it != null })
        }
    }

    @Test fun calendarHandlesFebruaryAndLeapYears() {
        assertEquals("2028-02-29", LongHistory.calendar(YearMonth.of(2028, 2), DayOfWeek.MONDAY).flatten().last { it != null })
        assertEquals("2027-02-28", LongHistory.calendar(YearMonth.of(2027, 2), DayOfWeek.MONDAY).flatten().last { it != null })
        // February 2027 starts on a Monday: exactly four full rows, no padding.
        val exact = LongHistory.calendar(YearMonth.of(2027, 2), DayOfWeek.MONDAY)
        assertEquals(4, exact.size)
        assertTrue(exact.flatten().none { it == null })
    }

    // Month

    @Test fun monthStopsAtTodayAndStartsAtTheFirstLoggedDay() {
        val totals = mapOf("2026-12-20" to 7200L, "2026-12-22" to 3600L)
        val m = LongHistory.month(dec, "2026-12-24", totals, emptyMap(), goal)
        assertEquals("2026-12-24", m.days.last().dayKey)
        assertEquals(24, m.days.size)
        assertEquals(5, m.countedDays)
        assertEquals(5, m.goalDays)
        assertEquals(1, m.goalsMet)
        assertEquals(2, m.daysRead)
        assertEquals(10800L / 5, m.averageSeconds)
        assertEquals(7200L, m.bestSeconds)
    }

    @Test fun pastMonthCountsEveryDayAndNoNeighbours() {
        val totals = mapOf("2026-10-31" to 100L, "2026-11-01" to 200L, "2026-11-30" to 400L, "2026-12-01" to 800L)
        val m = LongHistory.month(YearMonth.of(2026, 11), "2026-12-24", totals, emptyMap(), goal)
        assertEquals(30, m.countedDays)
        assertEquals(600L, m.totalSeconds)
    }

    @Test fun leapDayCounts() {
        val m = LongHistory.month(YearMonth.of(2028, 2), "2028-03-01", mapOf("2028-01-31" to 1L, "2028-02-29" to 60L), emptyMap(), goal)
        assertEquals(29, m.countedDays)
        assertEquals(60L, m.totalSeconds)
    }

    @Test fun emptyMonth() {
        val m = LongHistory.month(dec, "2026-12-24", emptyMap(), emptyMap(), goal)
        assertEquals(0, m.countedDays)
        assertEquals(0L, m.averageSeconds)
        assertEquals(0L, m.bestSeconds)
        assertEquals(0, LongHistory.monthsBack("2026-12-24", emptyMap()))
    }

    @Test fun nightReadingStaysInTheOldMonth() {
        val zone = ZoneId.of("Asia/Kolkata")
        fun key(hour: Int) = DayRules.dayKey(ZonedDateTime.of(2027, 1, 1, hour, 0, 0, 0, zone).toInstant().toEpochMilli(), zone, 4)
        val totals = History.dayTotals(listOf(session(1, key(1), 600), session(2, key(5), 60)), emptyList(), 0)
        assertEquals(600L, LongHistory.month(dec, key(5), totals, emptyMap(), goal).totalSeconds)
        assertEquals(60L, LongHistory.month(YearMonth.of(2027, 1), key(5), totals, emptyMap(), goal).totalSeconds)
        // At 1:00 AM on 1 January, "this month" is still December.
        assertEquals(dec, LongHistory.monthOf(key(1)))
    }

    @Test fun monthsBackCrossesYears() {
        assertEquals(13, LongHistory.monthsBack("2026-12-01", mapOf("2025-11-30" to 5L, "2026-12-01" to 5L)))
    }

    @Test fun noGoalDaysAreNotCountedAsGoalDays() {
        val totals = mapOf("2026-12-22" to 7200L, "2026-12-23" to 9000L)
        val m = LongHistory.month(dec, "2026-12-24", totals, mapOf("2026-12-23" to 0L), goal)
        assertEquals(2, m.goalDays) // the 22nd and today
        assertEquals(1, m.goalsMet)
        assertEquals(0, LongHistory.month(dec, "2026-12-24", totals, emptyMap(), 0).goalDays)
    }

    // Shading

    @Test fun shadesFollowTheGoalOrTheLongestNoGoalDay() {
        val s = LongHistory.shades(
            listOf(
                DayStat("a", 0, goal), DayStat("b", 3600, goal), DayStat("c", 9000, goal), DayStat("d", 1, goal),
                DayStat("e", 0, 0), DayStat("f", 5000, 0), DayStat("g", 10000, 0),
            ),
        )
        assertEquals(0f, s["a"])
        assertEquals(0.5f, s["b"])
        assertEquals(1f, s["c"])
        assertTrue(s["d"]!! > 0.1f)
        assertEquals(0f, s["e"])
        assertEquals(0.5f, s["f"])
        assertEquals(1f, s["g"])
    }

    @Test fun aShortNoGoalDayAloneIsNotFullyShaded() {
        assertEquals(0.5f, LongHistory.shades(listOf(DayStat("a", 1800, 0)))["a"])
    }

    // All time

    @Test fun allTimeAddsEverythingUp() {
        val finished = Book(id = 1, title = "A", spineColor = "#A94F35", status = BookStatus.FINISHED, createdEpochMs = 1)
        val archived = Book(id = 2, title = "B", spineColor = "#A94F35", status = BookStatus.ARCHIVED, createdEpochMs = 2)
        val unread = Book(id = 3, title = "C", spineColor = "#A94F35", createdEpochMs = 3)
        val a = allTime(
            listOf(session(1, "2025-11-30", 600, 1), session(2, "2026-01-01", 1200, 2), session(3, "2026-12-24", 300)),
            listOf(
                Adjustment(1, "2026-12-24", null, 60, 0),
                // Taken back to nothing: not a day read.
                Adjustment(2, "2026-12-23", null, -30, 0),
            ),
            listOf(finished, archived, unread),
        )
        assertEquals(2160L, a.totalSeconds)
        assertEquals(3, a.daysRead)
        assertEquals(720L, a.averageSeconds)
        assertEquals("2026-01-01", a.bestDayKey)
        assertEquals(1200L, a.bestSeconds)
        assertEquals(listOf(2L, 1L), a.books.map { it.book.id })
        assertEquals(330L, a.unassignedSeconds)
        assertEquals(1, a.unassignedDays)
        assertEquals(14, a.months.size) // Nov 2025 to Dec 2026, gaps included
        assertEquals(MonthTotal(YearMonth.of(2025, 11), 600), a.months.first())
        assertEquals(MonthTotal(YearMonth.of(2025, 12), 0), a.months[1])
        assertEquals(360L, a.months.last().seconds)
    }

    @Test fun allTimeEmpty() {
        val a = allTime(emptyList())
        assertEquals(0L, a.totalSeconds)
        assertEquals(0L, a.averageSeconds)
        assertNull(a.bestDayKey)
        assertTrue(a.months.isEmpty())
    }

    @Test fun bestDayTieGoesToTheLatest() {
        assertEquals("2026-12-02", allTime(listOf(session(1, "2026-12-02", 60), session(2, "2026-12-01", 60))).bestDayKey)
    }
}
