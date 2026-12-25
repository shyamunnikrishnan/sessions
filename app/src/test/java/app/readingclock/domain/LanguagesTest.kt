package app.readingclock.domain

import app.readingclock.data.Book
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LanguagesTest {
    private fun book(language: String?) = Book(1, "Emma", spineColor = "#A94F35", createdEpochMs = 0, language = language)

    @Test fun `the list is in order and has no doubles`() {
        assertEquals(Languages.all.size, Languages.all.map { it.code }.toSet().size)
        assertEquals(Languages.all.map { it.name.replace("ā", "a") }.sorted(), Languages.all.map { it.name.replace("ā", "a") })
        assertTrue(Languages.all.all { it.code.length in 2..3 && it.name.first().isUpperCase() })
    }

    @Test fun `codes from Open Library`() {
        assertEquals("ml", Languages.fromCatalogue("/languages/mal"))
        assertEquals("fr", Languages.fromCatalogue("fre"))
        assertEquals("no", Languages.fromCatalogue("nob"))
        listOf("und", "mul", "", null).forEach { assertNull(Languages.fromCatalogue(it)) }
        assertEquals("Malayalam", Languages.name("ml"))
        assertEquals("grc", Languages.name("grc"))
    }

    @Test fun `search finds other names too`() {
        assertEquals(listOf("Malay", "Malayalam", "Maltese"), Languages.search("mal").map { it.name })
        assertEquals(listOf("Persian"), Languages.search(" farsi").map { it.name })
        assertEquals(Languages.all, Languages.search(""))
        assertTrue(Languages.search("xx").isEmpty())
    }

    @Test fun `only a script of one language settles it`() {
        assertEquals("ml", Languages.ofTitle("ആടുജീവിതം"))
        assertEquals("ml", Languages.ofTitle("Aadujeevitham | ആടുജീവിതം"))
        assertEquals("ml", Languages.ofTitle("Aadujeevitham (ആടുജീവിതം)"))
        assertEquals("ml", Languages.ofTitle("2 ഖസാക്കിന്റെ ഇതിഹാസം!"))
        assertEquals("ta", Languages.ofTitle("பொன்னியின் செல்வன்"))
        assertEquals("ja", Languages.ofTitle("吾輩は猫である"))
        for (title in listOf("Emma", "", "1984", "गोदान", "Преступление и наказание", "三体", "The Π of Life", "Emma മലയാളം", "മലയാളം | தமிழ்")) {
            assertNull(title, Languages.ofTitle(title))
        }
    }

    @Test fun `an edition with another title is a translation`() {
        assertTrue(Languages.sameTitle("The Hobbit", "The  Hobbit"))
        assertTrue(Languages.sameTitle("The Hobbit: Or There and Back Again", "The Hobbit"))
        assertTrue(Languages.sameTitle("Leviathan Wakes (The Expanse, #1)", "Leviathan wakes"))
        assertTrue(Languages.sameTitle("Khasakkinte Itihasam", "Khasākkinṯe itihāsaṃ"))
        assertTrue(Languages.sameTitle("Aadujeevitham | ആടുജീവിതം", "Aatujeevitham"))
        assertTrue(Languages.sameTitle("ആടുജീവിതം", "ആടുജീവിതം"))
        assertFalse(Languages.sameTitle("The Hobbit", "An Hobad, nó Anonn Agus ar Ais Arís"))
        assertFalse(Languages.sameTitle("The Hobbit", "De Hobbit"))
        assertFalse(Languages.sameTitle("The Hobbit", ""))
        assertFalse(Languages.sameTitle("Emma", "Emmas"))
        assertFalse(Languages.sameTitle("Dune", "Dine"))
    }

    @Test fun `a lookup leaves what the user set or cleared`() {
        assertEquals("ml", Languages.filled(book(null), "ml").language)
        assertNull(Languages.filled(book(null), null).language)
        assertEquals("en", Languages.filled(book("en"), "ml").language)
        assertEquals("", Languages.filled(book(""), "ml").language)
        assertNull(Languages.known(book("")))
    }

    @Test fun `an edit writes only what changed`() {
        // Filled in while the sheet was open.
        assertEquals("ml", Languages.edited(book("ml"), before = null, picked = null).language)
        assertEquals("en", Languages.edited(book("ml"), before = null, picked = "en").language)
        assertEquals("", Languages.edited(book("ml"), before = "ml", picked = null).language)
        assertNull(Languages.edited(book(null), before = null, picked = null).language)
    }
}
