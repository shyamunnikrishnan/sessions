package app.readingclock.domain

import app.readingclock.data.Book

/**
 * The one colour that stands for a book in the app: in History's lines and beside its sessions. The spine
 * colour picked for it, else its cover's own, else its automatic spine colour, as for an accent that
 * follows the book ([Accent.choose]).
 */
object BookColour {
    /** Less than this against the surface, and a thin line can hardly be seen. */
    private const val SHOWS = 2.5

    /** [cover] is the tone of the book's cover, or null while there is none on this phone. */
    fun of(book: Book, cover: BookTone?, on: Ground): Int {
        val spine = Rgb.parse(book.spineColor)
        if (cover != null && (spine == null || !SpineColors.isPicked(book))) return cover.inYear(dark = on == Ground.DARK)
        return on.adjust(spine ?: on.ringPaused) { Rgb.contrast(it, on.surface) >= SHOWS }
    }
}
