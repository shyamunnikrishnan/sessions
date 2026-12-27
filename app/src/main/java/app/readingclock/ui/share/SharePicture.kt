package app.readingclock.ui.share

import app.readingclock.data.Book
import app.readingclock.domain.Durations
import app.readingclock.domain.MonthTime
import app.readingclock.domain.ReadSummary
import app.readingclock.domain.Report
import app.readingclock.domain.Stats
import app.readingclock.domain.TimeLines
import app.readingclock.domain.TimePart
import app.readingclock.domain.TotalPages
import app.readingclock.ui.formatLongDay
import app.readingclock.ui.formatShortDay
import app.readingclock.ui.monthYear
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

/** A figure in a picture. The [main] one, the time, is in the accent colour. */
data class PictureFact(val label: String, val value: String, val main: Boolean = false)

/**
 * What a shared picture says, taken from what the screen it was opened on shows. Facts with nothing to
 * say are left out. [PicturePainter] draws it.
 */
sealed interface SharePicture {
    val facts: List<PictureFact>

    /** Without the app's name, since that can be left out of the picture too. */
    val fileName: String

    /** The picture in words, for screen readers and for apps that take a description. */
    val description: String

    /** The same without the time spent reading, or null when that is all there is to show. */
    fun withoutTime(): SharePicture?

    /** One read of a book. */
    data class OfBook(
        val book: Book,
        /** "21h", "14m": one part a line. Empty when it is left out. */
        val time: List<String>,
        /** The author, and which read it was if there were more. */
        val byline: String,
        override val facts: List<PictureFact>,
        override val fileName: String,
    ) : SharePicture {
        override val description: String
            get() = sentences(
                book.title + (if (book.author.isBlank()) "" else " by ${book.author.trim()}"),
                byline.substringAfter(" · ", byline).takeIf { it != book.author.trim() && it.isNotEmpty() },
                time.takeIf { it.isNotEmpty() }?.let { it.joinToString(" ") + " spent reading" },
                *facts.map(::inWords).toTypedArray(),
            )

        override fun withoutTime() = copy(time = emptyList())
    }

    /** A month, a year or all time: a headline, a wall of covers and the figures. */
    data class OfPeriod(
        val headline: String,
        val caption: String?,
        /** The caption may stand beside the headline rather than under it. */
        val captionBeside: Boolean,
        /** Every book finished, or without one the book most read. Empty when there is no book to show. */
        val covers: List<Book>,
        /** A book to name under the covers: what it is, and which. */
        val named: Pair<String, Book>?,
        /** The time in large type, in place of the covers when there are none. Empty otherwise. */
        val time: List<String>,
        override val facts: List<PictureFact>,
        override val fileName: String,
        /** A month's line: the time of its books. Empty when it has none. */
        val line: List<TimePart> = emptyList(),
        /** A year's months up to today. With covers they are bars, if there are any to show. */
        val months: List<MonthTime> = emptyList(),
        /** A year drawn as a line for each month, without its covers. */
        val asLines: Boolean = false,
        /** A book worth a mention that would be taken for the one whose cover stands over its name. It is only in [description]. */
        val inWords: Pair<String, Book>? = null,
    ) : SharePicture {
        /** Whether the year has bars over its covers. */
        val bars: Boolean get() = !asLines && named == null && facts.any { it.main } && TimeLines.hasBars(covers.size, months)

        override val description: String
            get() = sentences(
                listOfNotNull(headline, caption).joinToString(" "),
                time.takeIf { it.isNotEmpty() }?.let { it.joinToString(" ") + " spent reading" },
                *facts.map(::inWords).toTypedArray(),
                // With nothing finished the only cover is the one that is named.
                if (covers.isEmpty() || facts.none { "finished" in it.label } || covers.size > MAX_TITLES) null else "Finished: " + covers.joinToString { it.title },
                // One that is named as finished is in the line before.
                named?.takeIf { it.first != FINISHED }?.let { (label, book) -> "$label: ${book.title}" },
                inWords?.let { (label, book) -> "$label: ${book.title}" },
            )

        override fun withoutTime() = if (covers.isEmpty() || facts.none { it.main }) null else copy(facts = facts.filterNot { it.main }, line = emptyList())

        /** The same as lines, naming and showing no book, or null when there are too few months for it. The time is all it shows, so it stays. */
        fun withoutCovers(): OfPeriod? =
            if (covers.isEmpty() || !TimeLines.canStandAlone(months)) null else copy(covers = emptyList(), named = null, asLines = true)
    }

    companion object {
        fun of(book: Book, read: ReadSummary): OfBook {
            val s = read.summary
            val pages = TotalPages.known(book)
            // The year once, unless the read runs into the next one.
            val sameYear = s.firstDay.take(4) == s.lastDay.take(4)
            val facts = listOfNotNull(
                if (s.firstDay == s.lastDay) null else PictureFact("Started", if (sameYear) formatShortDay(s.firstDay) else formatLongDay(s.firstDay)),
                PictureFact(if (s.finished) "Finished" else "Last read", formatLongDay(s.lastDay)),
                // Of a book read in one day the date says it already.
                if (s.firstDay == s.lastDay) null else PictureFact(plural(s.days, "Day read", "Days read"), number(s.days)),
                // Not the sessions: that word is also the app's name, just under the figures.
                // The length of the book would claim too much for a read of only a part.
                s.pagesOfPart?.let { PictureFact(plural(it, "Page read", "Pages read"), number(it)) }
                    ?: pages?.let { PictureFact(plural(it, "Page", "Pages"), number(it)) },
            )
            val author = book.author.trim()
            return OfBook(
                book = book,
                time = Durations.short(s.seconds).split(" "),
                byline = listOfNotNull(author.ifEmpty { null }, read.label.takeIf { read.of > 1 }).joinToString(" · "),
                facts = facts,
                fileName = fileName(book.title, "book"),
            )
        }

        fun of(report: Report): OfPeriod {
            val read = report.mostRead?.let { "Most read" to it }
                ?: report.onlyBook?.takeIf { only -> report.finishes.none { it.book.id == only.id } }?.let { "Book read" to it }
            // A name under a single cover reads as that book's title, so it has to be.
            val only = report.finishes.singleOrNull()?.book?.takeIf { read != null && it.id != read.second.id }
            val named = if (only != null) FINISHED to only else read
            return period(
                headline = report.month.month.getDisplayName(TextStyle.FULL, Locale.US),
                caption = if (report.soFar) "${report.month.year}, so far" else "${report.month.year}",
                captionBeside = false,
                finished = report.finishes.map { it.book },
                named = named,
                seconds = report.seconds,
                daysRead = report.daysRead,
                pages = 0,
                fileName = "reading-${report.month}",
            ).let { it.copy(line = if (it.covers.isEmpty()) emptyList() else TimeLines.partsOfMonth(report.finishes.map { f -> f.book }, report.mostRead, report.books, report.seconds), inWords = if (only != null) read else null) }
        }

        fun of(stats: Stats): OfPeriod {
            // The list of most-read books is on the page from two rows on.
            val mostRead = stats.books.firstOrNull()?.book?.takeIf { stats.books.size > 1 || stats.unassignedSeconds > 0 }
            val since = stats.firstKey?.let { "since ${LocalDate.parse(it).format(monthYear)}" }
            return period(
                headline = stats.year?.toString() ?: "All time",
                caption = if (stats.year == null) since else if (stats.soFar) "so far" else null,
                captionBeside = stats.year != null,
                finished = stats.finishes.map { it.book },
                // A year is about its wall. The book most read stands in only when nothing was finished.
                named = mostRead?.takeIf { stats.finishes.isEmpty() }?.let { "Most read" to it },
                seconds = stats.seconds,
                daysRead = stats.daysRead,
                pages = stats.pages,
                fileName = "reading-" + (stats.year ?: "all-time"),
            ).copy(months = stats.monthTimes)
        }

        private fun period(
            headline: String, caption: String?, captionBeside: Boolean, finished: List<Book>, named: Pair<String, Book>?,
            seconds: Long, daysRead: Int, pages: Int, fileName: String,
        ): OfPeriod {
            val covers = finished.ifEmpty { listOfNotNull(named?.second) }
            val facts = listOfNotNull(
                if (finished.isEmpty()) null else PictureFact(plural(finished.size, "Book finished", "Books finished"), number(finished.size)),
                if (seconds > 0) PictureFact("Time read", hours(seconds), main = true) else null,
                if (daysRead > 0) PictureFact(plural(daysRead, "Day read", "Days read"), number(daysRead)) else null,
                if (pages > 0) PictureFact(plural(pages, "Page read", "Pages read"), number(pages)) else null,
            )
            return OfPeriod(
                headline, caption, captionBeside, covers, named,
                time = if (covers.isEmpty()) hours(seconds).split(" ") else emptyList(),
                facts = if (covers.isEmpty()) facts.filterNot { it.main } else facts,
                fileName = fileName,
            )
        }

        private const val FINISHED = "Finished"

        /** How many titles the description lists. */
        private const val MAX_TITLES = 12

        /** As elsewhere in the app; from 100 hours on the minutes only take up room. */
        private fun hours(seconds: Long): String =
            if (seconds >= 100 * 3600L) "${"%,d".format(Locale.US, seconds / 3600)}h" else Durations.short(seconds)

        private fun number(n: Int) = "%,d".format(Locale.US, n)
        private fun plural(n: Int, one: String, many: String) = if (n == 1) one else many
        private fun inWords(fact: PictureFact) = "${fact.label}: ${fact.value}"
        private fun sentences(vararg parts: String?) = parts.filterNotNull().joinToString(". ", postfix = ".")

        /** Letters and digits of any script, joined by dashes, and short enough for any file system. */
        internal fun fileName(title: String, fallback: String): String {
            val words = title.lowercase(Locale.ROOT).replace(Regex("['’]"), "").split(Regex("[^\\p{L}\\p{M}\\p{N}]+")).filter { it.isNotEmpty() }
            val name = StringBuilder()
            for (word in words) {
                if (name.length + word.length + 1 > MAX_NAME) break
                if (name.isNotEmpty()) name.append('-')
                name.append(word)
            }
            return name.toString().ifEmpty { fallback }
        }

        private const val MAX_NAME = 50
    }
}
