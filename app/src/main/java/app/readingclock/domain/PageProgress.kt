package app.readingclock.domain

import app.readingclock.data.Book
import app.readingclock.data.BookStatus
import app.readingclock.data.PastRead
import app.readingclock.data.Session

/**
 * How far into a book the reader is. [totalPages] is null when it is unknown, or when the page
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
 * Page arithmetic, kept free of Android so it can be unit-tested.
 *
 * A page is known where a session was stopped with a note, and at the book's start page, which is
 * the page before its first session: the first page, unless the user says otherwise. Pace is the pages gained between known pages, over the time
 * of the sessions between them; sessions stopped without a note count towards the next noted page.
 *
 * Everything here is about one read of a book, the latest unless a read id is given.
 */
object Pages {
    /** The least noted reading that gives an estimate; below this a pace is mostly chance. */
    const val MIN_PAGES = 10
    const val MIN_SECONDS = 20 * 60L
    private const val MAX_GUESSED_PER_HOUR = 150

    /** Whether to ask for the total and the current page: only once the time left would otherwise be due. */
    fun needsPages(book: Book, sessions: List<Session>, readSeconds: Long, minSeconds: Long): Boolean =
        readSeconds >= minSeconds && (TotalPages.known(book) == null || needsCurrentPage(book, sessions))

    /**
     * Whether no page has been noted since [book] was first timed. Its start page is from before
     * that, so it only counts while there is no finished session to note a page on.
     */
    fun needsCurrentPage(book: Book, sessions: List<Session>): Boolean {
        val closed = sessions.filter { it.isOf(book.id, null) && it.endEpochMs != null }
        return if (closed.isEmpty()) book.startPage == null else closed.none { it.endPage != null }
    }

    /** Pages read over [ms] of noted reading, with [pendingMs] since. [known] is the last known page. */
    private class Pace(val known: Int?, val pages: Long, val ms: Long, val pendingMs: Long)

    private fun pace(book: Book, sessions: List<Session>, readId: Long?): Pace {
        var known = book.startPage
        // A book without a start page was begun at the beginning.
        var from = known ?: StartPage.FIRST
        var pendingMs = 0L
        var pages = 0L
        var paceMs = 0L
        sessions
            .filter { it.isOf(book.id, readId) && it.endEpochMs != null }
            .sortedBy { it.startEpochMs }
            .forEach { s ->
                pendingMs += (s.endEpochMs!! - s.startEpochMs).coerceAtLeast(0)
                val page = s.endPage ?: return@forEach
                // Going back (a re-read, or a corrected slip) says nothing about pace: start again from there.
                if (page >= from) {
                    pages += page - from
                    paceMs += pendingMs
                }
                known = page
                from = page
                pendingMs = 0
            }
        return Pace(known, pages, paceMs, pendingMs)
    }

    private fun enough(pages: Long, ms: Long) = pages >= MIN_PAGES && ms >= MIN_SECONDS * 1000

    /** Null when no page is known for [book]. [sessions] may hold other books' sessions too. */
    fun progress(book: Book, sessions: List<Session>): PageProgress? {
        val p = pace(book, sessions, readId = null)
        val current = p.known ?: return null
        val total = TotalPages.known(book)?.takeIf { it >= current }
        val left = if (total != null && total > current && enough(p.pages, p.ms)) (total - current) * p.ms / p.pages / 1000 else null
        return PageProgress(current, total, left)
    }

    /**
     * Pages an hour over the noted reading; null without enough to tell. A finished book with too few
     * notes was still read to its last page, so then it is all its pages over all its time. That is a
     * guess (much of it may not have been timed), so one too fast to be reading is left out.
     * For an earlier read, [book] is the book as it stood then ([BookRead.book]).
     */
    fun perHour(book: Book, sessions: List<Session>, readId: Long? = null): Int? {
        val p = pace(book, sessions, readId)
        if (enough(p.pages, p.ms)) return hourly(p.pages, p.ms)
        val total = TotalPages.known(book)
        if (book.status != BookStatus.FINISHED || total == null) return null
        val pages = (total - (StartPage.known(book) ?: StartPage.FIRST)).toLong()
        val ms = p.ms + p.pendingMs
        return if (enough(pages, ms)) hourly(pages, ms).takeIf { it <= MAX_GUESSED_PER_HOUR } else null
    }

    /**
     * The pages read on each reading day, over all books and all their reads. Fractions are kept, so
     * that months and years add up; round only what is shown.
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
            val own = byRead[read.book.id to read.readId]?.sortedBy { it.startEpochMs } ?: return@forEach
            val waiting = ArrayList<Session>()
            fun ms(s: Session) = (s.endEpochMs!! - s.startEpochMs).coerceAtLeast(0)
            fun share(pages: Int, guess: Boolean) {
                val total = waiting.sumOf(::ms)
                if (pages > 0 && !(guess && pages * 3_600_000.0 > MAX_GUESSED_PER_HOUR * total.toDouble())) {
                    if (total == 0L) days.merge(waiting.last().dayKey, pages.toDouble(), Double::plus)
                    else waiting.forEach { days.merge(it.dayKey, pages.toDouble() * ms(it) / total, Double::plus) }
                }
                waiting.clear()
            }
            var known = read.book.startPage
            own.forEach { s ->
                waiting += s
                val page = s.endPage ?: return@forEach
                // Going back is not reading, as in the pace.
                share(page - (known ?: StartPage.FIRST), guess = known == null)
                known = page
            }
            val total = TotalPages.known(read.book)
            if (read.book.status == BookStatus.FINISHED && total != null && waiting.isNotEmpty()) {
                share(total - (known ?: StartPage.FIRST), guess = true)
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
