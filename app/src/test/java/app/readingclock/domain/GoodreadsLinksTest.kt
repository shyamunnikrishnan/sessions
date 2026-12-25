package app.readingclock.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class GoodreadsLinksTest {

    private val search = "https://www.goodreads.com/search?q="

    @Test fun isbnOpensTheBooksPage() {
        val page = "https://www.goodreads.com/book/isbn/"
        assertEquals(page + "9780316129084", GoodreadsLinks.book("Leviathan Wakes", "James S.A. Corey", "9780316129084"))
        assertEquals(page + "9780465026562", GoodreadsLinks.book("Gödel, Escher, Bach", "", "978-0-465-02656-2"))
        assertEquals(page + "0316129089", GoodreadsLinks.book("Leviathan Wakes", "", "0316129089"))
        assertEquals(page + "080442957X", GoodreadsLinks.book("Any", "", "0-8044-2957-x"))
    }

    @Test fun missingOrWrongIsbnSearches() {
        listOf(null, "", "12345", "9780316129085", "9999999999994", "0316129080", "X316129089").forEach {
            assertEquals("isbn $it", search + "Piranesi+Susanna+Clarke", GoodreadsLinks.book("Piranesi", "Susanna Clarke", it))
        }
    }

    @Test fun searchIsEncoded() {
        assertEquals(
            search + "Pride+%26+Prejudice%3F+100%25+%231+Zo%C3%AB+O%27Neil",
            GoodreadsLinks.book("Pride & Prejudice? 100% #1", "Zoë O'Neil", null),
        )
        assertEquals(search + "%E0%B4%86%E0%B4%9F%E0%B5%81", GoodreadsLinks.book("ആടു", "", null))
    }

    @Test fun titleInTwoScriptsKeepsTheLatinOne() {
        assertEquals("Andhakaranazhi E. Santhosh Kumar", GoodreadsLinks.searchText("Andhakaranazhi | അന്ധകാരനഴി", "E. Santhosh Kumar"))
        assertEquals("Andhakaranazhi", GoodreadsLinks.searchText("അന്ധകാരനഴി | Andhakaranazhi", ""))
        assertEquals("അന്ധകാരനഴി", GoodreadsLinks.searchText("അന്ധകാരനഴി", ""))
        assertEquals("ആട് Benyamin", GoodreadsLinks.searchText("| ആട് |", "Benyamin"))
    }

    @Test fun subtitleIsDroppedWhenTheRestIsEnough() {
        assertEquals("Sapiens Yuval Noah Harari", GoodreadsLinks.searchText("Sapiens: A Brief History of Humankind", "Yuval Noah Harari"))
        assertEquals("Quiet: The Power of Introverts", GoodreadsLinks.searchText("Quiet: The Power of Introverts", " "))
        assertEquals("2001: A Space Odyssey Arthur C. Clarke", GoodreadsLinks.searchText("2001: A Space Odyssey", "Arthur C. Clarke"))
        assertEquals("10:04 Ben Lerner", GoodreadsLinks.searchText("10:04", "Ben Lerner"))
    }

    @Test fun seriesAndExtraSpacesAreDropped() {
        assertEquals("Leviathan Wakes James S.A. Corey", GoodreadsLinks.searchText(" Leviathan  Wakes (The Expanse, #1)", "James S.A. Corey "))
    }

    @Test fun oddTitlesNeverFail() {
        assertEquals("|", GoodreadsLinks.searchText("|", ""))
        assertEquals(": Someone", GoodreadsLinks.searchText(": ", "Someone"))
    }
}
