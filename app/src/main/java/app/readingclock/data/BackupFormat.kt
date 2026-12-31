package app.readingclock.data

import app.readingclock.domain.AccentSource
import app.readingclock.domain.PaceFrom
import app.readingclock.domain.ReadingSpeed
import app.readingclock.domain.Rgb
import app.readingclock.domain.TimeBasis
import app.readingclock.domain.TimeSpan
import app.readingclock.domain.UsualLine
import app.readingclock.domain.WeekHours
import app.readingclock.domain.fitted
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.time.DateTimeException
import java.time.LocalDate

/**
 * Everything in a backup except the cover images. A book whose cover is a picked photo has a
 * [Book.coverUrl] relative to the zip ("covers/book_3_1734.jpg"); web covers keep their URL.
 */
data class BackupData(
    val createdEpochMs: Long,
    val settings: Settings,
    val books: List<Book>,
    val sessions: List<Session>,
    val adjustments: List<Adjustment>,
    val goals: List<DailyGoal>,
    val reads: List<PastRead> = emptyList(),
)

/** A file that can't be restored. The message is shown to the user as it is. */
class BackupException(message: String, cause: Throwable? = null) : Exception(message, cause) {
    companion object {
        fun notABackup() = BackupException("That isn't a Sessions backup")
        fun damaged(cause: Throwable? = null) = BackupException("That backup is damaged and can't be restored", cause)
        fun tooNew() = BackupException("That backup is from a newer version of Sessions. Update the app first.")
    }
}

/**
 * The JSON inside a backup. Raise [VERSION] when an older app could no longer restore the file
 * correctly, which includes adding a column: the older app would drop it without a word. Fields
 * added later must be optional in [decode], so older backups still open.
 */
object BackupFormat {
    /**
     * 2: reading again. An older app would add all reads of a book into one and lose their dates.
     * 3: the language of a book. An older app would drop it, also what the user picked, and say nothing.
     * 4: the words in a book and which pages are read. An older app would drop what the user typed, and say nothing.
     * 5: the page a session began at. An older app would drop it, and take what was read again for a mistake.
     * 6: time added to a session or taken off it, and short breaks in it. An older app would drop both, and show other totals.
     */
    const val VERSION = 6
    const val COVER_DIR = "covers/"
    /** From before the app was renamed (1.0). Every backup carries it, so it never changes. */
    private const val NAME = "reading-clock-backup"

    /** The only file names LocalCovers makes, and the only ones a restore will write. */
    private val coverName = Regex("""book_\d{1,19}_\d{1,19}\.jpg""")

    fun isCoverPath(path: String): Boolean = path.startsWith(COVER_DIR) && coverName.matches(path.removePrefix(COVER_DIR))

    /**
     * Makes a snapshot of the database safe to store. A session still running is stored as ended
     * at the moment of the backup: the time read so far is kept, and a restore days later never
     * brings back a clock that has been "running" ever since.
     *
     * [localCover] turns a picked cover's URI into its path in the zip, or null if it is gone.
     */
    fun prepare(data: BackupData, localCover: (String) -> String?): BackupData = data.copy(
        settings = data.settings.copy(activeBookId = data.settings.activeBookId?.takeIf { id -> data.books.any { it.id == id } }),
        books = data.books.map { it.copy(coverUrl = it.coverUrl?.let { url -> if (isWeb(url)) url else localCover(url) }) },
        sessions = data.sessions.map {
            if (it.endEpochMs != null) it else it.copy(endEpochMs = data.createdEpochMs.coerceAtLeast(it.startEpochMs))
        },
    )

    fun encode(data: BackupData): String = JSONObject()
        .put("format", NAME)
        .put("version", VERSION)
        .put("created_epoch_ms", data.createdEpochMs)
        .put(
            "settings",
            JSONObject()
                .put("goal_seconds", data.settings.goalSeconds)
                .put("day_reset_hour", data.settings.resetHour)
                .put("step_seconds", data.settings.stepSeconds)
                .put("theme", data.settings.theme.name)
                .putNullable("active_book_id", data.settings.activeBookId)
                .put("ongoing_notification", data.settings.ongoingNotification)
                .put("goal_enabled", data.settings.goalEnabled)
                .put("count_up", data.settings.countUp)
                .put("page_prompt", data.settings.pagePrompt)
                .put("time_left_after_minutes", data.settings.timeLeftAfterMinutes)
                .put("time_left_enabled", data.settings.timeLeftEnabled)
                .put("accent", data.settings.accentSource.name)
                .putNullable("accent_color", data.settings.accentColor)
                .put("quiet_while_reading", data.settings.quietWhileReading)
                .put("pace_from", data.settings.paceFrom.name)
                .putNullable("reading_speed", data.settings.readingSpeed)
                .put("own_reading_speed", data.settings.ownReadingSpeed)
                .put("time_basis", data.settings.timeBasis.name)
                .put("show_usual_speed", data.settings.showUsualSpeed)
                .put("usual_line", data.settings.usualLine.name)
                .put("pace_in_words", data.settings.paceInWords)
                .put("short_break_minutes", data.settings.shortBreakMinutes)
                .put("time_span", data.settings.timeSpan.name)
                // Up to 2.0.1 only whole hours are read.
                .putNullable("hours_a_week", data.settings.minutesAWeek?.let(WeekHours::wholeHours))
                .putNullable("minutes_a_week", data.settings.minutesAWeek),
        )
        .put(
            "books",
            data.books.toJson {
                JSONObject()
                    .put("id", it.id)
                    .put("title", it.title)
                    .put("author", it.author)
                    .putNullable("cover", it.coverUrl)
                    .put("spine_color", it.spineColor)
                    .putNullable("isbn", it.isbn)
                    .put("status", it.status)
                    .put("created_epoch_ms", it.createdEpochMs)
                    .putNullable("finished_epoch_ms", it.finishedEpochMs)
                    .putNullable("total_pages", it.totalPages)
                    .putNullable("start_page", it.startPage)
                    .putNullable("language", it.language)
                    .putNullable("word_count", it.wordCount)
                    .putNullable("end_page", it.endPage)
                    .putNullable("skipped_pages", it.skippedPages)
                    .put("words_of_part", it.wordsOfPart)
            },
        )
        .put(
            "past_reads",
            data.reads.toJson {
                JSONObject()
                    .put("id", it.id)
                    .put("book_id", it.bookId)
                    .put("created_epoch_ms", it.createdEpochMs)
                    .putNullable("finished_epoch_ms", it.finishedEpochMs)
                    .putNullable("start_page", it.startPage)
                    .putNullable("end_page", it.endPage)
                    .putNullable("skipped_pages", it.skippedPages)
            },
        )
        .put(
            "sessions",
            data.sessions.toJson {
                JSONObject()
                    .put("id", it.id)
                    .put("day_key", it.dayKey)
                    .putNullable("book_id", it.bookId)
                    .put("start_epoch_ms", it.startEpochMs)
                    .putNullable("end_epoch_ms", it.endEpochMs)
                    .putNullable("end_page", it.endPage)
                    .putNullable("read_id", it.readId)
                    .putNullable("from_page", it.fromPage)
                    .put("adjusted_seconds", it.adjustedSeconds)
                    .put("paused_seconds", it.pausedSeconds)
            },
        )
        .put(
            "adjustments",
            data.adjustments.toJson {
                JSONObject()
                    .put("id", it.id)
                    .put("day_key", it.dayKey)
                    .putNullable("book_id", it.bookId)
                    .put("delta_seconds", it.deltaSeconds)
                    .put("created_epoch_ms", it.createdEpochMs)
                    .putNullable("read_id", it.readId)
            },
        )
        .put(
            "daily_goals",
            data.goals.toJson { JSONObject().put("day_key", it.dayKey).put("goal_seconds", it.goalSeconds) },
        )
        .toString()

    /** Reads and checks a whole backup. Throws [BackupException] rather than return anything doubtful. */
    fun decode(text: String): BackupData = try {
        read(JSONObject(text))
    } catch (e: JSONException) {
        throw BackupException.damaged(e)
    } catch (e: DateTimeException) {
        throw BackupException.damaged(e)
    } catch (e: StackOverflowError) { // absurdly nested JSON
        throw BackupException.damaged(e)
    }

    private fun read(root: JSONObject): BackupData {
        if (root.optString("format") != NAME) throw BackupException.notABackup()
        val version = root.getInt("version")
        if (version > VERSION) throw BackupException.tooNew()
        check(version >= 1)

        val books = root.getJSONArray("books").map {
            Book(
                id = it.getLong("id"),
                title = it.text("title"),
                author = it.text("author"),
                coverUrl = it.textOrNull("cover"),
                spineColor = it.text("spine_color"),
                isbn = it.textOrNull("isbn"),
                status = it.text("status"),
                createdEpochMs = it.getLong("created_epoch_ms"),
                finishedEpochMs = it.longOrNull("finished_epoch_ms"),
                totalPages = it.intOrNull("total_pages"),
                startPage = it.intOrNull("start_page"),
                language = it.textOrNull("language"),
                wordCount = it.intOrNull("word_count"),
                endPage = it.intOrNull("end_page"),
                skippedPages = it.textOrNull("skipped_pages"),
                wordsOfPart = !it.isNull("words_of_part") && it.getBoolean("words_of_part"),
            )
        }
        val bookIds = checkIds(books.map { it.id })
        books.forEach { check(it.coverUrl == null || isWeb(it.coverUrl) || isCoverPath(it.coverUrl)) }

        // In version 1 every book has one read.
        val reads = if (version < 2) emptyList() else root.getJSONArray("past_reads").map {
            PastRead(
                id = it.getLong("id"),
                bookId = it.getLong("book_id"),
                createdEpochMs = it.getLong("created_epoch_ms"),
                finishedEpochMs = it.longOrNull("finished_epoch_ms"),
                startPage = it.intOrNull("start_page"),
                endPage = it.intOrNull("end_page"),
                skippedPages = it.textOrNull("skipped_pages"),
            )
        }
        checkIds(reads.map { it.id })
        reads.forEach { check(it.bookId in bookIds) }
        val bookOfRead = reads.associate { it.id to it.bookId }
        fun checkRead(readId: Long?, bookId: Long?) = check(readId == null || (bookId != null && bookOfRead[readId] == bookId))

        val sessions = root.getJSONArray("sessions").map {
            Session(
                id = it.getLong("id"),
                dayKey = it.day("day_key"),
                bookId = it.longOrNull("book_id"),
                startEpochMs = it.getLong("start_epoch_ms"),
                // Always present: a running session is stored as ended (see prepare).
                endEpochMs = it.getLong("end_epoch_ms"),
                endPage = it.intOrNull("end_page"),
                readId = it.longOrNull("read_id"),
                fromPage = it.intOrNull("from_page"),
                adjustedSeconds = it.longOrNull("adjusted_seconds") ?: 0,
                pausedSeconds = it.longOrNull("paused_seconds") ?: 0,
            ).fitted(0)
        }
        checkIds(sessions.map { it.id })
        sessions.forEach { check(it.bookId == null || it.bookId in bookIds) }
        sessions.forEach { checkRead(it.readId, it.bookId) }

        val adjustments = root.getJSONArray("adjustments").map {
            Adjustment(
                id = it.getLong("id"),
                dayKey = it.day("day_key"),
                bookId = it.longOrNull("book_id"),
                deltaSeconds = it.getLong("delta_seconds"),
                createdEpochMs = it.getLong("created_epoch_ms"),
                readId = it.longOrNull("read_id"),
            )
        }
        checkIds(adjustments.map { it.id })
        adjustments.forEach { check(it.bookId == null || it.bookId in bookIds) }
        adjustments.forEach { checkRead(it.readId, it.bookId) }

        val goals = root.getJSONArray("daily_goals").map { DailyGoal(it.day("day_key"), it.getLong("goal_seconds")) }
        check(goals.distinctBy { it.dayKey }.size == goals.size)

        val s = root.getJSONObject("settings")
        val settings = Settings(
            goalSeconds = s.getLong("goal_seconds"),
            resetHour = s.getInt("day_reset_hour"),
            stepSeconds = Settings.stepOf(s.getLong("step_seconds").also { check(it > 0) }),
            theme = ThemeMode.entries.firstOrNull { it.name == s.text("theme") } ?: ThemeMode.SYSTEM,
            activeBookId = s.longOrNull("active_book_id"),
            ongoingNotification = s.getBoolean("ongoing_notification"),
            goalEnabled = s.getBoolean("goal_enabled"),
            countUp = s.getBoolean("count_up"),
            pagePrompt = s.getBoolean("page_prompt"),
            // Not in backups made before 0.9.
            timeLeftAfterMinutes = (s.intOrNull("time_left_after_minutes") ?: Settings.DEFAULT_TIME_LEFT_AFTER_MIN)
                .coerceAtLeast(Settings.MIN_TIME_LEFT_AFTER_MIN),
            timeLeftEnabled = s.isNull("time_left_enabled") || s.getBoolean("time_left_enabled"),
            // Not in backups made before 1.1.
            accentSource = s.textOrNull("accent").let { name -> AccentSource.entries.firstOrNull { it.name == name } } ?: AccentSource.ORANGE,
            accentColor = Rgb.parse(s.textOrNull("accent_color"))?.let(Rgb::hex),
            // Not in backups made before 1.2.
            quietWhileReading = !s.isNull("quiet_while_reading") && s.getBoolean("quiet_while_reading"),
            // Not in backups made before 1.4.
            paceFrom = named(s.textOrNull("pace_from"), PaceFrom.LAST_100),
            readingSpeed = s.intOrNull("reading_speed")?.takeIf { it in ReadingSpeed.PLAUSIBLE },
            ownReadingSpeed = !s.isNull("own_reading_speed") && s.getBoolean("own_reading_speed"),
            timeBasis = named(s.textOrNull("time_basis"), TimeBasis.BOOK),
            showUsualSpeed = !s.isNull("show_usual_speed") && s.getBoolean("show_usual_speed"),
            usualLine = named(s.textOrNull("usual_line"), UsualLine.AHEAD),
            paceInWords = !s.isNull("pace_in_words") && s.getBoolean("pace_in_words"),
            timeSpan = named(s.textOrNull("time_span"), TimeSpan.FOUR_WEEKS),
            // The minutes are not in backups made before 2.0.2.
            minutesAWeek = (s.opt("minutes_a_week") as? Int)?.takeIf { it in Settings.MINUTES_A_WEEK }
                ?: s.intOrNull("hours_a_week")?.takeIf { it in Settings.HOURS_A_WEEK }?.let { it * 60 },
            // Not in backups made before 2.0.
            shortBreakMinutes = s.intOrNull("short_break_minutes")?.takeIf { it in Settings.SHORT_BREAKS } ?: Settings.DEFAULT_SHORT_BREAK_MIN,
        )
        check(settings.goalSeconds >= 0 && settings.resetHour in 0..23)
        check(settings.activeBookId == null || settings.activeBookId in bookIds)

        return BackupData(root.getLong("created_epoch_ms"), settings, books, sessions, adjustments, goals, reads)
    }

    private fun check(ok: Boolean) {
        if (!ok) throw BackupException.damaged()
    }

    /** Room treats id 0 as "pick one", which would break the links, so every id must be real. */
    private fun checkIds(ids: List<Long>): Set<Long> {
        val set = ids.toHashSet()
        check(set.size == ids.size && ids.all { it > 0 })
        return set
    }

    private fun isWeb(url: String) = url.startsWith("https://") || url.startsWith("http://")

    private fun <T> List<T>.toJson(block: (T) -> JSONObject) = JSONArray().also { arr -> forEach { arr.put(block(it)) } }
    private fun <T> JSONArray.map(block: (JSONObject) -> T): List<T> = (0 until length()).map { block(getJSONObject(it)) }

    /** Writes null as a real JSON null; a plain put would leave the key out. */
    private fun JSONObject.putNullable(key: String, value: Any?) = put(key, value ?: JSONObject.NULL)

    private fun JSONObject.text(key: String): String = get(key) as? String ?: throw BackupException.damaged()
    private fun JSONObject.textOrNull(key: String) = if (isNull(key)) null else text(key)
    private fun JSONObject.longOrNull(key: String) = if (isNull(key)) null else getLong(key)
    private fun JSONObject.intOrNull(key: String) = if (isNull(key)) null else getInt(key)
    private fun JSONObject.day(key: String): String = LocalDate.parse(text(key)).toString()
}
