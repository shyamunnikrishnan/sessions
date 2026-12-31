package app.readingclock.timer

import app.readingclock.data.AppDatabase
import app.readingclock.data.AppPrefs
import app.readingclock.data.BookStatus
import app.readingclock.data.DailyGoal
import app.readingclock.data.PastRead
import app.readingclock.data.Session
import app.readingclock.data.Settings
import app.readingclock.domain.BookMove
import app.readingclock.domain.DayRules
import app.readingclock.domain.EditedTimes
import app.readingclock.domain.FinishDay
import app.readingclock.domain.Finishing
import app.readingclock.domain.GoalDays
import app.readingclock.domain.Overlaps
import app.readingclock.domain.PageAsk
import app.readingclock.domain.PageRange
import app.readingclock.domain.PageTrail
import app.readingclock.domain.Reads
import app.readingclock.domain.SessionPages
import app.readingclock.domain.ShortBreak
import app.readingclock.domain.ShortSession
import app.readingclock.domain.StepTarget
import app.readingclock.domain.TimerSnapshot
import app.readingclock.domain.fitted
import androidx.room.withTransaction
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalDate
import java.time.ZoneId

/** The [session] that ended when the clock was stopped. Not [kept]: it was too short, and is gone ([ShortSession]). */
data class Stopped(val session: Session, val kept: Boolean)

/**
 * The one place that changes the clock. The app, the widget and the notification all go
 * through it, so they can never disagree.
 *
 * Every write is serialised by a mutex, because taps can arrive from several receivers at once.
 * After a write, callers run [TimerEffects.refresh] to redraw the widget and notification.
 */
class TimerRepository(
    private val db: AppDatabase,
    private val prefs: AppPrefs,
    private val now: () -> Long = System::currentTimeMillis,
    private val zone: () -> ZoneId = ZoneId::systemDefault,
) {
    private val mutex = Mutex()

    /** Emits a fresh snapshot whenever a timer table or a setting changes. */
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    fun observe(): Flow<TimerSnapshot> =
        combine(
            db.invalidationTracker.createFlow(*AppDatabase.TIMER_TABLES, emitInitialState = true),
            prefs.settings,
        ) { _, settings -> settings }
            .conflate()
            .mapLatest { snapshot(it) }

    suspend fun snapshot(): TimerSnapshot = snapshot(prefs.current())

    private suspend fun snapshot(settings: Settings): TimerSnapshot {
        val active = db.sessions().active()
        val dayKey = active?.dayKey ?: todayKey(settings)
        val closedMs = db.sessions().closedMsForDay(dayKey)
        val runningAdjustedMs = if (active == null) 0 else (active.adjustedSeconds - active.pausedSeconds) * 1000
        val adjustMs = db.adjustments().sumSecondsForDay(dayKey) * 1000
        val goal = if (settings.goalEnabled) db.dailyGoals().get(dayKey)?.goalSeconds ?: settings.goalSeconds else 0
        val book = settings.activeBookId?.let { db.books().get(it) }
        return TimerSnapshot(
            dayKey = dayKey,
            goalSeconds = goal,
            loggedMs = closedMs + adjustMs + runningAdjustedMs,
            runningSinceEpochMs = active?.startEpochMs,
            activeBookId = book?.id,
            activeBookTitle = book?.title,
            activeBookSpineColor = book?.spineColor,
            stepSeconds = settings.stepSeconds,
            showNotification = settings.ongoingNotification,
            countUp = settings.countUp,
            runningAdjustedMs = runningAdjustedMs,
            canStep = StepTarget.of(db.sessions().ofDay(dayKey), book?.id) != null,
        )
    }

    /** The session being read now, or null when the clock is stopped. */
    suspend fun runningSessionId(): Long? = db.sessions().active()?.id

    /** Starts the clock: the last session goes on after a short break ([ShortBreak]), else a new one begins. */
    suspend fun start() = mutex.withLock {
        if (db.sessions().active() != null) return@withLock
        val settings = prefs.current()
        val t = now()
        val dayKey = DayRules.dayKey(t, zone(), settings.resetHour)
        val resumed = ShortBreak.resumed(db.sessions().last(), settings.activeBookId, dayKey, t, settings.shortBreakMinutes)
        if (resumed != null) {
            db.sessions().update(resumed)
            return@withLock
        }
        recordGoalIfAbsent(dayKey, settings)
        db.sessions().insert(Session(dayKey = dayKey, bookId = settings.activeBookId, startEpochMs = t))
    }

    /** Stops the clock. Returns the session it ended, or null when nothing was running. */
    suspend fun pause(): Stopped? = mutex.withLock {
        val active = db.sessions().active() ?: return@withLock null
        val t = now()
        val kept = ShortSession.isKept(active, t, db.sessions().all())
        val closed = active.copy(endEpochMs = t.coerceAtLeast(active.startEpochMs))
        if (kept) db.sessions().update(closed) else db.sessions().delete(active)
        Stopped(closed, kept)
    }

    /**
     * Puts back a session that [pause] didn't keep, as it was. Nothing when it is there already, or when another
     * one has taken its time since.
     */
    suspend fun putBack(session: Session) = mutex.withLock {
        val sessions = db.sessions().all()
        if (sessions.any { it.id == session.id } || Overlaps.find(sessions, session.startEpochMs, session.endEpochMs, now()) != null) return@withLock
        // The book may have been deleted since; the time is kept without it, as deleting a book does.
        db.sessions().insert(session.copy(bookId = session.bookId?.takeIf { db.books().get(it) != null }))
    }

    /** Starts or stops the clock. Returns the session it ended, like [pause]. */
    suspend fun toggle(): Stopped? {
        if (db.sessions().active() != null) return pause()
        start()
        return null
    }

    /** The session [ask] is about, or null when the question has lapsed ([PageAsk.due]). */
    suspend fun sessionToAskAbout(ask: PageAsk): Session? = mutex.withLock {
        ask.due(db.sessions().all(), db.books().all(), todayKey(prefs.current()))
    }

    /** Adds [deltaSeconds] to the session read now or last (negative to take time off). Nothing when there is none to change ([StepTarget]). */
    suspend fun adjust(deltaSeconds: Long) = mutex.withLock {
        val snap = snapshot()
        val target = StepTarget.of(db.sessions().ofDay(snap.dayKey), snap.activeBookId) ?: return@withLock
        val t = now()
        val delta = StepTarget.change(target, deltaSeconds, snap.readMs(t), t)
        if (delta != 0L) db.sessions().update(target.copy(adjustedSeconds = target.adjustedSeconds + delta))
    }

    /** One step forward or back, using the step size from settings. */
    suspend fun step(forward: Boolean) {
        val step = prefs.current().stepSeconds
        adjust(if (forward) step else -step)
    }

    /**
     * Changes the daily goal for today and every later day. Past days keep the goal they had.
     */
    suspend fun setGoal(goalSeconds: Long) = mutex.withLock {
        storeGoal(prefs.current().copy(goalSeconds = goalSeconds))
        prefs.setGoalSeconds(goalSeconds)
    }

    /** Switches the daily goal on or off, for today and every later day. The amount is kept. */
    suspend fun setGoalEnabled(enabled: Boolean) = mutex.withLock {
        storeGoal(prefs.current().copy(goalEnabled = enabled))
        prefs.setGoalEnabled(enabled)
    }

    /** What the clock shows: time read (true) or time left (false). */
    suspend fun setCountUp(countUp: Boolean) = mutex.withLock { prefs.setCountUp(countUp) }

    private suspend fun storeGoal(settings: Settings) = db.withTransaction {
        val today = todayKey(settings)
        val shown = db.sessions().active()?.dayKey ?: today
        GoalDays.change(db.dailyGoals().all(), shown, today, settings.effectiveGoalSeconds)
            .forEach { db.dailyGoals().upsert(it) }
    }

    /** The last one offered to split, to tell a slip that is put right. */
    private var lastMove: BookMove? = null

    /**
     * Sets the book for the running session and for sessions started from now on. Returns the move when it took
     * a running session from another book, so that it can be split there with [splitAt].
     */
    suspend fun setActiveBook(bookId: Long): BookMove? = mutex.withLock {
        prefs.setActiveBookId(bookId)
        val running = db.sessions().active() ?: return@withLock null
        db.sessions().update(running.copy(bookId = bookId, readId = null))
        BookMove.of(running, bookId, now(), lastMove).also { lastMove = it }
    }

    /**
     * Gives the time before [move] back to the book it was read from, as a session of its own; the rest goes on as
     * it is, and the day's total stays the same. Nothing when the session has been changed too much since.
     */
    suspend fun splitAt(move: BookMove) = mutex.withLock {
        db.withTransaction {
            val (before, after) = db.sessions().get(move.sessionId)?.let { move.split(it, now()) } ?: return@withTransaction
            if (db.books().get(move.from) == null) return@withTransaction
            db.sessions().insert(before)
            db.sessions().update(after)
        }
    }

    /** New reset hour for days from now on. Sessions keep the day key they were stored with. */
    suspend fun setResetHour(hour: Int) = mutex.withLock { prefs.setResetHour(hour) }

    suspend fun setStepSeconds(seconds: Long) = mutex.withLock { prefs.setStepSeconds(seconds) }

    /**
     * Edits a logged session: new start and end (end ignored while it runs), book and which
     * read of it (null = the latest), and the pages it began at (null = where the reader was) and reached
     * (null = not noted). The session keeps its day; times that were changed are kept inside that reading day and never past
     * now ([EditedTimes]). Times that would overlap another session stay as they were; the sheet doesn't offer to save them.
     * [adjustedSeconds] is what was added or taken off by hand; null leaves it, as far as the new times allow.
     */
    suspend fun editSession(id: Long, startEpochMs: Long, endEpochMs: Long?, bookId: Long?, readId: Long?, fromPage: Int?, endPage: Int?, adjustedSeconds: Long? = null) = mutex.withLock {
        val session = db.sessions().get(id) ?: return@withLock
        val resetHour = prefs.current().resetHour
        val dayStart = DayRules.dayStartEpochMs(session.dayKey, zone(), resetHour)
        val t = now()
        var (start, end) = EditedTimes.of(session, startEpochMs, endEpochMs, dayStart, t)
        if (Overlaps.find(db.sessions().all(), start, end, t, before = session) != null) {
            start = session.startEpochMs
            end = session.endEpochMs
        }
        // What is being read now is always the latest read.
        val read = if (end == null) null else ownRead(bookId, readId)
        db.sessions().update(
            session.copy(
                startEpochMs = start, endEpochMs = end, bookId = bookId, fromPage = fromPage, endPage = endPage, readId = read,
                adjustedSeconds = adjustedSeconds ?: session.adjustedSeconds,
            ).fitted(t),
        )
    }

    /** Notes the page reached in a session that has already stopped, and where it began, if not where the reader was. */
    suspend fun notePage(sessionId: Long, fromPage: Int?, page: Int) = mutex.withLock {
        db.sessions().get(sessionId)?.let { db.sessions().update(it.copy(fromPage = fromPage, endPage = page)) }
    }

    /** [readId] if it is a read of [bookId], else null: an entry must never point at another book's read. */
    private suspend fun ownRead(bookId: Long?, readId: Long?): Long? =
        readId?.takeIf { bookId != null && db.reads().get(it)?.bookId == bookId }

    /**
     * Sets the page [bookId] is at now, in its latest read. With reading already logged, it is noted on the latest
     * session, so the time before it is never mistaken for time spent on later pages; a book with
     * none gets it as its start page. Null takes back the page last noted. A session that went back to
     * read something again is passed over.
     */
    suspend fun setCurrentPage(bookId: Long, page: Int?) = mutex.withLock {
        val book = db.books().get(bookId) ?: return@withLock
        val noted = PageTrail.withCurrentPage(book, db.sessions().closedForBook(bookId), page)
        if (noted != null) db.sessions().update(noted) else db.books().update(book.copy(startPage = page))
    }

    /** Deletes a session; deleting the running one stops the clock. */
    suspend fun deleteSession(id: Long) = mutex.withLock {
        db.sessions().get(id)?.let { db.sessions().delete(it) }
    }

    /**
     * Adds a finished session typed in by hand. It belongs to the reading day it starts in. Nothing is added
     * when it overlaps another one, which the sheet doesn't offer.
     */
    suspend fun logSession(startEpochMs: Long, endEpochMs: Long, bookId: Long?, readId: Long?, fromPage: Int?, endPage: Int?) = mutex.withLock {
        val t = now()
        val end = endEpochMs.coerceAtMost(t)
        val start = startEpochMs.coerceAtMost(end)
        if (end <= start || Overlaps.find(db.sessions().all(), start, end, t) != null) return@withLock
        val settings = prefs.current()
        val dayKey = DayRules.dayKey(start, zone(), settings.resetHour)
        recordGoalIfAbsent(dayKey, settings)
        db.sessions().insert(
            Session(
                dayKey = dayKey, bookId = bookId, startEpochMs = start, endEpochMs = end, fromPage = fromPage, endPage = endPage,
                readId = ownRead(bookId, readId),
            ),
        )
    }

    suspend fun editAdjustment(id: Long, deltaSeconds: Long, bookId: Long?, readId: Long?) = mutex.withLock {
        val adjustment = db.adjustments().get(id) ?: return@withLock
        if (deltaSeconds == 0L) {
            db.adjustments().delete(adjustment)
        } else {
            db.adjustments().update(adjustment.copy(deltaSeconds = deltaSeconds, bookId = bookId, readId = ownRead(bookId, readId)))
        }
    }

    suspend fun deleteAdjustment(id: Long) = mutex.withLock {
        db.adjustments().get(id)?.let { db.adjustments().delete(it) }
    }

    /**
     * Adds a book to the Rolodex. When no book is active it becomes the active one, so a book
     * added from the widget's "Choose a book" strip is ready straight away.
     */
    suspend fun addBook(book: app.readingclock.data.Book): Long = mutex.withLock {
        val id = db.books().insert(book)
        activateIfNone(id)
        id
    }

    private suspend fun activateIfNone(bookId: Long) {
        if (prefs.current().activeBookId != null) return
        prefs.setActiveBookId(bookId)
        db.sessions().active()?.let { if (it.bookId == null) db.sessions().update(it.copy(bookId = bookId)) }
    }

    /**
     * Starts a finished book again, from [page] when given: the read just finished is kept as a
     * [PastRead] with everything logged for it, and the book goes back to the Rolodex with nothing
     * on it. Becomes the active book when there is none, like a book just added.
     *
     * If the clock still runs on that book, the session is split here: up to now it belongs to the
     * read that was finished, from now on to the new one. The day's total doesn't change. The running
     * session keeps its id, because the clock never stopped.
     */
    suspend fun readAgain(bookId: Long, page: Int? = null) = mutex.withLock {
        val started = db.withTransaction {
            val book = db.books().get(bookId)?.takeIf { it.status == BookStatus.FINISHED } ?: return@withTransaction false
            val running = db.sessions().active()?.takeIf { it.bookId == bookId }
            val split = running?.let { now().coerceAtLeast(it.startEpochMs) }
            if (running != null) db.sessions().insert(running.copy(id = 0, endEpochMs = split))
            val past = db.reads().insert(Reads.past(book))
            db.reads().moveSessions(bookId, from = null, to = past)
            db.reads().moveAdjustments(bookId, from = null, to = past)
            db.books().update(Reads.startedAgain(book, page, now()))
            // Still the same reading day, so the clock on the dial carries on.
            // Its breaks and what was added or taken off so far went with the part before.
            if (running != null && split != null) db.sessions().update(running.copy(startEpochMs = split, readId = null, adjustedSeconds = 0, pausedSeconds = 0))
            true
        }
        if (started) activateIfNone(bookId)
    }

    /**
     * Takes back [readAgain], as long as nothing has been logged since: the book is finished again,
     * on the day it was. Without this, only a second finish could end a read begun by mistake.
     */
    suspend fun undoReadAgain(bookId: Long) = mutex.withLock {
        val undone = db.withTransaction {
            val book = db.books().get(bookId)?.takeIf { it.status == BookStatus.READING } ?: return@withTransaction false
            val last = db.reads().lastOf(bookId) ?: return@withTransaction false
            if (db.reads().entriesInLatest(bookId) > 0) return@withTransaction false
            db.reads().moveSessions(bookId, from = last.id, to = null)
            db.reads().moveAdjustments(bookId, from = last.id, to = null)
            db.books().update(Reads.finishedAsBefore(book, last))
            db.reads().delete(last)
            true
        }
        if (undone && prefs.current().activeBookId == bookId) prefs.setActiveBookId(null)
    }

    /** Brings a finished or archived book back with its time and pages. Active when there is no other, like a book just added. */
    suspend fun continueReading(bookId: Long) = mutex.withLock {
        val book = db.books().get(bookId) ?: return@withLock
        db.books().update(book.copy(status = BookStatus.READING, finishedEpochMs = null))
        activateIfNone(bookId)
    }

    /**
     * Corrects the day a finished read of [bookId] ended; [readId] null is the latest. Nothing for a day
     * outside [FinishDay.range], which the sheet doesn't offer.
     */
    suspend fun setFinishDay(bookId: Long, readId: Long?, day: LocalDate) = mutex.withLock {
        val book = db.books().get(bookId) ?: return@withLock
        val settings = prefs.current()
        val range = FinishDay.range(book, readId, db.reads().all(), db.sessions().all(), db.adjustments().all(), todayKey(settings), zone(), settings.resetHour)
        if (range == null || day !in range) return@withLock
        val at = FinishDay.epochMs(day, zone(), now())
        if (readId == null) db.books().update(book.copy(finishedEpochMs = at))
        else db.reads().get(readId)?.let { db.reads().update(it.copy(finishedEpochMs = at)) }
    }

    /**
     * Changes part of a book as it is stored now. A sheet or a lookup may have an old copy: a cover that
     * arrives late must not undo an edit made since.
     */
    suspend fun editBook(bookId: Long, change: (app.readingclock.data.Book) -> app.readingclock.data.Book) = mutex.withLock {
        db.books().get(bookId)?.let { db.books().update(change(it)) }
    }

    /**
     * Moves a book out of the Rolodex without finishing it. Its sessions keep it, so History
     * still counts its time. If it was active, no book is active afterwards; a running session
     * stays with the book it was read from.
     */
    suspend fun archiveBook(bookId: Long) = mutex.withLock {
        val book = db.books().get(bookId) ?: return@withLock
        db.books().update(book.copy(status = BookStatus.ARCHIVED))
        if (prefs.current().activeBookId == bookId) prefs.setActiveBookId(null)
    }

    /**
     * Marks a book being read as finished, with the pages that were read, if they were asked for, and
     * those of sessions that had none. Nothing when it isn't being read any more.
     */
    suspend fun finishBook(bookId: Long, range: PageRange?, pages: List<SessionPages> = emptyList()) = mutex.withLock {
        val book = db.books().get(bookId)?.takeIf { it.status == BookStatus.READING } ?: return@withLock
        val finished = (range?.on(book) ?: book).copy(status = BookStatus.FINISHED, finishedEpochMs = now())
        db.withTransaction {
            Finishing.changed(book, finished, db.sessions().closedForBook(bookId), pages).forEach { db.sessions().update(it) }
            db.books().update(finished)
        }
        if (prefs.current().activeBookId == bookId) prefs.setActiveBookId(null)
    }

    /**
     * Deletes a book. Its sessions stay, without a book (the foreign key sets book_id to null),
     * so History still counts the time.
     */
    suspend fun deleteBook(bookId: Long) = mutex.withLock {
        val book = db.books().get(bookId) ?: return@withLock
        if (prefs.current().activeBookId == bookId) prefs.setActiveBookId(null)
        db.withTransaction {
            // Its reads go with it; the time that stays belongs to no book and so to no read.
            db.reads().clearSessions(bookId)
            db.reads().clearAdjustments(bookId)
            db.books().delete(book)
        }
    }

    private fun todayKey(settings: Settings) = DayRules.dayKey(now(), zone(), settings.resetHour)

    /** A day gets the goal in force now, or, if it is already past, the one it had. */
    private suspend fun recordGoalIfAbsent(dayKey: String, settings: Settings) {
        val today = todayKey(settings)
        val goal = if (dayKey >= today) settings.effectiveGoalSeconds
        else GoalDays.of(db.dailyGoals().all(), today, settings.effectiveGoalSeconds).let { it.byDay[dayKey] ?: it.before }
        db.dailyGoals().insertIfAbsent(DailyGoal(dayKey, goal))
    }

    /** Runs [block] with every clock change held back, for backup and restore. Don't call this class inside it. */
    suspend fun <T> exclusively(block: suspend () -> T): T = mutex.withLock { block() }
}
