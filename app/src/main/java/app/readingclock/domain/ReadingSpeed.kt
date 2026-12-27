package app.readingclock.domain

import app.readingclock.data.Adjustment
import app.readingclock.data.Book
import app.readingclock.data.BookStatus
import app.readingclock.data.PastRead
import app.readingclock.data.Session
import app.readingclock.data.Settings

/** Words a minute worked out from [books] finished books. */
data class WorkedOutSpeed(val wordsPerMinute: Int, val books: Int)

enum class SpeedMessage { WAIT, SHOW, OVER }

/** How fast the user reads, in words a minute. Kept free of Android so it can be unit-tested. */
object ReadingSpeed {
    /** One book says more about the book than about the reader. */
    const val MIN_BOOKS = 2

    /** What can be typed. */
    val PLAUSIBLE = 50..1500

    /** [Pages.MAX_GUESSED_PER_HOUR] at 280 words a page. */
    private const val MAX_WORDS_PER_MINUTE = 700

    /** The share of a book's pages that must have been read with the clock running. */
    private const val MIN_TIMED = 0.8

    /**
     * All words over all minutes of the finished reads that have a word count and were mostly timed, or
     * null for fewer than [MIN_BOOKS] books. "Mostly timed" means: the whole read is no faster than 150
     * pages an hour, or 700 words a minute, and neither are the stretches between noted pages that make
     * up four fifths of it. A read of only a part of the book counts for the words of that part
     * ([WordCount.ofRead]), and pages that were read again count again.
     */
    fun workedOut(books: List<Book>, past: List<PastRead>, sessions: List<Session>, adjustments: List<Adjustment>): WorkedOutSpeed? {
        val counted = books.filter { WordCount.known(it) != null }
        if (counted.size < MIN_BOOKS) return null
        val latest = counted.associateBy { it.id }
        val sessionsOf = sessions.filter { it.endEpochMs != null }.groupBy { it.bookId to it.readId }
        val adjustmentsOf = adjustments.groupBy { it.bookId to it.readId }
        val reads = counted.flatMap { Reads.of(it, past) }.filter { it.book.status == BookStatus.FINISHED }.mapNotNull { read ->
            val key = read.book.id to read.readId
            val own = sessionsOf[key].orEmpty()
            val seconds = own.sumOf { History.sessionSeconds(it, 0) } + adjustmentsOf[key].orEmpty().sumOf { it.deltaSeconds }
            val once = WordCount.ofRead(read.book, latest.getValue(read.book.id)) ?: return@mapNotNull null
            // What was read twice took its time twice.
            val words = once * (1 + Pages.readTwiceShare(read.book, own, read.readId))
            if (seconds < Pages.MIN_SECONDS || words * 60 / seconds > MAX_WORDS_PER_MINUTE) return@mapNotNull null
            if (Pages.timedShare(read.book, own, read.readId, seconds)?.let { it < MIN_TIMED } == true) return@mapNotNull null
            Triple(read.book.id, words, seconds)
        }
        val ids = reads.distinctBy { it.first }.size
        if (ids < MIN_BOOKS) return null
        return WorkedOutSpeed(Math.round(reads.sumOf { it.second } * 60 / reads.sumOf { it.third }).toInt().coerceAtLeast(1), ids)
    }

    /**
     * What to do about the message that a speed was worked out. It comes once, when there is a speed for
     * the first time, and not again when that changes, or goes and comes back. Someone who already went
     * back to a figure of their own knows about it, so then it is over without a message.
     */
    fun message(told: Boolean, settings: Settings, workedOut: WorkedOutSpeed?): SpeedMessage = when {
        told -> SpeedMessage.OVER
        workedOut == null -> SpeedMessage.WAIT
        settings.ownReadingSpeed && settings.readingSpeed != null -> SpeedMessage.OVER
        else -> SpeedMessage.SHOW
    }

    /** The speed to go by: the one worked out, unless the user prefers the one typed. Null when neither is known. */
    fun inUse(settings: Settings, workedOut: WorkedOutSpeed?): Int? =
        if (settings.ownReadingSpeed) settings.readingSpeed ?: workedOut?.wordsPerMinute else workedOut?.wordsPerMinute ?: settings.readingSpeed
}

/** The words in a book, as typed by the user. */
object WordCount {
    /** The field takes 7 digits. */
    fun known(book: Book): Int? = book.wordCount?.takeIf { it > 0 }

    /** Words on an average page; null without the count or the pages it covers. */
    fun aPage(book: Book): Double? {
        val pages = if (book.wordsOfPart) PagesToRead.inAll(book) else TotalPages.known(book)?.let { it - StartPage.FIRST }
        return known(book)?.takeIf { pages != null && pages > 0 }?.let { it.toDouble() / pages!! }
    }

    /**
     * The words of one finished read. [read] is the book as it stood in that read, and [latest] as it
     * stands now, whose pages a count of only a part goes by. A count of the whole book gives a part its
     * share of the pages, which takes the total to know.
     */
    fun ofRead(read: Book, latest: Book): Double? {
        val words = known(read)?.toDouble() ?: return null
        if (read.wordsOfPart) {
            val pages = PagesToRead.inAll(read)
            val counted = PagesToRead.inAll(latest)
            return if (pages == null || counted == null || pages == counted) words else (words * pages / counted).takeIf { it > 0 }
        }
        if (!PagesToRead.isPart(read)) return words
        val total = TotalPages.known(read) ?: return null
        return (words * PagesToRead.of(read).between(StartPage.known(read) ?: 0, EndPage.known(read) ?: total) / total).takeIf { it > 0 }
    }

    /** [book] after its count was edited in a sheet that opened showing [before]. Left alone when nothing changed. */
    fun edited(book: Book, before: Int?, typed: Int?): Book = if (typed == before) book else book.copy(wordCount = typed)
}
