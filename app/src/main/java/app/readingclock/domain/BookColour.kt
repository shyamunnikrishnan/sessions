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
        if (cover != null && (spine == null || !SpineColors.isPicked(book))) return ofCover(cover, on)
        return on.adjust(spine ?: on.ringPaused) { Rgb.contrast(it, on.surface) >= SHOWS }
    }

    /**
     * What a book gets while no colour is picked for it, as the swatch for that shows it: its cover's, or
     * without [cover] the automatic spine colour, unchanged like the colours to pick from beside it.
     */
    fun unpicked(title: String, author: String, cover: BookTone?, on: Ground): Int =
        cover?.let { ofCover(it, on) } ?: Rgb.parse(SpineColors.forBook(title, author)) ?: on.ringPaused

    private fun ofCover(cover: BookTone, on: Ground): Int = cover.inYear(dark = on == Ground.DARK)
}
