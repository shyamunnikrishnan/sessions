package app.readingclock.domain

import app.readingclock.data.Book
import app.readingclock.data.Session

/** Sessions in a row without pages, to be filled in when the book is finished. [from] and [to] are what can be worked out. */
class WaitingLine(val sessions: List<Session>, val from: Int?, val to: Int?)

/** Pages [from] to [to] for the sessions [ids], which share them by time. */
data class SessionPages(val ids: List<Long>, val from: Int, val to: Int)

/**
 * The questions asked when a book is finished, and what the answers do to its sessions. Kept free of
 * Android so it can be unit-tested. Everything here is about the latest read.
 */
object Finishing {
    /** What to ask, filled in; null when nothing is unclear and no time is without pages. */
    fun toAsk(book: Book, sessions: List<Session>): PageRange? {
        val trail = PageTrail.of(book, sessions)
        val reached = Pages.progress(book, sessions)?.currentPage
        return PageRange.toAsk(book, reached)
            ?: if (trail.toFill.isEmpty()) null else PageRange(StartPage.known(book) ?: StartPage.FIRST, EndPage.of(book, reached))
    }

    /** The pages before the old start, when the read turns out to begin earlier, at [start]. */
    private fun before(book: Book, start: Int?): IntRange? {
        val old = StartPage.known(book) ?: return null
        return ((start ?: StartPage.FIRST)..old - 1).takeIf { it.last > it.first }
    }

    /**
     * The time of [book] without pages, oldest first, for a read of the pages in [range]. What is left at
     * the end goes to the time after the last page noted. With nothing left there, the pages that come
     * in when the read turns out to begin before its start page go to the time that has none. Neither
     * is filled in when that time is too short for so many pages.
     */
    fun lines(book: Book, sessions: List<Session>, range: PageRange): List<WaitingLine> {
        val own = PageTrail.finished(book, sessions, readId = null)
        val trail = PageTrail.of(book, own)
        val toRead = PagesToRead.of(book)
        fun fits(from: Int, to: Int, ms: Long) = toRead.between(from, to).let { it > 0 && it * 3_600_000.0 <= Pages.MAX_GUESSED_PER_HOUR * ms.toDouble() }
        val all = trail.toFill
        val start = StartPage.known(book)
        val reached = trail.furthest ?: StartPage.FIRST
        val end = range.to ?: TotalPages.known(book)

        // A page noted before the start page: an introduction, unless there is something else to be read.
        fun isEarly(w: WaitingTime) = w.from == null && w.to != null && start != null && w.to < start
        /** After the last page noted, not counting an introduction. */
        fun isAfter(w: WaitingTime) = w.from == reached && w.to == null
        val atEnd = (all.lastOrNull(::isAfter) ?: all.lastOrNull()?.takeIf { isEarly(it) && it.sessions.last().id == own.last().id })
            ?.takeIf { end != null && fits(reached, end, it.ms) }
        val nothingLeft = end != null && end <= reached

        val front = before(book, range.from)
        val early = if (front == null) emptyList() else all.filter { it !== atEnd && (isEarly(it) || (nothingLeft && isAfter(it))) }
        val earlySessions = early.flatMap { it.sessions }.ifEmpty {
            // Noted at the last page once more: at the end, there was nothing else to read.
            if (front == null || !nothingLeft || atEnd != null) emptyList()
            else trail.noted.takeLastWhile { !it.explicit && it.from == it.to && it.to == reached }.flatMap { it.sessions }
        }.sortedBy { it.startEpochMs }
        val at = earlySessions.map { s -> own.indexOfFirst { it.id == s.id } }
        val earlyLine = if (earlySessions.isEmpty() || at.last() - at.first() != at.lastIndex) null else {
            val to = early.mapNotNull { it.to }.maxOrNull() ?: front!!.last
            val ok = fits(front!!.first, to, earlySessions.sumOf { it.lengthMs() })
            if (!ok && early.isEmpty()) null else WaitingLine(earlySessions, if (ok) front.first else null, if (ok || early.any { it.to != null }) to else null)
        }

        val lines = all.filter { earlyLine == null || it !in early }.map {
            when {
                it === atEnd -> WaitingLine(it.sessions, reached, end)
                nothingLeft && isAfter(it) -> WaitingLine(it.sessions, null, null)
                else -> WaitingLine(it.sessions, it.from, it.to?.takeIf { to -> it.from == null || fits(it.from, to, it.ms) })
            }
        } + listOfNotNull(earlyLine)
        // One line for the whole read would only repeat its pages.
        lines.singleOrNull()?.let { if (it.sessions.size == own.size && it.from == (range.from ?: StartPage.FIRST) && it.to == end) return emptyList() }
        return lines.sortedBy { it.sessions.first().startEpochMs }
    }

    /**
     * The sessions of [book] that change when it is finished as [finished], with the pages filled in for
     * some of them.
     *
     * When the read turns out to begin earlier, the first session still began at the old start page, and
     * says so from now on; otherwise it would seem to cover pages that weren't timed. Unless they were:
     * when the last stretch took so much longer than its own pages that the others fit into it too, the
     * introduction was read after the end, without stopping the clock in between.
     */
    fun changed(book: Book, finished: Book, sessions: List<Session>, pages: List<SessionPages>): List<Session> {
        val own = PageTrail.finished(book, sessions, readId = null)
        var now = own
        pages.filter { it.from <= it.to }.forEach { p ->
            val ids = own.filter { it.id in p.ids }.map { it.id }
            now = now.map { s ->
                if (s.id !in ids) s
                else s.copy(fromPage = p.from.takeIf { s.id == ids.first() }, endPage = p.to.takeIf { s.id == ids.last() })
            }
        }
        val front = before(book, finished.startPage)
        val first = now.firstOrNull()
        if (front != null && first != null && first.fromPage == null) {
            val began = front.last + 1
            val noted = now.firstNotNullOfOrNull { it.endPage }
            val filled = pages.any { it.from in front }
            if ((noted == null || noted >= began) && (filled || !readAfterTheEnd(book, now, front))) {
                now = now.map { if (it.id == first.id) it.copy(fromPage = began) else it }
            }
        }
        return now.filter { it !in own }
    }

    private fun readAfterTheEnd(book: Book, sessions: List<Session>, front: IntRange): Boolean {
        val toRead = PagesToRead.of(book)
        val noted = PageTrail.of(book, sessions).noted
        val last = noted.lastOrNull() ?: return false
        val others = noted.dropLast(1)
        val pages = others.sumOf { toRead.between(it.from, it.to) }
        val ms = others.sumOf { it.ms }
        if (pages < Pages.MIN_PAGES || ms < Pages.MIN_SECONDS * 1000) return false
        val aPage = ms.toDouble() / pages
        val over = last.ms - toRead.between(last.from, last.to) * aPage
        return over >= toRead.between(front.first, front.last) * aPage / 2
    }
}
