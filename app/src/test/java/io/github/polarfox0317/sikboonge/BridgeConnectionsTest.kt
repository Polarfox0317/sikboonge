package io.github.polarfox0317.sikboonge

import java.net.Socket
import java.net.SocketTimeoutException
import org.junit.Assert.*
import org.junit.Test

class BridgeConnectionsTest {
    // Socket identities only. None of these handles connects or listens.
    @Test fun pendingAdmissionsAndAuthenticatedResponsesHaveIndependentBudgets() {
        val pool = BridgeConnections()
        val sockets = List(13) { Socket() }
        try {
            sockets.take(4).forEach { assertTrue(pool.admit(it)) }
            sockets.drop(4).take(4).forEach {
                assertTrue(pool.admit(it))
                assertTrue(pool.authenticate(it))
            }
            assertEquals(4, pool.responses.size)
            sockets.drop(8).take(4).forEach { assertTrue(pool.admit(it)) }
            assertFalse(pool.admit(sockets.last()))
            assertFalse(pool.authenticate(sockets[0]))
            pool.finished(sockets[4])
            assertTrue(pool.authenticate(sockets[0]))
            assertTrue(pool.admit(sockets.last()))
            assertEquals(4, pool.responses.size)
        } finally {
            sockets.forEach { it.close() }
        }
    }

    @Test fun sealRejectsNewAndPendingClientsAndDrainsOnlyPromotedResponses() {
        val pool = BridgeConnections()
        Socket().use { pending ->
            Socket().use { active ->
                assertTrue(pool.admit(pending))
                assertTrue(pool.admit(active))
                assertTrue(pool.authenticate(active))
                assertEquals(listOf(pending), pool.seal())
                assertFalse(pool.authenticate(pending))
                pool.finished(pending)
                assertFalse(pool.admit(pending))
                assertEquals(setOf(active), pool.responses)
                pool.finished(active)
                assertTrue(pool.responses.isEmpty())
            }
        }
    }

    @Test fun eachHeaderRefillUsesRemainingAbsoluteTime() {
        val deadline = 2_000_000_000L
        assertEquals(2000, remainingHeaderMillis(deadline, 0))
        assertEquals(200, remainingHeaderMillis(deadline, 1_800_000_000L))
        assertEquals(1, remainingHeaderMillis(deadline, deadline - 1))
        assertTrue(runCatching { remainingHeaderMillis(deadline, deadline) }.exceptionOrNull() is SocketTimeoutException)
    }
}
