package app.readingclock.domain

/** The six muted spine colours. */
object SpineColors {
    val palette = listOf("#A94F35", "#3E5B6B", "#6A5844", "#4B634E", "#7B4B52", "#8A653A")

    /** A warm off-white. Only ever picked by the user: [forBook] never gives it. */
    const val WHITE = "#F5EFE8"

    /** What the user can pick from. */
    val choices = palette + WHITE

    fun isWhite(hex: String?): Boolean = hex.equals(WHITE, ignoreCase = true)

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
