package app.readingclock.domain

import app.readingclock.data.Book

/**
 * The pages of one read: from its start to its end, without the stretches skipped in between. All page
 * arithmetic asks this, so nothing else has to know that a book has pages nobody reads.
 *
 * A page is where the reader is: going from page 118 to page 170 is reading 119 to 170, and with 120
 * to 164 skipped, that is 7 pages.
 */
class PagesToRead private constructor(private val skipped: List<IntRange>) {
    /**
     * How many pages it is to [page] from before the first one of the book, not counting skipped ones.
     * It only means something beside another; without skipped pages it is [page] itself. Everywhere in
     * a skipped stretch it stays the same, so a page noted there is as good as the page before it.
     */
    fun place(page: Int): Int = page - skipped.sumOf { (minOf(page, it.last) - it.first + 1).coerceAtLeast(0) }

    /** The pages read by getting from page [from] to page [to]; none for going back. */
    fun between(from: Int, to: Int): Int = (place(to) - place(from)).coerceAtLeast(0)

    /**
     * How much of the time from page [from] to page [to] went into pages to read, 0 to 1. Skipped pages
     * take no time, unless [to] is one of them: then the reader did go into them, and what they took is
     * shared out evenly over the pages.
     */
    fun timeShare(from: Int, to: Int): Double {
        val into = skipped.firstOrNull { to in it }?.let { to - maxOf(from, it.first - 1) } ?: 0
        return if (into <= 0) 1.0 else between(from, to).let { it.toDouble() / (it + into) }
    }

    /** The first page at [place]. */
    fun pageAt(place: Int): Int = skipped.fold(place) { page, s -> if (page >= s.first) page + s.count() else page }

    companion object {
        fun of(book: Book) = PagesToRead(SkippedPages.of(book))

        /** All pages of the read, from its start to its end; null when the end isn't known. */
        fun inAll(book: Book): Int? = EndPage.of(book, page = null)?.let { of(book).between(StartPage.known(book) ?: StartPage.FIRST, it) }

        /**
         * How many pages someone read who read only a part of [book], as one would count them: from page
         * 20 to page 30 are 11. Null for the whole book, or when the end isn't known. [reached] is the
         * last page noted.
         */
        fun countOfPart(book: Book, reached: Int?): Int? {
            val end = EndPage.of(book, reached) ?: return null
            if (StartPage.known(book) == null && end == TotalPages.known(book) && SkippedPages.of(book).isEmpty()) return null
            return of(book).between((StartPage.known(book) ?: StartPage.FIRST) - 1, end).takeIf { it > 0 }
        }

        /** Whether only a part of the book is read. */
        fun isPart(book: Book): Boolean = StartPage.known(book) != null || EndPage.known(book) != null || SkippedPages.of(book).isNotEmpty()
    }
}

/** Stretches of a book that aren't read, both pages included. They are kept as text, "120-164,200-210", which is null for none. */
object SkippedPages {
    fun of(book: Book): List<IntRange> = parse(book.skippedPages)

    /** In order, and those that overlap or touch as one. Anything that isn't a stretch of pages is left out. */
    fun joined(stretches: List<IntRange>): List<IntRange> {
        val all = ArrayList<IntRange>()
        stretches.filter { it.first >= StartPage.FIRST && it.last >= it.first }.sortedBy { it.first }.forEach { s ->
            val last = all.lastOrNull()
            if (last != null && s.first <= last.last + 1) all[all.lastIndex] = last.first..maxOf(last.last, s.last) else all += s
        }
        return all
    }

    fun parse(text: String?): List<IntRange> = joined(
        text.orEmpty().split(',').mapNotNull { part ->
            val pages = part.split('-').map { it.trim().toIntOrNull() }
            if (pages.size == 2 && pages.all { it != null }) pages[0]!!..pages[1]!! else null
        },
    )

    fun text(stretches: List<IntRange>): String? = joined(stretches).joinToString(",") { "${it.first}-${it.last}" }.ifEmpty { null }

    /** [stretches] as far as they lie from page [from] to page [to]. */
    fun within(stretches: List<IntRange>, from: Int, to: Int): List<IntRange> =
        joined(stretches.map { maxOf(it.first, from)..minOf(it.last, to) })

    /** "Skipping pages 120 to 164", or null for none. */
    fun line(stretches: List<IntRange>): String? {
        fun words(s: IntRange) = if (s.first == s.last) "${s.first}" else "${s.first} to ${s.last}"
        return when (stretches.size) {
            0 -> null
            1 -> "Skipping page" + (if (stretches[0].first == stretches[0].last) " " else "s ") + words(stretches[0])
            2 -> "Skipping pages ${words(stretches[0])} and ${words(stretches[1])}"
            else -> "Skipping ${stretches.size} parts of the book"
        }
    }
}
