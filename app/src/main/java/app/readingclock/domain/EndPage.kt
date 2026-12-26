package app.readingclock.domain

import app.readingclock.data.Book

/** The last page of a read, for a book whose notes or index are skipped. Null in [Book.endPage] means the last page of the book. */
object EndPage {
    /** The end page if it isn't the last one of the book, and comes after the start. */
    fun known(book: Book): Int? {
        val total = TotalPages.known(book)
        return book.endPage?.takeIf { it > (book.startPage ?: StartPage.FIRST) && (total == null || it < total) }
    }

    /**
     * The page being read towards: the end page, else the total. Null when neither is known. Whoever is
     * at [page], past the end, is reading the rest after all, and goes towards the total.
     */
    fun of(book: Book, page: Int?): Int? = known(book)?.takeIf { page == null || page <= it } ?: TotalPages.known(book)

    /** [book] after its end page was edited in a sheet that opened showing [before]. Left alone when nothing changed. */
    fun edited(book: Book, before: Int?, typed: Int?): Book {
        val end = typed?.takeIf { it > StartPage.FIRST && it != TotalPages.known(book) }
        return if (end == before) book else book.copy(endPage = end)
    }
}

/** What is wrong with a range of pages as it is typed. */
enum class RangeProblem {
    /** It ends after the last page of the book. */
    PAST_TOTAL,
    /** It ends where it starts, or before. */
    BACKWARDS,
    /** Only one page of a skipped stretch is there. */
    UNFINISHED,
    /** A skipped stretch lies outside the pages from the start to the end. */
    OUTSIDE,
    /** So much is skipped that nothing is left to read. */
    NOTHING_LEFT,
}

/** The pages [from] to [to] of one read, as typed; null for the beginning and the last page. Skipped stretches between them are apart, see [skipProblem]. */
data class PageRange(val from: Int?, val to: Int?) {
    fun problem(total: Int?): RangeProblem? {
        val end = to ?: total
        return when {
            to != null && total != null && to > total -> RangeProblem.PAST_TOTAL
            end != null && (from ?: StartPage.FIRST) >= end && (from != null || to != null) -> RangeProblem.BACKWARDS
            else -> null
        }
    }

    /** What is wrong with the skipped stretches typed for this range, or null. A row with neither page counts for nothing. */
    fun skipProblem(rows: List<Pair<Int?, Int?>>, total: Int?): RangeProblem? {
        val typed = rows.filter { it.first != null || it.second != null }
        val start = from ?: StartPage.FIRST
        val end = to ?: total
        val stretches = typed.mapNotNull { (a, b) -> if (a == null || b == null) null else a..b }
        return when {
            stretches.size < typed.size -> RangeProblem.UNFINISHED
            stretches.any { it.first > it.last } -> RangeProblem.BACKWARDS
            stretches.any { it.first < start || (end != null && it.last > end) } -> RangeProblem.OUTSIDE
            // The start page itself is where the reader begins, so at least one after it has to be left.
            end != null && stretches.isNotEmpty() && SkippedPages.joined(stretches).any { it.first <= start + 1 && it.last >= end } -> RangeProblem.NOTHING_LEFT
            else -> null
        }
    }

    /** [book] with this range, and of its skipped stretches what lies in it. */
    fun on(book: Book): Book = book.copy(
        startPage = from?.takeIf { it > StartPage.FIRST },
        endPage = to?.takeIf { it != TotalPages.known(book) },
        skippedPages = SkippedPages.text(SkippedPages.within(SkippedPages.of(book), from ?: StartPage.FIRST, to ?: TotalPages.known(book) ?: Int.MAX_VALUE)),
    )

    companion object {
        /**
         * What to ask when [book] is finished, filled in with what is known; null when there is nothing
         * to ask: without a total, or when it was read from the first page to the last. [reached] is the
         * last page noted.
         */
        fun toAsk(book: Book, reached: Int?): PageRange? {
            val total = TotalPages.known(book) ?: return null
            if (StartPage.known(book) == null && reached == total) return null
            return PageRange(StartPage.known(book) ?: StartPage.FIRST, EndPage.of(book, reached))
        }

        /** Whether noting [page] after [before] brings [book] to its end. Not again for a page after that. */
        fun reachesEnd(book: Book, before: Int?, page: Int): Boolean {
            val end = EndPage.of(book, page = null) ?: return false
            // The pages before the end may be skipped ones.
            val pages = PagesToRead.of(book)
            return pages.between(page, end) == 0 && (before == null || pages.between(before, end) > 0)
        }
    }
}
