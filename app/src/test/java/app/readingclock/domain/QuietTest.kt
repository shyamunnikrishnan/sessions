package app.readingclock.domain

import app.readingclock.domain.QuietRule.DISABLED
import app.readingclock.domain.QuietRule.MISSING
import app.readingclock.domain.QuietRule.OFF
import app.readingclock.domain.QuietRule.ON
import app.readingclock.domain.QuietRule.UNKNOWN
import app.readingclock.domain.QuietStep.NOTHING
import app.readingclock.domain.QuietStep.REMOVE
import app.readingclock.domain.QuietStep.TURN_OFF
import app.readingclock.domain.QuietStep.TURN_ON
import org.junit.Assert.assertEquals
import org.junit.Test

class QuietTest {
    private val started = QuietRecord(1, on = true)
    private val leftAlone = QuietRecord(1, on = false)

    private fun check(
        step: QuietStep, after: QuietRecord?,
        running: Long? = 1, record: QuietRecord? = null, rule: QuietRule = OFF, dnd: Boolean = false,
        wanted: Boolean = true, access: Boolean = true,
    ) = assertEquals(QuietDecision(step, after), Quiet.decide(wanted, access, running, record, rule, dnd))

    // Starting and stopping

    @Test fun goesOnWhenTheClockStarts() {
        for (rule in listOf(MISSING, OFF, UNKNOWN)) check(TURN_ON, started, rule = rule)
    }

    /** Refreshes are frequent: a second one changes nothing. */
    @Test fun staysOnWithoutBeingAskedAgain() {
        for (rule in listOf(ON, UNKNOWN)) check(NOTHING, started, record = started, rule = rule, dnd = true)
    }

    @Test fun goesOffWhenTheClockStops() {
        for (rule in listOf(ON, UNKNOWN)) check(TURN_OFF, null, running = null, record = started, rule = rule, dnd = true)
    }

    @Test fun nothingToDoWhileStopped() {
        for (rule in listOf(OFF, MISSING, DISABLED)) for (dnd in listOf(true, false)) check(NOTHING, null, running = null, rule = rule, dnd = dnd)
    }

    // Do Not Disturb already on

    @Test fun leavesOthersAlone() {
        check(NOTHING, leftAlone, dnd = true)
        check(NOTHING, leftAlone, rule = MISSING, dnd = true)
        check(NOTHING, leftAlone, record = leftAlone, dnd = true)
        check(NOTHING, null, running = null, record = leftAlone, dnd = true)
    }

    /** A bedtime schedule that ends, or the user's own switch: it isn't ours to bring back. */
    @Test fun doesNotStepInWhenOthersEnd() = check(NOTHING, leftAlone, record = leftAlone, dnd = false)

    /** Ending our rule is right even if someone else's went on meanwhile: theirs stays. */
    @Test fun endsOnlyItsOwn() = check(TURN_OFF, null, running = null, record = started, rule = ON, dnd = true)

    // Switched off by hand

    @Test fun switchedOffByHandStaysOffForThisSession() {
        // The system says "off" but only set the rule aside; a reboot would bring it back, so it is ended too.
        for (rule in listOf(ON, OFF, UNKNOWN)) check(TURN_OFF, leftAlone, record = started, rule = rule, dnd = false)
        for (rule in listOf(MISSING, DISABLED)) check(NOTHING, leftAlone, record = started, rule = rule, dnd = false)
        // Only our rule was ended; another one is on.
        check(TURN_OFF, leftAlone, record = started, rule = OFF, dnd = true)
        // Nobody noticed before the clock stopped.
        check(TURN_OFF, null, running = null, record = started, rule = OFF)
        for (rule in listOf(OFF, UNKNOWN, MISSING)) check(NOTHING, leftAlone, record = leftAlone, rule = rule)
    }

    @Test fun switchedOffByHandComesBackWithTheNextStart() {
        check(NOTHING, null, running = null, record = leftAlone)
        check(TURN_ON, QuietRecord(2, on = true), running = 2)
        // Also when the stop in between was never seen.
        check(TURN_ON, QuietRecord(2, on = true), running = 2, record = leftAlone)
        check(TURN_ON, QuietRecord(2, on = true), running = 2, record = started, rule = OFF)
    }

    // Reboot, force stop, crash, update

    /** The system keeps the rule over a reboot or an update, and the record says whose it is. */
    @Test fun carriesOnAfterARebootOrUpdate() {
        check(NOTHING, started, record = started, rule = ON, dnd = true)
        check(NOTHING, leftAlone, record = leftAlone, rule = OFF)
    }

    @Test fun theFirstContactAfterAForceStopEndsIt() {
        fun after(running: Long?, record: QuietRecord?, rule: QuietRule) =
            Quiet.decide(wanted = true, access = true, running, record, rule, dndOn = rule == ON, forceStopped = true)
        assertEquals(QuietDecision(TURN_OFF, leftAlone), after(1, started, ON))
        assertEquals(QuietDecision(TURN_OFF, null), after(null, started, ON))
        assertEquals(QuietDecision(NOTHING, leftAlone), after(1, leftAlone, OFF))
        // A new start is a new start.
        assertEquals(QuietDecision(TURN_ON, started), after(1, null, OFF))
    }

    @Test fun aForceStopCountsOnce() {
        assertEquals(true, Quiet.isFirstAfterForceStop(listOf(true, false, true)))
        assertEquals(true, Quiet.isFirstAfterForceStop(listOf(true)))
        assertEquals(false, Quiet.isFirstAfterForceStop(listOf(true, true, false)))
        assertEquals(false, Quiet.isFirstAfterForceStop(listOf(false, true)))
        assertEquals(false, Quiet.isFirstAfterForceStop(emptyList()))
    }

    @Test fun aStopThatWasMissedIsMadeUpFor() {
        check(TURN_OFF, null, running = null, record = started, rule = ON, dnd = true)
        // Stopped and started again before anyone looked: still on, for the new session.
        for (rule in listOf(ON, UNKNOWN)) check(NOTHING, QuietRecord(2, on = true), running = 2, record = started, rule = rule, dnd = true)
    }

    /** The record was lost (data cleared): nothing says why the rule is on, so sound comes back. */
    @Test fun withoutARecordTheRuleIsEnded() {
        check(TURN_OFF, null, running = null, rule = ON, dnd = true)
        check(TURN_OFF, null, running = null, rule = UNKNOWN)
        check(TURN_OFF, leftAlone, rule = ON, dnd = true)
    }

    /** The app was cut off after writing the record but before the rule started. */
    @Test fun aStartThatWasCutOffLeavesSoundOn() = check(TURN_OFF, leftAlone, record = started, rule = OFF, dnd = false)

    // The switch

    @Test fun switchedOffWhileReadingEndsAndRemovesTheRule() {
        for (rule in listOf(ON, OFF, UNKNOWN, DISABLED)) check(REMOVE, null, record = started, rule = rule, dnd = true, wanted = false)
        check(NOTHING, null, record = started, rule = MISSING, wanted = false)
        check(REMOVE, null, running = null, rule = OFF, wanted = false)
    }

    // Access

    @Test fun withoutAccessNothingIsTried() {
        for (wanted in listOf(true, false)) for (running in listOf(1L, null)) for (dnd in listOf(true, false)) {
            check(NOTHING, null, running = running, record = started, rule = MISSING, dnd = dnd, wanted = wanted, access = false)
            check(NOTHING, null, running = running, rule = MISSING, dnd = dnd, wanted = wanted, access = false)
        }
        check(NOTHING, leftAlone, record = leftAlone, rule = MISSING, access = false)
        check(NOTHING, null, running = 2, record = leftAlone, rule = MISSING, access = false)
    }

    @Test fun accessGivenWhileReadingStartsAtOnce() = check(TURN_ON, started, rule = MISSING)

    @Test fun aRuleDisabledInThePhonesSettingsIsRespected() {
        check(NOTHING, leftAlone, rule = DISABLED)
        check(NOTHING, null, running = null, record = started, rule = DISABLED)
    }

    @Test fun theSwitchNeverClaimsMoreThanItDoes() {
        for (rule in QuietRule.entries) {
            assertEquals(QuietStatus.OFF, Quiet.status(wanted = false, access = true, rule))
            assertEquals(QuietStatus.NEEDS_ACCESS, Quiet.status(wanted = true, access = false, rule))
        }
        assertEquals(QuietStatus.RULE_DISABLED, Quiet.status(wanted = true, access = true, DISABLED))
        for (rule in listOf(MISSING, OFF, ON, UNKNOWN)) assertEquals(QuietStatus.WORKING, Quiet.status(wanted = true, access = true, rule))
    }
}
