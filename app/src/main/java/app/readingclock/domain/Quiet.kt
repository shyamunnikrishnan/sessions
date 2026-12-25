package app.readingclock.domain

/**
 * What the app did about Do Not Disturb for one session. [on] = it switched its rule on. False = it
 * leaves Do Not Disturb alone until the clock is next started: it was on already, or the user
 * switched it off while reading.
 */
data class QuietRecord(val sessionId: Long, val on: Boolean)

/** The app's own Do Not Disturb rule, as the system has it. */
enum class QuietRule {
    MISSING,

    /** The user switched the rule itself off in the phone's settings; it can't be started. */
    DISABLED,
    OFF,
    ON,

    /** There, but this Android version doesn't tell whether it is on (before Android 15). */
    UNKNOWN,
}

enum class QuietStep {
    NOTHING,
    TURN_ON,
    TURN_OFF,

    /** Delete the rule, which also ends it. */
    REMOVE,
}

data class QuietDecision(val step: QuietStep, val record: QuietRecord?)

/** How the switch in Settings stands. Only [WORKING] may look switched on. */
enum class QuietStatus { OFF, WORKING, NEEDS_ACCESS, RULE_DISABLED }

/** "Quiet while reading": when Do Not Disturb goes on and off. */
object Quiet {
    /**
     * Brings Do Not Disturb in line with the clock. Safe to ask again at any time: with nothing
     * changed it answers [QuietStep.NOTHING].
     *
     * @param running id of the running session, or null when the clock is stopped
     * @param dndOn whether Do Not Disturb is on at all, whoever switched it on
     * @param forceStopped the user force-stopped the app since it was last here
     */
    fun decide(
        wanted: Boolean, access: Boolean, running: Long?, record: QuietRecord?, rule: QuietRule, dndOn: Boolean,
        forceStopped: Boolean = false,
    ): QuietDecision {
        // Nothing can be done. Remember only what the user chose for this session.
        if (!access) return QuietDecision(QuietStep.NOTHING, record?.takeIf { !it.on && it.sessionId == running })
        if (!wanted) return QuietDecision(if (rule == QuietRule.MISSING) QuietStep.NOTHING else QuietStep.REMOVE, null)

        val maybeOn = rule == QuietRule.ON || rule == QuietRule.UNKNOWN
        // A rule that was started is always ended by the app too. When the user switches it off, the
        // system only sets it aside, says it is off, and forgets that over a reboot: it would come back.
        val end = if (maybeOn || (rule == QuietRule.OFF && record?.on == true)) QuietStep.TURN_OFF else QuietStep.NOTHING
        // Also without a record: after the app's data was cleared, the rule can still be on.
        if (running == null) return QuietDecision(end, null)

        val leaveAlone = QuietRecord(running, on = false)
        return when {
            // The phone may have been silent for long, with nothing on the app's side to show it.
            forceStopped && record != null -> QuietDecision(end, leaveAlone)
            // Another session than the one on record: its stop was never seen, but the rule is still on.
            record?.on == true && dndOn && maybeOn -> QuietDecision(QuietStep.NOTHING, QuietRecord(running, on = true))
            // Switched off by hand.
            record?.on == true && record.sessionId == running -> QuietDecision(end, leaveAlone)
            record?.sessionId == running -> QuietDecision(QuietStep.NOTHING, record)
            dndOn || rule == QuietRule.DISABLED -> QuietDecision(end, leaveAlone)
            else -> QuietDecision(QuietStep.TURN_ON, QuietRecord(running, on = true))
        }
    }

    /**
     * @param starts the app's process starts, newest first: whether the system calls each the first
     *   after a force stop. It can say so for the next few as well, so only the first of a row counts.
     */
    fun isFirstAfterForceStop(starts: List<Boolean>): Boolean = starts.getOrNull(0) == true && starts.getOrNull(1) != true

    fun status(wanted: Boolean, access: Boolean, rule: QuietRule): QuietStatus = when {
        !wanted -> QuietStatus.OFF
        !access -> QuietStatus.NEEDS_ACCESS
        rule == QuietRule.DISABLED -> QuietStatus.RULE_DISABLED
        else -> QuietStatus.WORKING // a missing rule is made when the clock starts
    }
}
