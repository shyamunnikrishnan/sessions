package app.readingclock.domain

import app.readingclock.data.Adjustment
import app.readingclock.data.Book
import app.readingclock.data.DailyGoal
import app.readingclock.data.Session
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset

class CsvTest {
    private val zone: ZoneId = ZoneOffset.UTC
    private fun ms(y: Int, mo: Int, d: Int, h: Int, mi: Int) =
        LocalDateTime.of(y, mo, d, h, mi).toInstant(ZoneOffset.UTC).toEpochMilli()

    @Test fun escapesOnlyWhenNeeded() {
        assertEquals("plain", Csv.escape("plain"))
        assertEquals("\"Sapiens, a brief history\"", Csv.escape("Sapiens, a brief history"))
        assertEquals("\"The \"\"Real\"\" one\"", Csv.escape("The \"Real\" one"))
        assertEquals("\"two\nlines\"", Csv.escape("two\nlines"))
    }

    @Test fun parseHandlesQuotesCommasAndLineBreaks() {
        val rows = Csv.parse("a,b,c\r\n\"x, y\",\"he said \"\"hi\"\"\",\"multi\nline\"\n1,,3")
        assertEquals(listOf("a", "b", "c"), rows[0])
        assertEquals(listOf("x, y", "he said \"hi\"", "multi\nline"), rows[1])
        assertEquals(listOf("1", "", "3"), rows[2])
        assertEquals(3, rows.size)
    }

    @Test fun parseRoundTripsWrittenLines() {
        val fields = listOf("2026-12-15", "Gödel, Escher, Bach", "say \"hi\"", "")
        assertEquals(listOf(fields), Csv.parse(Csv.line(fields) + "\n"))
    }

    @Test fun perDayCsv() {
        val sessions = listOf(
            Session(1, "2026-12-14", null, ms(2026, 12, 14, 7, 0), ms(2026, 12, 14, 9, 0)),
            Session(2, "2026-12-15", null, ms(2026, 12, 15, 7, 0), ms(2026, 12, 15, 7, 45)),
        )
        val adjustments = listOf(Adjustment(1, "2026-12-15", null, 30, ms(2026, 12, 15, 8, 0)))
        val goals = listOf(DailyGoal("2026-12-14", 7200), DailyGoal("2026-12-15", 5400), DailyGoal("2026-12-16", 5400))
        val rows = Export.dayRows(sessions, adjustments, goals, 7200, ms(2026, 12, 16, 12, 0))
        assertEquals(
            "date,minutes_read,goal_minutes,goal_met\n" +
                "2026-12-14,120,120,true\n" +
                "2026-12-15,45,90,false\n" +
                "2026-12-16,0,90,false\n",
            Export.perDayCsv(rows),
        )
    }

    @Test fun perSessionCsvQuotesTitlesAndListsAdjustments() {
        val book = Book(id = 7, title = "Sapiens, a brief history", spineColor = "#A94F35", createdEpochMs = 0)
        val sessions = listOf(
            Session(1, "2026-12-15", 7, ms(2026, 12, 15, 7, 45), ms(2026, 12, 15, 8, 12), 150, fromPage = 120),
            Session(2, "2026-12-15", null, ms(2026, 12, 15, 9, 0), null), // running: left out
        )
        val adjustments = listOf(Adjustment(1, "2026-12-15", 7, -30, ms(2026, 12, 15, 8, 20)))
        val csv = Export.perSessionCsv(sessions, adjustments, listOf(book), emptyList(), listOf(DailyGoal("2026-12-15", 7200)), 3600, zone)
        assertEquals(
            "date,type,start_time,end_time,duration_seconds,goal_seconds,book_title,read,from_page,to_page,adjusted_seconds,paused_seconds\n" +
                "2026-12-15,session,2026-12-15T07:45:00,2026-12-15T08:12:00,1620,7200,\"Sapiens, a brief history\",1,120,150,0,0\n" +
                "2026-12-15,adjustment,2026-12-15T08:20:00,,-30,7200,\"Sapiens, a brief history\",1,,,,\n",
            csv,
        )
    }

    @Test fun perDayTextNewestFirst() {
        val text = Export.perDayText(
            listOf(Export.DayRow("2026-12-14", 7200, 7200), Export.DayRow("2026-12-15", 2700, 7200)),
        )
        assertEquals(
            "Sessions · daily reading\n" +
                "Tue, Dec 15 2026 — 45m of 2h 00m\n" +
                "Mon, Dec 14 2026 — 2h 00m of 2h 00m · goal met\n",
            text,
        )
    }

    @Test fun durations() {
        assertEquals("0m", Durations.short(0))
        assertEquals("45s", Durations.short(45))
        assertEquals("27m", Durations.short(27 * 60 + 5))
        assertEquals("1h 05m", Durations.short(3900))
        assertEquals("12h 04m", Durations.short(12 * 3600 + 240))
        assertEquals("+30s", Durations.signed(30))
        assertEquals("−1m", Durations.signed(-60))
        assertEquals("+1m 30s", Durations.signed(90))
    }

    @Test fun theLengthOfASessionIsWithoutBreaksAndWithWhatWasTakenOff() {
        val s = Session(1, "2026-12-15", null, ms(2026, 12, 15, 7, 0), ms(2026, 12, 15, 7, 45), adjustedSeconds = -30, pausedSeconds = 120)
        val line = Export.perSessionCsv(listOf(s), emptyList(), emptyList(), emptyList(), emptyList(), 0, zone).lines()[1]
        assertEquals("2026-12-15,session,2026-12-15T07:00:00,2026-12-15T07:45:00,2550,,,,,,-30,120", line)
        assertEquals(2550L, Export.dayRows(listOf(s), emptyList(), emptyList(), 0, ms(2026, 12, 16, 12, 0)).single().seconds)
    }

    @Test fun aDayWithoutAGoalLeavesGoalCellsEmpty() {
        val sessions = listOf(Session(1, "2026-12-15", null, ms(2026, 12, 15, 7, 0), ms(2026, 12, 15, 7, 45)))
        // The 16th only has the row written when goals were switched off: nothing to report.
        val goals = listOf(DailyGoal("2026-12-15", 0), DailyGoal("2026-12-16", 0))
        val rows = Export.dayRows(sessions, emptyList(), goals, 7200, ms(2026, 12, 16, 12, 0))
        assertEquals("date,minutes_read,goal_minutes,goal_met\n2026-12-15,45,,\n", Export.perDayCsv(rows))
        assertEquals("Sessions · daily reading\nTue, Dec 15 2026 — 45m\n", Export.perDayText(rows))
        assertEquals(
            "date,type,start_time,end_time,duration_seconds,goal_seconds,book_title,read,from_page,to_page,adjusted_seconds,paused_seconds\n" +
                "2026-12-15,session,2026-12-15T07:00:00,2026-12-15T07:45:00,2700,,,,,,0,0\n",
            Export.perSessionCsv(sessions, emptyList(), emptyList(), emptyList(), goals, 7200, zone),
        )
    }
}
