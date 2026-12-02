package io.github.polarfox0317.sikboonge.ui.state

import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.SharedPreferences
import androidx.lifecycle.ViewModelStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.polarfox0317.sikboonge.*
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Real controller routing with a deterministic Telegram boundary, never a live account. */
@RunWith(AndroidJUnit4::class)
class BotPlaybackRecoveryTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val base = instrumentation.targetContext
    private val prefix = "bot-recovery-${System.nanoTime()}-"
    private val preferences = mutableSetOf<String>()
    private val context = object : ContextWrapper(base) {
        override fun getApplicationContext(): Context = this
        override fun getSharedPreferences(name: String, mode: Int): SharedPreferences {
            preferences += prefix + name
            return base.getSharedPreferences(prefix + name, mode)
        }
        override fun startService(intent: Intent) = ComponentName(base, StreamingAudioService::class.java)
    }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val first = BotVideo(31, 7L, 42L, "first", 4096L, 180, 1L)
    private val second = BotVideo(32, 7L, 99L, "second", 4096L, 180, 1L)
    private val bot = MutableStateFlow(BotUiState(
        setupComplete = true, paired = true, initialStateLoaded = true,
        connected = false, videos = listOf(first, second),
    ))
    private lateinit var controller: AppController
    private val notices = mutableListOf<String>()
    private val fake = FakeRecovery()

    private inner class FakeRecovery : BotPlaybackRecovery {
        var authenticated = false
        var client = false
        var connecting = false
        var reconnects = 0
        var unavailable = false
        val starts = mutableListOf<Pair<BotVideo, Long>>()
        override fun isAuthenticated() = authenticated
        override fun hasClient() = client
        override fun isReconnecting() = connecting
        override fun reconnect(context: Context): ReconnectStart {
            reconnects++
            if (unavailable) return ReconnectStart.UNAVAILABLE
            connecting = true
            bot.value = bot.value.copy(busy = true)
            return ReconnectStart.STARTED
        }
        override fun play(context: Context, video: BotVideo, positionMs: Long) {
            starts += video to positionMs
            StreamPlayback.publish(StreamingState(source = PlaybackSource.BOT, botFileId = video.fileId,
                ready = true, playing = true, positionMs = positionMs, durationMs = 180_000L))
        }
    }

    private fun <T> main(block: () -> T): T {
        val result = AtomicReference<T>()
        instrumentation.runOnMainSync { result.set(block()) }
        return result.get()
    }

    @Before fun prepare() {
        val rows = listOf(first, second).map {
            QueueRow("bot:${it.chatId}:${it.messageId}", it.name, PlaybackSource.BOT,
                botChatId = it.chatId, botMessageId = it.messageId, botFileId = it.fileId)
        }
        PlaybackQueueStore(context).write(PlaybackQueueSnapshot(rows = rows,
            currentKey = rows[0].key, resumeKey = rows[0].key, pausedKey = rows[0].key,
            pausedPositionMs = 42_000L, pausedDurationMs = 180_000L,
            playerExpanded = false, emptyPlayerVisible = false))
        main {
            StreamPlayback.publish(StreamingState())
            controller = AppController(context, scope, botState = bot,
                libraryState = MutableStateFlow(ConversionState()), libraryHistory = MutableStateFlow(emptyList()))
            controller.botPlaybackRecovery = fake
            scope.launch { controller.messages.collect { notices += it.text } }
        }
        instrumentation.waitForIdleSync()
        main { StreamPlayback.publish(StreamingState(source = PlaybackSource.BOT, botFileId = 31,
            positionMs = 42_000L, durationMs = 180_000L, error = "offline", suppressErrorToast = true)) }
        instrumentation.waitForIdleSync()
        notices.clear()
    }

    @After fun cleanup() {
        main {
            PlaybackQueueTransport.unbind(controller)
            scope.cancel()
            StreamPlayback.publish(StreamingState())
        }
        preferences.forEach { base.getSharedPreferences(it, Context.MODE_PRIVATE).edit().clear().commit() }
    }

    private fun ready(videos: List<BotVideo> = bot.value.videos) {
        main {
            fake.authenticated = true
            fake.client = true
            fake.connecting = false
            bot.value = bot.value.copy(connected = true, busy = false, videos = videos)
        }
        instrumentation.waitForIdleSync()
    }

    @Test fun retryReconnectsAndPlaysTheReissuedFileOnceAtItsPositionWithoutNotices() {
        main { controller.onRetryStream(); controller.onRetryStream() }
        assertEquals(1, fake.reconnects)
        assertTrue(StreamPlayback.state.value.resolving)
        ready(listOf(first.copy(fileId = 999), second))
        assertEquals(listOf(999 to 42_000L), fake.starts.map { it.first.fileId to it.second })
        assertEquals(1, fake.starts.size)
        assertTrue(notices.isEmpty())
    }

    @Test fun miniPlayerResumeRepairsTheConnectionWithoutAPrompt() {
        main { controller.onResume() }
        ready()
        assertEquals(42_000L, fake.starts.single().second)
        assertNull(main { controller.uiState.value.resumePrompt })
    }

    @Test fun retryCanReconnectBeforeTheInboxHasLoaded() {
        main {
            bot.value = bot.value.copy(videos = emptyList(), initialStateLoaded = false)
            controller.onRetryStream()
        }
        assertEquals(1, fake.reconnects)
        assertTrue(StreamPlayback.state.value.resolving)
        ready(listOf(first.copy(fileId = 999), second))
        assertEquals(listOf(999 to 42_000L), fake.starts.map { it.first.fileId to it.second })
    }

    @Test fun switchingTargetsWhileConnectingPlaysOnlyTheNewTarget() {
        main { controller.onRetryStream(); controller.onPlayBotVideo(second) }
        ready()
        assertEquals(1, fake.reconnects)
        assertEquals(listOf(99L to 0L), fake.starts.map { it.first.messageId to it.second })
    }

    @Test fun pauseThenReadyDoesNotAutoplay() {
        main { controller.onRetryStream(); controller.onPause() }
        assertTrue(StreamPlayback.state.value.ready)
        assertFalse(StreamPlayback.state.value.resolving)
        ready()
        assertTrue(fake.starts.isEmpty())
    }

    @Test fun aListedResumeChoiceAlsoRepairsAnOfflineConnection() {
        main { controller.onPlayBotVideo(first) }
        instrumentation.waitForIdleSync()
        assertNotNull(main { controller.uiState.value.resumePrompt })
        main { controller.onResumeFromBookmark() }
        ready()
        assertEquals(42_000L, fake.starts.single().second)
        assertTrue(notices.isEmpty())
    }

    @Test fun diagnosticsAndConnectionErrorsDuringRecoveryAreNotNotices() {
        main {
            controller.onRetryStream()
            bot.value = bot.value.copy(error = "internal connection failure", receiveDiagnostic = "internal retry")
        }
        instrumentation.waitForIdleSync()
        assertTrue(notices.isEmpty())
        main { controller.onPause() }
        assertTrue(StreamPlayback.state.value.ready)
    }

    @Test fun platformStopThenReadyDoesNotAutoplay() {
        main { controller.onRetryStream(); StreamPlayback.stop() }
        instrumentation.waitForIdleSync()
        ready()
        assertTrue(fake.starts.isEmpty())
    }

    @Test fun disposingTheControllerLeavesAPausedSessionInsteadOfAnOrphanedSpinner() {
        main {
            controller.onRetryStream()
            ViewModelStore().apply { put("controller", controller); clear() }
        }
        assertFalse(StreamPlayback.state.value.resolving)
        assertTrue(StreamPlayback.state.value.ready)
        assertTrue(StreamPlayback.state.value.serviceDetached)
        ready()
        assertTrue(fake.starts.isEmpty())
    }

    @Test fun deletingThePendingQueueRowPreventsLatePlayback() {
        main {
            controller.onRetryStream()
            controller.onToggleQueueEditing()
            // The queue keeps both restored rows, so the pending one is found by its stable media key
            // and its own occurrence id.
            val pendingRow = requireNotNull(
                controller.uiState.value.queue.firstOrNull { it.botMessageId == first.messageId && it.botChatId == first.chatId },
            ) { "expected the pending bot row in the queue" }
            controller.onToggleQueueSelection(pendingRow.entryId)
            controller.onDeleteQueueSelection()
        }
        ready()
        assertTrue(fake.starts.isEmpty())
    }

    @Test fun timedOutRequestClearsTheSpinnerAndCanBeRetriedSilently() {
        main { controller.botPlaybackWaitMs = 100L; controller.onRetryStream() }
        val deadline = System.currentTimeMillis() + 5_000L
        while (StreamPlayback.state.value.resolving && System.currentTimeMillis() < deadline) Thread.sleep(10L)
        instrumentation.waitForIdleSync()
        assertFalse(StreamPlayback.state.value.resolving)
        assertNotNull(StreamPlayback.state.value.error)
        assertTrue(StreamPlayback.state.value.suppressErrorToast)
        assertTrue(notices.isEmpty())
        ready()
        assertTrue(fake.starts.isEmpty())
        main { controller.onRetryStream() }
        assertEquals(42_000L, fake.starts.single().second)
    }

    @Test fun unavailableReconnectEndsWithOnlyAnInlineError() {
        main { fake.unavailable = true; controller.onRetryStream() }
        instrumentation.waitForIdleSync()
        assertFalse(StreamPlayback.state.value.resolving)
        assertNotNull(StreamPlayback.state.value.error)
        assertTrue(notices.isEmpty())
    }

    /**
     * The restored shim keeps no playback handle, so the retry must find its row by the paused
     * occurrence the restore preserved. It previously read only the current index, which a cold
     * restore leaves at -1, and ended in a silent missing-item failure with no reconnect at all.
     */
    private fun publishColdRestoredShim() {
        main {
            StreamPlayback.publish(StreamingState(
                source = PlaybackSource.BOT,
                title = first.name,
                ready = true,
                playing = false,
                positionMs = 42_000L,
                durationMs = 180_000L,
                localAudioPath = null,
                // No handle: exactly what resumePausedSource publishes for a restored session.
                botFileId = null,
                serviceDetached = true,
            ))
        }
        // queueIndex stays -1 while the paused occurrence is still addressable by queueResumeIndex.
        assertEquals(-1, main { controller.uiState.value.queueIndex })
        assertTrue(main { controller.uiState.value.queue.any { it.botMessageId == first.messageId } })
    }

    @Test fun coldRestoredShimReconnectsAndPlaysItsRowOnceAtItsPosition() {
        publishColdRestoredShim()
        main { controller.onResume() }
        assertEquals("The restored row was not found, so no reconnect started", 1, fake.reconnects)
        assertTrue("The wait did not become a visible resolving state", StreamPlayback.state.value.resolving)
        ready()
        assertEquals(listOf(42L to 42_000L), fake.starts.map { it.first.messageId to it.second })
        assertEquals(1, fake.starts.size)
        assertTrue("The internal reconnect must stay invisible: $notices", notices.isEmpty())
    }

    @Test fun coldRestoredShimWithoutARowFailsInlineInsteadOfHanging() {
        main {
            // Drop every restored row first, so the shim names media the queue no longer holds.
            val all = controller.uiState.value.queue.map { it.entryId }.toSet()
            if (all.isNotEmpty()) {
                controller.onToggleQueueEditing()
                all.forEach { controller.onToggleQueueSelection(it) }
                controller.onDeleteQueueSelection()
            }
            StreamPlayback.publish(StreamingState(
                source = PlaybackSource.BOT, ready = true, serviceDetached = true,
                positionMs = 42_000L, botFileId = null,
            ))
            // Nothing is left to name, so the retry must not pretend to reconnect.
            controller.onResume()
        }
        /*
         * The contract is not just "no spinner": the press must produce a visible inline error, must
         * not start a service or a reconnect, and must never leave a loader that cannot finish.
         */
        assertEquals(0, fake.reconnects)
        assertTrue("The deleted item must not start playback", fake.starts.isEmpty())
        val after = StreamPlayback.state.value
        assertFalse("A finished attempt must not stay resolving: $after", after.resolving)
        assertFalse("A finished attempt must not keep a loader: $after", after.buffering)
        assertFalse("A failed attempt must not claim the player is ready: $after", after.ready)
        assertNotNull("The press must answer with an inline error instead of doing nothing: $after", after.error)
        assertTrue("The inline error must stay in the player, not become a toast: $after", after.suppressErrorToast)
        assertTrue("The reconnect must stay invisible to the user: $notices", notices.isEmpty())
    }

    /**
     * The occurrence the user actually played must stay the retry target: with a duplicate queued,
     * matching the media alone would silently switch playback to whichever copy sits first.
     */
    @Test fun retryAfterPlayingALaterDuplicateKeepsThatOccurrenceAndItsQueuePosition() {
        main { controller.onAddBotVideoToQueue(first) }
        val before = main { controller.uiState.value.queue }
        val copies = before.withIndex().filter { it.value.botMessageId == first.messageId }
        assertEquals("Expected a duplicate occurrence in the queue", 2, copies.size)
        val later = copies[1]
        // The user plays the SECOND copy while the connection is healthy, exactly as a real list does.
        main {
            fake.authenticated = true
            fake.client = true
            bot.value = bot.value.copy(connected = true, busy = false)
        }
        main { controller.onPlayQueueItem(later.index) }
        instrumentation.waitForIdleSync()
        assertEquals("The chosen copy did not play", 1, fake.starts.size)
        assertEquals(later.value.entryId,
            main { controller.uiState.value.queue.getOrNull(controller.uiState.value.queueIndex)?.entryId })

        // The connection drops, and the retry must stay on the occurrence the user chose.
        main {
            bot.value = bot.value.copy(connected = false)
            controller.onRetryStream()
        }
        val pendingId = main { controller.pendingEntryIdForTest() }
        assertEquals("The retry retargeted another occurrence", later.value.entryId, pendingId)
        assertEquals("The retry must keep the media the user played", later.value.key,
            main { controller.uiState.value.queue.firstOrNull { it.entryId == pendingId } }?.key)
        val after = main { controller.uiState.value.queue }
        assertEquals("Retry must not reorder the queue", before.map { it.entryId }, after.map { it.entryId })
        assertEquals("Retry must keep the current position", later.index, main { controller.uiState.value.queueIndex })

        ready()
        assertEquals("The retry must play the chosen copy", 2, fake.starts.size)
        assertEquals(first.messageId, fake.starts.last().first.messageId)
    }

    /**
     * A retry keeps the occurrence the queue already shows, so deleting that row cancels the wait
     * even when a second copy of the same media stays queued.
     */
    @Test fun deletingTheRowsOwnOccurrenceCancelsWhileTheDuplicateSurvives() {
        main {
            // Two occurrences of the same media, as a duplicate queue allows.
            controller.onAddBotVideoToQueue(first)
        }
        val rows = main { controller.uiState.value.queue.filter { it.botMessageId == first.messageId } }
        assertEquals("Expected a duplicate occurrence in the queue", 2, rows.size)
        main { controller.onRetryStream() }
        val pendingId = main { controller.pendingEntryIdForTest() }
        assertNotNull("A pending retry must name a real queue occurrence", pendingId)
        assertTrue("Pending id is not a queued occurrence: $pendingId", rows.any { it.entryId == pendingId })
        main {
            controller.onToggleQueueEditing()
            controller.onToggleQueueSelection(requireNotNull(pendingId))
            controller.onDeleteQueueSelection()
        }
        ready()
        assertTrue(fake.starts.isEmpty())
        assertEquals("Deleting one occurrence must not remove the other", 1,
            main { controller.uiState.value.queue.count { it.botMessageId == first.messageId } })
    }

    @Test fun deletingTheOtherDuplicateKeepsThePendingWaitAlive() {
        main { controller.onAddBotVideoToQueue(first) }
        val rows = main { controller.uiState.value.queue.filter { it.botMessageId == first.messageId } }
        main { controller.onRetryStream() }
        val pendingId = main { controller.pendingEntryIdForTest() }
        val otherId = rows.firstOrNull { it.entryId != pendingId }?.entryId
        assertNotNull("Expected a sibling occurrence to delete", otherId)
        main {
            controller.onToggleQueueEditing()
            controller.onToggleQueueSelection(requireNotNull(otherId))
            controller.onDeleteQueueSelection()
        }
        ready()
        assertEquals("Deleting a different copy must not cancel the pending play",
            listOf(42L to 42_000L), fake.starts.map { it.first.messageId to it.second })
    }
}
