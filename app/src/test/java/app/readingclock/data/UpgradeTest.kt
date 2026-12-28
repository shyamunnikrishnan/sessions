package app.readingclock.data

import android.database.sqlite.SQLiteDatabase
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.io.File

/** The app's own database opens a file left by each earlier version. Room itself checks the result, and refuses one it doesn't expect. */
@RunWith(RobolectricTestRunner::class)
class UpgradeTest {
    private fun JSONArray.objects() = (0 until length()).map { getJSONObject(it) }

    @Test fun `every earlier version opens with its reading`() {
        for (version in 1..7) {
            val context = RuntimeEnvironment.getApplication()
            context.deleteDatabase("reading_clock.db")
            val file = context.getDatabasePath("reading_clock.db").apply { parentFile!!.mkdirs() }
            val schema = JSONObject(File("schemas/app.readingclock.data.AppDatabase/$version.json").readText()).getJSONObject("database")
            SQLiteDatabase.openOrCreateDatabase(file, null).use { old ->
                schema.getJSONArray("entities").objects().forEach { e ->
                    val name = e.getString("tableName")
                    old.execSQL(e.getString("createSql").replace("\${TABLE_NAME}", name))
                    e.optJSONArray("indices")?.objects()?.forEach { old.execSQL(it.getString("createSql").replace("\${TABLE_NAME}", name)) }
                }
                schema.getJSONArray("setupQueries").let { q -> (0 until q.length()).forEach { old.execSQL(q.getString(it)) } }
                old.execSQL("INSERT INTO books (id, title, author, spine_color, status, created_epoch_ms) VALUES (1, 'Emma', 'Jane Austen', '#A94F35', 'reading', 10)")
                old.execSQL("INSERT INTO sessions (id, day_key, book_id, start_epoch_ms, end_epoch_ms) VALUES (1, '2026-12-01', 1, 100, 200), (2, '2026-12-02', NULL, 300, NULL)")
                old.execSQL("INSERT INTO adjustments (id, day_key, book_id, delta_seconds, created_epoch_ms) VALUES (1, '2026-12-01', 1, -30, 150)")
                old.execSQL("INSERT INTO daily_goals VALUES ('2026-12-01', 7200)")
                old.version = version
            }
            val db = AppDatabase.create(context)
            try {
                runBlocking {
                    val name = "from version $version"
                    assertEquals(name, listOf(Book(1, "Emma", "Jane Austen", spineColor = "#A94F35", createdEpochMs = 10)), db.books().all())
                    assertEquals(name, listOf(Session(1, "2026-12-01", 1, 100, 200), Session(2, "2026-12-02", null, 300)), db.sessions().all())
                    assertEquals(name, listOf(Adjustment(1, "2026-12-01", 1, -30, 150)), db.adjustments().all())
                    assertEquals(name, listOf(DailyGoal("2026-12-01", 7200)), db.dailyGoals().all())
                    assertEquals(name, 0, db.reads().all().size)
                }
            } finally {
                db.close()
            }
        }
    }
}
