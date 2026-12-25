package app.readingclock.data

import app.readingclock.domain.Languages
import app.readingclock.domain.TotalPages
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * [totalPages] is the median over the work's editions; [isbn] is that of any one of them. [language] is
 * only there when all of them are in one: a longer list has every translation in it.
 */
data class SearchResult(
    val title: String,
    val author: String,
    val isbn: String?,
    val coverUrl: String?,
    val totalPages: Int? = null,
    val language: String? = null,
)

/** What Open Library knows of one edition. */
data class Edition(val title: String, val totalPages: Int?, val language: String?)

/** Book search against Open Library. */
object OpenLibrary {
    private const val USER_AGENT = "SessionsAndroid/1.0"

    suspend fun search(query: String): List<SearchResult> =
        searchUrl("q=" + URLEncoder.encode(query.trim(), "UTF-8"))

    /**
     * Finds a cover for a book already in the library: first by its ISBN, then by searching the
     * title (without its subtitle) and author, then a looser search. Null if Open Library has none.
     */
    suspend fun findCover(title: String, author: String, isbn: String?): String? {
        if (isbn != null) {
            val byIsbn = "https://covers.openlibrary.org/b/isbn/$isbn-M.jpg?default=false"
            if (exists(byIsbn)) return byIsbn
        }
        val shortTitle = title.substringBefore(':').trim()
        fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
        val queries = buildList {
            add("title=" + enc(shortTitle) + if (author.isNotBlank()) "&author=" + enc(author) else "")
            add("q=" + enc("$shortTitle $author".trim()))
            add("q=" + enc(shortTitle))
        }
        for (q in queries) searchUrl(q).firstOrNull { it.coverUrl != null }?.let { return it.coverUrl }
        return null
    }

    private suspend fun exists(url: String): Boolean = withContext(Dispatchers.IO) {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.setRequestProperty("User-Agent", USER_AGENT)
            conn.connectTimeout = 8000
            conn.readTimeout = 15000
            conn.responseCode in 200..399
        } finally {
            conn.disconnect()
        }
    }

    private suspend fun searchUrl(query: String): List<SearchResult> = withContext(Dispatchers.IO) {
        val url = URL("https://openlibrary.org/search.json?$query&fields=key,title,author_name,isbn,cover_i,number_of_pages_median,language&limit=10")
        val conn = url.openConnection() as HttpURLConnection
        try {
            conn.setRequestProperty("User-Agent", USER_AGENT)
            conn.connectTimeout = 8000
            conn.readTimeout = 20000
            if (conn.responseCode !in 200..299) throw java.io.IOException("HTTP ${conn.responseCode}")
            parse(conn.inputStream.bufferedReader().use { it.readText() })
        } finally {
            conn.disconnect()
        }
    }

    fun parse(json: String): List<SearchResult> {
        val docs = JSONObject(json).optJSONArray("docs") ?: return emptyList()
        return (0 until docs.length()).mapNotNull { i ->
            val doc = docs.getJSONObject(i)
            val title = doc.optString("title").takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val authors = doc.optJSONArray("author_name")
            val author = if (authors != null && authors.length() > 0) authors.getString(0) else ""
            val isbns = doc.optJSONArray("isbn")
            val isbn = isbns?.let { arr ->
                (0 until arr.length()).map { arr.getString(it) }.let { list -> list.firstOrNull { it.length == 13 } ?: list.firstOrNull() }
            }
            val cover = doc.optLong("cover_i", 0L).takeIf { it > 0 }
                ?.let { "https://covers.openlibrary.org/b/id/$it-M.jpg" }
            SearchResult(
                title, author, isbn, cover, TotalPages.fromData(doc.optInt("number_of_pages_median")),
                doc.optJSONArray("language").only { it as? String },
            )
        }
    }

    /**
     * The edition with this ISBN; null if Open Library doesn't know it. Throws when there is no proper
     * answer. The address redirects to the edition.
     */
    suspend fun edition(isbn: String): Edition? = withContext(Dispatchers.IO) {
        val conn = URL("https://openlibrary.org/isbn/$isbn.json").openConnection() as HttpURLConnection
        try {
            conn.setRequestProperty("User-Agent", USER_AGENT)
            conn.connectTimeout = 8000
            conn.readTimeout = 15000
            when (val code = conn.responseCode) {
                in 200..299 -> parseEdition(conn.inputStream.bufferedReader().use { it.readText() })
                HttpURLConnection.HTTP_NOT_FOUND -> null
                else -> throw java.io.IOException("HTTP $code")
            }
        } finally {
            conn.disconnect()
        }
    }

    fun parseEdition(json: String): Edition {
        val edition = JSONObject(json)
        return Edition(
            title = edition.optString("title"),
            totalPages = TotalPages.fromData(edition.optInt("number_of_pages"), edition.optString("physical_format")),
            language = edition.optJSONArray("languages").only { (it as? JSONObject)?.optString("key") },
        )
    }

    /** The one language in a list, or null when there are none or several, or it isn't one the app has. */
    private fun JSONArray?.only(code: (Any) -> String?): String? =
        if (this == null || length() != 1) null else Languages.fromCatalogue(code(get(0)))
}
