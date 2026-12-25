package app.readingclock.domain

import app.readingclock.data.Book
import app.readingclock.data.BookStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GoodreadsImportTest {

    private val header =
        "Book Id,Title,Author,Author l-f,Additional Authors,ISBN,ISBN13,My Rating,Average Rating,Publisher," +
            "Binding,Number of Pages,Year Published,Original Publication Year,Date Read,Date Added,Bookshelves," +
            "Bookshelves with positions,Exclusive Shelf,My Review,Spoiler,Private Notes,Read Count,Owned Copies"

    private fun row(
        id: Int, title: String, author: String, isbn: String, isbn13: String, shelf: String,
        pages: String = "300", binding: String = "Paperback",
    ) =
        "$id,${Csv.escape(title)},$author,\"x\",,\"=\"\"$isbn\"\"\",\"=\"\"$isbn13\"\"\",0,4.1,Pub,$binding,$pages,2020,2019,," +
            "2026/01/01,$shelf,$shelf (#1),$shelf,,,,0,0"

    private val export = listOf(
        header,
        row(1, "Leviathan Wakes (The Expanse, #1)", "James S.A. Corey", "0316129089", "9780316129084", "currently-reading"),
        row(2, "Piranesi", "Susanna Clarke", "", "", "currently-reading"),
        row(3, "Dune", "Frank Herbert", "0441013597", "9780441013593", "read"),
        row(4, "Sapiens: A Brief History of Humankind", "Yuval Noah Harari", "", "9780062316097", "to-read"),
        row(5, "Gödel, Escher, Bach", "Douglas R. Hofstadter", "", "9780465026562", "currently-reading"),
    ).joinToString("\n")

    @Test fun keepsOnlyCurrentlyReading() {
        val books = GoodreadsImport.parse(export)
        assertEquals(listOf("Leviathan Wakes", "Piranesi", "Gödel, Escher, Bach"), books.map { it.title })
        assertEquals("9780316129084", books[0].isbn)
        assertNull(books[1].isbn)
        assertEquals("Douglas R. Hofstadter", books[2].author)
    }

    @Test fun cleansGoodreadsIsbns() {
        assertEquals("9780316129084", GoodreadsImport.cleanIsbn("=\"9780316129084\""))
        assertNull(GoodreadsImport.cleanIsbn("=\"\""))
        assertEquals("031612908X", GoodreadsImport.cleanIsbn("031612908x"))
    }

    @Test fun dedupesAgainstLibraryAndWithinFile() {
        val existing = listOf(
            Book(id = 1, title = "Leviathan wakes", author = "James S. A. Corey", spineColor = "#A94F35", createdEpochMs = 0),
            Book(id = 2, title = "Something else", author = "", isbn = "978-0-465-02656-2", spineColor = "#A94F35", status = BookStatus.FINISHED, createdEpochMs = 0, totalPages = 824),
        )
        val imported = GoodreadsImport.parse(export) + ImportedBook("Piranesi", "Susanna Clarke", null)
        val plan = GoodreadsImport.plan(imported, existing)
        assertEquals(listOf("Piranesi"), plan.toAdd.map { it.title })
        assertEquals(2, plan.duplicates) // ISBN, and the repeat in the file
        assertEquals(listOf(1L), plan.toRestore.map { it.id }) // title+author match gains the ISBN
    }

    @Test fun reimportRestoresArchivedAndFillsIsbn() {
        val existing = listOf(
            Book(id = 7, title = "What Is History?", author = "Edward Hallett Carr", spineColor = "#A94F35", status = BookStatus.ARCHIVED, createdEpochMs = 0),
            Book(id = 8, title = "Piranesi", author = "Susanna Clarke", spineColor = "#A94F35", createdEpochMs = 0),
        )
        val imported = listOf(
            ImportedBook("What Is History?", "Edward Hallett Carr", "9780394703916"),
            ImportedBook("Piranesi", "Susanna Clarke", null),
        )
        val plan = GoodreadsImport.plan(imported, existing)
        assertEquals(emptyList<ImportedBook>(), plan.toAdd)
        assertEquals(1, plan.duplicates)
        val r = plan.toRestore.single()
        assertEquals(7L, r.id)
        assertEquals(BookStatus.READING, r.status)
        assertEquals("9780394703916", r.isbn)
        assertEquals(GoodreadsImport.coverUrl("9780394703916"), r.coverUrl)
    }

    private fun parseOne(pages: String, binding: String = "Paperback") = GoodreadsImport.parse(
        header + "\n" + row(1, "Emma", "Jane Austen", "", "", "currently-reading", pages, binding),
    ).single().totalPages

    @Test fun readsTotalPages() {
        assertEquals(474, parseOne("474"))
        assertNull(parseOne(""))
        assertNull(parseOne("0"))
        assertNull(parseOne("n/a"))
        assertNull(parseOne("16", "Audible Audio"))
        // Exports without the column still import.
        assertNull(GoodreadsImport.parse("Title,Exclusive Shelf\nEmma,currently-reading").single().totalPages)
    }

    private fun stored(id: Long, title: String, total: Int?, status: String = BookStatus.READING, isbn: String? = "9780316129084") =
        Book(id = id, title = title, isbn = isbn, spineColor = "#A94F35", status = status, createdEpochMs = 0, totalPages = total)

    @Test fun reimportFillsOnlyMissingTotals() {
        val existing = listOf(
            stored(1, "Never set", null, isbn = null),
            stored(2, "Typed", 320, isbn = null),
            stored(3, "Cleared", TotalPages.CLEARED, isbn = null),
            stored(4, "Not in the file's data", null, isbn = null),
        )
        val imported = existing.map { ImportedBook(it.title, "", null, if (it.id == 4L) null else 300) }
        val plan = GoodreadsImport.plan(imported, existing)
        assertEquals(listOf(1L to 300), plan.toRestore.map { it.id to it.totalPages })
        assertEquals(BookStatus.READING, plan.toRestore.single().status)
        assertEquals(1, plan.givenPages)
        assertEquals(3, plan.duplicates)
        assertEquals("No new books · total pages added to 1 book · 3 already here", plan.message)
    }

    @Test fun messageSaysWhatHappened() {
        val existing = listOf(
            stored(1, "Archived", null, BookStatus.ARCHIVED, isbn = null),
            stored(2, "Reading", null, isbn = null),
            stored(3, "No isbn", 200, isbn = null),
            stored(4, "Complete", 200, isbn = null),
        )
        val imported = listOf(
            ImportedBook("Archived", "", null, 300), ImportedBook("Reading", "", null, 300),
            ImportedBook("No isbn", "", "9780394703916", 300), ImportedBook("Complete", "", null, 300),
            ImportedBook("New", "", null, 300),
        )
        val plan = GoodreadsImport.plan(imported, existing)
        assertEquals(
            "Imported 1 book · 1 brought back · total pages added to 2 books · 1 updated · 1 already here",
            plan.message,
        )
        assertEquals("No books on your currently-reading shelf", GoodreadsImport.plan(emptyList(), existing).message)
    }

    @Test fun mergeKeepsEditsMadeSinceThePlan() {
        val before = stored(1, "Emma", null, BookStatus.ARCHIVED, isbn = null)
        val planned = GoodreadsImport.plan(listOf(ImportedBook("Emma", "", "9780394703916", 300)), listOf(before)).toRestore.single()
        assertEquals(planned, GoodreadsImport.merge(before, planned))
        val edited = before.copy(title = "Emma!", totalPages = 512)
        val merged = GoodreadsImport.merge(edited, planned)
        assertEquals("Emma!", merged.title)
        assertEquals(512, merged.totalPages)
        assertEquals(BookStatus.READING, merged.status)
        assertEquals(TotalPages.CLEARED, GoodreadsImport.merge(before.copy(totalPages = TotalPages.CLEARED), planned).totalPages)
    }

    @Test(expected = GoodreadsImport.FormatException::class)
    fun rejectsOtherCsv() {
        GoodreadsImport.parse("date,minutes_read\n2026-12-15,30\n")
    }

    @Test fun stripsSeriesOnlyWithNumber() {
        assertEquals("Leviathan Wakes", BookKeys.stripSeries("Leviathan Wakes (The Expanse, #1)"))
        assertEquals("Surely You're Joking (Adventures)", BookKeys.stripSeries("Surely You're Joking (Adventures)"))
    }
}
