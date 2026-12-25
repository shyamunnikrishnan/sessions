package app.readingclock.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query

/** Whole-table writes, used only to restore a backup. Rows keep the ids they come with. */
@Dao
interface BackupDao {
    @Query("DELETE FROM sessions")
    suspend fun clearSessions()

    @Query("DELETE FROM adjustments")
    suspend fun clearAdjustments()

    @Query("DELETE FROM daily_goals")
    suspend fun clearGoals()

    @Query("DELETE FROM past_reads")
    suspend fun clearReads()

    @Query("DELETE FROM books")
    suspend fun clearBooks()

    @Insert
    suspend fun insertBooks(books: List<Book>)

    @Insert
    suspend fun insertReads(reads: List<PastRead>)

    @Insert
    suspend fun insertSessions(sessions: List<Session>)

    @Insert
    suspend fun insertAdjustments(adjustments: List<Adjustment>)

    @Insert
    suspend fun insertGoals(goals: List<DailyGoal>)
}
