package app.readingclock.domain

import app.readingclock.data.Session
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

class PickedTimesTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private fun at(text: String) = LocalDateTime.parse(text).atZone(zone).toInstant().toEpochMilli()
    private fun time(text: String) = LocalTime.parse(text)
    private val saturday = "2026-12-26"

    @Test fun `before the reset hour it is the next morning`() {
        fun day(t: String, reset: Int = 4) = PickedTimes.inDay(saturday, time(t), zone, reset)
        assertEquals(at("2026-12-26T21:40"), day("21:40"))
        assertEquals(at("2026-12-27T01:00"), day("01:00"))
        assertEquals(at("2026-12-26T04:00"), day("04:00"))
        assertEquals(at("2026-12-27T03:59"), day("03:59"))
        assertEquals("no reset hour", at("2026-12-26T00:30"), day("00:30", reset = 0))
        // Whatever is picked belongs to the day it was picked for.
        for (reset in 0..5) for (h in 0..23) assertEquals(saturday, DayRules.dayKey(day("%02d:30".format(h), reset), zone, reset))
    }

    @Test fun `a new start stays in the session's day`() {
        val evening = at("2026-12-26T23:50:12")
        fun start(t: String) = PickedTimes.start(evening, saturday, time(t), zone, 4)
        assertEquals(at("2026-12-26T09:00"), start("09:00"))
        assertEquals(at("2026-12-27T00:10"), start("00:10"))
        assertEquals("the same time changes nothing", evening, start("23:50"))
    }

    @Test fun `a session outside its own day stays near where it is`() {
        // Stored when the day began at midnight; now it begins at 4.
        val night = at("2026-12-26T01:00")
        assertEquals(at("2026-12-26T01:10"), PickedTimes.start(night, saturday, time("01:10"), zone, 4))
        assertEquals(at("2026-12-25T23:45"), PickedTimes.start(night, saturday, time("23:45"), zone, 4))
    }

    @Test fun `an end is after the start, also past midnight`() {
        val start = at("2026-12-26T21:40:35")
        val end = at("2026-12-26T22:10:05")
        fun end(t: String) = PickedTimes.end(start, end, time(t), zone)
        assertEquals(at("2026-12-26T22:30"), end("22:30"))
        assertEquals(at("2026-12-27T00:15"), end("00:15"))
        assertEquals("past the reset hour too", at("2026-12-27T04:20"), PickedTimes.end(at("2026-12-27T03:50"), at("2026-12-27T04:00"), time("04:20"), zone))
        assertEquals(end, end("22:10"))
        assertEquals("the start's own minute", start, end("21:40"))
        assertEquals("before the start, not a day of reading", at("2026-12-26T20:00"), end("20:00"))
        assertTrue(PickedTimes.end(at("2026-12-26T06:00"), at("2026-12-26T06:30"), time("23:00"), zone) < at("2026-12-26T06:00"))
    }

    @Test fun `a start after the end takes the end along`() {
        val hour = 3_600_000L
        assertEquals("before the end it stays", 10 * hour, PickedTimes.endFor(9 * hour, 8 * hour, 10 * hour, usual = 2 * hour))
        assertEquals(14 * hour, PickedTimes.endFor(12 * hour, 8 * hour, 10 * hour, usual = 5 * hour))
        assertEquals("the end was wrong already", 13 * hour, PickedTimes.endFor(12 * hour, 11 * hour, 10 * hour, usual = hour))
    }

    @Test fun `an earlier day opens in its evening`() {
        val hour = 3_600_000L
        val from = at("2026-12-26T04:00")
        val to = at("2026-12-27T04:00")
        val evening = at("2026-12-26T22:00")
        fun opening(sessions: List<Session>, now: Long) = Overlaps.opening(sessions, from, to, evening, now, hour / 2)
        val later = at("2026-12-28T09:00")
        fun read(start: String, end: String?) = Session(1, saturday, 1, at(start), end?.let(::at))
        assertEquals(at("2026-12-26T21:30"), opening(emptyList(), later))
        assertEquals(at("2026-12-26T20:30"), opening(listOf(read("2026-12-26T21:00", "2026-12-26T21:45")), later))
        assertEquals("only the night is free", at("2026-12-27T03:30"), opening(listOf(read("2026-12-26T04:00", "2026-12-26T22:00")), later))
        assertEquals("a clock running now is no matter", at("2026-12-26T21:30"), opening(listOf(read("2026-12-28T08:00", null)), later))
        assertEquals("today up to now", at("2026-12-26T18:30"), opening(emptyList(), at("2026-12-26T19:00")))
        assertEquals("no room at all", at("2026-12-27T03:30"), opening(listOf(read("2026-12-26T04:00", "2026-12-27T04:00")), later))
    }
}
