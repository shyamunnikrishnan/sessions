package app.readingclock.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class ProjectionTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val today = "2026-12-26"
    private fun at(hour: Int, minute: Int = 0) = LocalDateTime.of(2026, 12, 26, hour, minute).atZone(zone).toInstant().toEpochMilli()
    private fun day(ago: Int) = LocalDate.parse(today).minusDays(ago.toLong()).toString()
    private val evenings = List(24) { if (it == 21) 3600L else 0L }

    private fun finish(seconds: Long, daily: DailyTime, hours: List<Long> = emptyList(), now: Long = at(10), readToday: Boolean = false) =
        Projection.finish(seconds, daily, hours, readToday, now, zone, 4)

    // Time a day

    @Test fun `averaged over four weeks or seven days`() {
        val totals = (0..60).associate { day(it) to if (it < 7) 7200L else 3600L }
        assertEquals((7 * 7200 + 21 * 3600) / 28.0, DailyTime.recent(totals, today, TimeSpan.FOUR_WEEKS)!!.seconds, 1e-6)
        assertEquals(7200.0, DailyTime.recent(totals, today, TimeSpan.SEVEN_DAYS)!!.seconds, 1e-6)
        assertEquals(14 * 3600L, DailyTime.recent(totals, today, TimeSpan.SEVEN_DAYS)!!.weekSeconds)
    }

    @Test fun `days before the book was begun don't count`() {
        val totals = mapOf(day(9) to 3600L, day(4) to 7200L, day(0) to 1800L)
        val d = DailyTime.recent(totals, today, TimeSpan.FOUR_WEEKS)!!
        assertEquals(12_600 / 10.0, d.seconds, 1e-6)
        // A day logged as nothing is not the beginning either.
        assertEquals(d, DailyTime.recent(totals + (day(20) to 0L), today, TimeSpan.FOUR_WEEKS))
    }

    @Test fun `today counts once something was read on it`() {
        assertEquals(3600.0, DailyTime.recent(mapOf(day(1) to 3600L), today, TimeSpan.FOUR_WEEKS)!!.seconds, 1e-6)
        assertEquals(1830.0, DailyTime.recent(mapOf(day(1) to 3600L, day(0) to 60L), today, TimeSpan.FOUR_WEEKS)!!.seconds, 1e-6)
        assertEquals(3600.0, DailyTime.recent(mapOf(day(0) to 3600L), today, TimeSpan.FOUR_WEEKS)!!.seconds, 1e-6)
    }

    @Test fun `nothing recent is no average`() {
        assertNull(DailyTime.recent(emptyMap(), today, TimeSpan.FOUR_WEEKS))
        assertNull(DailyTime.recent(mapOf(day(0) to 0L), today, TimeSpan.FOUR_WEEKS))
        assertNull(DailyTime.recent(mapOf(day(40) to 3600L), today, TimeSpan.FOUR_WEEKS))
        assertNull(DailyTime.recent(mapOf(day(10) to 3600L), today, TimeSpan.SEVEN_DAYS))
        assertNotNull(DailyTime.recent(mapOf(day(10) to 3600L), today, TimeSpan.FOUR_WEEKS))
    }

    // The date

    @Test fun `days are the time left over the time a day`() {
        assertEquals(LocalDate.parse("2027-01-05"), finish(10 * 3600 + 60, DailyTime(3600.0))!!.day)
        assertEquals(LocalDate.parse(today), finish(1800, DailyTime(3600.0))!!.day)
    }

    @Test fun `what is usually read later today still counts`() {
        // An hour each evening: at ten in the morning all of it is to come, at eleven at night none.
        assertEquals(LocalDate.parse(today), finish(3600, DailyTime(3600.0), evenings, at(10))!!.day)
        assertEquals(LocalDate.parse("2026-12-27"), finish(3600, DailyTime(3600.0), evenings, at(23))!!.day)
        // After midnight it is still the same reading day.
        val late = LocalDateTime.of(2026, 12, 27, 1, 0).atZone(zone).toInstant().toEpochMilli()
        assertEquals(LocalDate.parse("2026-12-27"), finish(3600, DailyTime(3600.0), evenings, late)!!.day)
    }

    @Test fun `without a habit, today is over once something was read`() {
        assertEquals(LocalDate.parse(today), finish(3600, DailyTime(3600.0))!!.day)
        assertEquals(LocalDate.parse("2026-12-27"), finish(3600, DailyTime(3600.0), readToday = true)!!.day)
    }

    @Test fun `no date years away, and none without reading`() {
        assertNull(finish(366 * 3600, DailyTime(3600.0)))
        assertNotNull(finish(365 * 3600, DailyTime(3600.0)))
        assertNull(finish(Long.MAX_VALUE, DailyTime(0.001)))
        assertNull(finish(3600, DailyTime(0.0)))
    }

    // Finish by a date

    @Test fun `the time left is shared out over the days up to the date`() {
        val t = LocalDate.parse(today)
        assertEquals(3600L, Projection.secondsADay(10 * 3600, t.plusDays(9), t))
        // Today alone is one day, even when it is more than a day has.
        assertEquals(10 * 3600L, Projection.secondsADay(10 * 3600, t, t))
        assertEquals(35 * 3600L, Projection.secondsADay(35 * 3600, t, t))
        // Up to the next 5 minutes, so that it is enough.
        assertEquals(3900L, Projection.secondsADay(10 * 3600 + 1, t.plusDays(9), t))
        assertEquals(300L, Projection.secondsADay(60, t.plusDays(300), t))
        assertNull(Projection.secondsADay(3600, t.minusDays(1), t))
    }
}
