package app.readingclock.domain

/** The big number, the same one in the app, the widget and the notification. */
data class MainNumber(val kind: Kind, val ms: Long) {
    enum class Kind {
        /** Counting down to the goal. */
        TIME_LEFT,

        /** Counting up from the goal, shown with a plus. */
        PAST_GOAL,

        /** The day's total, counting up. */
        TIME_READ,
    }

    val countsDown: Boolean get() = kind == Kind.TIME_LEFT
}

/** On every screen but Today while the clock runs: how long this session is, in whole minutes, so that nothing ticks. */
fun runningLine(sinceEpochMs: Long, nowEpochMs: Long): String {
    val minutes = (nowEpochMs - sinceEpochMs) / 60_000
    return if (minutes < 1) "Reading" else "Reading · ${Durations.short(minutes * 60)}"
}

/** Milliseconds until each alarm the running clock needs; null = none. */
data class RedrawPlan(val ringTickInMs: Long?, val goalFlipInMs: Long?)

/**
 * Everything the widget, notification and app need to draw the clock, as of one read of the
 * database. Time-dependent values take `nowEpochMs` so one snapshot can be drawn at any moment
 * while the clock runs.
 */
data class TimerSnapshot(
    /** The reading day shown: the active session's day while running, else today's. */
    val dayKey: String,
    /** 0 = no goal. */
    val goalSeconds: Long,
    /**
     * Closed sessions plus adjustments for [dayKey], in milliseconds. Of the running session only what was added
     * or taken off by hand and its breaks ([runningAdjustedMs]), so it can be below zero while that one runs.
     */
    val loggedMs: Long,
    /** Start of the running session, or null when paused. */
    val runningSinceEpochMs: Long?,
    val activeBookId: Long?,
    val activeBookTitle: String?,
    val activeBookSpineColor: String?,
    /** Quick-adjust step from settings (30s by default). */
    val stepSeconds: Long,
    /** Whether the ongoing notification is switched on in Settings. */
    val showNotification: Boolean = true,
    /** The main number shows time read even though there is a goal. Without a goal it always does. */
    val countUp: Boolean = false,
    val runningAdjustedMs: Long = 0,
    /** There is a session for −30s and +30s to change ([StepTarget]). */
    val canStep: Boolean = true,
) {
    /** When the running session would have begun without its breaks and what was added or taken off: what says how long it is counts from here. */
    val runningCountsFromEpochMs: Long? get() = runningSinceEpochMs?.minus(runningAdjustedMs)

    val isRunning: Boolean get() = runningSinceEpochMs != null
    val hasGoal: Boolean get() = goalSeconds > 0
    val goalMs: Long get() = goalSeconds * 1000

    fun runningMs(nowEpochMs: Long): Long =
        runningSinceEpochMs?.let { (nowEpochMs - it).coerceAtLeast(0) } ?: 0

    /** Time read today: never below zero. */
    fun readMs(nowEpochMs: Long): Long = (loggedMs + runningMs(nowEpochMs)).coerceAtLeast(0)

    /**
     * What Today says about the clock. Nothing before the first reading of the day, when nothing can be
     * paused yet, unless there are books and none is chosen: [noBook].
     */
    fun status(noBook: Boolean): String = when {
        isRunning -> if (noBook) "Reading, no book" else "Reading"
        loggedMs > 0 -> if (noBook) "Paused, no book" else "Paused"
        else -> if (noBook) "No book chosen" else ""
    }

    /** Always false without a goal. */
    fun isPastGoal(nowEpochMs: Long): Boolean = hasGoal && readMs(nowEpochMs) >= goalMs

    /** Time left to the goal; 0 once it is met, or without one. */
    fun remainingMs(nowEpochMs: Long): Long = (goalMs - readMs(nowEpochMs)).coerceAtLeast(0)

    /** Time read past the goal; 0 before it is met, or without one. */
    fun overtimeMs(nowEpochMs: Long): Long = if (hasGoal) (readMs(nowEpochMs) - goalMs).coerceAtLeast(0) else 0

    fun mainNumber(nowEpochMs: Long): MainNumber = when {
        countUp || !hasGoal -> MainNumber(MainNumber.Kind.TIME_READ, readMs(nowEpochMs))
        isPastGoal(nowEpochMs) -> MainNumber(MainNumber.Kind.PAST_GOAL, overtimeMs(nowEpochMs))
        else -> MainNumber(MainNumber.Kind.TIME_LEFT, remainingMs(nowEpochMs))
    }

    /** Ring fill, 0.0 to 1.0. Without a goal there is nothing to fill: the ring stays an empty track. */
    fun progress(nowEpochMs: Long): Float =
        if (!hasGoal) 0f else (readMs(nowEpochMs).toFloat() / goalMs).coerceIn(0f, 1f)

    /** When the running clock reaches (or reached) the goal, in epoch ms. Null when paused or without a goal. */
    fun goalReachedEpochMs(): Long? =
        if (!hasGoal) null else runningSinceEpochMs?.let { it + (goalMs - loggedMs) }

    /**
     * What must be redrawn while the clock runs untouched. Paused, past the goal or without one:
     * nothing. Counting down, the number has to turn around at the goal. Counting up, only the ring
     * has to close there, so the last tick does it and no goal alarm is needed.
     */
    fun redrawPlan(nowEpochMs: Long, tickMs: Long): RedrawPlan {
        if (!isRunning || !hasGoal || isPastGoal(nowEpochMs)) return RedrawPlan(null, null)
        val remaining = remainingMs(nowEpochMs)
        return if (countUp) RedrawPlan(minOf(tickMs, remaining), null)
        else RedrawPlan(tickMs.takeIf { remaining > it }, remaining)
    }
}
