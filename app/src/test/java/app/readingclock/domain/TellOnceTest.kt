package app.readingclock.domain

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class TellOnceTest {
    /** Stands in for the phone: a store that speaks up after every write, and a message bar that stays until it is taken away. */
    private class Phone {
        class State(val message: SpeedMessage, val speed: Int?)

        val state = MutableStateFlow(State(SpeedMessage.WAIT, null))
        val covered = MutableStateFlow(false)
        val barFree = MutableStateFlow(true)
        /** Something the user does ends the message. */
        val used = MutableStateFlow(false)
        val shown = ArrayList<Int>()
        var visible = false
        var told = 0

        val once = TellOnce(
            state.map { it.message to it.speed }, covered,
            show = { speed, onVisible ->
                barFree.first { it }
                shown += speed
                visible = true
                onVisible()
                try {
                    used.first { it }
                } finally {
                    visible = false
                }
            },
            setTold = {
                told++
                state.value = State(SpeedMessage.OVER, state.value.speed)
                yield()
            },
            settleMs = 20, seenMs = 60,
        )

        fun speed(n: Int) { state.value = State(SpeedMessage.SHOW, n) }
    }

    /** Runs the message, and does [block] beside it. It has ended when [ends], within a second. */
    private fun play(phone: Phone, ends: Boolean = true, block: suspend () -> Unit) = runBlocking {
        val run = launch { phone.once.run() }
        block()
        val ended = withTimeoutOrNull(if (ends) 1000 else 150) { run.join() }
        if (ends) assertNotNull(ended) else assertNull(ended)
        run.cancel()
    }

    private suspend fun until(what: () -> Boolean) = withTimeout(1000) { while (!what()) delay(2) }

    @Test fun `marking it as told doesn't take it away`() {
        val p = Phone()
        play(p) {
            delay(30)
            assertEquals(emptyList<Int>(), p.shown)
            p.speed(243)
            until { p.told == 1 }
            delay(30)
            assertEquals(true, p.visible)
            p.used.value = true
        }
        assertEquals(listOf(243), p.shown)
        assertEquals(1, p.told)
    }

    @Test fun `using it at once counts as seen`() {
        val p = Phone()
        play(p) {
            p.speed(243)
            until { p.visible }
            p.used.value = true
        }
        assertEquals(1, p.told)
    }

    @Test fun `it waits for a sheet, and comes again when one covers it too soon`() {
        val p = Phone()
        play(p) {
            p.covered.value = true
            p.speed(243)
            delay(50)
            assertEquals(0, p.shown.size)
            p.covered.value = false
            until { p.visible }
            p.covered.value = true
            until { !p.visible }
            assertEquals(0, p.told)
            p.covered.value = false
            until { p.told == 1 }
            p.used.value = true
        }
        assertEquals(listOf(243, 243), p.shown)
    }

    @Test fun `it isn't told while another message is in its place`() {
        val p = Phone()
        play(p) {
            p.barFree.value = false
            p.speed(243)
            delay(120)
            assertEquals(0, p.told)
            p.barFree.value = true
            until { p.told == 1 }
            p.used.value = true
        }
        assertEquals(listOf(243), p.shown)
    }

    @Test fun `it shows the figure of the moment, and nothing when the user has their own by then`() {
        val p = Phone()
        play(p) {
            p.covered.value = true
            p.speed(243)
            delay(20)
            p.speed(250)
            p.covered.value = false
            until { p.visible }
            p.used.value = true
        }
        assertEquals(listOf(250), p.shown)
        val own = Phone()
        play(own) {
            own.covered.value = true
            own.speed(243)
            delay(20)
            own.state.value = Phone.State(SpeedMessage.OVER, 243)
            own.covered.value = false
        }
        assertEquals(emptyList<Int>(), own.shown)
        assertEquals(1, own.told)
    }

    @Test fun `without a speed it goes on waiting`() {
        val p = Phone()
        play(p, ends = false) {}
        assertEquals(0, p.told)
    }
}
