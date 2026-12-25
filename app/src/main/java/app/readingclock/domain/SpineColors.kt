package app.readingclock.domain

import app.readingclock.data.Book

/** The six muted spine colours, and what any other colour needs to be used as one. */
object SpineColors {
    /** The first colours to pick from, and the only ones [forBook] gives. The order decides which book gets which. */
    val choices = listOf(
        NamedColour("Terracotta", "#A94F35"),
        NamedColour("Slate blue", "#3E5B6B"),
        NamedColour("Brown", "#6A5844"),
        NamedColour("Green", "#4B634E"),
        NamedColour("Plum", "#7B4B52"),
        NamedColour("Ochre", "#8A653A"),
    )

    /** Behind "More options". */
    val moreChoices = listOf(
        NamedColour("White", "#F5EFE8"),
        NamedColour("Red", "#8C3432"),
        NamedColour("Teal", "#266663"),
        NamedColour("Navy", "#2D4268"),
        NamedColour("Purple", "#5F4671"),
        NamedColour("Charcoal", "#393430"),
    )

    /**
     * How a colour the user picked is stored: with small letters. Automatic colours have capitals, so
     * a pick can be told from an automatic colour even when both are the same.
     */
    fun picked(hex: String): String = hex.lowercase()

    /**
     * Whether the user picked the book's colour. Picks from before version 1.2 have capitals too, and
     * show by being another colour than the automatic one.
     */
    fun isPicked(book: Book): Boolean = book.spineColor != forBook(book.title, book.author)

    /** Whether a shape in this colour would all but vanish on the surface and needs an outline. */
    fun needsOutline(color: Int, on: Ground): Boolean = Rgb.contrast(color, on.surface) < 1.5

    /** An outline for a shape in [color] that shows on the surface: the colour itself wherever that does. */
    fun outline(color: Int, on: Ground): Int = on.adjust(color) { Rgb.contrast(it, on.surface) >= 2 }

    /** For a title on a cover in this colour: the usual off-white or dark ink, or pure white or black on a colour in between. */
    fun textOn(color: Int): Int {
        fun contrast(ink: Int) = Rgb.contrast(ink, color)
        return listOf(OFF_WHITE, DARK_INK).firstOrNull { contrast(it) >= 4.5 }
            ?: listOf(0xFFFFFFFF.toInt(), 0xFF000000.toInt()).maxBy(::contrast)
    }

    private val OFF_WHITE = 0xFFF5EFE8.toInt()
    private val DARK_INK = 0xFF2B211A.toInt()

    /** The same book always gets the same colour: FNV-1a over its normalised title and author. */
    fun forBook(title: String, author: String): String {
        var hash = 0x811C9DC5.toInt()
        for (ch in BookKeys.normalize(title) + "|" + BookKeys.normalize(author)) {
            hash = hash xor ch.code
            hash *= 0x01000193
        }
        return choices[Math.floorMod(hash, choices.size)].hex
    }
}

/** Keys for spotting the same book twice. */
object BookKeys {
    /** Lowercase letters and digits, single spaces. */
    fun normalize(text: String): String =
        text.lowercase()
            .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
            .trim()

    /** Drops a Goodreads series suffix such as " (The Expanse, #1)". */
    fun stripSeries(title: String): String =
        title.replace(Regex("\\s*\\([^()]*#[^()]*\\)\\s*$"), "").trim()

    /** Digits and X only; null when nothing is left. */
    fun normalizeIsbn(isbn: String?): String? =
        isbn?.uppercase()?.filter { it.isDigit() || it == 'X' }?.takeIf { it.isNotEmpty() }

    fun titleAuthor(title: String, author: String): String =
        normalize(stripSeries(title)) + "|" + normalize(author)
}
