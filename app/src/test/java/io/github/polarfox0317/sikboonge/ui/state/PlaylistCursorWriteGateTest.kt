package io.github.polarfox0317.sikboonge.ui.state

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaylistCursorWriteGateTest {
    @Test fun aDelayedCloseCannotOverwriteANewerPlaybackSave() {
        val gate = PlaylistCursorWriteGate()
        val closeAt42Seconds = gate.issue("list")
        val newPlaybackAt43Seconds = gate.issue("list")
        assertFalse(gate.isCurrent("list", closeAt42Seconds))
        assertTrue(gate.isCurrent("list", newPlaybackAt43Seconds))
    }

    @Test fun savingAnotherPlaylistDoesNotCancelTheFirstPlaylistsPendingClose() {
        val gate = PlaylistCursorWriteGate()
        val first = gate.issue("first")
        val second = gate.issue("second")
        assertTrue(gate.isCurrent("first", first))
        assertTrue(gate.isCurrent("second", second))
    }

    @Test fun recreatedControllersShareOrderingWhileReviewAndProductStorageStaySeparate() {
        val namespace = "storage-${java.util.UUID.randomUUID()}"
        val oldController = PlaylistCursorWriteGate.shared(namespace)
        val oldSave = oldController.issue("list")
        val newController = PlaylistCursorWriteGate.shared(namespace)
        val newSave = newController.issue("list")
        assertFalse(oldController.isCurrent("list", oldSave))
        assertTrue(newController.isCurrent("list", newSave))
        val review = PlaylistCursorWriteGate.shared("$namespace-review")
        review.issue("list")
        assertTrue(newController.isCurrent("list", newSave))
    }
}
