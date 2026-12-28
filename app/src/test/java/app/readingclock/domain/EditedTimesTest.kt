package app.readingclock.domain

import app.readingclock.data.Session
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class EditedTimesTest {
    private val india = ZoneId.of("Asia/Kolkata")

    private fun at(time: String, zone: ZoneId = india) = LocalDateTime.parse("2026-12-$time").atZone(zone).toInstant().toEpochMilli()

    private fun session(start: Long, end: Long?, resetHour: Int) =
        Session(1, DayRules.dayKey(start, india, resetHour), 1, start, end)

    /** What is stored when only a page or the book was changed. */
    private fun untouched(s: Session, zone: ZoneId, resetHour: Int, now: Long) =
        EditedTimes.of(s, s.startEpochMs, s.endEpochMs, DayRules.dayStartEpochMs(s.dayKey, zone, resetHour), now)

    @Test fun `times that were not changed stay, also after a later reset hour`() {
        val night = session(at("15T01:00"), at("15T02:00"), resetHour = 0)
        assertEquals(night.startEpochMs to night.endEpochMs, untouched(night, india, 4, at("28T12:00")))
        // One that only begins before the new start of the day.
        val early = session(at("15T03:30"), at("15T05:00"), resetHour = 0)
        assertEquals(early.startEpochMs to early.endEpochMs, untouched(early, india, 4, at("28T12:00")))
    }

    @Test fun `times stay after a flight west, also before the day has begun there`() {
        val morning = session(at("28T08:00"), at("28T09:00"), resetHour = 4)
        assertEquals(morning.startEpochMs to morning.endEpochMs, untouched(morning, ZoneId.of("Europe/London"), 4, at("28T20:00")))
        assertEquals(morning.startEpochMs to morning.endEpochMs, untouched(morning, ZoneId.of("America/New_York"), 4, at("28T10:00")))
        // Changing a time there works too: the start goes no further back than it was, and no time past now.
        val newYork = DayRules.dayStartEpochMs(morning.dayKey, ZoneId.of("America/New_York"), 4)
        val now = at("28T10:00")
        assertEquals(at("28T08:10") to at("28T09:00"), EditedTimes.of(morning, at("28T08:10"), morning.endEpochMs, newYork, now))
        assertEquals(at("28T08:00") to at("28T10:00"), EditedTimes.of(morning, at("28T07:00"), at("28T11:00"), newYork, now))
    }

    @Test fun `changed times stay inside the reading day and before now`() {
        val s = session(at("28T05:00"), at("28T06:00"), resetHour = 4)
        val dayStart = at("28T04:00")
        val now = at("28T07:00")
        assertEquals(dayStart to at("28T06:30"), EditedTimes.of(s, at("28T03:00"), at("28T06:30"), dayStart, now))
        assertEquals(at("28T05:00") to now, EditedTimes.of(s, s.startEpochMs, at("28T08:00"), dayStart, now))
        // A start picked after the end leaves no time, not a negative one.
        assertEquals(at("28T06:30") to at("28T06:30"), EditedTimes.of(s, at("28T06:30"), s.endEpochMs, dayStart, now))
    }

    @Test fun `a running session has a start only`() {
        val s = session(at("28T05:00"), null, resetHour = 4)
        assertEquals(at("28T04:30") to null, EditedTimes.of(s, at("28T04:30"), null, at("28T04:00"), at("28T07:00")))
        assertEquals(at("28T07:00") to null, EditedTimes.of(s, at("28T09:00"), null, at("28T04:00"), at("28T07:00")))
    }
}
