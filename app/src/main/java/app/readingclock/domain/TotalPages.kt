package app.readingclock.domain

import app.readingclock.data.Book

/**
 * A book's total pages. It may be filled in from book data, but only while it was never set:
 * [Book.totalPages] is null then, and [CLEARED] once the user has emptied it.
 */
object TotalPages {
    const val CLEARED = 0

    /** Counts outside this are bad data; an audio CD can be listed as 1 page. The field takes 5 digits. */
    private val plausible = 10..99_999

    private val audio = Regex("""\b(audio\w*|audible|cds?|cassettes?|mp3)\b""", RegexOption.IGNORE_CASE)

    fun known(book: Book): Int? = book.totalPages?.takeIf { it > 0 }

    /** A page count from book data, or null if it can't be one. [format] is the binding, if given. */
    fun fromData(count: Int?, format: String? = null): Int? =
        count?.takeIf { it in plausible && (format == null || !audio.containsMatchIn(format)) }

    /** [book] with a total from book data, unless the user has set or cleared it. */
    fun filled(book: Book, found: Int?): Book =
        if (found != null && found > 0 && book.totalPages == null) book.copy(totalPages = found) else book

    /**
     * [book] after its total was edited in a sheet that opened showing [before]. Left alone when
     * the user didn't change it, so a total filled in meanwhile stays.
     */
    fun edited(book: Book, before: Int?, typed: Int?): Book =
        if (typed == before) book else book.copy(totalPages = typed ?: CLEARED)
}
