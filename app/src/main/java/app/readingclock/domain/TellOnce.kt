package app.readingclock.domain

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Shows the message about the first worked-out reading speed, once ([ReadingSpeed.message]). Free of
 * Android, so that the order of things can be tested.
 */
class TellOnce(
    /** What to do now, and the speed. */
    private val news: Flow<Pair<SpeedMessage, Int?>>,
    /** Whether anything, such as a sheet, lies over the message bar. */
    private val covered: Flow<Boolean>,
    /** Shows the message, calls its second argument when it is really on the screen, and returns once it is gone. Cancelling takes it away. */
    private val show: suspend (Int, () -> Unit) -> Unit,
    /** Remembers that the message is over. */
    private val setTold: suspend () -> Unit,
    /** How long nothing must have covered the bar before the message comes, and how long it must be in view to count as seen. */
    private val settleMs: Long = 600,
    private val seenMs: Long = 2000,
) {
    /**
     * Returns when the message is over. It only takes single values from [news]: [setTold] changes what
     * that says, and collecting it would let this cancel itself.
     */
    suspend fun run() {
        while (true) {
            if (news.first { it.first != SpeedMessage.WAIT }.first == SpeedMessage.OVER) return setTold()
            covered.first { !it }
            // Finishing a book opens a sheet a moment later.
            if (withTimeoutOrNull(settleMs) { covered.first { it } } != null) continue
            // The user may have chosen a figure of their own meanwhile.
            val (message, speed) = news.first()
            if (message != SpeedMessage.SHOW || speed == null) continue
            val seen = coroutineScope {
                val visible = CompletableDeferred<Unit>()
                val bar = launch { show(speed) { visible.complete(Unit) } }
                // It may first have to wait for another message, or be pushed out by one before it was ever there.
                select {
                    visible.onAwait {}
                    bar.onJoin {}
                }
                if (!visible.isCompleted) return@coroutineScope false
                val hidden = withTimeoutOrNull(seenMs) {
                    val cover = launch { covered.first { it } }
                    select {
                        cover.onJoin { true }
                        bar.onJoin { false } // used, or closed by the user
                    }.also { cover.cancel() }
                } ?: false
                // Covered before anyone could read it: it comes again.
                if (hidden) bar.cancel() else setTold()
                !hidden
            }
            if (seen) return
        }
    }
}
