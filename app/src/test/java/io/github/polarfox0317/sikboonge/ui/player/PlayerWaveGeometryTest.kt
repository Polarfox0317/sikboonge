package io.github.polarfox0317.sikboonge.ui.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The Material component owns geometry; these retain the app's flat gate and transport-intent policy. */
class PlayerWaveGeometryTest {
    @Test
    fun inactiveAndFirstDrawRemainFlat() {
        for (progress in listOf(0f, 0.05f, 0.5f, 0.95f, 1f)) {
            assertEquals(0f, playerWaveAmplitude(progress, waveActive = false, firstDrawReady = true), 0f)
        }
        assertEquals(0f, playerWaveAmplitude(0.5f, waveActive = true, firstDrawReady = false), 0f)
        assertEquals(1f, playerWaveAmplitude(0.5f, waveActive = true, firstDrawReady = true), 0f)
    }

    @Test
    fun latestTransportIntentOverridesStalePlaybackUntilAcknowledged() {
        val stream = activeStream(playing = true)
        val identity = playerWaveSourceIdentity(stream)
        val pause = PendingWavePlaybackIntent(identity, requestedPlaying = false, startingPlaying = true, revision = 1)
        val rapidResume = PendingWavePlaybackIntent(identity, requestedPlaying = true, startingPlaying = true, revision = 2)

        assertFalse(resolveWavePlaybackPresentation(stream, identity, pause))
        assertTrue(resolveWavePlaybackPresentation(stream, identity, rapidResume))
        assertFalse(shouldClearWavePlaybackIntent(stream, identity, rapidResume))
    }

    @Test
    fun intentClearsOnAcknowledgementOrUnusableStream() {
        val stream = activeStream(playing = true)
        val identity = playerWaveSourceIdentity(stream)
        val pause = PendingWavePlaybackIntent(identity, requestedPlaying = false, startingPlaying = true, revision = 1)

        assertTrue(shouldClearWavePlaybackIntent(stream.copy(playing = false), identity, pause))
        assertTrue(shouldClearWavePlaybackIntent(stream.copy(buffering = true), identity, pause))
        assertTrue(shouldClearWavePlaybackIntent(stream.copy(error = "failed"), identity, pause))
        assertTrue(shouldClearWavePlaybackIntent(stream, "different-source", pause))
    }

    private fun activeStream(playing: Boolean) = io.github.polarfox0317.sikboonge.StreamingState(
        source = io.github.polarfox0317.sikboonge.PlaybackSource.LOCAL_AUDIO,
        localAudioPath = "/media/test.mp3",
        ready = true,
        playing = playing,
    )
}
