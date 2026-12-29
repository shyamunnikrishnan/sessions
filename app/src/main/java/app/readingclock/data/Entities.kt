package app.readingclock.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/** The database tables. */

object BookStatus {
    const val READING = "reading"
    const val FINISHED = "finished"
    const val ARCHIVED = "archived"
}

/** A book and its latest read. Earlier reads that were finished are [PastRead]s. */
@Entity(tableName = "books")
data class Book(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val author: String = "",
    @ColumnInfo(name = "cover_url") val coverUrl: String? = null,
    /** Hex colour such as "#A94F35", from the six-colour spine palette. */
    @ColumnInfo(name = "spine_color") val spineColor: String,
    val isbn: String? = null,
    val status: String = BookStatus.READING,
    /** When it was added, or started again. The Rolodex shows the newest first. */
    @ColumnInfo(name = "created_epoch_ms") val createdEpochMs: Long,
    @ColumnInfo(name = "finished_epoch_ms") val finishedEpochMs: Long? = null,
    /** Pages in the user's edition, typed in or from book data. Null = never set, 0 = cleared by the user. Read it through TotalPages. */
    @ColumnInfo(name = "total_pages") val totalPages: Int? = null,
    /** Page the book was at when page tracking began. Null = not set. */
    @ColumnInfo(name = "start_page") val startPage: Int? = null,
    /** ISO 639 code such as "ml". Null = never set, empty = cleared by the user. Read it through Languages. */
    val language: String? = null,
    /** Words in the book, typed in. Null = not set. Read it through WordCount. */
    @ColumnInfo(name = "word_count") val wordCount: Int? = null,
    /** The last page read, where the rest is skipped. Null = the last page of the book. Read it through EndPage. */
    @ColumnInfo(name = "end_page") val endPage: Int? = null,
    /** Stretches in between that aren't read, as "120-164,200-210". Null = none. Read them through SkippedPages. */
    @ColumnInfo(name = "skipped_pages") val skippedPages: String? = null,
    /** [wordCount] covers only the pages read, from [startPage] to [endPage] without [skippedPages], not the whole book. */
    @ColumnInfo(name = "words_of_part", defaultValue = "0") val wordsOfPart: Boolean = false,
)

/**
 * A finished read of a book that has been started again since. Its sessions and adjustments point
 * here; those of the latest read have no read id, so a book read once needs no row.
 */
@Entity(
    tableName = "past_reads",
    foreignKeys = [
        ForeignKey(
            entity = Book::class,
            parentColumns = ["id"],
            childColumns = ["book_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("book_id")],
)
data class PastRead(
    /** In the order the reads happened. */
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "book_id") val bookId: Long,
    /** As [Book.createdEpochMs]: when the book was put on the list for this read. */
    @ColumnInfo(name = "created_epoch_ms") val createdEpochMs: Long,
    @ColumnInfo(name = "finished_epoch_ms") val finishedEpochMs: Long? = null,
    /** As [Book.startPage], for this read. */
    @ColumnInfo(name = "start_page") val startPage: Int? = null,
    /** As [Book.endPage], for this read. */
    @ColumnInfo(name = "end_page") val endPage: Int? = null,
    /** As [Book.skippedPages], for this read. */
    @ColumnInfo(name = "skipped_pages") val skippedPages: String? = null,
)

@Entity(
    tableName = "sessions",
    foreignKeys = [
        ForeignKey(
            entity = Book::class,
            parentColumns = ["id"],
            childColumns = ["book_id"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [Index("day_key"), Index("book_id"), Index("end_epoch_ms")],
)
data class Session(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** Reading day of [startEpochMs], fixed when the session starts. */
    @ColumnInfo(name = "day_key") val dayKey: String,
    @ColumnInfo(name = "book_id") val bookId: Long? = null,
    @ColumnInfo(name = "start_epoch_ms") val startEpochMs: Long,
    /** Null while the session is running. At most one session is running at a time. */
    @ColumnInfo(name = "end_epoch_ms") val endEpochMs: Long? = null,
    /** Page reached when the session stopped. Null when the user skipped it. */
    @ColumnInfo(name = "end_page") val endPage: Int? = null,
    /** The [PastRead] it belongs to. Null = the book's latest read. Always one of [bookId]'s own reads. */
    @ColumnInfo(name = "read_id") val readId: Long? = null,
    /** Page it began at, if the user said so. Null = where the reader was. Read it through PageTrail. */
    @ColumnInfo(name = "from_page") val fromPage: Int? = null,
    /** Taken off (negative) or added with −30s and +30s. The start and end stay true. Read the length through SessionLength. */
    @ColumnInfo(name = "adjusted_seconds", defaultValue = "0") val adjustedSeconds: Long = 0,
    /** Short breaks after which the same session went on ([app.readingclock.domain.ShortBreak]). Not part of its length. */
    @ColumnInfo(name = "paused_seconds", defaultValue = "0") val pausedSeconds: Long = 0,
)

/** Time added to a day or taken off it, from before 2.0. Since then it belongs to a session: [Session.adjustedSeconds]. */
@Entity(
    tableName = "adjustments",
    foreignKeys = [
        ForeignKey(
            entity = Book::class,
            parentColumns = ["id"],
            childColumns = ["book_id"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [Index("day_key"), Index("book_id")],
)
data class Adjustment(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "day_key") val dayKey: String,
    @ColumnInfo(name = "book_id") val bookId: Long? = null,
    @ColumnInfo(name = "delta_seconds") val deltaSeconds: Long,
    @ColumnInfo(name = "created_epoch_ms") val createdEpochMs: Long,
    /** As [Session.readId]. */
    @ColumnInfo(name = "read_id") val readId: Long? = null,
)

/**
 * The goal in force for a reading day. Past days never change.
 * 0 seconds means the day had no goal.
 */
@Entity(tableName = "daily_goals")
data class DailyGoal(
    @PrimaryKey @ColumnInfo(name = "day_key") val dayKey: String,
    @ColumnInfo(name = "goal_seconds") val goalSeconds: Long,
)
