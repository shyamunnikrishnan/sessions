package app.readingclock.domain

import app.readingclock.data.Book
import app.readingclock.data.BookStatus

/** A book from a Goodreads library export. */
data class ImportedBook(val title: String, val author: String, val isbn: String?, val totalPages: Int? = null)

/**
 * [toRestore]: books already in the library that the import brings back: archived ones return to
 * the Rolodex, and a missing ISBN, cover and total pages are filled in from the file. The counts say
 * what happens to them: [broughtBack] return from the archive, [givenPages] gain their total pages (a
 * book can be in both), [otherUpdates] gain only an ISBN or cover.
 */
data class ImportPlan(
    val toAdd: List<ImportedBook>,
    val duplicates: Int,
    val currentlyReading: Int,
    val toRestore: List<Book> = emptyList(),
    val broughtBack: Int = 0,
    val givenPages: Int = 0,
    val otherUpdates: Int = 0,
) {
    /** The message after an import. */
    val message: String
        get() {
            if (currentlyReading == 0) return "No books on your currently-reading shelf"
            fun books(n: Int) = if (n == 1) "1 book" else "$n books"
            return listOfNotNull(
                if (toAdd.isEmpty()) "No new books" else "Imported ${books(toAdd.size)}",
                if (broughtBack > 0) "$broughtBack brought back" else null,
                if (givenPages > 0) "total pages added to ${books(givenPages)}" else null,
                if (otherUpdates > 0) "$otherUpdates updated" else null,
                if (duplicates > 0) "$duplicates already here" else null,
            ).joinToString(" · ")
        }
}

/**
 * Reads `goodreads_library_export.csv`: `Title`, `Author`,
 * `ISBN13` (or `ISBN`), `Exclusive Shelf`, `Number of Pages` and `Binding`. Only `currently-reading` rows are imported.
 */
object GoodreadsImport {

    class FormatException(message: String) : Exception(message)

    fun parse(csvText: String): List<ImportedBook> {
        val rows = Csv.parse(csvText).filter { row -> row.any { it.isNotBlank() } }
        if (rows.isEmpty()) throw FormatException("The file is empty.")
        val header = rows.first().map { it.trim().lowercase() }
        fun col(name: String) = header.indexOf(name)
        val title = col("title")
        val author = col("author")
        val shelf = col("exclusive shelf")
        val isbn13 = col("isbn13")
        val isbn10 = col("isbn")
        val pages = col("number of pages")
        val binding = col("binding")
        if (title < 0 || shelf < 0) throw FormatException("This doesn't look like a Goodreads export.")
        return rows.drop(1).mapNotNull { row ->
            fun cell(i: Int) = if (i in row.indices) row[i].trim() else ""
            if (cell(shelf) != "currently-reading") return@mapNotNull null
            val t = BookKeys.stripSeries(cell(title))
            if (t.isEmpty()) return@mapNotNull null
            ImportedBook(
                title = t,
                author = cell(author),
                isbn = cleanIsbn(cell(isbn13)) ?: cleanIsbn(cell(isbn10)),
                totalPages = TotalPages.fromData(cell(pages).toIntOrNull(), cell(binding)),
            )
        }
    }

    /** Goodreads writes ISBNs as `="9780143127550"`; empty ones as `=""`. */
    fun cleanIsbn(raw: String): String? = BookKeys.normalizeIsbn(raw.removePrefix("=").trim('"'))

    /**
     * Drops books already in the library (any status) and repeats within the file. A finished book
     * stays finished, also when it is on the currently-reading shelf: only the user starts it again.
     */
    fun plan(imported: List<ImportedBook>, existing: List<Book>): ImportPlan {
        val isbns = existing.mapNotNull { BookKeys.normalizeIsbn(it.isbn) }.toMutableSet()
        val names = existing.map { BookKeys.titleAuthor(it.title, it.author) }.toMutableSet()
        val toAdd = ArrayList<ImportedBook>()
        val toRestore = ArrayList<Book>()
        var duplicates = 0
        var broughtBack = 0
        var givenPages = 0
        var otherUpdates = 0
        imported.forEach { b ->
            val isbn = BookKeys.normalizeIsbn(b.isbn)
            val name = BookKeys.titleAuthor(b.title, b.author)
            if ((isbn != null && isbn in isbns) || name in names) {
                val match = Reads.match(existing, b.title, b.author, b.isbn)
                val restored = match?.let { restore(it, isbn, b.totalPages) }
                if (restored != null && restored != match && toRestore.none { it.id == match.id }) {
                    toRestore += restored
                    val back = restored.status != match.status
                    val pages = restored.totalPages != match.totalPages
                    if (back) broughtBack++
                    if (pages) givenPages++
                    if (!back && !pages) otherUpdates++
                } else {
                    duplicates++
                }
            } else {
                toAdd += b
                isbn?.let { isbns += it }
                names += name
            }
        }
        return ImportPlan(toAdd, duplicates, imported.size, toRestore, broughtBack, givenPages, otherUpdates)
    }

    private fun restore(book: Book, isbn: String?, totalPages: Int?): Book {
        val newIsbn = book.isbn ?: isbn
        val restored = book.copy(
            status = if (book.status == BookStatus.ARCHIVED) BookStatus.READING else book.status,
            isbn = newIsbn,
            coverUrl = book.coverUrl ?: if (book.isbn == null) coverUrl(newIsbn) else null,
        )
        return TotalPages.filled(restored, totalPages)
    }

    /** Applies a book from [ImportPlan.toRestore] to the book as stored [now], keeping edits made since the plan. */
    fun merge(now: Book, planned: Book): Book = TotalPages.filled(
        now.copy(
            status = if (now.status == BookStatus.ARCHIVED) planned.status else now.status,
            isbn = now.isbn ?: planned.isbn,
            coverUrl = now.coverUrl ?: planned.coverUrl,
        ),
        planned.totalPages,
    )

    /** Open Library serves a cover by ISBN; `default=false` gives a 404 instead of a blank. */
    fun coverUrl(isbn: String?): String? =
        isbn?.let { "https://covers.openlibrary.org/b/isbn/$it-M.jpg?default=false" }
}
