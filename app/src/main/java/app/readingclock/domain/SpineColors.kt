package app.readingclock.domain

/** The six muted spine colours, and what any other colour needs to be used as one. */
object SpineColors {
    val palette = listOf("#A94F35", "#3E5B6B", "#6A5844", "#4B634E", "#7B4B52", "#8A653A")

    /** A warm off-white. Only ever picked by the user: [forBook] never gives it. */
    const val WHITE = "#F5EFE8"

    /** What the user can pick from. */
    val choices = palette + WHITE

    /** What a screen reader calls a colour. */
    fun name(hex: String): String = when (hex.uppercase()) {
        "#A94F35" -> "Terracotta"
        "#3E5B6B" -> "Slate blue"
        "#6A5844" -> "Brown"
        "#4B634E" -> "Green"
        "#7B4B52" -> "Plum"
        "#8A653A" -> "Ochre"
        WHITE -> "White"
        else -> hex
    }

    /** Whether a shape in this colour would all but vanish on the surface and needs an outline. */
    fun needsOutline(color: Int, on: Ground): Boolean = Rgb.contrast(color, on.surface) < 1.5

    /** [color] as the thin marker on the widgets, where there is no room for an outline. */
    fun marker(color: Int, on: Ground): Int = on.adjust(color) { Rgb.contrast(it, on.surface) >= 2 }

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
        return palette[Math.floorMod(hash, palette.size)]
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
