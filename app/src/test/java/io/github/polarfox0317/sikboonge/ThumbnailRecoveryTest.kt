package io.github.polarfox0317.sikboonge

import org.junit.Assert.*
import org.junit.Test

class ThumbnailRecoveryTest {
    private val timers = mutableListOf<Pair<Long, () -> Unit>>()
    private val recovery = ThumbnailRecovery { delay, action -> timers.add(delay to action) }
    private val failures = mutableListOf<() -> Unit>()
    private fun request() = recovery.request(7) { failures.add(it); true }
    private fun tick(delay: Long) {
        val timer = timers.first { it.first == delay }
        timers.remove(timer)
        timer.second()
    }

    @Test fun errorsRetryThreeTimesAndCoalesceSharedFiles() {
        request()
        for (delay in listOf(1000L, 3000L, 10000L)) {
            failures.last()()
            failures.last()() // duplicate error for the same attempt
            request()
            tick(delay)
        }
        failures.last()()
        assertFalse(recovery.active(7))
        assertEquals(4, failures.size)
        assertTrue(timers.all { it.first == 30000L })
    }

    @Test fun missingUpdateTimesOutAndLateCompletionStopsRetry() {
        request()
        tick(30000)
        recovery.complete(7)
        tick(1000)
        assertEquals(1, failures.size)
        assertFalse(recovery.active(7))
    }

    @Test fun staleClientCannotCancelReusedFileId() {
        request()
        recovery.clear()
        request()
        failures.first()()
        tick(30000)
        assertTrue(recovery.active(7))
        assertEquals(listOf(30000L), timers.map { it.first })
    }

    @Test fun disconnectKeepsPendingIdsWithoutRevivingOldTimers() {
        request()
        failures.single()()
        recovery.request(8) { true }
        recovery.request(9) { true }
        recovery.complete(9)
        val interrupted = recovery.pendingIds()
        recovery.clear()
        assertEquals(setOf(7, 8), interrupted)
        request()
        tick(1000)
        assertEquals(2, failures.size)
        assertTrue(recovery.active(7))
    }

    @Test fun deletionWhileWaitingStopsWork() {
        var eligible = true
        recovery.request(7) { failed -> if (eligible) failures.add(failed); eligible }
        failures.single()()
        eligible = false
        tick(1000)
        assertFalse(recovery.active(7))
        assertEquals(1, failures.size)
    }

    @Test fun scrollDeduplicatesAndAllowsLaterRecoveryOrReconnect() {
        val queue = ThumbnailRefreshQueue()
        queue.offer(10, 0)
        queue.offer(10, 1)
        queue.offer(12, 2)
        queue.queried(12, 3)
        assertEquals(listOf(10L), queue.take(4))
        queue.queried(10, 10)
        queue.offer(10, 60009)
        assertTrue(queue.take(4).isEmpty())
        queue.offer(10, 60010)
        assertEquals(listOf(10L), queue.take(4))
        queue.clear()
        queue.offer(12, 20)
        assertEquals(listOf(12L), queue.take(4))
    }

    @Test fun fastScrollKeepsOnlyLastFiftyAndDrainsFourPerBatch() {
        val queue = ThumbnailRefreshQueue()
        for (id in 1L..100L) queue.offer(id, id)
        assertEquals(listOf(51L, 52L, 53L, 54L), queue.take(4))
        assertEquals(46, queue.take(50).size)
    }
}
