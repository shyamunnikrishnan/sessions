package app.readingclock.domain

import app.readingclock.data.Book
import app.readingclock.data.Session

/** Pages [from] to [to], read in the time of [sessions]. */
class NotedPages(
    val from: Int,
    val to: Int,
    val sessions: List<Session>,
    /** [from] was given by the user, not taken from where the reader was. */
    val explicit: Boolean,
    /** Nothing says where the reader was before; [from] is the first page of the book. */
    val assumed: Boolean,
) {
    val ms: Long get() = sessions.sumOf { it.lengthMs() }
}

/** Sessions in a row whose time no pages are known for, as far as the pages are known: "Page [from] – ?". */
class WaitingTime(val sessions: List<Session>, val from: Int?, val to: Int?) {
    val ms: Long get() = sessions.sumOf { it.lengthMs() }
}

/** Where the reader was, at the end of [session], the furthest they had got. */
class ReachedPage(val session: Session, val page: Int)

internal fun Session.lengthMs(): Long = ((endEpochMs ?: startEpochMs) - startEpochMs).coerceAtLeast(0)

/**
 * What the finished sessions of one read say about its pages, in the order they happened. Everything
 * about pages is worked out from this.
 *
 * A page noted reaches from where the reader was, over the time of all sessions since. A session with
 * a From of its own starts there instead: only that goes back in the book. A page noted below where the
 * reader was, without a From, corrects a slip, so the reader is there now and the time says nothing.
 */
class PageTrail private constructor(private val book: Book, own: List<Session>) {
    /** In the order they were read. Pages read twice are there twice. */
    val noted: List<NotedPages>

    /** The time that is in none of [noted]. */
    val waiting: List<WaitingTime>

    /** Each session with a page noted, without those before the start page. */
    val reached: List<ReachedPage>

    /** The furthest page reached; null when no page is known at all. */
    val furthest: Int?

    /** The time since the last page noted, if it may have gone on from [furthest]. */
    val sinceFurthest: List<Session>

    /** Where a session after these starts, unless the user says otherwise. */
    val next: Int

    /** Whether anyone cares about pages in this read. */
    val usesPages: Boolean = book.startPage != null || own.any { it.endPage != null || it.fromPage != null }

    /** [waiting] as far as it is worth asking about: not a tap on the clock taken back at once. */
    val toFill: List<WaitingTime> get() = if (usesPages) waiting.filter { it.ms >= 60_000 } else emptyList()

    init {
        val noted = ArrayList<NotedPages>()
        val waiting = ArrayList<WaitingTime>()
        val reached = ArrayList<ReachedPage>()
        var pending = ArrayList<Session>()
        var known = book.startPage
        /** A From whose To hasn't been noted yet. */
        var open: Int? = null
        // A book without a start page was begun at the beginning.
        fun next() = open ?: known ?: StartPage.FIRST
        fun wait(sessions: List<Session>, from: Int?, to: Int?) {
            if (sessions.isNotEmpty()) waiting += WaitingTime(sessions, from, to)
        }
        own.forEach { s ->
            if (s.fromPage != null) {
                wait(pending, next(), s.fromPage.takeIf { it > next() })
                pending = ArrayList()
                open = s.fromPage
                known = maxOf(known ?: s.fromPage, s.fromPage)
            }
            pending += s
            val page = s.endPage ?: return@forEach
            val from = open
            if (from == null && isBeforeStart(known, page)) {
                wait(pending.dropLast(1), next(), null)
                wait(listOf(s), null, page)
            } else {
                if (page >= next()) noted += NotedPages(next(), page, pending, explicit = from != null, assumed = from == null && known == null)
                else {
                    wait(pending.dropLast(1), next(), null)
                    wait(listOf(s), null, page)
                }
                known = if (from == null) page else maxOf(known ?: page, page)
                open = null
                reached += ReachedPage(s, known!!)
            }
            pending = ArrayList()
        }
        wait(pending, next(), null)
        this.noted = noted
        this.waiting = waiting
        this.reached = reached
        furthest = known
        sinceFurthest = if (open == null || open == known) pending else emptyList()
        next = next()
    }

    /**
     * An introduction that was skipped and is read later on: a page before the start page, noted by
     * someone who was already past it. It is outside the pages read, and changes nothing about them.
     */
    private fun isBeforeStart(known: Int?, page: Int): Boolean {
        val start = StartPage.known(book) ?: return false
        return page < start && known != null && known > start
    }

    companion object {
        /** [sessions] may hold other books and reads, and the running session. */
        fun of(book: Book, sessions: List<Session>, readId: Long? = null) = PageTrail(book, finished(book, sessions, readId))

        fun finished(book: Book, sessions: List<Session>, readId: Long?): List<Session> =
            sessions.filter { it.isOf(book.id, readId) && it.endEpochMs != null }.sortedBy { it.startEpochMs }

        /** From for a session of [book] that starts at [startEpochMs], unless the user says otherwise. [except] is that session itself, if it is there already. */
        fun fromAt(book: Book, sessions: List<Session>, readId: Long?, startEpochMs: Long, except: Long? = null): Int =
            of(book, sessions.filter { it.startEpochMs <= startEpochMs && it.id != except }, readId).next

        /**
         * The session to note on that the reader is at [page] now, as it is to be stored: the last one, or,
         * when that went back to read something again, the one before it. Null [page] takes back the
         * page last noted. Null without a session to change.
         */
        fun withCurrentPage(book: Book, sessions: List<Session>, page: Int?): Session? {
            val own = finished(book, sessions, readId = null)
            val furthest = of(book, own).furthest
            val target = own.lastOrNull { s ->
                (page != null || s.endPage != null) && (s.fromPage == null || (s.endPage ?: s.fromPage) == furthest)
            } ?: own.lastOrNull { page != null || it.endPage != null } ?: return null
            return target.copy(endPage = page, fromPage = target.fromPage?.takeIf { page != null && it <= page })
        }
    }
}
