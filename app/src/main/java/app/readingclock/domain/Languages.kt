package app.readingclock.domain

import app.readingclock.data.Book
import java.text.Normalizer

/**
 * The language of a book, stored as an ISO 639 code ("ml") in [Book.language]. It is null when it was
 * never set, and [CLEARED] once the user has emptied it, so a lookup leaves it alone (like [TotalPages]).
 */
object Languages {
    const val CLEARED = ""

    /** [words] are other names someone may search for. */
    data class Language(val code: String, val name: String, val words: List<String> = emptyList())

    /** Code, the three-letter code Open Library uses, name, and other names. Alphabetical by name. */
    private val table = """
        af afr Afrikaans
        sq alb Albanian
        am amh Amharic
        ar ara Arabic
        hy arm Armenian
        as asm Assamese
        az aze Azerbaijani
        eu baq Basque
        be bel Belarusian
        bn ben Bengali Bangla
        bs bos Bosnian
        bg bul Bulgarian
        my bur Burmese
        ca cat Catalan
        zh chi Chinese Mandarin Cantonese
        hr hrv Croatian
        cs cze Czech
        da dan Danish
        nl dut Dutch Flemish
        en eng English
        eo epo Esperanto
        et est Estonian
        fil fil Filipino Tagalog
        fi fin Finnish
        fr fre French
        gl glg Galician
        ka geo Georgian
        de ger German
        el gre Greek
        gu guj Gujarati
        ha hau Hausa
        he heb Hebrew
        hi hin Hindi
        hu hun Hungarian
        is ice Icelandic
        ig ibo Igbo
        id ind Indonesian
        ga gle Irish Gaelic
        it ita Italian
        ja jpn Japanese
        kn kan Kannada
        ks kas Kashmiri
        kk kaz Kazakh
        km khm Khmer
        kok kok Konkani
        ko kor Korean
        ku kur Kurdish
        lo lao Lao
        la lat Latin
        lv lav Latvian
        lt lit Lithuanian
        mk mac Macedonian
        mai mai Maithili
        ms may Malay
        ml mal Malayalam
        mt mlt Maltese
        mi mao Māori Maori
        mr mar Marathi
        mn mon Mongolian
        ne nep Nepali
        no nor Norwegian Bokmål Nynorsk
        or ori Odia Oriya
        ps pus Pashto
        fa per Persian Farsi
        pl pol Polish
        pt por Portuguese Brazilian
        pa pan Punjabi
        ro rum Romanian
        ru rus Russian
        sa san Sanskrit
        sr srp Serbian
        sd snd Sindhi
        si sin Sinhala Sinhalese
        sk slo Slovak
        sl slv Slovenian
        so som Somali
        es spa Spanish Castilian
        sw swa Swahili
        sv swe Swedish
        ta tam Tamil
        te tel Telugu
        th tha Thai
        bo tib Tibetan
        tcy tcy Tulu
        tr tur Turkish
        uk ukr Ukrainian
        ur urd Urdu
        uz uzb Uzbek
        vi vie Vietnamese
        cy wel Welsh
        yi yid Yiddish
        yo yor Yoruba
        zu zul Zulu
    """.trimIndent().lines().map { it.split(' ') }

    val all: List<Language> = table.map { Language(it[0], it[2], it.drop(3)) }

    private val names = all.associate { it.code to it.name }

    /** Open Library follows the MARC list; these are other spellings of the same languages in its data. */
    private val fromCatalogue = table.associate { it[1] to it[0] } + mapOf(
        "scr" to "hr", "scc" to "sr", "tgl" to "fil", "tag" to "fil", "nob" to "no", "nno" to "no", "esp" to "eo", "gag" to "gl", "iri" to "ga",
    )

    fun known(book: Book): String? = book.language?.takeIf { it.isNotEmpty() }

    /** "Malayalam". A code that isn't in the list, from a backup for example, is shown as it is. */
    fun name(code: String): String = names[code] ?: code

    /** From Open Library's code, such as "mal" or "/languages/mal". Null for "undetermined", "multiple" and languages not in the list. */
    fun fromCatalogue(code: String?): String? = fromCatalogue[code?.substringAfterLast('/')]

    /** The languages matching what was typed; all of them for an empty [query]. */
    fun search(query: String): List<Language> {
        val q = query.trim()
        return all.filter { l -> (listOf(l.name) + l.words).any { it.startsWith(q, ignoreCase = true) } }
    }

    /** Scripts that are used for one language. Others, such as Devanagari or Cyrillic, settle nothing. */
    private val byScript = mapOf(
        Character.UnicodeScript.MALAYALAM to "ml", Character.UnicodeScript.TAMIL to "ta",
        Character.UnicodeScript.TELUGU to "te", Character.UnicodeScript.KANNADA to "kn",
        Character.UnicodeScript.GUJARATI to "gu", Character.UnicodeScript.GURMUKHI to "pa",
        Character.UnicodeScript.ORIYA to "or", Character.UnicodeScript.SINHALA to "si",
        Character.UnicodeScript.THAI to "th", Character.UnicodeScript.LAO to "lo", Character.UnicodeScript.KHMER to "km",
        Character.UnicodeScript.HANGUL to "ko", Character.UnicodeScript.GREEK to "el",
        Character.UnicodeScript.GEORGIAN to "ka", Character.UnicodeScript.ARMENIAN to "hy",
        Character.UnicodeScript.HIRAGANA to "ja", Character.UnicodeScript.KATAKANA to "ja",
    )

    /**
     * The language a title is written in, when its script alone settles that. A title may be given twice,
     * as in "Aadujeevitham | ആടുജീവിതം" or with the second in brackets: one part in such a script is enough.
     */
    fun ofTitle(title: String): String? = title.split('|', '(', ')', '[', ']', '/').mapNotNull { part ->
        val scripts = part.codePoints().toArray().map { Character.UnicodeScript.of(it) }
            // Han goes with Japanese as well as Chinese, so it neither settles nor spoils it.
            .filter { it != Character.UnicodeScript.COMMON && it != Character.UnicodeScript.INHERITED && it != Character.UnicodeScript.HAN }
        val languages = scripts.map { byScript[it] }.distinct()
        languages.singleOrNull()?.takeIf { scripts.size >= 2 }
    }.distinct().singleOrNull()

    /**
     * Whether an edition's title is that of the book. The ISBN that comes with a search result is of any
     * edition of the work: for The Hobbit it was the Irish one. Small differences in spelling, as in
     * titles written from another script, are allowed.
     */
    fun sameTitle(book: String, edition: String): Boolean {
        val theirs = plain(edition)
        if (theirs.isEmpty()) return false
        return (book.split('|') + book).map(::plain).filter { it.isNotEmpty() }.any { ours ->
            ours == theirs || ours.startsWith("$theirs ") || theirs.startsWith("$ours ") ||
                distance(ours, theirs) <= minOf(ours.length, theirs.length) * 15 / 100
        }
    }

    private val marks = Regex("\\p{Mn}+")

    private fun plain(title: String): String {
        val name = BookKeys.stripSeries(title)
        val main = name.substringBefore(':').ifBlank { name }
        val latin = main.all { Character.UnicodeScript.of(it.code) in setOf(Character.UnicodeScript.LATIN, Character.UnicodeScript.COMMON, Character.UnicodeScript.INHERITED) }
        // In other scripts the marks are vowels.
        return BookKeys.normalize(if (latin) Normalizer.normalize(main, Normalizer.Form.NFD).replace(marks, "") else main)
    }

    /** How many letters have to be added, dropped or changed. */
    private fun distance(a: String, b: String): Int {
        var row = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val next = IntArray(b.length + 1)
            next[0] = i
            for (j in 1..b.length) {
                next[j] = minOf(row[j] + 1, next[j - 1] + 1, row[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
            }
            row = next
        }
        return row[b.length]
    }

    /** [book] with a language that was looked up, unless the user has set or cleared it. */
    fun filled(book: Book, found: String?): Book =
        if (!found.isNullOrEmpty() && book.language == null) book.copy(language = found) else book

    /**
     * [book] after its language was edited in a sheet that opened showing [before]. Left alone when the
     * user didn't change it, so one filled in meanwhile stays.
     */
    fun edited(book: Book, before: String?, picked: String?): Book =
        if (picked == before) book else book.copy(language = picked ?: CLEARED)
}
