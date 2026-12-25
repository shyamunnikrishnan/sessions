package app.readingclock.domain

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class DayRulesTest {

    private val ist = ZoneId.of("Asia/Kolkata")

    private fun at(text: String) = LocalDateTime.parse(text).atZone(ist).toInstant().toEpochMilli()

    @Test
    fun beforeResetHourCountsForPreviousDay() {
        assertEquals("2026-12-14", DayRules.dayKey(at("2026-12-15T01:30:00"), ist, 4))
        assertEquals("2026-12-14", DayRules.dayKey(at("2026-12-15T03:59:59"), ist, 4))
    }

    @Test
    fun atAndAfterResetHourCountsForSameDay() {
        assertEquals("2026-12-15", DayRules.dayKey(at("2026-12-15T04:00:00"), ist, 4))
        assertEquals("2026-12-15", DayRules.dayKey(at("2026-12-15T23:59:59"), ist, 4))
    }

    @Test
    fun midnightResetIsTheCalendarDay() {
        assertEquals("2026-12-15", DayRules.dayKey(at("2026-12-15T00:00:00"), ist, 0))
        assertEquals("2026-12-14", DayRules.dayKey(at("2026-12-14T23:59:59"), ist, 0))
    }

    @Test
    fun dayStartIsTheResetHour() {
        assertEquals(at("2026-12-15T04:00:00"), DayRules.dayStartEpochMs("2026-12-15", ist, 4))
    }

    @Test
    fun positiveAdjustmentIsKept() {
        assertEquals(30, DayRules.clampAdjustment(0, 30))
    }

    @Test
    fun negativeAdjustmentNeverTakesTheDayBelowZero() {
        assertEquals(-30, DayRules.clampAdjustment(100, -30))
        assertEquals(-10, DayRules.clampAdjustment(10, -30))
        assertEquals(0, DayRules.clampAdjustment(0, -30))
        assertEquals(0, DayRules.clampAdjustment(-5, -30))
    }
}
