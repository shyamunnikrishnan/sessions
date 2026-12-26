package app.readingclock.domain

import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger

class WithinLimitTest {
    private val keys = List(35) { "$it" }

    @Test fun `all of them, a few at a time, each asked for once`() = runBlocking {
        val now = AtomicInteger()
        val most = AtomicInteger()
        val asked = ArrayList<String>()
        val all = loadWithin(keys + "3", limitMs = 5_000, atOnce = 5) { key ->
            asked += key
            most.accumulateAndGet(now.incrementAndGet(), ::maxOf)
            delay(5)
            now.decrementAndGet()
            key.toInt()
        }
        assertEquals(keys.associateWith { it.toInt() }, all)
        assertEquals(keys.toSet(), asked.toSet())
        assertEquals(35, asked.size)
        assertEquals(5, most.get())
    }

    @Test fun `one that fails holds nothing up`() = runBlocking {
        val all = loadWithin(listOf("a", "b", "c"), 5_000, atOnce = 1) { if (it == "a") null else if (it == "b") throw IOException() else it }
        assertEquals(mapOf("c" to "c"), all)
    }

    @Test fun `what takes too long is given up, and the rest is kept`() = runBlocking {
        val given = AtomicInteger()
        val start = System.nanoTime()
        val all = loadWithin(listOf("quick", "slow", "waiting"), limitMs = 100, atOnce = 2) { key ->
            if (key == "quick") key else try {
                awaitCancellation()
            } finally {
                given.incrementAndGet()
            }
        }
        assertEquals(mapOf("quick" to "quick"), all)
        assertEquals(2, given.get())
        assertTrue((System.nanoTime() - start) / 1_000_000 < 2_000)
    }

    @Test fun `what has come so far is told each time`() = runBlocking {
        val sizes = ArrayList<Int>()
        loadWithin(listOf("a", "b", "c"), 5_000, atOnce = 1, onSome = { sizes += it.size }) { it }
        assertEquals(listOf(1, 2, 3), sizes)
        assertEquals(emptyMap<String, String>(), loadWithin(emptyList(), 5_000, atOnce = 1) { it })
    }
}
