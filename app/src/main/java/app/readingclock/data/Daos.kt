package app.readingclock.data

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface BookDao {
    @Insert
    suspend fun insert(book: Book): Long

    @Update
    suspend fun update(book: Book)

    @androidx.room.Delete
    suspend fun delete(book: Book)

    @Query("SELECT * FROM books WHERE id = :id")
    suspend fun get(id: Long): Book?

    @Query("SELECT * FROM books WHERE status = 'reading' ORDER BY created_epoch_ms DESC")
    fun observeReading(): Flow<List<Book>>

    @Query("SELECT * FROM books ORDER BY created_epoch_ms DESC")
    fun observeAll(): Flow<List<Book>>

    @Query("SELECT * FROM books")
    suspend fun all(): List<Book>
}

/** Earlier reads of books that were started again. The latest read is the book itself. */
@Dao
interface ReadDao {
    @Insert
    suspend fun insert(read: PastRead): Long

    @Update
    suspend fun update(read: PastRead)

    @Delete
    suspend fun delete(read: PastRead)

    @Query("SELECT * FROM past_reads WHERE id = :id")
    suspend fun get(id: Long): PastRead?

    @Query("SELECT * FROM past_reads WHERE book_id = :bookId ORDER BY id DESC LIMIT 1")
    suspend fun lastOf(bookId: Long): PastRead?

    @Query("SELECT * FROM past_reads ORDER BY id")
    suspend fun all(): List<PastRead>

    @Query("SELECT * FROM past_reads ORDER BY id")
    fun observeAll(): Flow<List<PastRead>>

    /** Sessions and adjustments of a book's latest read. */
    @Query(
        "SELECT (SELECT COUNT(*) FROM sessions WHERE book_id = :bookId AND read_id IS NULL) + " +
            "(SELECT COUNT(*) FROM adjustments WHERE book_id = :bookId AND read_id IS NULL)",
    )
    suspend fun entriesInLatest(bookId: Long): Int

    /** Moves a book's entries from one read to another; null is the latest read. */
    @Query("UPDATE sessions SET read_id = :to WHERE book_id = :bookId AND read_id IS :from")
    suspend fun moveSessions(bookId: Long, from: Long?, to: Long?)

    @Query("UPDATE adjustments SET read_id = :to WHERE book_id = :bookId AND read_id IS :from")
    suspend fun moveAdjustments(bookId: Long, from: Long?, to: Long?)

    @Query("UPDATE sessions SET read_id = NULL WHERE book_id = :bookId")
    suspend fun clearSessions(bookId: Long)

    @Query("UPDATE adjustments SET read_id = NULL WHERE book_id = :bookId")
    suspend fun clearAdjustments(bookId: Long)
}

@Dao
interface SessionDao {
    @Insert
    suspend fun insert(session: Session): Long

    @Update
    suspend fun update(session: Session)

    @Delete
    suspend fun delete(session: Session)

    @Query("SELECT * FROM sessions WHERE end_epoch_ms IS NULL ORDER BY start_epoch_ms DESC LIMIT 1")
    suspend fun active(): Session?

    @Query(
        "SELECT COALESCE(SUM(MAX(end_epoch_ms - start_epoch_ms + (adjusted_seconds - paused_seconds) * 1000, 0)), 0) FROM sessions " +
            "WHERE day_key = :dayKey AND end_epoch_ms IS NOT NULL",
    )
    suspend fun closedMsForDay(dayKey: String): Long

    /** Closed-session milliseconds per reading day in [fromKey, toKey]; days with none are absent. */
    @Query(
        "SELECT day_key, SUM(MAX(end_epoch_ms - start_epoch_ms + (adjusted_seconds - paused_seconds) * 1000, 0)) AS total FROM sessions " +
            "WHERE day_key BETWEEN :fromKey AND :toKey AND end_epoch_ms IS NOT NULL GROUP BY day_key",
    )
    suspend fun closedMsByDay(fromKey: String, toKey: String): List<DayTotal>

    @Query("SELECT * FROM sessions WHERE day_key = :dayKey ORDER BY start_epoch_ms")
    suspend fun ofDay(dayKey: String): List<Session>

    @Query("SELECT * FROM sessions ORDER BY start_epoch_ms")
    suspend fun all(): List<Session>

    @Query("SELECT * FROM sessions ORDER BY start_epoch_ms")
    fun observeAll(): Flow<List<Session>>

    @Query("SELECT * FROM sessions ORDER BY start_epoch_ms DESC LIMIT 1")
    suspend fun last(): Session?

    @Query("SELECT * FROM sessions WHERE id = :id")
    suspend fun get(id: Long): Session?

    /** The finished sessions of a book's latest read, oldest first. */
    @Query("SELECT * FROM sessions WHERE book_id = :bookId AND read_id IS NULL AND end_epoch_ms IS NOT NULL ORDER BY start_epoch_ms")
    suspend fun closedForBook(bookId: Long): List<Session>
}

@Dao
interface AdjustmentDao {
    @Insert
    suspend fun insert(adjustment: Adjustment): Long

    @Delete
    suspend fun delete(adjustment: Adjustment)

    @Query("SELECT COALESCE(SUM(delta_seconds), 0) FROM adjustments WHERE day_key = :dayKey")
    suspend fun sumSecondsForDay(dayKey: String): Long

    /** Adjustment seconds per reading day in [fromKey, toKey]; days with none are absent. */
    @Query(
        "SELECT day_key, SUM(delta_seconds) AS total FROM adjustments " +
            "WHERE day_key BETWEEN :fromKey AND :toKey GROUP BY day_key",
    )
    suspend fun secondsByDay(fromKey: String, toKey: String): List<DayTotal>

    @Query("SELECT * FROM adjustments ORDER BY created_epoch_ms")
    suspend fun all(): List<Adjustment>

    @Query("SELECT * FROM adjustments ORDER BY created_epoch_ms")
    fun observeAll(): Flow<List<Adjustment>>

    @Update
    suspend fun update(adjustment: Adjustment)

    @Query("SELECT * FROM adjustments WHERE id = :id")
    suspend fun get(id: Long): Adjustment?
}

@Dao
interface DailyGoalDao {
    @Query("SELECT * FROM daily_goals WHERE day_key = :dayKey")
    suspend fun get(dayKey: String): DailyGoal?

    /** Records a day's goal on its first activity; does nothing if the day already has one. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIfAbsent(goal: DailyGoal)

    @Upsert
    suspend fun upsert(goal: DailyGoal)

    @Query("SELECT * FROM daily_goals ORDER BY day_key")
    suspend fun all(): List<DailyGoal>

    @Query("SELECT * FROM daily_goals ORDER BY day_key")
    fun observeAll(): Flow<List<DailyGoal>>
}

/** One reading day's summed value from a grouped query; the unit depends on the query. */
data class DayTotal(
    @ColumnInfo(name = "day_key") val dayKey: String,
    val total: Long,
)
