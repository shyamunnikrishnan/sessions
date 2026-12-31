package app.readingclock.data

import android.content.Context
import androidx.datastore.core.DataMigration
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import app.readingclock.domain.AccentSource
import app.readingclock.domain.BackupFailure
import app.readingclock.domain.PaceFrom
import app.readingclock.domain.PageAsk
import app.readingclock.domain.QuietRecord
import app.readingclock.domain.TimeBasis
import app.readingclock.domain.TimeSpan
import app.readingclock.domain.UsualLine
import app.readingclock.domain.WeekHours
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.File

private val MINUTES_A_WEEK = intPreferencesKey("minutes_a_week")

/** Whole hours, as kept up to 2.0.1. Only read, until the time is set again. */
private val HOURS_A_WEEK = intPreferencesKey("hours_a_week")

internal fun Preferences.minutesAWeek(): Int? = this[MINUTES_A_WEEK] ?: this[HOURS_A_WEEK]?.let { it * 60 }

/** The old hours go with it, or they would come back once the minutes are cleared. */
internal fun MutablePreferences.setMinutesAWeek(minutes: Int?) {
    remove(HOURS_A_WEEK)
    if (minutes == null) remove(MINUTES_A_WEEK) else this[MINUTES_A_WEEK] = minutes
}

private val Context.dataStore by preferencesDataStore(name = "app_prefs", produceMigrations = { listOf(GoalSwitchAtStart(it)) })

/**
 * Up to 1.5.1 a goal switch that was never touched meant on. New phones begin without a goal, so it is
 * written down once, before anything is read: on for whoever had the app before, off for everyone else.
 */
private class GoalSwitchAtStart(private val context: Context) : DataMigration<Preferences> {
    override suspend fun shouldMigrate(currentData: Preferences) = GOAL_ENABLED !in currentData
    override suspend fun cleanUp() = Unit

    override suspend fun migrate(currentData: Preferences): Preferences {
        val installed = runCatching { context.packageManager.getPackageInfo(context.packageName, 0) }.getOrNull()
        return currentData.withGoalSwitch(updated = installed != null && installed.lastUpdateTime != installed.firstInstallTime)
    }
}

private val GOAL_ENABLED = booleanPreferencesKey("goal_enabled")

/** Settings that are already there also show an earlier version: Android's own backup brings them to a new phone. */
internal fun Preferences.withGoalSwitch(updated: Boolean): Preferences =
    if (GOAL_ENABLED in this) this
    else toMutablePreferences().apply { this[GOAL_ENABLED] = updated || this@withGoalSwitch.asMap().isNotEmpty() }

enum class ThemeMode { SYSTEM, DARK, LIGHT }

/** The value called [name], or [otherwise] for one this version doesn't know. */
internal inline fun <reified T : Enum<T>> named(name: String?, otherwise: T): T = enumValues<T>().firstOrNull { it.name == name } ?: otherwise

data class Settings(
    val goalSeconds: Long = DEFAULT_GOAL_SECONDS,
    val resetHour: Int = DEFAULT_RESET_HOUR,
    /** One of [STEPS]. */
    val stepSeconds: Long = DEFAULT_STEP_SECONDS,
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val activeBookId: Long? = null,
    /** Show the ongoing notification while reading (Settings switch, on by default). */
    val ongoingNotification: Boolean = true,
    /** False = read without a daily goal; [goalSeconds] is kept for when it is switched back on. */
    val goalEnabled: Boolean = true,
    /** What the clock shows: true = time read, counting up; false = time left to the goal. */
    val countUp: Boolean = false,
    /** Offer to note the page after stopping the timer. */
    val pagePrompt: Boolean = false,
    /** How long a book must have been read before its time left is shown. */
    val timeLeftAfterMinutes: Int = DEFAULT_TIME_LEFT_AFTER_MIN,
    /** Show the time left in a book, and the message asking for its pages. */
    val timeLeftEnabled: Boolean = true,
    val accentSource: AccentSource = AccentSource.ORANGE,
    /** The fixed accent as "#RRGGBB", before it is adjusted to read well. Null for orange. Kept while the accent follows the book. */
    val accentColor: String? = null,
    /** Do Not Disturb while the clock runs. What the user asked for; it also needs access on this phone. */
    val quietWhileReading: Boolean = false,
    /** The pages the time left in a book goes by. */
    val paceFrom: PaceFrom = PaceFrom.LAST_100,
    /** Words a minute as typed by the user; null = not set. */
    val readingSpeed: Int? = null,
    /** Go by [readingSpeed] also when the app has worked one out. */
    val ownReadingSpeed: Boolean = false,
    /** What finish dates go by, for every book. */
    val timeBasis: TimeBasis = TimeBasis.BOOK,
    val timeSpan: TimeSpan = TimeSpan.FOUR_WEEKS,
    /** For [TimeBasis.CUSTOM]; null = never set. */
    val minutesAWeek: Int? = null,
    /** Show in a book's graph where the usual speed leads. */
    val showUsualSpeed: Boolean = false,
    /** Which of the two lines that is. */
    val usualLine: UsualLine = UsualLine.AHEAD,
    /** Pace through a book in words a minute, where its words are known, rather than pages an hour. */
    val paceInWords: Boolean = false,
    /** Play within this long after a pause goes on with the same session; 0 = always a new one. One of [SHORT_BREAKS]. */
    val shortBreakMinutes: Int = DEFAULT_SHORT_BREAK_MIN,
) {
    /** The goal to store for a new day: 0 when goals are off. */
    val effectiveGoalSeconds: Long get() = if (goalEnabled) goalSeconds else 0L

    /** How long a book must have been read before its time left is shown; never when that is switched off. */
    val timeLeftAfterSeconds: Long get() = if (timeLeftEnabled) timeLeftAfterMinutes * 60L else Long.MAX_VALUE

    companion object {
        const val DEFAULT_GOAL_SECONDS = 2 * 60 * 60L
        const val DEFAULT_RESET_HOUR = 4
        const val DEFAULT_STEP_SECONDS = 30L
        /** What − and + can change at a tap: they are for small corrections. */
        val STEPS = listOf(5L, 15L, 30L)

        /** Up to 2.0 the step could also be a minute or more; that is now the usual one. */
        fun stepOf(stored: Long?): Long = stored?.takeIf { it in STEPS } ?: DEFAULT_STEP_SECONDS
        const val DEFAULT_TIME_LEFT_AFTER_MIN = 60
        const val MIN_TIME_LEFT_AFTER_MIN = 30
        /** What can be typed for [minutesAWeek], and in whole hours up to 2.0.1. */
        val MINUTES_A_WEEK = WeekHours.MINUTES
        val HOURS_A_WEEK = 1..99
        const val DEFAULT_SHORT_BREAK_MIN = 5
        val SHORT_BREAKS = listOf(0, 2, 5, 10)
    }
}

/** Automatic backup on this phone. Not a setting: it is in no backup, and a restore leaves it alone. */
data class AutoBackupState(
    /** Tree URI of the folder; null = off. */
    val folder: String? = null,
    val folderName: String? = null,
    /** Document URIs of the copies written to the folder, oldest first. */
    val copies: List<String> = emptyList(),
    /** A copy being written; still here at the next run if that one was cut off. */
    val unfinished: String? = null,
    val savedAtEpochMs: Long? = null,
    /** What the last copy held, to tell whether anything changed since. */
    val fingerprint: String? = null,
    val failure: BackupFailure? = null,
    val failureClosed: Boolean = false,
) {
    val showOnToday: Boolean get() = folder != null && failure != null && !failureClosed
}

class AppPrefs(private val context: Context) {

    /** In the no-backup folder, so Android's own backup never carries it to another phone. */
    private val phone by lazy {
        PreferenceDataStoreFactory.create { File(context.noBackupFilesDir, "phone.preferences_pb") }
    }

    private object PhoneKeys {
        val folder = stringPreferencesKey("auto_backup_folder")
        val folderName = stringPreferencesKey("auto_backup_folder_name")
        /** The folder that the copies, date and fingerprint belong to. Kept while switched off. */
        val copiesFolder = stringPreferencesKey("auto_backup_copies_folder")
        val copies = stringPreferencesKey("auto_backup_copies")
        val unfinished = stringPreferencesKey("auto_backup_unfinished")
        val savedAt = longPreferencesKey("auto_backup_saved_at")
        val fingerprint = stringPreferencesKey("auto_backup_fingerprint")
        val failure = stringPreferencesKey("auto_backup_failure")
        val failureClosed = booleanPreferencesKey("auto_backup_failure_closed")
        val quietSession = longPreferencesKey("quiet_session")
        val quietOn = booleanPreferencesKey("quiet_on")
        val askSession = longPreferencesKey("page_ask_session")
        val askEnd = longPreferencesKey("page_ask_end")
        val notificationsAsked = booleanPreferencesKey("notifications_asked")
    }

    private object Keys {
        val goal = longPreferencesKey("goal_seconds")
        val resetHour = intPreferencesKey("day_reset_hour")
        val step = longPreferencesKey("step_seconds")
        val theme = stringPreferencesKey("theme")
        val activeBook = longPreferencesKey("active_book_id")
        val ongoingNotification = booleanPreferencesKey("ongoing_notification")
        val goalEnabled = GOAL_ENABLED
        val countUp = booleanPreferencesKey("count_up")
        val pagePrompt = booleanPreferencesKey("page_prompt")
        val timeLeftAfter = intPreferencesKey("time_left_after_minutes")
        val timeLeftEnabled = booleanPreferencesKey("time_left_enabled")
        val accentSource = stringPreferencesKey("accent_source")
        val accentColor = stringPreferencesKey("accent_color")
        val quietWhileReading = booleanPreferencesKey("quiet_while_reading")
        val paceFrom = stringPreferencesKey("pace_from")
        val readingSpeed = intPreferencesKey("reading_speed")
        val ownReadingSpeed = booleanPreferencesKey("own_reading_speed")
        val timeBasis = stringPreferencesKey("time_basis")
        val timeSpan = stringPreferencesKey("time_span")
        val showUsualSpeed = booleanPreferencesKey("show_usual_speed")
        val usualLine = stringPreferencesKey("usual_line")
        val paceInWords = booleanPreferencesKey("pace_in_words")
        val shortBreak = intPreferencesKey("short_break_minutes")
        val pagesHintClosedDay = stringPreferencesKey("pages_hint_closed_day")
        val speedTold = booleanPreferencesKey("speed_told")
        val isbnsWithoutPages = stringSetPreferencesKey("isbns_without_pages")
        val isbnsWithoutLanguage = stringSetPreferencesKey("isbns_without_language")
        val pageLookupRetryAt = longPreferencesKey("page_lookup_retry_at")
    }

    val settings: Flow<Settings> = context.dataStore.data.map { it.toSettings() }

    /** The day the "add pages" message was last closed: it stays away until the next one. Not a setting, so not backed up. */
    val pagesHintClosedDay: Flow<String?> = context.dataStore.data.map { it[Keys.pagesHintClosedDay] }

    suspend fun current(): Settings = settings.first()

    suspend fun setGoalSeconds(value: Long) = edit { it[Keys.goal] = value }
    suspend fun setResetHour(value: Int) = edit { it[Keys.resetHour] = value }
    suspend fun setStepSeconds(value: Long) = edit { it[Keys.step] = value }
    suspend fun setTheme(value: ThemeMode) = edit { it[Keys.theme] = value.name }
    suspend fun setOngoingNotification(value: Boolean) = edit { it[Keys.ongoingNotification] = value }
    suspend fun setGoalEnabled(value: Boolean) = edit { it[Keys.goalEnabled] = value }
    suspend fun setCountUp(value: Boolean) = edit { it[Keys.countUp] = value }
    suspend fun setPagePrompt(value: Boolean) = edit { it[Keys.pagePrompt] = value }
    suspend fun setTimeLeftAfterMinutes(value: Int) =
        edit { it[Keys.timeLeftAfter] = value.coerceAtLeast(Settings.MIN_TIME_LEFT_AFTER_MIN) }
    suspend fun setTimeLeftEnabled(value: Boolean) = edit { it[Keys.timeLeftEnabled] = value }
    suspend fun setAccent(source: AccentSource, color: String?) = edit {
        it[Keys.accentSource] = source.name
        if (color == null) it.remove(Keys.accentColor) else it[Keys.accentColor] = color
    }
    suspend fun setQuietWhileReading(value: Boolean) = edit { it[Keys.quietWhileReading] = value }
    suspend fun setPaceFrom(value: PaceFrom) = edit { it[Keys.paceFrom] = value.name }
    suspend fun setReadingSpeed(wordsPerMinute: Int?, own: Boolean) = edit {
        if (wordsPerMinute == null) it.remove(Keys.readingSpeed) else it[Keys.readingSpeed] = wordsPerMinute
        it[Keys.ownReadingSpeed] = own
    }
    suspend fun setShowUsualSpeed(on: Boolean) = edit { it[Keys.showUsualSpeed] = on }
    suspend fun setUsualLine(line: UsualLine) = edit { it[Keys.usualLine] = line.name }
    /** Shows [line], or neither when null; the one chosen before is then kept. */
    suspend fun showUsualLine(line: UsualLine?) = edit {
        it[Keys.showUsualSpeed] = line != null
        if (line != null) it[Keys.usualLine] = line.name
    }
    suspend fun setPaceInWords(on: Boolean) = edit { it[Keys.paceInWords] = on }
    suspend fun setShortBreakMinutes(value: Int) = edit { it[Keys.shortBreak] = value }
    suspend fun setReadingTime(basis: TimeBasis, span: TimeSpan, minutesAWeek: Int?) = edit {
        it[Keys.timeBasis] = basis.name
        it[Keys.timeSpan] = span.name
        it.setMinutesAWeek(minutesAWeek)
    }
    suspend fun setPagesHintClosedDay(dayKey: String) = edit { it[Keys.pagesHintClosedDay] = dayKey }

    /** The message about the first worked-out reading speed is over. Not a setting, so not backed up. */
    suspend fun speedTold(): Boolean = context.dataStore.data.first()[Keys.speedTold] ?: false
    suspend fun setSpeedTold(told: Boolean) = edit { it[Keys.speedTold] = told }

    /** ISBNs Open Library has no page count for, and when a failed lookup may be tried again. Not settings, so not backed up. */
    suspend fun isbnsWithoutPages(): Set<String> = context.dataStore.data.first()[Keys.isbnsWithoutPages].orEmpty()
    suspend fun addIsbnWithoutPages(isbn: String) =
        edit { it[Keys.isbnsWithoutPages] = it[Keys.isbnsWithoutPages].orEmpty() + isbn }
    /** The same for the language. An ISBN can have one and not the other. */
    suspend fun isbnsWithoutLanguage(): Set<String> = context.dataStore.data.first()[Keys.isbnsWithoutLanguage].orEmpty()
    suspend fun addIsbnWithoutLanguage(isbn: String) =
        edit { it[Keys.isbnsWithoutLanguage] = it[Keys.isbnsWithoutLanguage].orEmpty() + isbn }
    suspend fun pageLookupRetryAt(): Long = context.dataStore.data.first()[Keys.pageLookupRetryAt] ?: 0
    suspend fun setPageLookupRetryAt(epochMs: Long) = edit { it[Keys.pageLookupRetryAt] = epochMs }

    /** What was done about Do Not Disturb for a session on this phone. In no backup. */
    suspend fun quietRecord(): QuietRecord? = phone.data.first().let { p ->
        p[PhoneKeys.quietSession]?.let { QuietRecord(it, on = p[PhoneKeys.quietOn] ?: false) }
    }

    suspend fun setQuietRecord(record: QuietRecord?) {
        phone.edit {
            if (record == null) {
                it.remove(PhoneKeys.quietSession)
                it.remove(PhoneKeys.quietOn)
            } else {
                it[PhoneKeys.quietSession] = record.sessionId
                it[PhoneKeys.quietOn] = record.on
            }
        }
    }

    /** The page to ask for when Today is next opened, after the clock was stopped outside the app. In no backup. */
    val pageAsk: Flow<PageAsk?> by lazy {
        phone.data.map { p -> p[PhoneKeys.askSession]?.let { PageAsk(it, p[PhoneKeys.askEnd] ?: 0) } }.distinctUntilChanged()
    }

    suspend fun setPageAsk(ask: PageAsk?) {
        phone.edit {
            if (ask == null) {
                it.remove(PhoneKeys.askSession)
                it.remove(PhoneKeys.askEnd)
            } else {
                it[PhoneKeys.askSession] = ask.sessionId
                it[PhoneKeys.askEnd] = ask.endEpochMs
            }
        }
    }

    /** Whether the app has asked for Android's notification permission. It does so once. In no backup. */
    suspend fun notificationsAsked(): Boolean = phone.data.first()[PhoneKeys.notificationsAsked] ?: false

    suspend fun setNotificationsAsked() {
        phone.edit { it[PhoneKeys.notificationsAsked] = true }
    }

    val autoBackup: Flow<AutoBackupState> by lazy {
        phone.data.map { p ->
            AutoBackupState(
                folder = p[PhoneKeys.folder],
                folderName = p[PhoneKeys.folderName],
                copies = p.copies(),
                unfinished = p[PhoneKeys.unfinished],
                savedAtEpochMs = p[PhoneKeys.savedAt],
                fingerprint = p[PhoneKeys.fingerprint],
                failure = p[PhoneKeys.failure]?.let { name -> BackupFailure.entries.firstOrNull { it.name == name } ?: BackupFailure.OTHER },
                failureClosed = p[PhoneKeys.failureClosed] ?: false,
            )
        }
    }

    /** Null switches it off. Picking the same folder again carries on with the copies already there. */
    suspend fun setAutoBackupFolder(folder: String?, name: String?) {
        phone.edit {
            it.remove(PhoneKeys.failure)
            it.remove(PhoneKeys.failureClosed)
            if (folder == null) {
                it.remove(PhoneKeys.folder)
                it.remove(PhoneKeys.folderName)
                return@edit
            }
            if (it[PhoneKeys.copiesFolder] != folder) {
                it.remove(PhoneKeys.copies)
                it.remove(PhoneKeys.unfinished)
                it.remove(PhoneKeys.savedAt)
                it.remove(PhoneKeys.fingerprint)
                it[PhoneKeys.copiesFolder] = folder
            }
            it[PhoneKeys.folder] = folder
            if (name != null) it[PhoneKeys.folderName] = name else it.remove(PhoneKeys.folderName)
        }
    }

    suspend fun setAutoBackupUnfinished(copy: String) {
        phone.edit { it[PhoneKeys.unfinished] = copy }
    }

    suspend fun autoBackupSaved(copy: String, atEpochMs: Long, fingerprint: String) {
        phone.edit {
            // More than are ever kept, so copies that couldn't be deleted yet aren't forgotten.
            it[PhoneKeys.copies] = (it.copies() + copy).takeLast(50).joinToString("\n")
            it[PhoneKeys.savedAt] = atEpochMs
            it[PhoneKeys.fingerprint] = fingerprint
            it.remove(PhoneKeys.unfinished)
            it.remove(PhoneKeys.failure)
            it.remove(PhoneKeys.failureClosed)
        }
    }

    /** The folder is fine and nothing changed since the last copy. */
    suspend fun autoBackupUpToDate() {
        phone.edit {
            it.remove(PhoneKeys.unfinished)
            it.remove(PhoneKeys.failure)
            it.remove(PhoneKeys.failureClosed)
        }
    }

    suspend fun autoBackupFailed(why: BackupFailure) {
        phone.edit {
            it[PhoneKeys.failure] = why.name
            it.remove(PhoneKeys.failureClosed)
        }
    }

    /** Hides the message on Today. Settings goes on saying what is wrong. */
    suspend fun closeAutoBackupFailure() {
        phone.edit { it[PhoneKeys.failureClosed] = true }
    }

    private fun Preferences.copies(): List<String> = this[PhoneKeys.copies]?.split("\n").orEmpty()

    suspend fun setActiveBookId(value: Long?) = edit {
        if (value == null) it.remove(Keys.activeBook) else it[Keys.activeBook] = value
    }

    private suspend fun edit(block: (androidx.datastore.preferences.core.MutablePreferences) -> Unit) {
        context.dataStore.edit(block)
    }

    private fun Preferences.toSettings() = Settings(
        goalSeconds = this[Keys.goal] ?: Settings.DEFAULT_GOAL_SECONDS,
        resetHour = this[Keys.resetHour] ?: Settings.DEFAULT_RESET_HOUR,
        stepSeconds = Settings.stepOf(this[Keys.step]),
        theme = this[Keys.theme]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() } ?: ThemeMode.SYSTEM,
        activeBookId = this[Keys.activeBook],
        ongoingNotification = this[Keys.ongoingNotification] ?: true,
        goalEnabled = this[Keys.goalEnabled] ?: true,
        countUp = this[Keys.countUp] ?: false,
        pagePrompt = this[Keys.pagePrompt] ?: false,
        timeLeftAfterMinutes = this[Keys.timeLeftAfter] ?: Settings.DEFAULT_TIME_LEFT_AFTER_MIN,
        timeLeftEnabled = this[Keys.timeLeftEnabled] ?: true,
        accentSource = AccentSource.entries.firstOrNull { it.name == this[Keys.accentSource] } ?: AccentSource.ORANGE,
        accentColor = this[Keys.accentColor],
        quietWhileReading = this[Keys.quietWhileReading] ?: false,
        paceFrom = named(this[Keys.paceFrom], PaceFrom.LAST_100),
        readingSpeed = this[Keys.readingSpeed],
        ownReadingSpeed = this[Keys.ownReadingSpeed] ?: false,
        timeBasis = named(this[Keys.timeBasis], TimeBasis.BOOK),
        timeSpan = named(this[Keys.timeSpan], TimeSpan.FOUR_WEEKS),
        minutesAWeek = minutesAWeek(),
        showUsualSpeed = this[Keys.showUsualSpeed] ?: false,
        usualLine = named(this[Keys.usualLine], UsualLine.AHEAD),
        paceInWords = this[Keys.paceInWords] ?: false,
        shortBreakMinutes = this[Keys.shortBreak] ?: Settings.DEFAULT_SHORT_BREAK_MIN,
    )
}
