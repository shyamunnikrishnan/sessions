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
    version = 8,
    exportSchema = true,
    // 2: page progress (books.total_pages, books.start_page, sessions.end_page).
    // 3: reading again (past_reads, sessions.read_id, adjustments.read_id), see MIGRATION_2_3.
    // 4: the language of a book (books.language).
    // 5: the words in a book (books.word_count).
    // 6: the last page read and the pages skipped (end_page and skipped_pages on books and past_reads), and
    //    what the words cover (books.words_of_part).
    // 7: the page a session began at (sessions.from_page).
    // 8: time added to a session or taken off it (sessions.adjusted_seconds), and short breaks in it (sessions.paused_seconds).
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

        /** Only adds a column, empty for every book already here. */
        val SQL_4_5 = listOf("ALTER TABLE `books` ADD COLUMN `word_count` INTEGER")

        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) = SQL_4_5.forEach(db::execSQL)
        }

        /** Only adds columns, empty for every book and read already here, whose word counts are of the whole book. */
        val SQL_5_6 = listOf(
            "ALTER TABLE `books` ADD COLUMN `end_page` INTEGER",
            "ALTER TABLE `books` ADD COLUMN `skipped_pages` TEXT",
            "ALTER TABLE `books` ADD COLUMN `words_of_part` INTEGER NOT NULL DEFAULT 0",
            "ALTER TABLE `past_reads` ADD COLUMN `end_page` INTEGER",
            "ALTER TABLE `past_reads` ADD COLUMN `skipped_pages` TEXT",
        )

        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) = SQL_5_6.forEach(db::execSQL)
        }

        /** Only adds a column, empty for every session already here: each began where the reader was. */
        val SQL_6_7 = listOf("ALTER TABLE `sessions` ADD COLUMN `from_page` INTEGER")

        private val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) = SQL_6_7.forEach(db::execSQL)
        }

        /** Only adds columns, 0 for every session already here. What was added or taken off by hand before stays in adjustments. */
        val SQL_7_8 = listOf(
            "ALTER TABLE `sessions` ADD COLUMN `adjusted_seconds` INTEGER NOT NULL DEFAULT 0",
            "ALTER TABLE `sessions` ADD COLUMN `paused_seconds` INTEGER NOT NULL DEFAULT 0",
        )

        private val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) = SQL_7_8.forEach(db::execSQL)
        }

        fun create(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "reading_clock.db")
                .addMigrations(MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8).build()
    }
}
