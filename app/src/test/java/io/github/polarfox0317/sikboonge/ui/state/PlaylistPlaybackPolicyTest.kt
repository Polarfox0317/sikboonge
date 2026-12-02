package io.github.polarfox0317.sikboonge.ui.state

import io.github.polarfox0317.sikboonge.PlaybackSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlaylistPlaybackPolicyTest {
    private fun entry(id: String) = SavedPlaylistEntry(
        id = id, media = PlaylistMediaRef(PlaybackSource.LOCAL_AUDIO, libraryId = "same-media"), title = id)
    private fun row(id: String, occurrence: String = id) = QueueItemUi(
        key = "same-media", title = id, sourceKind = PlaybackSource.LOCAL_AUDIO,
        entryId = occurrence, originPlaylistId = "list", originEntryId = id)
    private fun playlist(cursor: PlaylistCursor? = null) = SavedPlaylist(
        id = "list", name = "Mixed", entries = listOf(entry("a"), entry("b"), entry("c")), cursor = cursor)

    @Test fun savedCursorWinsOverTheSharedMediaBookmarkForDuplicateOccurrences() {
        val target = playlistStartTarget(playlist(PlaylistCursor("b", 42_000)),
            listOf(row("a"), row("b"), row("c")), null, PlaylistStartMode.ResumeLast, false) { 7_000 }
        assertEquals(PlaylistStartTarget(1, 42_000), target)
    }

    @Test fun forcedRestartIgnoresAnExistingSavedCursor() {
        val target = playlistStartTarget(playlist(PlaylistCursor("b", 42_000)),
            listOf(row("a"), row("b")), null, PlaylistStartMode.ResumeLast, true) { 7_000 }
        assertEquals(PlaylistStartTarget(0, 0), target)
    }

    @Test fun unavailableCursorUsesTheFollowingAvailableOccurrence() {
        val target = playlistStartTarget(playlist(PlaylistCursor("b", 42_000)),
            listOf(row("a"), row("c")), null, PlaylistStartMode.ResumeLast, false) { 7_000 }
        assertEquals(PlaylistStartTarget(1, 0), target)
    }

    @Test fun tappingAnUnavailableRowDoesNotChooseADifferentTrack() {
        assertNull(playlistStartTarget(playlist(), listOf(row("a"), row("c")),
            "b", PlaylistStartMode.Restart, false) { null })
    }

    @Test fun aCompletedPlaylistStartsAgainWithoutReusingItsLastTimestamp() {
        val target = playlistStartTarget(playlist(PlaylistCursor("c", 90_000, completed = true)),
            listOf(row("a"), row("b"), row("c")), null, PlaylistStartMode.ResumeLast, false) { 7_000 }
        assertEquals(PlaylistStartTarget(0, 0), target)
    }

    @Test fun directRowPlayUsesTheMediaBookmarkWithoutAResumeDialog() {
        val target = playlistStartTarget(playlist(PlaylistCursor("b", 42_000)),
            listOf(row("a"), row("b")), "a", PlaylistStartMode.ResumeLast, false) { 7_000 }
        assertEquals(PlaylistStartTarget(0, 7_000), target)
    }
}
