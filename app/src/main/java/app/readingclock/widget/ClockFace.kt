package app.readingclock.widget

import app.readingclock.domain.MainNumber
import app.readingclock.domain.TimerSnapshot
import app.readingclock.ui.formatClock

/**
 * What the dial shows, from one snapshot. Pure.
 *
 * While running, a real `Chronometer` counts: down to the goal (base = now + remaining), then,
 * after the GOAL_REACHED alarm redraws the widget, up from the goal with format "+%s". Showing
 * time read, it counts up from the start of the day's reading and never turns around.
 * While paused the digits cannot change, so they are fixed text in the same style.
 */
data class ClockFace(
    val running: Boolean,
    /** Countdown before the goal; count-up after it, or when showing time read. Only meaningful while [running]. */
    val countDown: Boolean,
    /** `Chronometer` base in `SystemClock.elapsedRealtime()` time. Only meaningful while [running]. */
    val baseElapsedMs: Long,
    /** `Chronometer` format: "+%s" for overtime, else null. */
    val format: String?,
    /** The digits as they read right now: the fixed text while paused. */
    val text: String,
    /** Digits in accent (overtime) rather than ink_primary. */
    val accentDigits: Boolean,
    /** Ring fill 0..1. */
    val progress: Float,
    /** The longest the digits can get before the next redraw, for sizing them. */
    val widestText: String,
) {
    /** Accent ring only while the clock runs; the paused ring is muted, even past the goal. */
    val ringIsAccent: Boolean get() = running

    /** The spec's step-down rule: long strings (≥ 8 chars, like "+1:05:12") use the smaller size. */
    val longDigits: Boolean get() = widestText.length >= 8

    companion object {
        const val OVERTIME_FORMAT = "+%s"

        fun of(snap: TimerSnapshot, nowEpochMs: Long, nowElapsedMs: Long): ClockFace {
            val number = snap.mainNumber(nowEpochMs)
            val overtime = number.kind == MainNumber.Kind.PAST_GOAL
            val sign = if (overtime) "+" else ""
            val text = sign + formatClock(number.ms)
            val running = snap.isRunning
            // Counting down, the string only gets shorter. Counting up it grows, and nothing
            // redraws at 1:00:00, so size for the hour form from the start.
            val widest = if (running && !number.countsDown) sign + formatClock(maxOf(number.ms, HOUR_MS)) else text
            return ClockFace(
                running = running,
                countDown = number.countsDown,
                baseElapsedMs = if (number.countsDown) nowElapsedMs + number.ms else nowElapsedMs - number.ms,
                format = if (overtime) OVERTIME_FORMAT else null,
                text = text,
                accentDigits = overtime,
                progress = snap.progress(nowEpochMs),
                widestText = widest,
            )
        }

        private const val HOUR_MS = 60 * 60 * 1000L
    }
}
