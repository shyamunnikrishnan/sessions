package app.readingclock.domain

import app.readingclock.data.Book

/** The page a book was at when it was first timed. Null in [Book.startPage] means the beginning. */
object StartPage {
    const val FIRST = 1

    /** The start page if it isn't the beginning. */
    fun known(book: Book): Int? = book.startPage?.takeIf { it > FIRST }

    /**
     * [book] after its start page was edited in a sheet that opened showing [before]. [typed] is
     * null for the beginning, and so are 0 and 1. Left alone when nothing changed.
     */
    fun edited(book: Book, before: Int?, typed: Int?): Book {
        val start = typed?.takeIf { it > FIRST }
        return if (start == before) book else book.copy(startPage = start)
    }
}
