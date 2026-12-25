package app.readingclock.timer

import android.app.ActivityManager
import android.app.ApplicationStartInfo
import android.app.AutomaticZenRule
import android.app.NotificationManager
import android.app.NotificationManager.Policy
import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.service.notification.Condition
import android.service.notification.ZenPolicy
import android.util.Log
import androidx.annotation.RequiresApi
import app.readingclock.MainActivity
import app.readingclock.R
import app.readingclock.data.AppPrefs
import app.readingclock.domain.Quiet
import app.readingclock.domain.QuietRule
import app.readingclock.domain.QuietStatus
import app.readingclock.domain.QuietStep
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Do Not Disturb while the clock runs, through a rule ("mode") of the app's own.
 *
 * The system adds up all rules and the user's own switch, so ending this rule never ends anything
 * else. When it goes on and off is decided in [Quiet]; this class reads the facts and carries it out.
 */
class QuietWhileReading(
    private val context: Context,
    private val repository: TimerRepository,
    private val prefs: AppPrefs,
    private val notification: ReadingNotification,
) {
    private val manager = context.getSystemService(NotificationManager::class.java)
    private val conditionId: Uri = Condition.newId(context).appendPath("reading").build()

    /** One at a time, each reading the clock afresh, so that a late call can't undo a newer one. */
    private val mutex = Mutex()

    /** What this process last asked for, and when. */
    private var asked = false
    private var askedAt: Long? = null

    /** The first process after a force stop: Android 15 and later tell. True until it has been dealt with. */
    private var forceStopped = Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM && try {
        Quiet.isFirstAfterForceStop(
            context.getSystemService(ActivityManager::class.java).getHistoricalProcessStartReasons(0)
                // Only new processes; opening the app again also makes an entry.
                .filter { it.startType != ApplicationStartInfo.START_TYPE_WARM && it.startType != ApplicationStartInfo.START_TYPE_HOT }
                .map { it.wasForceStopped() },
        )
    } catch (e: Exception) {
        false
    }

    /**
     * Brings Do Not Disturb in line with the clock. Never throws: reading goes on without it. If
     * anything fails, the rule is ended, because sound left on is better than sound left off.
     */
    suspend fun sync() = withContext(Dispatchers.Default + NonCancellable) {
        mutex.withLock {
            try {
                bringInLine()
            } catch (e: Exception) {
                Log.w(TAG, "Couldn't set Do Not Disturb", e)
                runCatching { rule()?.let { setState(it.first, false) } }
            }
            forceStopped = false
        }
    }

    private suspend fun bringInLine() {
        val wanted = prefs.current().quietWhileReading
        val access = manager.isNotificationPolicyAccessGranted
        if (!wanted && !access) return
        val running = repository.runningSessionId()
        val rule = if (access) rule() else null
        val record = prefs.quietRecord()
        if (wanted && access && running != null) settle()
        val decision = Quiet.decide(wanted, access, running, record, state(rule), isDndOn(), forceStopped)
        // First, so that a rule that was started always has a record.
        if (decision.record != record) prefs.setQuietRecord(decision.record)
        when (decision.step) {
            QuietStep.NOTHING -> Unit
            QuietStep.TURN_ON -> {
                notification.ensureChannel(passesDnd = true)
                setState(ensureRule(rule), true)
            }
            QuietStep.TURN_OFF -> rule?.let { setState(it.first, false) }
            QuietStep.REMOVE -> {
                rule?.let { manager.removeAutomaticZenRule(it.first) }
                note(false)
                notification.ensureChannel(passesDnd = false)
            }
        }
    }

    /** The user switched it on in Settings: start afresh, also if the rule was switched off in the phone's settings. */
    suspend fun switchedOn() {
        withContext(Dispatchers.Default + NonCancellable) {
            mutex.withLock {
                try {
                    prefs.setQuietRecord(null)
                    if (manager.isNotificationPolicyAccessGranted) {
                        val rule = rule()
                        if (rule == null) ensureRule(null)
                        else if (!rule.second.isEnabled) manager.updateAutomaticZenRule(rule.first, rule.second.apply { isEnabled = true })
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "Couldn't prepare Do Not Disturb", e)
                }
            }
        }
        sync()
    }

    fun hasAccess(): Boolean = manager.isNotificationPolicyAccessGranted

    fun status(wanted: Boolean): QuietStatus = try {
        val access = hasAccess()
        Quiet.status(wanted, access, if (wanted && access) state(rule()) else QuietRule.MISSING)
    } catch (e: Exception) {
        QuietStatus.NEEDS_ACCESS // taken away between the two calls
    }

    private fun isDndOn() = manager.currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_ALL

    /** The system applies a change a moment after the call. Until then the old state would look like someone else's doing. */
    private suspend fun settle() {
        val at = askedAt ?: return
        while (isDndOn() != asked && SystemClock.elapsedRealtime() - at < SETTLE_MS) delay(50)
    }

    private fun rule(): Pair<String, AutomaticZenRule>? =
        manager.automaticZenRules.entries.firstOrNull { it.value.conditionId == conditionId }?.toPair()

    private fun state(rule: Pair<String, AutomaticZenRule>?): QuietRule = when {
        rule == null -> QuietRule.MISSING
        !rule.second.isEnabled -> QuietRule.DISABLED
        Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM -> QuietRule.UNKNOWN
        else -> when (manager.getAutomaticZenRuleState(rule.first)) {
            Condition.STATE_TRUE -> QuietRule.ON
            Condition.STATE_FALSE -> QuietRule.OFF
            else -> QuietRule.UNKNOWN
        }
    }

    private fun setState(id: String, on: Boolean) {
        val summary = context.getString(if (on) R.string.quiet_on else R.string.quiet_off)
        val state = if (on) Condition.STATE_TRUE else Condition.STATE_FALSE
        manager.setAutomaticZenRuleState(
            id,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
                Condition(conditionId, summary, state, Condition.SOURCE_USER_ACTION)
            } else {
                Condition(conditionId, summary, state)
            },
        )
        note(on)
    }

    private fun note(on: Boolean) {
        asked = on
        askedAt = SystemClock.elapsedRealtime()
    }

    /**
     * Makes the rule if needed and returns its id.
     *
     * Before Android 15 a rule without a policy follows the user's Do Not Disturb settings by itself.
     * Since then each rule has its own, and Android 16 gives a new one the factory settings, so the
     * user's are copied in before each start. The system ignores that once the user has changed
     * what this mode lets through.
     */
    private fun ensureRule(existing: Pair<String, AutomaticZenRule>?): String {
        val name = context.getString(R.string.app_name)
        val activity = ComponentName(context, MainActivity::class.java)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            return existing?.first ?: manager.addAutomaticZenRule(
                AutomaticZenRule(name, null, activity, conditionId, null, NotificationManager.INTERRUPTION_FILTER_PRIORITY, true),
            )
        }
        val rule = AutomaticZenRule.Builder(name, conditionId)
            .setConfigurationActivity(activity)
            .setType(AutomaticZenRule.TYPE_OTHER)
            .setIconResId(R.drawable.ic_stat_reading)
            .setTriggerDescription(context.getString(R.string.quiet_trigger))
            .setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY)
            .setZenPolicy(copyOf(manager.notificationPolicy))
            .setEnabled(true)
            .build()
        if (existing == null) return manager.addAutomaticZenRule(rule)
        manager.updateAutomaticZenRule(existing.first, rule)
        return existing.first
    }

    /** The user's own Do Not Disturb settings, in the form a rule takes. */
    @RequiresApi(Build.VERSION_CODES.VANILLA_ICE_CREAM)
    private fun copyOf(p: Policy): ZenPolicy {
        fun allows(category: Int) = p.priorityCategories and category != 0
        fun people(category: Int, senders: Int) = when {
            !allows(category) -> ZenPolicy.PEOPLE_TYPE_NONE
            senders == Policy.PRIORITY_SENDERS_ANY -> ZenPolicy.PEOPLE_TYPE_ANYONE
            senders == Policy.PRIORITY_SENDERS_CONTACTS -> ZenPolicy.PEOPLE_TYPE_CONTACTS
            else -> ZenPolicy.PEOPLE_TYPE_STARRED
        }
        val builder = ZenPolicy.Builder()
            .allowAlarms(allows(Policy.PRIORITY_CATEGORY_ALARMS))
            .allowMedia(allows(Policy.PRIORITY_CATEGORY_MEDIA))
            .allowSystem(allows(Policy.PRIORITY_CATEGORY_SYSTEM))
            .allowEvents(allows(Policy.PRIORITY_CATEGORY_EVENTS))
            .allowReminders(allows(Policy.PRIORITY_CATEGORY_REMINDERS))
            .allowRepeatCallers(allows(Policy.PRIORITY_CATEGORY_REPEAT_CALLERS))
            .allowCalls(people(Policy.PRIORITY_CATEGORY_CALLS, p.priorityCallSenders))
            .allowMessages(people(Policy.PRIORITY_CATEGORY_MESSAGES, p.priorityMessageSenders))
            .allowConversations(
                when {
                    !allows(Policy.PRIORITY_CATEGORY_CONVERSATIONS) -> ZenPolicy.CONVERSATION_SENDERS_NONE
                    p.priorityConversationSenders == Policy.CONVERSATION_SENDERS_ANYONE -> ZenPolicy.CONVERSATION_SENDERS_ANYONE
                    p.priorityConversationSenders == Policy.CONVERSATION_SENDERS_NONE -> ZenPolicy.CONVERSATION_SENDERS_NONE
                    else -> ZenPolicy.CONVERSATION_SENDERS_IMPORTANT
                },
            )
        val hidden = p.suppressedVisualEffects
        if (hidden != -1) { // -1 = never set
            fun shows(effect: Int) = hidden and effect == 0
            builder
                .showFullScreenIntent(shows(Policy.SUPPRESSED_EFFECT_FULL_SCREEN_INTENT))
                .showLights(shows(Policy.SUPPRESSED_EFFECT_LIGHTS))
                .showPeeking(shows(Policy.SUPPRESSED_EFFECT_PEEK))
                .showStatusBarIcons(shows(Policy.SUPPRESSED_EFFECT_STATUS_BAR))
                .showBadges(shows(Policy.SUPPRESSED_EFFECT_BADGE))
                .showInAmbientDisplay(shows(Policy.SUPPRESSED_EFFECT_AMBIENT))
                .showInNotificationList(shows(Policy.SUPPRESSED_EFFECT_NOTIFICATION_LIST))
        }
        return builder.build()
    }

    private companion object {
        const val TAG = "QuietWhileReading"
        const val SETTLE_MS = 1_000L
    }
}
