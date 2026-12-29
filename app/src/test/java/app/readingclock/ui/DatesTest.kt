package app.readingclock.ui

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class DatesTest {
    @Test fun finishDays() {
        val today = java.time.LocalDate.parse("2026-12-26")
        assertEquals("Today", formatFinishDay(today, today))
        assertEquals("Tomorrow", formatFinishDay(today.plusDays(1), today))
        assertEquals("February 3", formatFinishDay(java.time.LocalDate.parse("2027-02-03"), today))
        assertEquals("August 3, 2027", formatFinishDay(java.time.LocalDate.parse("2027-08-03"), today))
    }

    private val zone = ZoneId.of("Asia/Kolkata")
    private fun at(text: String) = LocalDateTime.parse(text).atZone(zone).toInstant().toEpochMilli()
    private val morning = at("2026-12-25T07:45")

    @Test
    fun aTimeFollowsThePhonesClock() {
        assertEquals("07:45", formatTime(morning, true, zone))
        assertEquals("7:45 AM", formatTime(morning, false, zone))
        assertEquals("00:05", formatTime(at("2026-12-25T00:05"), true, zone))
        assertEquals("12:05 AM", formatTime(at("2026-12-25T00:05"), false, zone))
        assertEquals("12:05 PM", formatTime(at("2026-12-25T12:05"), false, zone))
    }

    @Test
    fun aRangeSaysAmOrPmOnceWhenItIsTheSame() {
        assertEquals("07:45 – 08:10", formatTimeRange(morning, at("2026-12-25T08:10"), true, zone))
        assertEquals("7:45 – 8:10 AM", formatTimeRange(morning, at("2026-12-25T08:10"), false, zone))
        assertEquals("11:45 AM – 12:10 PM", formatTimeRange(at("2026-12-25T11:45"), at("2026-12-25T12:10"), false, zone))
        assertEquals("11:45 PM – 12:10 AM", formatTimeRange(at("2026-12-25T23:45"), at("2026-12-26T00:10"), false, zone))
        assertEquals("11:45 PM – 11:50 PM", formatTimeRange(at("2026-12-25T23:45"), at("2026-12-26T23:50"), false, zone))
        assertEquals("7:45 AM – now", formatTimeRange(morning, null, false, zone))
    }

    @Test
    fun someOfTheDays() {
        assertEquals("5 of 7 days", ofDays(5, 7))
        assertEquals("0 of 1 day", ofDays(0, 1))
        assertEquals("1,012 of 1,340 days", ofDays(1012, 1340))
    }

    @Test
    fun hoursFollowThePhonesClock() {
        assertEquals("4:00 AM", formatHour(4, false))
        assertEquals("12:00 AM", formatHour(0, false))
        assertEquals("04:00", formatHour(4, true))
        assertEquals("00:00", formatHour(0, true))
        assertEquals("9 PM", formatHourShort(21, false))
        assertEquals("21:00", formatHourShort(21, true))
        assertEquals("9 to 10 PM", formatHourSpan(21, false))
        assertEquals("11 AM to 12 PM", formatHourSpan(11, false))
        assertEquals("11 PM to 12 AM", formatHourSpan(23, false))
        assertEquals("12 to 1 AM", formatHourSpan(0, false))
        assertEquals("23:00 to 00:00", formatHourSpan(23, true))
    }
}
