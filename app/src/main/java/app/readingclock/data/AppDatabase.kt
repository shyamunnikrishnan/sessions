package app.readingclock.data

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [Book::class, Session::class, Adjustment::class, DailyGoal::class, PastRead::class],
    version = 4,
    exportSchema = true,
    // 2: page progress (books.total_pages, books.start_page, sessions.end_page).
    // 3: reading again (past_reads, sessions.read_id, adjustments.read_id), see MIGRATION_2_3.
    // 4: the language of a book (books.language).
    autoMigrations = [AutoMigration(from = 1, to = 2)],
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun books(): BookDao
    abstract fun reads(): ReadDao
    abstract fun sessions(): SessionDao
    abstract fun adjustments(): AdjustmentDao
    abstract fun dailyGoals(): DailyGoalDao
    abstract fun backup(): BackupDao

    companion object {
        /** Tables whose changes redraw the clock. */
        val TIMER_TABLES = arrayOf("books", "sessions", "adjustments", "daily_goals")

        /**
         * Only adds: no table is copied and no row is changed, so every book already here is one
         * read. That is why read_id has no foreign key, which would mean rebuilding both tables.
         */
        val SQL_2_3 = listOf(
            "CREATE TABLE IF NOT EXISTS `past_reads` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`book_id` INTEGER NOT NULL, `created_epoch_ms` INTEGER NOT NULL, `finished_epoch_ms` INTEGER, `start_page` INTEGER, " +
                "FOREIGN KEY(`book_id`) REFERENCES `books`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
            "CREATE INDEX IF NOT EXISTS `index_past_reads_book_id` ON `past_reads` (`book_id`)",
            "ALTER TABLE `sessions` ADD COLUMN `read_id` INTEGER",
            "ALTER TABLE `adjustments` ADD COLUMN `read_id` INTEGER",
        )

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) = SQL_2_3.forEach(db::execSQL)
        }

        /** Only adds a column, empty for every book already here. */
        val SQL_3_4 = listOf("ALTER TABLE `books` ADD COLUMN `language` TEXT")

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) = SQL_3_4.forEach(db::execSQL)
        }

        fun create(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "reading_clock.db").addMigrations(MIGRATION_2_3, MIGRATION_3_4).build()
    }
}
