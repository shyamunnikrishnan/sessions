package app.readingclock.domain

import java.net.URLEncoder

/**
 * Links into Goodreads. It has no usable API, so the app only opens pages there and the user does
 * the rest.
 */
object GoodreadsLinks {
    /** The user's currently-reading shelf, for whoever is signed in. */
    const val SHELF_URL = "https://www.goodreads.com/review/list?shelf=currently-reading"

    /** The book's own page when it has a valid ISBN, otherwise a search for it. */
    fun book(title: String, author: String, isbn: String?): String {
        val clean = BookKeys.normalizeIsbn(isbn)
        if (clean != null && isValidIsbn(clean)) return "https://www.goodreads.com/book/isbn/$clean"
        return "https://www.goodreads.com/search?q=" + URLEncoder.encode(searchText(title, author), "UTF-8")
    }

    /**
     * What to search for: the main title and the author. Left out, because every extra word can
     * hide the book: the series, the same title in a second script ("Latin | മലയാളം": the Latin
     * one stays), and the subtitle. The subtitle stays if the rest would be too vague to find the
     * book: when there is no author, or no letters before the colon ("2001: A Space Odyssey").
     */
    fun searchText(title: String, author: String): String {
        val names = title.split('|').map { it.trim() }.filter { it.isNotEmpty() }
        val name = BookKeys.stripSeries(names.firstOrNull { hasLatinLetter(it) } ?: names.firstOrNull() ?: title)
        val main = name.substringBefore(": ").trim()
        val chosen = if (author.isNotBlank() && main.any { it.isLetter() }) main else name
        return "$chosen $author".trim().replace(Regex("\\s+"), " ")
    }

    /** Checks the check digit too: Goodreads opens some other book for a wrong number. */
    private fun isValidIsbn(isbn: String): Boolean = when {
        ISBN13.matches(isbn) -> isbn.mapIndexed { i, c -> (c - '0') * if (i % 2 == 0) 1 else 3 }.sum() % 10 == 0
        ISBN10.matches(isbn) -> isbn.mapIndexed { i, c -> (if (c == 'X') 10 else c - '0') * (10 - i) }.sum() % 11 == 0
        else -> false
    }

    private fun hasLatinLetter(text: String) = text.any { it.isLetter() && it < '\u0250' }
    private val ISBN13 = Regex("97[89][0-9]{10}")
    private val ISBN10 = Regex("[0-9]{9}[0-9X]")
}
