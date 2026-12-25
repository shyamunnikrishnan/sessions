package app.readingclock.data

import app.readingclock.domain.AccentSource
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class BackupTest {
    @get:Rule val temp = TemporaryFolder()

    private val cover = "covers/book_7_1734.jpg"
    private val data = BackupData(
        createdEpochMs = 1_798_000_000_000,
        settings = Settings(
            goalSeconds = 5400, resetHour = 3, stepSeconds = 300, theme = ThemeMode.DARK, activeBookId = 7,
            ongoingNotification = false, goalEnabled = false, countUp = true, pagePrompt = true,
            timeLeftAfterMinutes = 95, timeLeftEnabled = false,
            accentSource = AccentSource.OWN, accentColor = "#3E5B6B",
            quietWhileReading = true,
        ),
        books = listOf(
            Book(7, "Gödel, \"Escher\"\n巴赫 📚", "D. Hofstadter", cover, "#A94F35", "9780465026562", BookStatus.READING, 1000, null, 777, 12, "de"),
            Book(9, "Emma", "", "https://covers.openlibrary.org/b/id/1-M.jpg", "#123456", null, BookStatus.FINISHED, 2000, 3000),
            Book(12, "No cover", spineColor = "#000000", status = BookStatus.ARCHIVED, createdEpochMs = 5),
        ),
        sessions = listOf(
            Session(3, "2026-12-20", 7, 10_000, 20_000, 55),
            Session(40, "2026-12-21", null, 30_000, 40_000),
            Session(41, "2025-01-02", 7, 1_000, 2_000, 300, readId = 4),
        ),
        adjustments = listOf(Adjustment(2, "2026-12-21", 9, -30, 50_000), Adjustment(5, "2026-12-21", null, 60, 60_000), Adjustment(6, "2025-01-02", 7, 90, 1_500, readId = 4)),
        goals = listOf(DailyGoal("2026-12-20", 7200), DailyGoal("2026-12-21", 0)),
        reads = listOf(PastRead(4, 7, 900, 5_000, 20), PastRead(6, 9, 800)),
    )

    private fun JSONObject.withoutLanguages() = getJSONArray("books").let { rows -> repeat(rows.length()) { rows.getJSONObject(it).remove("language") } }

    /** The file as 0.7 to 0.11 wrote it. */
    private fun version1(): String = edited {
        put("version", 1)
        withoutLanguages()
        remove("past_reads")
        for (table in listOf("sessions", "adjustments")) getJSONArray(table).let { rows -> repeat(rows.length()) { rows.getJSONObject(it).remove("read_id") } }
    }

    private fun edited(change: JSONObject.() -> Unit): String = JSONObject(BackupFormat.encode(data)).apply(change).toString()
    private fun rejects(message: String, block: () -> Unit) =
        assertEquals(message, assertThrows(BackupException::class.java) { block() }.message)

    private val damaged = "That backup is damaged and can't be restored"
    private val unrelated = "That isn't a Sessions backup"

    // JSON

    @Test fun jsonRoundTripKeepsEverything() = assertEquals(data, BackupFormat.decode(BackupFormat.encode(data)))

    @Test fun backupsFromBeforeTimeLeftStillOpen() {
        val json = org.json.JSONObject(BackupFormat.encode(data))
        json.getJSONObject("settings").apply { remove("time_left_after_minutes"); remove("time_left_enabled") }
        val s = BackupFormat.decode(json.toString()).settings
        assertEquals(60, s.timeLeftAfterMinutes)
        assertEquals(true, s.timeLeftEnabled)
    }

    @Test fun backupsFromBeforeColourStayOrange() {
        val json = JSONObject(BackupFormat.encode(data))
        json.getJSONObject("settings").apply { remove("accent"); remove("accent_color") }
        val s = BackupFormat.decode(json.toString()).settings
        assertEquals(AccentSource.ORANGE, s.accentSource)
        assertNull(s.accentColor)
    }

    @Test fun backupsFromBeforeQuietWhileReadingLeaveItOff() {
        val s = BackupFormat.decode(edited { getJSONObject("settings").remove("quiet_while_reading") }).settings
        assertEquals(data.settings.copy(quietWhileReading = false), s)
    }

    /** A source or colour this version doesn't know is no reason to refuse someone's history. */
    @Test fun anUnknownAccentIsOrange() {
        val s = BackupFormat.decode(edited { getJSONObject("settings").put("accent", "PLAID").put("accent_color", "tartan") }).settings
        assertEquals(AccentSource.ORANGE, s.accentSource)
        assertNull(s.accentColor)
    }

    @Test fun backupsFromBeforeReadingAgainHaveOneReadPerBook() {
        val old = BackupFormat.decode(version1())
        assertEquals(
            data.copy(books = data.books.map { it.copy(language = null) }, reads = emptyList(), sessions = data.sessions.map { it.copy(readId = null) }, adjustments = data.adjustments.map { it.copy(readId = null) }),
            old,
        )
    }

    /** An app that knows only version 1 must refuse this file rather than add the reads together. */
    @Test fun readsRaiseTheVersion() {
        assertEquals(3, JSONObject(BackupFormat.encode(data)).getInt("version"))
        assertTrue(BackupFormat.encode(data) != BackupFormat.encode(data.copy(reads = data.reads.map { it.copy(finishedEpochMs = 1) })))
    }

    /** The file as 0.12 and 1.0 wrote it. */
    @Test fun backupsFromBeforeLanguagesKeepEverythingElse() {
        val old = BackupFormat.decode(edited { put("version", 2); withoutLanguages() })
        assertEquals(data.copy(books = data.books.map { it.copy(language = null) }), old)
    }

    /** Empty = cleared by the user; as null it would be looked up again after a restore. */
    @Test fun aClearedLanguageStaysCleared() {
        val cleared = data.copy(books = data.books.map { it.copy(language = "") })
        assertEquals(cleared, BackupFormat.decode(BackupFormat.encode(cleared)))
    }

    /** 0 = cleared by the user; as null it would be filled in again after a restore. */
    @Test fun aClearedTotalStaysCleared() {
        val cleared = data.copy(books = data.books.map { it.copy(totalPages = 0) })
        assertEquals(cleared, BackupFormat.decode(BackupFormat.encode(cleared)))
    }

    @Test fun emptyAppRoundTrips() {
        val empty = BackupData(1, Settings(), emptyList(), emptyList(), emptyList(), emptyList())
        assertEquals(empty, BackupFormat.decode(BackupFormat.encode(empty)))
    }

    @Test fun newerVersionIsRejected() = rejects("That backup is from a newer version of Sessions. Update the app first.") {
        BackupFormat.decode(edited { put("version", BackupFormat.VERSION + 1); remove("books") })
    }

    @Test fun otherJsonIsNotABackup() = rejects(unrelated) { BackupFormat.decode("{\"hello\": 1}") }

    @Test fun badJsonIsDamaged() {
        listOf(
            "", "nonsense", BackupFormat.encode(data).dropLast(40),
            edited { put("version", 0) },
            edited { remove("sessions") },
            edited { getJSONObject("settings").remove("count_up") },
            edited { getJSONObject("settings").put("day_reset_hour", 99) },
            edited { getJSONObject("settings").put("active_book_id", 1234) },
            edited { getJSONArray("sessions").getJSONObject(0).put("book_id", 1234) },
            edited { getJSONArray("sessions").getJSONObject(0).put("day_key", "yesterday") },
            edited { getJSONArray("sessions").getJSONObject(0).put("end_epoch_ms", JSONObject.NULL) },
            edited { getJSONArray("sessions").getJSONObject(0).put("id", 40) },
            edited { remove("past_reads") },
            edited { getJSONArray("past_reads").getJSONObject(0).put("book_id", 1234) },
            edited { getJSONArray("past_reads").getJSONObject(0).put("id", 6) },
            // Of another book, of no book, and of a read that isn't there.
            edited { getJSONArray("sessions").getJSONObject(2).put("read_id", 6) },
            edited { getJSONArray("sessions").getJSONObject(1).put("read_id", 4) },
            edited { getJSONArray("adjustments").getJSONObject(2).put("read_id", 5) },
            edited { getJSONArray("books").getJSONObject(0).put("id", 0) },
            edited { getJSONArray("books").getJSONObject(0).put("title", JSONObject.NULL) },
            edited { getJSONArray("books").getJSONObject(0).put("cover", "covers/../databases/x.jpg") },
            edited { getJSONArray("books").getJSONObject(0).put("cover", "file:///data/x.jpg") },
        ).forEach { text -> rejects(damaged) { BackupFormat.decode(text) } }
    }

    // Preparing a snapshot

    @Test fun runningSessionIsStoredAsEndedAtTheBackup() {
        val running = data.copy(createdEpochMs = 90_000, sessions = listOf(Session(1, "2026-12-24", 7, 70_000)))
        assertEquals(90_000L, BackupFormat.prepare(running) { cover }.sessions.single().endEpochMs)
        // A phone clock set back must not give a negative session.
        assertEquals(70_000L, BackupFormat.prepare(running.copy(createdEpochMs = 5)) { cover }.sessions.single().endEpochMs)
    }

    @Test fun localCoversBecomeRelativeAndMissingOnesAreDropped() {
        val uri = "file:///data/user/0/app.readingclock/files/covers/book_7_1734.jpg"
        val live = data.copy(books = listOf(data.books[0].copy(coverUrl = uri), data.books[1]))
        val asked = mutableListOf<String>()
        val prepared = BackupFormat.prepare(live) { asked += it; cover }
        assertEquals(listOf(uri), asked)
        assertEquals(listOf(cover, data.books[1].coverUrl), prepared.books.map { it.coverUrl })
        assertNull(BackupFormat.prepare(live) { null }.books[0].coverUrl)
    }

    @Test fun activeBookThatNoLongerExistsIsCleared() {
        val dangling = data.copy(settings = data.settings.copy(activeBookId = 99))
        assertNull(BackupFormat.prepare(dangling) { cover }.settings.activeBookId)
    }

    // Zip

    private val image = ByteArray(5000) { (it * 31).toByte() }

    private fun archive(): ByteArray {
        val file = temp.newFile().apply { writeBytes(image) }
        return ByteArrayOutputStream().also { BackupArchive.write(it, data) { file } }.toByteArray()
    }

    private fun zip(vararg entries: Pair<String, ByteArray>): ByteArray = ByteArrayOutputStream().also { out ->
        ZipOutputStream(out).use { z -> entries.forEach { (name, bytes) -> z.putNextEntry(ZipEntry(name)); z.write(bytes); z.closeEntry() } }
    }.toByteArray()

    private fun read(bytes: ByteArray, dir: File = temp.newFolder()) = BackupArchive.read(ByteArrayInputStream(bytes), dir)
    private val json get() = BackupFormat.encode(data).toByteArray()

    @Test fun zipRoundTripKeepsDataAndCovers() {
        val dir = temp.newFolder()
        assertEquals(data, read(archive(), dir))
        assertArrayEquals(image, File(dir, "book_7_1734.jpg").readBytes())
        assertEquals(1, dir.list()!!.size)
    }

    @Test fun filesAddedByZipToolsAreIgnored() {
        val dir = temp.newFolder()
        assertEquals(data, read(zip("__MACOSX/._x" to image, cover to image, "backup.json" to json), dir))
        assertEquals(listOf("book_7_1734.jpg"), dir.list()!!.toList())
    }

    @Test fun unrelatedFilesAreRejected() {
        rejects(unrelated) { read("just some text, not a zip at all".toByteArray()) }
        rejects(unrelated) { read(ByteArray(0)) }
        rejects(unrelated) { read(zip("photo.png" to image)) }
        rejects(unrelated) { read(zip("backup.json" to "{}".toByteArray())) }
    }

    @Test fun missingCoverIsDamaged() = rejects(damaged) { read(zip("backup.json" to json)) }

    @Test fun cutShortOrChangedFilesAreNeverAccepted() {
        val good = archive()
        // Every cut inside the entries; the zip's own index after them holds none of our data.
        val index = good.size - 200
        for (n in 0 until index step 7) assertThrows(BackupException::class.java) { read(good.copyOf(n)) }
        val flipped = good.copyOf().also { it[good.size / 2] = (it[good.size / 2] + 1).toByte() }
        rejects(damaged) { read(flipped) }
    }

    @Test fun pathTricksWriteNothingOutside() {
        val root = temp.newFolder()
        for (name in listOf("../evil.jpg", "covers/../../evil.jpg", "/evil.jpg", "covers/..\\evil.jpg", "covers/book_1_1.jpg/x")) {
            val dir = File(root, "in").apply { deleteRecursively(); mkdirs() }
            read(zip(name to image, cover to image, "backup.json" to json), dir)
            assertEquals(listOf("in"), root.list()!!.toList())
            assertEquals(listOf("book_7_1734.jpg"), dir.list()!!.toList())
        }
    }

    @Test fun hugeEntriesAreStopped() {
        val dir = temp.newFolder()
        rejects(damaged) { read(zip("backup.json" to ByteArray(17 * 1024 * 1024))) }
        rejects(damaged) { read(zip(cover to ByteArray(11 * 1024 * 1024)), dir) }
        assertTrue(dir.walk().filter { it.isFile }.sumOf { it.length() } <= 10L * 1024 * 1024)
    }

    @Test fun repeatedEntriesAreRejected() {
        val one = zip("backup.json" to json).let { it.copyOf(it.size - 22 - 46 - "backup.json".length) } // without the index
        rejects(damaged) { read(one + zip("backup.json" to json)) }
    }
}
