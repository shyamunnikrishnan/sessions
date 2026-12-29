package app.readingclock.domain

import app.readingclock.data.Adjustment
import app.readingclock.data.Book
import app.readingclock.data.DailyGoal
import app.readingclock.data.PastRead
import app.readingclock.data.Session
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** CSV reading and writing (RFC 4180). */
object Csv {

    /** Quotes a field when it holds a comma, quote or line break; doubles inner quotes. */
    fun escape(field: String): String =
        if (field.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) {
            "\"" + field.replace("\"", "\"\"") + "\""
        } else {
            field
        }

    fun line(fields: List<String>): String = fields.joinToString(",") { escape(it) }

    /** Parses CSV text into rows, handling quoted fields with commas, quotes and line breaks. */
    fun parse(text: String): List<List<String>> {
        val rows = ArrayList<List<String>>()
        var row = ArrayList<String>()
        val field = StringBuilder()
        var inQuotes = false
        var i = if (text.startsWith('﻿')) 1 else 0
        var sawAny = false
        while (i < text.length) {
            val c = text[i]
            sawAny = true
            if (inQuotes) {
                if (c == '"') {
                    if (i + 1 < text.length && text[i + 1] == '"') {
                        field.append('"'); i++
                    } else {
                        inQuotes = false
                    }
                } else {
                    field.append(c)
                }
            } else when (c) {
                '"' -> inQuotes = true
                ',' -> { row.add(field.toString()); field.setLength(0) }
                '\r' -> {}
                '\n' -> {
                    row.add(field.toString()); field.setLength(0)
                    rows.add(row); row = ArrayList()
                    sawAny = false
                }
                else -> field.append(c)
            }
            i++
        }
        if (sawAny || field.isNotEmpty() || row.isNotEmpty()) {
            row.add(field.toString())
            rows.add(row)
        }
        return rows
    }
}

/** The two CSV exports, plus the copy-as-text summary. */
object Export {
    private val timeFormat = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss")

    data class DayRow(val dayKey: String, val seconds: Long, val goalSeconds: Long) {
        val hasGoal: Boolean get() = goalSeconds > 0
        val met: Boolean get() = hasGoal && seconds >= goalSeconds
    }

    /** Every day with reading, adjustments or a recorded goal above 0, oldest first. */
    fun dayRows(
        sessions: List<Session>,
        adjustments: List<Adjustment>,
        goals: List<DailyGoal>,
        fallbackGoal: Long,
        nowEpochMs: Long,
    ): List<DayRow> {
        val totals = History.dayTotals(sessions, adjustments, nowEpochMs)
        val goalMap = History.goalsMap(goals)
        return (totals.keys + goalMap.filterValues { it > 0 }.keys).toSortedSet().map {
            DayRow(it, totals[it] ?: 0, History.goalFor(it, goalMap, fallbackGoal))
        }
    }

    /** `date,minutes_read,goal_minutes,goal_met`. The last two are empty on a day without a goal. */
    fun perDayCsv(rows: List<DayRow>): String = buildString {
        append("date,minutes_read,goal_minutes,goal_met\n")
        rows.forEach {
            val goal = if (it.hasGoal) listOf((it.goalSeconds / 60).toString(), it.met.toString()) else listOf("", "")
            append(Csv.line(listOf(it.dayKey, (it.seconds / 60).toString()) + goal))
            append('\n')
        }
    }

    /**
     * `date,type,start_time,end_time,duration_seconds,goal_seconds,book_title,read,from_page,to_page,adjusted_seconds,paused_seconds`, sessions and
     * adjustments in time order. A running session is left out until it is paused.
     * Adjustments have no end time; their start time is when they were made. `goal_seconds` is
     * empty on a day without a goal. `read` is 1 for the first read of the book, 2 for the second and
     * so on, and empty without a book. `to_page` is the page noted, and `from_page` is only there when the
     * session began somewhere else than where the reader was. `adjusted_seconds` is what was added to a session or taken
     * off it by hand, `paused_seconds` the short breaks in it; `duration_seconds` has both in it already.
     */
    fun perSessionCsv(
        sessions: List<Session>,
        adjustments: List<Adjustment>,
        books: List<Book>,
        past: List<PastRead>,
        goals: List<DailyGoal>,
        fallbackGoal: Long,
        zone: ZoneId,
    ): String {
        val titles = books.associate { it.id to it.title }
        val numbers = books.flatMap { b -> Reads.of(b, past).map { (b.id to it.readId) to it.number.toString() } }.toMap()
        val goalMap = History.goalsMap(goals)
        fun goal(dayKey: String) = History.goalFor(dayKey, goalMap, fallbackGoal).let { if (it > 0) it.toString() else "" }
        fun time(ms: Long) = Instant.ofEpochMilli(ms).atZone(zone).format(timeFormat)
        data class Row(val sortMs: Long, val fields: List<String>)
        val rows = ArrayList<Row>()
        sessions.filter { it.endEpochMs != null }.forEach { s ->
            rows += Row(
                s.startEpochMs,
                listOf(
                    s.dayKey, "session", time(s.startEpochMs), time(s.endEpochMs!!),
                    History.sessionSeconds(s, 0).toString(),
                    goal(s.dayKey),
                    s.bookId?.let { titles[it] }.orEmpty(),
                    s.bookId?.let { numbers[it to s.readId] }.orEmpty(),
                    s.fromPage?.toString().orEmpty(), s.endPage?.toString().orEmpty(), s.adjustedSeconds.toString(), s.pausedSeconds.toString(),
                ),
            )
        }
        adjustments.forEach { a ->
            rows += Row(
                a.createdEpochMs,
                listOf(
                    a.dayKey, "adjustment", time(a.createdEpochMs), "",
                    a.deltaSeconds.toString(),
                    goal(a.dayKey),
                    a.bookId?.let { titles[it] }.orEmpty(),
                    a.bookId?.let { numbers[it to a.readId] }.orEmpty(),
                    "", "", "", "",
                ),
            )
        }
        return buildString {
            append("date,type,start_time,end_time,duration_seconds,goal_seconds,book_title,read,from_page,to_page,adjusted_seconds,paused_seconds\n")
            rows.sortedBy { it.sortMs }.forEach { append(Csv.line(it.fields)).append('\n') }
        }
    }

    /** The per-day summary as plain text for the clipboard, newest day first. */
    fun perDayText(rows: List<DayRow>): String = buildString {
        append("Sessions · daily reading\n")
        val dateFormat = DateTimeFormatter.ofPattern("EEE, MMM d yyyy", Locale.US)
        rows.sortedByDescending { it.dayKey }.forEach {
            val date = LocalDate.parse(it.dayKey).format(dateFormat)
            append("$date — ${Durations.short(it.seconds)}")
            if (it.hasGoal) append(" of ${Durations.short(it.goalSeconds)}")
            if (it.met) append(" · goal met")
            append('\n')
        }
    }
}

/** Duration text shared by the app and the exports. */
object Durations {
    /** "0m", "45s", "27m", "1h 05m", "12h 04m". */
    fun short(seconds: Long): String {
        val s = seconds.coerceAtLeast(0)
        val h = s / 3600
        val m = (s % 3600) / 60
        return when {
            h > 0 -> "%dh %02dm".format(h, m)
            m > 0 -> "${m}m"
            s == 0L -> "0m"
            else -> "${s}s"
        }
    }

    /** Signed adjustment text: "+30s", "−1m", "+1m 30s". */
    fun signed(seconds: Long): String {
        val sign = if (seconds < 0) "−" else "+"
        val s = kotlin.math.abs(seconds)
        val m = s / 60
        val r = s % 60
        val body = when {
            m == 0L -> "${r}s"
            r == 0L -> "${m}m"
            else -> "${m}m ${r}s"
        }
        return sign + body
    }
}
