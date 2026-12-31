package app.readingclock.data

import app.readingclock.domain.AccentSource
import app.readingclock.domain.PaceFrom
import app.readingclock.domain.TimeBasis
import app.readingclock.domain.TimeSpan
import app.readingclock.domain.UsualLine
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
            goalSeconds = 5400, resetHour = 3, stepSeconds = 15, theme = ThemeMode.DARK, activeBookId = 7,
            ongoingNotification = false, goalEnabled = false, countUp = true, pagePrompt = true,
            timeLeftAfterMinutes = 95, timeLeftEnabled = false,
            accentSource = AccentSource.OWN, accentColor = "#3E5B6B",
            quietWhileReading = true,
            paceFrom = PaceFrom.LAST_200, readingSpeed = 260, ownReadingSpeed = true,
            timeBasis = TimeBasis.CUSTOM, timeSpan = TimeSpan.SEVEN_DAYS, minutesAWeek = 570, showUsualSpeed = true, usualLine = UsualLine.SO_FAR, paceInWords = true, shortBreakMinutes = 10,
        ),
        books = listOf(
            Book(7, "Gödel, \"Escher\"\n巴赫 📚", "D. Hofstadter", cover, "#A94F35", "9780465026562", BookStatus.READING, 1000, null, 777, 12, "de", 400_000, endPage = 740, skippedPages = "120-164,200-210", wordsOfPart = true),
            Book(9, "Emma", "", "https://covers.openlibrary.org/b/id/1-M.jpg", "#123456", null, BookStatus.FINISHED, 2000, 3000),
            Book(12, "No cover", spineColor = "#000000", status = BookStatus.ARCHIVED, createdEpochMs = 5),
        ),
        sessions = listOf(
            Session(3, "2026-12-20", 7, 10_000, 20_000, 55, adjustedSeconds = -4, pausedSeconds = 3),
            Session(40, "2026-12-21", null, 30_000, 40_000),
            Session(41, "2025-01-02", 7, 1_000, 2_000, 300, readId = 4, fromPage = 280),
        ),
        adjustments = listOf(Adjustment(2, "2026-12-21", 9, -30, 50_000), Adjustment(5, "2026-12-21", null, 60, 60_000), Adjustment(6, "2025-01-02", 7, 90, 1_500, readId = 4)),
        goals = listOf(DailyGoal("2026-12-20", 7200), DailyGoal("2026-12-21", 0)),
        reads = listOf(PastRead(4, 7, 900, 5_000, 20, endPage = 730, skippedPages = "15-18"), PastRead(6, 9, 800)),
    )

    private fun JSONObject.withoutLanguages() = getJSONArray("books").let { rows -> repeat(rows.length()) { rows.getJSONObject(it).remove("language") } }

    private fun JSONObject.withoutWords() = getJSONArray("books").let { rows -> repeat(rows.length()) { rows.getJSONObject(it).remove("word_count") } }

    private fun JSONObject.withoutRanges() {
        getJSONArray("books").let { rows -> repeat(rows.length()) { i -> rows.getJSONObject(i).apply { remove("end_page"); remove("skipped_pages"); remove("words_of_part") } } }
        optJSONArray("past_reads")?.let { rows -> repeat(rows.length()) { rows.getJSONObject(it).apply { remove("end_page"); remove("skipped_pages") } } }
    }

    private fun JSONObject.withoutFrom() = getJSONArray("sessions").let { rows -> repeat(rows.length()) { rows.getJSONObject(it).remove("from_page"); rows.getJSONObject(it).remove("adjusted_seconds"); rows.getJSONObject(it).remove("paused_seconds") } }

    private fun List<Session>.withoutFrom() = map { it.copy(fromPage = null, adjustedSeconds = 0, pausedSeconds = 0) }

    /** The file as 0.7 to 0.11 wrote it. */
    private fun version1(): String = edited {
        put("version", 1)
        withoutWords()
        withoutRanges()
        withoutLanguages()
        withoutFrom()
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
            data.copy(books = data.books.map { it.copy(language = null, wordCount = null, endPage = null, skippedPages = null, wordsOfPart = false) }, reads = emptyList(), sessions = data.sessions.withoutFrom().map { it.copy(readId = null) }, adjustments = data.adjustments.map { it.copy(readId = null) }),
            old,
        )
    }

    /** An app that knows only version 1 must refuse this file rather than add the reads together. */
    @Test fun readsRaiseTheVersion() {
        assertEquals(6, JSONObject(BackupFormat.encode(data)).getInt("version"))
        assertTrue(BackupFormat.encode(data) != BackupFormat.encode(data.copy(reads = data.reads.map { it.copy(finishedEpochMs = 1) })))
    }

    /** The file as 0.12 and 1.0 wrote it. */
    @Test fun backupsFromBeforeLanguagesKeepEverythingElse() {
        val old = BackupFormat.decode(edited { put("version", 2); withoutLanguages(); withoutWords(); withoutRanges(); withoutFrom() })
        assertEquals(data.copy(sessions = data.sessions.withoutFrom(), books = data.books.map { it.copy(language = null, wordCount = null, endPage = null, skippedPages = null, wordsOfPart = false) }, reads = data.reads.map { it.copy(endPage = null, skippedPages = null) }), old)
    }

    /** The file as 1.1 to 1.3 wrote it. */
    @Test fun backupsFromBeforeWordCountsKeepEverythingElse() {
        val old = BackupFormat.decode(
            edited {
                put("version", 3)
                withoutFrom()
                withoutWords()
                withoutRanges()
                getJSONObject("settings").apply { listOf("pace_from", "reading_speed", "own_reading_speed", "time_basis", "time_span", "hours_a_week", "minutes_a_week", "show_usual_speed", "usual_line", "pace_in_words").forEach(::remove) }
            },
        )
        val d = Settings()
        assertEquals(
            data.copy(
                sessions = data.sessions.withoutFrom(),
                books = data.books.map { it.copy(wordCount = null, endPage = null, skippedPages = null, wordsOfPart = false) },
                reads = data.reads.map { it.copy(endPage = null, skippedPages = null) },
                settings = data.settings.copy(
                    paceFrom = d.paceFrom, readingSpeed = null, ownReadingSpeed = false,
                    timeBasis = d.timeBasis, timeSpan = d.timeSpan, minutesAWeek = null, showUsualSpeed = false, usualLine = UsualLine.AHEAD, paceInWords = false,
                ),
            ),
            old,
        )
        assertEquals(PaceFrom.LAST_100, old.settings.paceFrom)
    }

    /** The file as a test version before 1.4 wrote it: format 4, but no page ranges yet. */
    @Test fun backupsFromBeforePageRangesKeepEverythingElse() {
        val old = BackupFormat.decode(edited { withoutRanges() })
        assertEquals(data.copy(books = data.books.map { it.copy(endPage = null, skippedPages = null, wordsOfPart = false) }, reads = data.reads.map { it.copy(endPage = null, skippedPages = null) }), old)
        assertEquals(400_000, old.books.first().wordCount)
    }

    /** The file as 1.4 wrote it. */
    @Test fun backupsFromBeforeFromPagesKeepEverythingElse() {
        val old = BackupFormat.decode(edited { put("version", 4); withoutFrom() })
        assertEquals(data.copy(sessions = data.sessions.withoutFrom()), old)
    }

    /** The file as 1.5 to 1.7 wrote it. */
    @Test fun backupsFromBeforeAdjustedSessionsKeepEverythingElse() {
        val old = BackupFormat.decode(edited { put("version", 5); getJSONArray("sessions").let { rows -> repeat(rows.length()) { rows.getJSONObject(it).apply { remove("adjusted_seconds"); remove("paused_seconds") } } } })
        assertEquals(data.copy(sessions = data.sessions.map { it.copy(adjustedSeconds = 0, pausedSeconds = 0) }), old)
    }

    @Test fun backupsFromBeforeShortBreaksGetTheUsualFiveMinutes() {
        fun read(change: JSONObject.() -> Unit) = BackupFormat.decode(edited { getJSONObject("settings").change() }).settings.shortBreakMinutes
        assertEquals(5, read { remove("short_break_minutes") })
        assertEquals("one this version doesn't offer", 5, read { put("short_break_minutes", 7) })
        assertEquals(0, read { put("short_break_minutes", 0) })
    }

    /** Up to 2.0 the buttons could change a minute or more at a tap. */
    @Test fun aStepThatIsNoLongerOfferedBecomesHalfAMinute() {
        fun step(seconds: Int) = BackupFormat.decode(edited { getJSONObject("settings").put("step_seconds", seconds) }).settings.stepSeconds
        assertEquals(listOf(5L, 15L, 30L, 30L, 30L), listOf(5, 15, 30, 60, 600).map(::step))
        rejects(damaged) { step(0) }
    }

    @Test fun noMoreIsTakenOffThanASessionIsLong() {
        val old = BackupFormat.decode(edited { getJSONArray("sessions").getJSONObject(0).put("adjusted_seconds", -500).put("paused_seconds", 4) })
        assertEquals(-6L to 4L, old.sessions.first().let { it.adjustedSeconds to it.pausedSeconds })
    }

    @Test fun choicesThisVersionDoesNotKnowFallBack() {
        val s = BackupFormat.decode(
            edited { getJSONObject("settings").put("pace_from", "LAST_7").put("time_basis", "MOON").put("time_span", "").put("hours_a_week", 500).put("minutes_a_week", 29).put("reading_speed", 0) },
        ).settings
        assertEquals(listOf(PaceFrom.LAST_100, TimeBasis.BOOK, TimeSpan.FOUR_WEEKS, null, null), listOf(s.paceFrom, s.timeBasis, s.timeSpan, s.minutesAWeek, s.readingSpeed))
    }

    private fun minutesAWeek(change: JSONObject.() -> Unit) = BackupFormat.decode(edited { getJSONObject("settings").change() }).settings.minutesAWeek

    /** Up to 2.0.1 only whole hours were written. */
    @Test fun olderBackupsKeepTheirHoursAWeek() {
        assertEquals(240, minutesAWeek { remove("minutes_a_week"); put("hours_a_week", 4) })
        assertEquals(99 * 60, minutesAWeek { remove("minutes_a_week"); put("hours_a_week", 99) })
        assertNull(minutesAWeek { remove("minutes_a_week"); put("hours_a_week", JSONObject.NULL) })
        assertNull(minutesAWeek { remove("minutes_a_week"); remove("hours_a_week") })
        assertNull(minutesAWeek { remove("minutes_a_week"); put("hours_a_week", 0) })
    }

    @Test fun theMinutesGoBeforeTheHoursUnlessTheyMakeNoSense() {
        assertEquals(90, minutesAWeek { put("minutes_a_week", 90).put("hours_a_week", 2) })
        for (bad in listOf<Any>(29, 5941, -90, 90.5, "90", 9_999_999_999L, JSONObject.NULL)) assertEquals("$bad", 120, minutesAWeek { put("minutes_a_week", bad).put("hours_a_week", 2) })
    }

    /** 2.0.1 reads whole hours from 1 to 99, and nothing else. */
    @Test fun anOlderAppGetsTheNearestWholeHour() {
        fun written(minutes: Int?) = JSONObject(BackupFormat.encode(data.copy(settings = data.settings.copy(minutesAWeek = minutes)))).getJSONObject("settings")
        assertEquals(listOf(1, 1, 1, 2, 4, 99, 99), listOf(30, 60, 89, 90, 240, 5930, 5940).map { written(it).get("hours_a_week") })
        assertEquals(90, written(90).get("minutes_a_week"))
        assertTrue(written(null).run { isNull("hours_a_week") && isNull("minutes_a_week") })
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
        // A changed byte is noticed, or was one that makes no difference, such as a date in the zip.
        val changed = (0 until index step 5).map { i -> good.copyOf().also { it[i] = (it[i] + 1).toByte() } }
        val accepted = changed.mapNotNull { bytes ->
            try { read(bytes) } catch (e: BackupException) { null }
        }
        accepted.forEach { assertEquals(data, it) }
        assertTrue("${accepted.size} of ${changed.size}", accepted.size < changed.size / 10)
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
