package app.readingclock.ui.history

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import app.readingclock.ReadingClockApp
import app.readingclock.data.Adjustment
import app.readingclock.data.Book
import app.readingclock.data.DailyGoal
import app.readingclock.data.PastRead
import app.readingclock.data.Session
import app.readingclock.data.Settings
import app.readingclock.domain.BookFinish
import app.readingclock.domain.Consistency
import app.readingclock.domain.DayLines
import app.readingclock.domain.DayRules
import app.readingclock.domain.FinishDay
import app.readingclock.domain.GoalDays
import app.readingclock.domain.History
import app.readingclock.domain.Pages
import app.readingclock.domain.ReadSummary
import app.readingclock.domain.ReadingSpeed
import app.readingclock.domain.Reads
import app.readingclock.domain.Report
import app.readingclock.domain.Reports
import app.readingclock.domain.Stats
import app.readingclock.domain.TimePart
import app.readingclock.domain.WorkedOutSpeed
import app.readingclock.ui.rememberNow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

private class Tables(
    val settings: Settings,
    val books: List<Book>,
    val sessions: List<Session>,
    val adjustments: List<Adjustment>,
    val goals: List<DailyGoal>,
    val reads: List<PastRead>,
    val running: Boolean,
)

/** What Books, History and Stats draw, as far as it takes a pass over the whole history to work out. */
internal class HistoryData(
    val settings: Settings,
    val now: Long,
    val todayKey: String,
    val books: List<Book>,
    val booksById: Map<Long, Book>,
    val reads: List<PastRead>,
    val totals: Map<String, Long>,
    val goalDays: GoalDays,
    val sessions: List<Session>,
    val adjustments: List<Adjustment>,
    val sessionsByDay: Map<String, List<Session>>,
    val adjustmentsByDay: Map<String, List<Adjustment>>,
    val consistency: Consistency,
    private val finishes: List<BookFinish>,
) {
    private val zone = ZoneId.systemDefault()
    private val pagesByDay by lazy { Pages.readByDay(books, reads, sessions) }

    /** The goal of each day up to today, and of the days before the first one recorded. */
    val goals: Map<String, Long> get() = goalDays.byDay
    val fallbackGoal: Long get() = goalDays.before

    /** The goal now in force: 0 when goals are switched off. */
    val currentGoal: Long get() = settings.effectiveGoalSeconds

    /** Null when nothing was read in [month]. Goes through the whole history: see [rememberWorkedOut]. */
    fun report(month: YearMonth): Report? =
        Reports.of(month, todayKey, totals, goals, fallbackGoal, books, sessions, adjustments, finishes, zone, now)

    /** Of all time when [year] is null. As slow as [report]. */
    fun stats(year: Int?, weekStart: DayOfWeek): Stats = Stats.of(
        year, todayKey, totals, goals, fallbackGoal, books, sessions, adjustments, finishes, pagesByDay, weekStart, zone, now,
        workedOutSpeed.takeIf { year == null },
    )

    /** The years Stats can show, oldest first. */
    val years: List<Int> = Stats.years(todayKey, totals, finishes)

    /** The years All time offers, newest first. */
    val yearsRead: List<Int> = Stats.yearsRead(totals, finishes)

    /** Of the finished reads that have time. */
    fun summaries(bookId: Long): List<ReadSummary> = booksById[bookId]?.let {
        Reads.summaries(it, reads, sessions, adjustments, zone, settings.resetHour, now)
    }.orEmpty()

    /** The days a finished read can be said to have ended on; null when it isn't finished. */
    fun finishDays(book: Book, readId: Long?): ClosedRange<LocalDate>? =
        FinishDay.range(book, readId, reads, sessions, adjustments, todayKey, zone, settings.resetHour)

    /** Over all time, whatever is shown. */
    val workedOutSpeed: WorkedOutSpeed? by lazy { ReadingSpeed.workedOut(books, reads, sessions, adjustments) }

    /** What one day's reading went to. */
    fun parts(dayKey: String): List<TimePart> =
        DayLines.parts(sessionsByDay[dayKey].orEmpty(), adjustmentsByDay[dayKey].orEmpty(), booksById, totals[dayKey] ?: 0, now)

    /** Sessions and adjustments of one day, in time order. */
    fun entries(dayKey: String): List<Any> =
        (sessionsByDay[dayKey].orEmpty().map { it.startEpochMs to it as Any } +
            adjustmentsByDay[dayKey].orEmpty().map { it.createdEpochMs to it as Any })
            .sortedBy { it.first }.map { it.second }
}

private fun build(tables: Tables, now: Long): HistoryData {
    val st = tables.settings
    val todayKey = DayRules.dayKey(now, ZoneId.systemDefault(), st.resetHour)
    val totals = History.dayTotals(tables.sessions, tables.adjustments, now)
    // With goals switched off History mentions none, not even on days that had one. They are kept,
    // and show again when goals are switched back on.
    val goals = if (st.goalEnabled) GoalDays.of(tables.goals, todayKey, st.goalSeconds) else GoalDays.None
    return HistoryData(
        settings = st,
        now = now,
        todayKey = todayKey,
        books = tables.books,
        booksById = tables.books.associateBy { it.id },
        reads = tables.reads,
        totals = totals,
        goalDays = goals,
        sessions = tables.sessions,
        adjustments = tables.adjustments,
        sessionsByDay = tables.sessions.groupBy { it.dayKey },
        adjustmentsByDay = tables.adjustments.groupBy { it.dayKey },
        consistency = History.consistency(todayKey, totals, goals.byDay, goals.before),
        finishes = Reports.finishes(tables.books, tables.reads, ZoneId.systemDefault(), st.resetHour),
    )
}

/** Null until the first load. All the arithmetic runs off the main thread. */
@Composable
internal fun rememberHistoryData(app: ReadingClockApp): HistoryData? {
    val tables by remember {
        combine(
            app.prefs.settings,
            app.database.books().observeAll(),
            app.database.sessions().observeAll(),
            app.database.adjustments().observeAll(),
            combine(app.database.dailyGoals().observeAll(), app.database.reads().observeAll(), ::Pair),
        ) { settings, books, sessions, adjustments, (goals, reads) ->
            Tables(settings, books, sessions, adjustments, goals, reads, sessions.any { it.endEpochMs == null })
        }.flowOn(Dispatchers.Default)
    }.collectAsState(initial = null)
    // Coarse tick: totals here show whole minutes.
    val now by rememberNow(30_000, active = tables?.running == true)
    val data by produceState<HistoryData?>(null, tables, now) {
        tables?.let { value = withContext(Dispatchers.Default) { build(it, now) } }
    }
    return data
}

internal class WorkedOut<T>(val choice: Any?, val result: T)

/**
 * [work] done off the main thread for [choice], and again when [data] changes. Null until there is a
 * result for this choice; one from older data stays until the new one is ready, so nothing flickers.
 */
@Composable
internal fun <T> rememberWorkedOut(data: Any?, choice: Any?, work: () -> T): WorkedOut<T>? {
    val latest by produceState<WorkedOut<T>?>(null, data, choice) {
        value = withContext(Dispatchers.Default) { WorkedOut(choice, work()) }
    }
    return latest?.takeIf { it.choice == choice }
}
