package app.readingclock.domain

import app.readingclock.data.Book
import app.readingclock.data.BookStatus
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
