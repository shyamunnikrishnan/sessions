package app.readingclock.data

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File
import java.sql.Connection
import java.sql.DriverManager

/** Runs the real statements of the migration in SQLite, on databases made from the exported schemas. */
class MigrationTest {
    private val tables = listOf("books", "sessions", "adjustments", "daily_goals")

    private fun schema(version: Int): JSONObject =
        JSONObject(File("schemas/app.readingclock.data.AppDatabase/$version.json").readText()).getJSONObject("database")

    private fun JSONArray.objects() = (0 until length()).map { getJSONObject(it) }

    private fun create(version: Int): Connection = DriverManager.getConnection("jdbc:sqlite::memory:").also { db ->
        db.run("PRAGMA foreign_keys = ON")
        schema(version).getJSONArray("entities").objects().forEach { e ->
            val name = e.getString("tableName")
            db.run(e.getString("createSql").replace("\${TABLE_NAME}", name))
            e.optJSONArray("indices")?.objects()?.forEach { db.run(it.getString("createSql").replace("\${TABLE_NAME}", name)) }
        }
    }

    private fun Connection.run(sql: String) = createStatement().use { it.execute(sql) }

    private fun Connection.rows(sql: String): List<List<Any?>> = createStatement().use { s ->
        s.executeQuery(sql).use { r -> buildList { while (r.next()) add((1..r.metaData.columnCount).map { r.getObject(it) }) } }
    }

    /** As the 1.0 app left it: books with two reads, and entries of both. */
    private fun filled3(): Connection = create(3).apply {
        run("INSERT INTO books VALUES (1,'Emma','Jane Austen',NULL,'#A94F35','978','finished',10,20,401,12), (2,'ആടുജീവിതം','','https://x','#123456',NULL,'reading',11,NULL,0,NULL)")
        run("INSERT INTO past_reads VALUES (3,1,5,8,NULL), (4,1,8,9,2)")
        run("INSERT INTO sessions VALUES (1,'2026-12-01',1,100,200,30,3), (2,'2026-12-02',NULL,300,400,NULL,NULL), (9,'2026-12-03',2,500,NULL,NULL,NULL)")
        run("INSERT INTO adjustments VALUES (1,'2026-12-01',1,-30,150,4), (4,'2026-12-02',NULL,60,350,NULL)")
        run("INSERT INTO daily_goals VALUES ('2026-12-01',7200), ('2026-12-02',0)")
    }

    private fun filled(): Connection = create(2).apply {
        run("INSERT INTO books VALUES (1,'Emma','Jane Austen',NULL,'#A94F35','978',  'finished',10,20,401,12), (2,'Dune','','https://x','#123456',NULL,'reading',11,NULL,0,NULL), (5,'Old','',NULL,'#123456',NULL,'archived',12,NULL,NULL,NULL)")
        run("INSERT INTO sessions VALUES (1,'2026-12-01',1,100,200,30), (2,'2026-12-02',NULL,300,400,NULL), (9,'2026-12-03',2,500,NULL,NULL)")
        run("INSERT INTO adjustments VALUES (1,'2026-12-01',1,-30,150), (4,'2026-12-02',NULL,60,350)")
        run("INSERT INTO daily_goals VALUES ('2026-12-01',7200), ('2026-12-02',0)")
    }

    private fun Connection.migrate() = AppDatabase.SQL_2_3.forEach { run(it) }

    @Test fun everyRowIsKept() {
        val db = filled()
        // By name, so a column in another place would be noticed.
        val columns = tables.associateWith { t -> db.rows("PRAGMA table_info($t)").joinToString { it[1] as String } }
        fun all() = tables.associateWith { t -> db.rows("SELECT ${columns[t]} FROM $t ORDER BY 1") }
        val before = all()
        assertEquals(listOf(3, 3, 2, 2), tables.map { before.getValue(it).size })
        db.migrate()
        assertEquals(before, all())
        // Every book is one read.
        assertEquals(listOf(listOf(0)), db.rows("SELECT COUNT(*) FROM past_reads"))
        assertEquals(listOf(listOf(0)), db.rows("SELECT (SELECT COUNT(read_id) FROM sessions) + (SELECT COUNT(read_id) FROM adjustments)"))
    }

    @Test fun theResultIsWhatRoomExpects() {
        val migrated = filled().apply { migrate() }
        val fresh = create(3)
        for (table in tables + "past_reads") {
            for (pragma in listOf("table_info", "foreign_key_list", "index_list")) {
                assertEquals("$pragma of $table", fresh.rows("PRAGMA $pragma($table)"), migrated.rows("PRAGMA $pragma($table)"))
            }
        }
        assertEquals(schema(3).getJSONArray("entities").length(), tables.size + 1)
    }

    @Test fun theLanguageIsOnlyAdded() {
        val db = filled3()
        val all = tables + "past_reads"
        val columns = all.associateWith { t -> db.rows("PRAGMA table_info($t)").joinToString { it[1] as String } }
        fun contents() = all.associateWith { t -> db.rows("SELECT ${columns[t]} FROM $t ORDER BY 1") }
        val before = contents()
        assertEquals(listOf(2, 3, 2, 2, 2), all.map { before.getValue(it).size })
        AppDatabase.SQL_3_4.forEach { db.run(it) }
        assertEquals(before, contents())
        assertEquals(listOf(listOf(0)), db.rows("SELECT COUNT(language) FROM books"))
        // From 1.0, and from before reading again.
        val older = filled().apply { migrate(); AppDatabase.SQL_3_4.forEach { run(it) } }
        val fresh = create(4)
        for (table in all) for (pragma in listOf("table_info", "foreign_key_list", "index_list")) {
            assertEquals("$pragma of $table", fresh.rows("PRAGMA $pragma($table)"), db.rows("PRAGMA $pragma($table)"))
            assertEquals("$pragma of $table", fresh.rows("PRAGMA $pragma($table)"), older.rows("PRAGMA $pragma($table)"))
        }
        assertEquals(schema(4).getJSONArray("entities").length(), all.size)
    }

    @Test fun theWordCountIsOnlyAdded() {
        // As 1.1 to 1.3 left it.
        val db = filled3().apply { AppDatabase.SQL_3_4.forEach { run(it) }; run("UPDATE books SET language = 'en' WHERE id = 1") }
        val all = tables + "past_reads"
        val columns = all.associateWith { t -> db.rows("PRAGMA table_info($t)").joinToString { it[1] as String } }
        fun contents() = all.associateWith { t -> db.rows("SELECT ${columns[t]} FROM $t ORDER BY 1") }
        val before = contents()
        assertEquals(listOf(2, 3, 2, 2, 2), all.map { before.getValue(it).size })
        AppDatabase.SQL_4_5.forEach { db.run(it) }
        assertEquals(before, contents())
        assertEquals(listOf(listOf(0)), db.rows("SELECT COUNT(word_count) FROM books"))
        val fresh = create(5)
        for (table in all) for (pragma in listOf("table_info", "foreign_key_list", "index_list")) {
            assertEquals("$pragma of $table", fresh.rows("PRAGMA $pragma($table)"), db.rows("PRAGMA $pragma($table)"))
        }
        assertEquals(schema(5).getJSONArray("entities").length(), all.size)
    }

    @Test fun theEndPageIsOnlyAdded() {
        val all = tables + "past_reads"
        // From the released 1.3, and from a test version with word counts.
        val from4 = filled3().apply { AppDatabase.SQL_3_4.forEach { run(it) }; run("UPDATE books SET language = 'en' WHERE id = 1") }
        val from5 = filled3().apply { (AppDatabase.SQL_3_4 + AppDatabase.SQL_4_5).forEach { run(it) }; run("UPDATE books SET word_count = 155000 WHERE id = 1") }
        val fresh = create(6)
        for ((db, steps) in listOf(from4 to AppDatabase.SQL_4_5 + AppDatabase.SQL_5_6, from5 to AppDatabase.SQL_5_6)) {
            val columns = all.associateWith { t -> db.rows("PRAGMA table_info($t)").joinToString { it[1] as String } }
            fun contents() = all.associateWith { t -> db.rows("SELECT ${columns[t]} FROM $t ORDER BY 1") }
            val before = contents()
            assertEquals(listOf(2, 3, 2, 2, 2), all.map { before.getValue(it).size })
            steps.forEach { db.run(it) }
            assertEquals(before, contents())
            // No read ends early or skips a page, and every word count is of the whole book.
            assertEquals(listOf(listOf(0, 0, 0)), db.rows("SELECT COUNT(end_page), COUNT(skipped_pages), SUM(words_of_part) FROM books"))
            assertEquals(listOf(listOf(0, 0)), db.rows("SELECT COUNT(end_page), COUNT(skipped_pages) FROM past_reads"))
            for (table in all) for (pragma in listOf("table_info", "foreign_key_list", "index_list")) {
                assertEquals("$pragma of $table", fresh.rows("PRAGMA $pragma($table)"), db.rows("PRAGMA $pragma($table)"))
            }
        }
        assertEquals(schema(6).getJSONArray("entities").length(), all.size)
    }

    @Test fun thePageASessionBeganAtIsOnlyAdded() {
        // As 1.4 left it, with a part of a book and pages noted.
        val db = filled3().apply {
            (AppDatabase.SQL_3_4 + AppDatabase.SQL_4_5 + AppDatabase.SQL_5_6).forEach { run(it) }
            run("UPDATE books SET end_page = 380, skipped_pages = '120-164', word_count = 155000, words_of_part = 1 WHERE id = 1")
        }
        val all = tables + "past_reads"
        val columns = all.associateWith { t -> db.rows("PRAGMA table_info($t)").joinToString { it[1] as String } }
        fun contents() = all.associateWith { t -> db.rows("SELECT ${columns[t]} FROM $t ORDER BY 1") }
        val before = contents()
        assertEquals(listOf(2, 3, 2, 2, 2), all.map { before.getValue(it).size })
        AppDatabase.SQL_6_7.forEach { db.run(it) }
        assertEquals(before, contents())
        assertEquals(listOf(listOf(0)), db.rows("SELECT COUNT(from_page) FROM sessions"))
        val fresh = create(7)
        for (table in all) for (pragma in listOf("table_info", "foreign_key_list", "index_list")) {
            assertEquals("$pragma of $table", fresh.rows("PRAGMA $pragma($table)"), db.rows("PRAGMA $pragma($table)"))
        }
        assertEquals(schema(7).getJSONArray("entities").length(), all.size)
    }

    @Test fun theAdjustedAndPausedSecondsAreOnlyAdded() {
        // As 1.5 to 1.7 left it, with pages a session began at.
        val db = filled3().apply {
            (AppDatabase.SQL_3_4 + AppDatabase.SQL_4_5 + AppDatabase.SQL_5_6 + AppDatabase.SQL_6_7).forEach { run(it) }
            run("UPDATE sessions SET from_page = 12 WHERE id = 1")
        }
        val all = tables + "past_reads"
        val columns = all.associateWith { t -> db.rows("PRAGMA table_info($t)").joinToString { it[1] as String } }
        fun contents() = all.associateWith { t -> db.rows("SELECT ${columns[t]} FROM $t ORDER BY 1") }
        val before = contents()
        assertEquals(listOf(2, 3, 2, 2, 2), all.map { before.getValue(it).size })
        AppDatabase.SQL_7_8.forEach { db.run(it) }
        assertEquals(before, contents())
        assertEquals(listOf(listOf(0, 0, 3)), db.rows("SELECT SUM(adjusted_seconds), SUM(paused_seconds), COUNT(adjusted_seconds) FROM sessions"))
        val fresh = create(8)
        for (table in all) for (pragma in listOf("table_info", "foreign_key_list", "index_list")) {
            assertEquals("$pragma of $table", fresh.rows("PRAGMA $pragma($table)"), db.rows("PRAGMA $pragma($table)"))
        }
        assertEquals(schema(8).getJSONArray("entities").length(), all.size)
    }

    @Test fun deletingABookKeepsItsTimeAndDropsItsReads() {
        val db = filled().apply { migrate() }
        db.run("INSERT INTO past_reads VALUES (1, 1, 10, 20, 12)")
        db.run("UPDATE sessions SET read_id = 1 WHERE book_id = 1")
        db.run("DELETE FROM books WHERE id = 1")
        assertEquals(emptyList<Any>(), db.rows("SELECT * FROM past_reads"))
        assertEquals(3, db.rows("SELECT * FROM sessions").size)
    }
}
