package app.readingclock.domain

import app.readingclock.data.Adjustment
import app.readingclock.data.Book
import app.readingclock.data.PastRead
import app.readingclock.data.Session
import app.readingclock.data.Settings
import java.time.ZoneId
import kotlin.math.roundToInt

/** Page [page] at a moment. [height] is how far up it goes: skipped pages take no room ([PagesToRead.place]). */
data class GraphPoint(val epochMs: Long, val page: Double, val height: Double = page)

/** Pages over time, for the latest read. */
data class PageGraph(
    /** From the start of the read through the furthest page at every note to now. */
    val read: List<GraphPoint>,
    /** Where the last point of [read] leads to; null without a finish date. */
    val finish: GraphPoint?,
    /** The same at the user's usual speed ([BookPage.usualFinish]). */
    val usualFinish: GraphPoint?,
    /** Where the same reading time would have led at the user's usual speed, from the start of the read to now. Null when that can't be told. */
    val usualSoFar: List<GraphPoint>?,
    /** The page read towards: the last one, or where the read ends. */
    val totalPages: Int?,
    /** Where the read starts, if not at the beginning. */
    val startPage: Int? = null,
    /** The heights of [startPage] and [totalPages]. */
    val bottom: Double = 0.0,
    val top: Double? = null,
) {
    /** The page [usualSoFar] ends on. */
    val usualPage: Int? get() = usualSoFar?.last()?.page?.roundToInt()

    /**
     * [usualPage], if a number of its own belongs beside its point. Not on the reader's page, nor on the last one:
     * the same number stands there already.
     */
    val usualPageApart: Int? get() = usualPage?.takeIf { it != read.last().page.roundToInt() && (top == null || usualSoFar!!.last().height < top) }
}

/** The line for the usual speed in a book's graph: through the time already read, or from today on. */
enum class UsualLine { SO_FAR, AHEAD }

/** Why there is time left but no finish date. */
enum class NoDate { NOT_STARTED, NOT_RECENT, FAR_OFF }

/** What the page of a book being read shows. */
data class BookPage(
    /** Null when no page is known. */
    val progress: PageProgress?,
    /** By the book's own pace, or an estimate until there is one. */
    val secondsLeft: Long?,
    /** The total or the current page is missing, and no estimate can do without. */
    val needsPages: Boolean,
    val finish: Finish?,
    /**
     * When the book would be finished if the rest were read at the user's usual words a minute, over the
     * same reading time. Null when that can't be told, and while the book has no pace of its own to compare.
     */
    val usualFinish: Finish?,
    val noDate: NoDate?,
    /** What the date goes by. [TimeBasis.CUSTOM] without hours counts as [TimeBasis.BOOK]. */
    val basis: TimeBasis,
    val weekSeconds: Long?,
    /** Null without enough noted pages, or a page to come from. */
    val graph: PageGraph?,
    /** Null without enough noted pages. */
    val pace: PaceCourse?,
    /** For the pace in words; null without a word count or the total pages. */
    val wordsAPage: Double?,
    /** The user's words a minute, if known. */
    val usualSpeed: Int?,
    /** What the current read has come to; null when no time is on it. */
    val soFar: BookSummary?,
    /** A word count is all that is missing for a line at the usual speed. */
    val needsWords: Boolean,
) {
    /** Offer to add pages: something is missing, or a book not begun yet has neither a page nor an estimate. */
    val asksForPages: Boolean get() = needsPages || (progress == null && secondsLeft == null)

    /** The lines for the usual speed there are to choose from. */
    val usualLines: List<UsualLine> = UsualLine.entries.filter { if (it == UsualLine.SO_FAR) graph?.usualSoFar != null else usualFinish != null }

    /** The one to show: the one chosen, or the other when only that can be told. */
    fun usualLine(chosen: UsualLine): UsualLine? = chosen.takeIf { it in usualLines } ?: usualLines.firstOrNull()

    /** The one that shows with these [settings]; null = none, switched off or not to be told. */
    fun usualShown(settings: Settings): UsualLine? = if (settings.showUsualSpeed) usualLine(settings.usualLine) else null

    /**
     * Whether choosing [line], or null for none, changes anything. Tapping the one that shows doesn't: it may stand
     * in for the one chosen, and must not take its place for every book.
     */
    fun isAnotherLine(line: UsualLine?, settings: Settings): Boolean = line != usualShown(settings)

    companion object {
        private const val DAY_MS = 86_400_000.0

        private fun daily(basis: TimeBasis, book: Book, sessions: List<Session>, adjustments: List<Adjustment>, todayKey: String, span: TimeSpan, now: Long): DailyTime? {
            val all = basis == TimeBasis.ALL
            return DailyTime.recent(
                History.dayTotals(sessions.filter { all || it.isOf(book.id, null) }, adjustments.filter { all || it.isOf(book.id, null) }, now),
                todayKey, span,
            )
        }

        /** The lists cover the whole history; [speed] is the user's words a minute, if known ([ReadingSpeed.inUse]). */
        fun of(
            book: Book,
            books: List<Book>,
            past: List<PastRead>,
            sessions: List<Session>,
            adjustments: List<Adjustment>,
            settings: Settings,
            speed: Int?,
            zone: ZoneId,
            nowEpochMs: Long,
        ): BookPage {
            val own = sessions.filter { it.isOf(book.id, null) }
            val ownAdjustments = adjustments.filter { it.isOf(book.id, null) }
            val todayKey = DayRules.dayKey(nowEpochMs, zone, settings.resetHour)
            val progress = Pages.progress(book, own, settings.paceFrom)
            val left = progress?.secondsLeft ?: estimate(book, progress, own, ownAdjustments, speed) { Pages.usualPerHour(books, past, sessions, except = book.id) }

            val basis = if (settings.timeBasis == TimeBasis.CUSTOM && settings.minutesAWeek == null) TimeBasis.BOOK else settings.timeBasis
            val daily = if (basis == TimeBasis.CUSTOM) DailyTime(settings.minutesAWeek!! * 60 / 7.0)
            else daily(basis, book, sessions, adjustments, todayKey, settings.timeSpan, nowEpochMs)
            fun finish(secondsLeft: Long?) = if (secondsLeft == null || daily == null) null else {
                // When the user usually reads now, not years ago.
                val since = nowEpochMs - (TimeSpan.FOUR_WEEKS.days * DAY_MS).toLong()
                val hours = TimeOfDay.shown(sessions.filter { it.startEpochMs >= since }, zone, nowEpochMs)
                Projection.finish(secondsLeft, daily, hours, sessions.any { it.dayKey == todayKey }, nowEpochMs, zone, settings.resetHour)
            }
            val finish = finish(left)
            val wordsAPage = WordCount.aPage(book)
            val usualLeft = if (progress?.secondsLeft == null || progress.totalPages == null || wordsAPage == null || speed == null) null
            else (PagesToRead.of(book).between(progress.currentPage, progress.totalPages) * wordsAPage / speed * 60).toLong()
            val usualFinish = finish(usualLeft)
            fun graph(book: Book) = graph(book, progress, own, ownAdjustments, finish, usualFinish, speed, nowEpochMs)
            val graph = graph(book)
            val started = own.isNotEmpty() || ownAdjustments.isNotEmpty()
            return BookPage(
                progress = progress,
                secondsLeft = left,
                needsPages = EndPage.of(book, page = null) == null || (started && Pages.needsCurrentPage(book, own)),
                finish = finish,
                usualFinish = usualFinish,
                noDate = when {
                    left == null || finish != null -> null
                    daily != null -> NoDate.FAR_OFF
                    basis == TimeBasis.BOOK && !started -> NoDate.NOT_STARTED
                    else -> NoDate.NOT_RECENT
                },
                basis = basis,
                weekSeconds = daily?.weekSeconds,
                graph = graph,
                pace = Pages.paceCourse(book, own),
                wordsAPage = wordsAPage,
                usualSpeed = speed,
                soFar = BookSummary.of(book, own, ownAdjustments, zone, settings.resetHour, nowEpochMs),
                // Any count will do to find out: whether there is a line doesn't depend on the number.
                needsWords = speed != null && WordCount.known(book) == null && graph(book.copy(wordCount = 1))?.usualSoFar != null,
            )
        }

        /**
         * Until the book has a pace of its own: from its words and the user's speed, else from its pages
         * and their usual pace in other books. Time no noted page covers yet is taken off.
         */
        private fun estimate(book: Book, progress: PageProgress?, own: List<Session>, adjustments: List<Adjustment>, speed: Int?, usualPerHour: () -> Double?): Long? {
            val page = progress?.currentPage ?: StartPage.FIRST
            val total = EndPage.of(book, page)
            val words = WordCount.known(book)
            val wordsAPage = WordCount.aPage(book)
            val seconds = when {
                total != null && page >= total -> return null
                total != null -> {
                    val pages = PagesToRead.of(book).between(page, total).toDouble()
                    val all = if (wordsAPage != null && speed != null) pages * wordsAPage / speed * 60 else pages * 3600 / (usualPerHour() ?: return null)
                    all - Pages.unnotedSeconds(book, own)
                }
                words != null && speed != null ->
                    words * 60.0 / speed - own.filter { it.endEpochMs != null }.sumOf { History.sessionSeconds(it, 0) } - adjustments.sumOf { it.deltaSeconds }
                else -> return null
            }
            return seconds.toLong().takeIf { it > 0 }
        }

        private fun graph(book: Book, progress: PageProgress?, own: List<Session>, adjustments: List<Adjustment>, finish: Finish?, usualFinish: Finish?, speed: Int?, now: Long): PageGraph? {
            val closed = own.filter { it.endEpochMs != null }.sortedBy { it.startEpochMs }
            // Level while something is read again.
            val noted = PageTrail.of(book, closed).reached
            // Timed, but no page noted: where the reader is isn't known.
            if (noted.isEmpty() && (own.isNotEmpty() || adjustments.isNotEmpty())) return null
            val toRead = PagesToRead.of(book)
            fun at(ms: Long, page: Int) = GraphPoint(ms, page.toDouble(), toRead.place(page).toDouble())
            val start = book.startPage ?: StartPage.FIRST
            val current = progress?.currentPage ?: start
            val total = EndPage.of(book, progress?.currentPage)?.takeIf { it >= current }
            val begun = closed.firstOrNull()?.startEpochMs
            val read = listOfNotNull(begun?.let { at(it, start) }) + noted.map { at(it.session.endEpochMs!!, it.page) } + at(maxOf(now, noted.lastOrNull()?.session?.endEpochMs ?: now), current)
            fun point(f: Finish?) = if (f == null || total == null) null else at(now + (f.days * DAY_MS).toLong(), total)
            val end = point(finish)
            if (read.size < 2 && end == null) return null
            return PageGraph(
                read, end, point(usualFinish), usualSoFar(book, toRead, own, adjustments, begun, start, total, speed, now), total, StartPage.known(book),
                bottom = StartPage.known(book)?.let { toRead.place(it).toDouble() } ?: 0.0, top = total?.let { toRead.place(it).toDouble() },
            )
        }

        /** All time on the book counts, also without a page noted: nothing here needs one. It ends at the last page to read. */
        private fun usualSoFar(
            book: Book, toRead: PagesToRead, own: List<Session>, adjustments: List<Adjustment>, begun: Long?, start: Int, total: Int?, speed: Int?, now: Long,
        ): List<GraphPoint>? {
            val wordsAPage = WordCount.aPage(book)
            if (begun == null || total == null || speed == null || wordsAPage == null) return null
            val perSecond = speed / 60.0 / wordsAPage
            val from = toRead.place(start).toDouble()
            val end = toRead.place(total).toDouble().coerceAtLeast(from)
            val last = maxOf(begun, now)
            fun at(ms: Long, seconds: Long) = (from + seconds * perSecond).coerceIn(from, end).let { GraphPoint(ms.coerceIn(begun, last), toRead.pageAt(it.toInt()).toDouble(), it) }
            val times = own.map { (it.endEpochMs ?: now) to History.sessionSeconds(it, now) } + adjustments.map { it.createdEpochMs to it.deltaSeconds }
            var seconds = 0L
            val points = times.sortedBy { it.first }.map { (ms, more) ->
                seconds += more
                at(ms, seconds)
            }
            return listOf(at(begun, 0)) + points + at(last, seconds)
        }
    }
}
