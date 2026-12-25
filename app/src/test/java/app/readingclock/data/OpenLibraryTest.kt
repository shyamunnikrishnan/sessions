package app.readingclock.data

import org.json.JSONException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

/** The JSON is cut down from real Open Library answers (24 Dec 2026). */
class OpenLibraryTest {
    private fun pages(json: String) = OpenLibrary.parseEdition(json).totalPages

    @Test fun `a search result has a language only when it lists one`() {
        val json = """{"docs":[
            {"title":"Aatujeevitham","language":["mal"]},
            {"title":"Chemmeen","language":["mal","eng"]},
            {"title":"No list"},
            {"title":"Undetermined","language":["und"]}
        ]}"""
        assertEquals(listOf("ml", null, null, null), OpenLibrary.parse(json).map { it.language })
    }

    @Test fun `an edition gives its title and language`() {
        val edition = OpenLibrary.parseEdition("""{"title":"Chemmeen","languages":[{"key":"/languages/mal"}]}""")
        assertEquals(Edition("Chemmeen", null, "ml"), edition)
        assertNull(OpenLibrary.parseEdition("""{"title":"An Hobad, nó Anonn Agus ar Ais Arís"}""").language)
        assertNull(OpenLibrary.parseEdition("""{"title":"Both","languages":[{"key":"/languages/mal"},{"key":"/languages/eng"}]}""").language)
    }

    @Test fun `search gives the median page count, or none`() {
        val json = """{"docs":[
            {"key":"/works/OL27482W","title":"The Hobbit","author_name":["J.R.R. Tolkien"],"isbn":["9781620641132"],"number_of_pages_median":310},
            {"key":"/works/OL25960717W","title":"SUMMARY and REVIEW","isbn":["9798538766871"]}
        ]}"""
        val results = OpenLibrary.parse(json)
        assertEquals(listOf(310, null), results.map { it.totalPages })
        assertEquals("9781620641132", results[0].isbn)
    }

    @Test fun `an edition gives its page count`() {
        assertEquals(297, pages("""{"title":"Everything I Never Told You","number_of_pages":297,"physical_format":"paperback"}"""))
        assertEquals(224, pages("""{"title":"What Is History?","number_of_pages":224}"""))
    }

    @Test fun `an edition without a usable count gives none`() {
        assertNull(pages("""{"title":"The Hobbit","number_of_pages":1,"physical_format":"audio cd"}"""))
        assertNull(pages("""{"title":"The Hobbit"}"""))
    }

    /** A Wi-Fi sign-in page must count as a failed request, not as "no page count". */
    @Test fun `a web page is not an answer`() {
        assertThrows(JSONException::class.java) { OpenLibrary.parseEdition("<!DOCTYPE html><html></html>") }
    }
}
