package app.readingclock.domain

import app.readingclock.data.Book
import app.readingclock.data.BookStatus
import app.readingclock.data.PastRead
import app.readingclock.data.Session

/**
 * How far into a book the reader is: the furthest page reached. [totalPages] is the last page of the read ([EndPage]), and null when it is unknown, or when the page
 * noted is past it, so the two never contradict each other. [secondsLeft] is null without enough
 * noted reading to judge the pace.
 */
data class PageProgress(val currentPage: Int, val totalPages: Int?, val secondsLeft: Long?) {
    /** The same, without the estimate until the book has been read for [minSeconds] in all. */
    fun shownAfter(readSeconds: Long, minSeconds: Long): PageProgress =
        if (readSeconds >= minSeconds) this else copy(secondsLeft = null)

    /** "Page 120 of 320", or "Page 120" */
    val pageText: String get() = "Page $currentPage" + if (totalPages != null) " of $totalPages" else ""

    /** "about 3h left" */
    val timeLeftText: String? get() = secondsLeft?.let { "about ${Pages.roughly(it)} left" }

    /** "Page 120 of 320 · about 3h left", leaving out what isn't known. */
    val text: String get() = listOfNotNull(pageText, timeLeftText).joinToString(" · ")
}

/**
 * Pages an hour through a book: one figure for every [every] pages, from page [from] to page [to]. A
 * null in [perHour] stands for pages whose pace isn't known; the first and the last are never null.
 * Skipped pages are no part of it: [from], [to] and [middles] are places without them
 * ([PagesToRead.place]), and [firstPage] and [lastPage] what is printed in the book.
 */
data class PaceCourse(val every: Int, val from: Int, val to: Int, val perHour: List<Double?>, val firstPage: Int = from, val lastPage: Int = to) {
    /** The place in the middle of each part. The last part may end before it is full. */
    val middles: List<Double> get() = perHour.indices.map { (from + it * every + minOf(from + (it + 1) * every, to)) / 2.0 }

    /** The same in words a minute, for a book with [wordsAPage] on average. */
    fun wordsPerMinute(wordsAPage: Double): List<Double?> = perHour.map { it?.let { pages -> pages * wordsAPage / 60 } }
}

/**
 * Page arithmetic, kept free of Android so it can be unit-tested.
 *
 * A page is known where a session was stopped with a note, and at the book's start page, which is
 * the page before its first session: the first page, unless the user says otherwise. Pace is the pages gained between known pages, over the time
 * of the sessions between them; sessions stopped without a note count towards the next noted page
 * ([PageTrail]). A figure about the reader counts everything read, also what was read twice; a figure
 * about a book counts each page once.
 *
 * Everything here is about one read of a book, the latest unless a read id is given.
 */
object Pages {
    /** The least noted reading that gives an estimate; below this a pace is mostly chance. */
    const val MIN_PAGES = 10
    const val MIN_SECONDS = 20 * 60L
    const val MAX_GUESSED_PER_HOUR = 150

    /** Whether to ask for the total and the current page: only once the time left would otherwise be due. */
    fun needsPages(book: Book, sessions: List<Session>, readSeconds: Long, minSeconds: Long): Boolean =
        readSeconds >= minSeconds && (EndPage.of(book, page = null) == null || needsCurrentPage(book, sessions))

    /**
     * Whether no page has been noted since [book] was first timed. Its start page is from before
     * that, so it only counts while there is no finished session to note a page on.
     */
    fun needsCurrentPage(book: Book, sessions: List<Session>): Boolean {
        val closed = sessions.filter { it.isOf(book.id, null) && it.endEpochMs != null }
        return if (closed.isEmpty()) book.startPage == null else closed.none { it.endPage != null }
    }

    /** From one known page to the next, over the time of the sessions between them. Both are places without the skipped pages ([PagesToRead.place]). */
    private class Stretch(val from: Int, val to: Int, val ms: Long) {
        val pages: Int get() = to - from
    }

    /** The noted reading in [stretches], oldest first, with [pendingMs] since. [known] is the last known page. */
    private class Pace(val known: Int?, val stretches: List<Stretch>, val pendingMs: Long) {
        val pages = stretches.sumOf { it.pages.toLong() }
        val ms = stretches.sumOf { it.ms }

        /**
         * The last pages read, as many as [from] says, and their time. A stretch that reaches back
         * further counts in part, as if it was read evenly. Fewer pages than that: all of them. Where
         * those pages took less than [MIN_SECONDS], it goes back until there is that much.
         */
        fun recent(from: PaceFrom): Pair<Double, Double> {
            val window = from.pages
            if (window == null || pages <= window) return pages.toDouble() to ms.toDouble()
            val minMs = MIN_SECONDS * 1000.0
            var lastPages = 0.0
            var lastMs = 0.0
            for (s in stretches.asReversed()) {
                if (lastPages >= window && lastMs >= minMs) break
                val forPages = if (lastPages >= window) 0.0 else if (s.pages == 0) 1.0 else (window - lastPages) / s.pages
                val forTime = if (lastMs >= minMs || s.ms == 0L) 0.0 else (minMs - lastMs) / s.ms
                val share = maxOf(forPages, forTime).coerceAtMost(1.0)
                lastPages += s.pages * share
                lastMs += s.ms * share
            }
            return lastPages to lastMs
        }
    }

    private fun pace(book: Book, sessions: List<Session>, readId: Long?): Pace {
        val trail = PageTrail.of(book, sessions, readId)
        val toRead = PagesToRead.of(book)
        return Pace(trail.furthest, trail.noted.map { stretch(toRead, it) }, trail.sinceFurthest.sumOf { it.lengthMs() })
    }

    private fun stretch(toRead: PagesToRead, n: NotedPages) =
        Stretch(toRead.place(n.from), toRead.place(n.to), (n.ms * toRead.timeShare(n.from, n.to)).toLong())

    private fun enough(pages: Long, ms: Long) = pages >= MIN_PAGES && ms >= MIN_SECONDS * 1000

    /**
     * Null when no page is known for [book]. [sessions] may hold other books' sessions too. The time
     * left goes by the last pages read, as many as [from] says.
     */
    fun progress(book: Book, sessions: List<Session>, from: PaceFrom = PaceFrom.ALL): PageProgress? {
        val p = pace(book, sessions, readId = null)
        val current = p.known ?: return null
        val total = EndPage.of(book, current)?.takeIf { it >= current }
        val toGo = total?.let { PagesToRead.of(book).between(current, it) } ?: 0
        val left = if (toGo > 0 && enough(p.pages, p.ms)) {
            val (pages, ms) = p.recent(from)
            (toGo * ms / pages / 1000).toLong()
        } else null
        return PageProgress(current, total, left)
    }

    /**
     * Pages an hour over the noted reading; null without enough to tell. A finished book with too few
     * notes was still read to its last page, so then it is all its pages over all its time. That is a
     * guess (much of it may not have been timed), so one too fast to be reading is left out.
     * For an earlier read, [book] is the book as it stood then ([BookRead.book]).
     */
    fun perHour(book: Book, sessions: List<Session>, readId: Long? = null): Int? =
        measured(book, sessions, readId)?.let { hourly(it.first, it.second) }

    /** The pages and milliseconds behind [perHour]. */
    private fun measured(book: Book, sessions: List<Session>, readId: Long?): Pair<Long, Long>? {
        val p = pace(book, sessions, readId)
        if (enough(p.pages, p.ms)) return p.pages to p.ms
        val total = EndPage.of(book, p.known)
        if (book.status != BookStatus.FINISHED || total == null) return null
        // Where the first session begins, if that was said: what comes before it wasn't timed.
        val first = PageTrail.finished(book, sessions, readId).firstOrNull()?.fromPage
        val pages = PagesToRead.of(book).between(first ?: StartPage.known(book) ?: StartPage.FIRST, total).toLong()
        val ms = p.ms + p.pendingMs
        return if (enough(pages, ms) && hourly(pages, ms) <= MAX_GUESSED_PER_HOUR) pages to ms else null
    }

    /** Pages an hour over all reads of all books but [except]; null when none has enough to tell. */
    fun usualPerHour(books: List<Book>, past: List<PastRead>, sessions: List<Session>, except: Long): Double? {
        val byRead = sessions.filter { it.bookId != null && it.endEpochMs != null }.groupBy { it.bookId to it.readId }
        val all = books.filter { it.id != except }.flatMap { Reads.of(it, past) }
            .mapNotNull { measured(it.book, byRead[it.book.id to it.readId].orEmpty(), it.readId) }
        return if (all.isEmpty()) null else all.sumOf { it.first } * 3_600_000.0 / all.sumOf { it.second }
    }

    /** The fewest bars that show a course, the most there is room for, and the reading an average one holds at least. */
    private const val MIN_BARS = 3
    private const val MAX_BARS = 10
    private const val BAR_SECONDS = 30 * 60L

    /** How many pages a bar can stand for. */
    private val BAR_PAGES = listOf(10, 20, 30, 40, 50, 75, 100, 150, 200, 250, 300, 400, 500, 750, 1000)

    /**
     * How the pace went through the latest read, in equal numbers of pages. The time between two noted
     * pages is shared out evenly over the pages between them, so a stretch can count towards several
     * bars. Pages read twice count both times. Stretches above
     * [MAX_GUESSED_PER_HOUR] were clearly read without the clock and count towards no bar, but their
     * pages keep their place.
     *
     * A bar with less than half of its pages known is left empty, and one at either end is dropped:
     * too few pages say little, and no bar should seem to stand for more than it does. Null when that
     * leaves too few bars.
     */
    fun paceCourse(book: Book, sessions: List<Session>): PaceCourse? {
        val known = pace(book, sessions, readId = null).stretches.filter { it.pages * 3_600_000.0 <= MAX_GUESSED_PER_HOUR * it.ms.toDouble() }
        val read = known.filter { it.pages > 0 }
        if (read.isEmpty()) return null
        val from = read.minOf { it.from }
        val to = read.maxOf { it.to }
        val barMs = known.sumOf { it.ms }.toDouble() / read.sumOf { it.pages.toLong() }
        val every = BAR_PAGES.firstOrNull { to - from <= it * MAX_BARS && it * barMs >= BAR_SECONDS * 1000 } ?: return null
        val count = (to - from + every - 1) / every
        val pages = DoubleArray(count)
        val covered = IntArray(count)
        val ms = DoubleArray(count)
        for (i in 0 until count) {
            val start = from + i * every
            val end = start + every
            known.forEach { s ->
                if (s.pages == 0) {
                    // Time without getting any further belongs to the page it was spent on.
                    if (((s.to - from) / every).coerceIn(0, count - 1) == i) ms[i] += s.ms.toDouble()
                } else {
                    val shared = (minOf(s.to, end) - maxOf(s.from, start)).coerceAtLeast(0)
                    pages[i] += shared.toDouble()
                    ms[i] += s.ms.toDouble() * shared / s.pages
                }
            }
            covered[i] = (start until end).count { page -> read.any { page >= it.from && page < it.to } }
        }
        val bars = (0 until count).map { if (covered[it] * 2 < every) null else pages[it] * 3_600_000.0 / ms[it] }
        val first = bars.indexOfFirst { it != null }
        val last = bars.indexOfLast { it != null }
        if (bars.count { it != null } < MIN_BARS) return null
        val begin = from + first * every
        val end = minOf(to, from + (last + 1) * every)
        val toRead = PagesToRead.of(book)
        return PaceCourse(every, begin, end, bars.subList(first, last + 1), toRead.pageAt(begin), toRead.pageAt(end))
    }

    /** Reading of the latest read since the furthest page noted, in finished sessions. */
    fun unnotedSeconds(book: Book, sessions: List<Session>): Long = pace(book, sessions, readId = null).pendingMs / 1000

    /**
     * The share of a finished read's pages, 0 to 1, in stretches no faster than [MAX_GUESSED_PER_HOUR]:
     * faster ones were clearly read without the clock. Null without total pages. A page read twice is one
     * page here, and timed when one of the two times is. [seconds] is all the time of the read; what no
     * stretch accounts for, such as time added by hand, is taken off the pages missing.
     */
    fun timedShare(book: Book, sessions: List<Session>, readId: Long?, seconds: Long): Double? {
        val p = pace(book, sessions, readId)
        val total = EndPage.of(book, p.known) ?: return null
        val toRead = PagesToRead.of(book)
        val last = toRead.place(total)
        val rest = Stretch(toRead.place(p.known ?: StartPage.FIRST).coerceAtMost(last), last, p.pendingMs)
        val all = p.stretches + rest
        val first = toRead.place(book.startPage ?: StartPage.FIRST)
        val pages = last - first
        if (pages <= 0) return null
        fun fits(count: Int, ms: Long) = count * 3_600_000.0 <= MAX_GUESSED_PER_HOUR * ms.toDouble()
        val timed = PlaceSet()
        all.filter { fits(it.pages, it.ms) }.forEach { timed.add(maxOf(it.from, first), minOf(it.to, last)) }
        val missing = pages - timed.size
        val byHand = (seconds * 1000 - all.sumOf { it.ms }).coerceAtLeast(0)
        return if (missing == 0 || fits(missing, byHand)) 1.0 else 1 - missing.toDouble() / pages
    }

    /**
     * How much more than the pages of the read was read, as a share of them: what the user went back for
     * (only a From of its own says that), and pages outside the read. 0 when each page was read once.
     */
    fun readTwiceShare(book: Book, sessions: List<Session>, readId: Long?): Double {
        val trail = PageTrail.of(book, sessions, readId)
        val toRead = PagesToRead.of(book)
        val first = toRead.place(book.startPage ?: StartPage.FIRST)
        val last = toRead.place(EndPage.of(book, trail.furthest) ?: trail.furthest ?: return 0.0)
        if (last <= first) return 0.0
        val seen = PlaceSet()
        val more = trail.noted.sumOf { n ->
            val s = stretch(toRead, n)
            val new = seen.add(maxOf(s.from, first), minOf(s.to, last))
            if (n.explicit) s.pages - new else 0
        }
        return more.toDouble() / (last - first)
    }

    /** Which places have been read, each counted once. */
    private class PlaceSet {
        private var parts = emptyList<IntRange>()
        val size: Int get() = parts.sumOf { it.last - it.first }

        /** Adds the pages from place [from] to place [to], and says how many of them are new. */
        fun add(from: Int, to: Int): Int {
            if (to <= from) return 0
            val before = size
            val (near, apart) = parts.partition { it.first <= to && it.last >= from }
            parts = apart.plusElement(minOf(from, near.minOfOrNull { it.first } ?: from)..maxOf(to, near.maxOfOrNull { it.last } ?: to))
            return size - before
        }
    }

    /**
     * The pages read on each reading day, over all books and all their reads, pages read twice both
     * times. Fractions are kept, so that months and years add up; round only what is shown.
     *
     * The pages between two noted pages are shared out over the sessions between them, by time. Two
     * things are guesses, and are left out above [MAX_GUESSED_PER_HOUR], when much of the book clearly
     * wasn't timed: that a book without a start page was begun at the beginning, and that the time after
     * the last note of a finished book took the reader to its last page. The second also covers a
     * finished book without any notes. Adjustments have no part in this, as in the pace.
     */
    fun readByDay(books: List<Book>, past: List<PastRead>, sessions: List<Session>): Map<String, Double> {
        val days = HashMap<String, Double>()
        val byRead = sessions.filter { it.bookId != null && it.endEpochMs != null }.groupBy { it.bookId to it.readId }
        books.flatMap { Reads.of(it, past) }.forEach { read ->
            val own = byRead[read.book.id to read.readId] ?: return@forEach
            fun share(pages: Int, over: List<Session>, guess: Boolean) {
                val total = over.sumOf { it.lengthMs() }
                if (pages <= 0 || (guess && pages * 3_600_000.0 > MAX_GUESSED_PER_HOUR * total.toDouble())) return
                if (total == 0L) days.merge(over.last().dayKey, pages.toDouble(), Double::plus)
                else over.forEach { days.merge(it.dayKey, pages.toDouble() * it.lengthMs() / total, Double::plus) }
            }
            val toRead = PagesToRead.of(read.book)
            val trail = PageTrail.of(read.book, own, read.readId)
            trail.noted.forEach { share(toRead.between(it.from, it.to), it.sessions, guess = it.assumed) }
            val total = EndPage.of(read.book, trail.furthest)
            if (read.book.status == BookStatus.FINISHED && total != null && trail.sinceFurthest.isNotEmpty()) {
                share(toRead.between(trail.furthest ?: StartPage.FIRST, total), trail.sinceFurthest, guess = true)
            }
        }
        return days
    }

    private fun hourly(pages: Long, ms: Long) = Math.round(pages * 3_600_000.0 / ms).toInt().coerceAtLeast(1)

    /** A rough duration: to 5 minutes under an hour, to half an hour under 5 hours, then to the hour. */
    fun roughly(seconds: Long): String {
        val minutes = seconds / 60.0
        val step = when {
            minutes < 57.5 -> 5
            minutes < 285 -> 30
            else -> 60
        }
        val m = (Math.round(minutes / step) * step).coerceAtLeast(5)
        return when {
            m < 60 -> "${m}m"
            m % 60 == 0L -> "${m / 60}h"
            else -> "${m / 60}h ${m % 60}m"
        }
    }
}
