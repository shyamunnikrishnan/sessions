package app.readingclock.domain

import app.readingclock.data.Adjustment
import app.readingclock.data.Book
import app.readingclock.data.Session
import java.time.YearMonth
import kotlin.math.roundToInt

/** Reading time that got its own piece of a line. A null [book] is the rest: other books, and time without one. */
data class TimePart(val book: Book?, val seconds: Long)

/** One month: [seconds] in all, and those of each book, in the order they were first read in it. */
data class MonthTime(val month: YearMonth, val seconds: Long, val books: List<TimePart>)

/** A piece of a line, from [left] on. All sizes are in the picture's pixels. */
data class LinePiece(val book: Book?, val left: Float, val width: Float)

/** The time in a shared picture as lines and bars. Free of Android, so it can be unit-tested. */
object TimeLines {
    /** Between two pieces of a month's line. A year's lines have no gaps. */
    const val GAP = 6f

    /** The least width of a piece. */
    const val LEAST = 16f

    /** The least at either end of a line of a year, whose round ends would leave a sliver of anything less. */
    const val LEAST_END = 28f

    /** The most pieces in a line of a year. */
    private const val MOST = 4

    /** A bar for the shortest month still shows. */
    private const val LEAST_BAR = 8f

    /** From the third month with reading on, a year has enough lines to stand without covers. */
    private const val MONTHS_FOR_LINES = 3

    /**
     * What the line of a month is made of: the [finished] books in their order, then the one read most if
     * it isn't among them, then the rest. Empty when that is only one piece, which would say nothing.
     */
    fun partsOfMonth(finished: List<Book>, mostRead: Book?, books: List<BookTotal>, seconds: Long): List<TimePart> {
        val time = books.associate { it.book.id to it.seconds }
        val own = (finished + listOfNotNull(mostRead)).distinctBy { it.id }.map { TimePart(it, time[it.id] ?: 0) }.filter { it.seconds > 0 }
        val rest = seconds - own.sumOf { it.seconds }
        val parts = if (rest > 0) own + TimePart(null, rest) else own
        return if (parts.size < 2) emptyList() else parts
    }

    /** [parts] over the whole [width], by time. None is narrower than [LEAST]: the others make room for it, or, when there are too many, the least read join the rest. */
    fun ofMonth(parts: List<TimePart>, width: Float): List<LinePiece> {
        var shown = parts
        while (shown.size > 1 && shown.size * LEAST + (shown.size - 1) * GAP > width) {
            val least = shown.filter { it.book != null }.minBy { it.seconds }
            val rest = shown.filter { it.book == null }.sumOf { it.seconds } + least.seconds
            shown = shown.filter { it.book != null && it !== least } + TimePart(null, rest)
        }
        val room = width - GAP * (shown.size - 1)
        val small = HashSet<Int>()
        while (true) {
            val free = room - small.size * LEAST
            val time = shown.indices.filter { it !in small }.sumOf { shown[it].seconds }
            val widths = shown.indices.map { if (it in small) LEAST else (free * shown[it].seconds / time) }
            val more = shown.indices.filter { it !in small && widths[it] < LEAST }
            if (more.isEmpty()) {
                var left = 0f
                return shown.mapIndexed { i, p -> LinePiece(p.book, left, widths[i]).also { left += widths[i] + GAP } }
            }
            small += more
        }
    }

    /**
     * The line of a month in a year: as long as its time beside that of the [longest] month, at most
     * [width]. Up to four pieces: the books in the order they were first read, then the rest. Books that
     * would get too little to be seen join the rest, and a rest that small is left out, so that a line is
     * never longer than its time. A line too short to divide has the colour of the book read most. Empty
     * for a month without reading.
     */
    fun ofYear(month: MonthTime, longest: Long, width: Float): List<LinePiece> {
        if (month.seconds <= 0) return emptyList()
        val length = (width * month.seconds / longest).coerceIn(LEAST_END, width).roundToInt()
        val byTime = month.books.sortedByDescending { it.seconds }
        fun rest(own: List<TimePart>) = (month.seconds - own.sumOf { it.seconds }).coerceAtLeast(0)
        var count = if (byTime.size > MOST || (byTime.size == MOST && rest(byTime) > 0)) MOST - 1 else byTime.size
        while (count > 0) {
            val top = byTime.take(count)
            val own = month.books.filter { it in top }
            val rest = rest(own)
            val parts = if (length.toDouble() * rest / month.seconds >= LEAST_END) own + TimePart(null, rest) else own
            val pieces = shared(parts, length)
            if (pieces.size == 1 || pieces.indices.all { pieces[it].width >= if (it == 0 || it == pieces.lastIndex) LEAST_END else LEAST }) return pieces
            count--
        }
        // Time without a book, if that is most of it, isn't given to one.
        return listOf(LinePiece(byTime.firstOrNull()?.book?.takeIf { rest(byTime) * 2 <= month.seconds }, 0f, length.toFloat()))
    }

    /**
     * [parts] over [width], by time alone, each beginning where the last one ends. The edges are on whole
     * pixels, so that no hairline shows between two.
     */
    private fun shared(parts: List<TimePart>, width: Int): List<LinePiece> {
        val all = parts.sumOf { it.seconds }
        var before = 0L
        fun edge() = (width.toDouble() * before / all).roundToInt().toFloat()
        return parts.map { p ->
            val left = edge()
            before += p.seconds
            LinePiece(p.book, left, edge() - left)
        }
    }

    /** The heights of the bars of [months], the highest [height]; 0 for a month without reading. */
    fun bars(months: List<MonthTime>, height: Float): List<Float> {
        val best = months.maxOfOrNull { it.seconds } ?: 0
        return months.map { if (it.seconds <= 0) 0f else (height * it.seconds / best).coerceAtLeast(LEAST_BAR) }
    }

    private fun monthsRead(months: List<MonthTime>) = months.count { it.seconds > 0 }

    /** Whether a year with [finished] books has bars: with one book or one month there is nothing to compare. */
    fun hasBars(finished: Int, months: List<MonthTime>): Boolean = finished >= 2 && monthsRead(months) >= 2

    /** Whether a year can be shown without its covers. */
    fun canStandAlone(months: List<MonthTime>): Boolean = monthsRead(months) >= MONTHS_FOR_LINES

    /**
     * The months of [year] up to today, by reading day. [totals] are the seconds of each day, as everywhere
     * else, so that the months add up to the year.
     */
    fun months(year: Int, todayKey: String, totals: Map<String, Long>, books: List<Book>, sessions: List<Session>, adjustments: List<Adjustment>, nowEpochMs: Long): List<MonthTime> {
        class Entry(val dayKey: String, val ms: Long, val book: Long, val seconds: Long)
        val prefix = YearMonth.of(year, 1).toString().dropLast(2)
        val own = totals.filterKeys { it.startsWith(prefix) }
        val last = maxOf(todayKey, own.filterValues { it > 0 }.keys.maxOrNull().orEmpty()).take(7)
        val byId = books.associateBy { it.id }
        val entries = (
            sessions.filter { it.dayKey.startsWith(prefix) }.mapNotNull { s -> s.bookId?.let { Entry(s.dayKey, s.startEpochMs, it, History.sessionSeconds(s, nowEpochMs)) } } +
                adjustments.filter { it.dayKey.startsWith(prefix) }.mapNotNull { a -> a.bookId?.let { Entry(a.dayKey, a.createdEpochMs, it, a.deltaSeconds) } }
            ).sortedWith(compareBy({ it.dayKey }, { it.ms })).groupBy { it.dayKey.take(7) }
        val seconds = own.entries.groupBy { it.key.take(7) }.mapValues { (_, days) -> days.sumOf { it.value.coerceAtLeast(0) } }
        return (1..12).map { YearMonth.of(year, it) }.filter { "$it" <= last }.map { month ->
            // In the order they were first read: grouping keeps it.
            val parts = entries["$month"].orEmpty().groupBy { it.book }.mapNotNull { (id, e) -> byId[id]?.let { b -> TimePart(b, e.sumOf { it.seconds }) } }
            MonthTime(month, seconds["$month"] ?: 0, parts.filter { it.seconds > 0 })
        }
    }
}
