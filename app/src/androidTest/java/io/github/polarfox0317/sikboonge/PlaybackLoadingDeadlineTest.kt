package io.github.polarfox0317.sikboonge

import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.ReturnCode
import java.io.File
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import org.drinkless.tdlib.TdApi
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Exercise lost resolution callbacks and stalled Media3 reads without credentials or networking. */
@RunWith(AndroidJUnit4::class)
class PlaybackLoadingDeadlineTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val requests = AtomicInteger()
    private val inertContext = object : ContextWrapper(context) {
        override fun getApplicationContext(): Context = this
        override fun startService(intent: Intent): ComponentName {
            requests.incrementAndGet()
            return ComponentName(context, StreamingAudioService::class.java)
        }
    }
    private val video = BotVideo(789, 7L, 42L, "deadline fixture", 1024L, 90, 1L)
    private val fixtures = mutableListOf<File>()

    @Before fun prepare() {
        main {
            StreamPlayback.stop()
            context.stopService(Intent(context, StreamingAudioService::class.java))
        }
        BotPlaybackTestHooks.resolutionTimeoutMs = 300L
        requests.set(0)
    }

    @After fun cleanup() {
        main {
            StreamPlayback.stop()
            context.stopService(Intent(context, StreamingAudioService::class.java))
        }
        BotPlaybackTestHooks.resolver = null
        BotPlaybackTestHooks.resolutionTimeoutMs = null
        StreamingTestHooks.tdlibAccessOverride = null
        StreamingTestHooks.bufferingTimeoutMs = null
        fixtures.forEach { it.delete() }
    }

    private fun main(block: () -> Unit) = instrumentation.runOnMainSync(block)
    private fun await(message: String, predicate: () -> Boolean) {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(15)
        while (System.nanoTime() < deadline) {
            if (predicate()) return
            Thread.sleep(20L)
        }
        fail("$message: ${StreamPlayback.state.value}")
    }

    @Test fun aLostFileResolutionCallbackEndsLoadingAtTheSavedPosition() {
        val entered = CountDownLatch(1)
        BotPlaybackTestHooks.resolver = BotPlaybackResolver { _, _, _, _ -> entered.countDown() }
        main { BotRuntime.play(inertContext, video, 42_000L) }
        assertTrue(entered.await(3, TimeUnit.SECONDS))
        await("Resolution did not time out") { StreamPlayback.state.value.error != null }
        val result = StreamPlayback.state.value
        assertFalse(result.resolving || result.buffering)
        assertEquals(42_000L, result.positionMs)
        assertEquals(0, requests.get())
    }

    @Test fun aResolutionReplyAfterTimeoutCannotRestartPlayback() {
        val entered = CountDownLatch(1)
        var reply: ((BotVideo) -> Unit)? = null
        BotPlaybackTestHooks.resolver = BotPlaybackResolver { _, _, _, resolved ->
            reply = resolved
            entered.countDown()
        }
        main { BotRuntime.play(inertContext, video, 42_000L) }
        assertTrue(entered.await(3, TimeUnit.SECONDS))
        await("Resolution did not time out") { StreamPlayback.state.value.error != null }
        val failed = StreamPlayback.state.value
        main { requireNotNull(reply)(video) }
        instrumentation.waitForIdleSync()
        assertEquals(failed, StreamPlayback.state.value)
        assertEquals(0, requests.get())
    }

    @Test fun pausingWhileResolvingCancelsTheLateReplyAndTheDeadline() {
        BotPlaybackTestHooks.resolutionTimeoutMs = 2_000L
        val entered = CountDownLatch(1)
        var reply: ((BotVideo) -> Unit)? = null
        BotPlaybackTestHooks.resolver = BotPlaybackResolver { _, _, _, resolved ->
            reply = resolved
            entered.countDown()
        }
        main { BotRuntime.play(inertContext, video, 42_000L) }
        assertTrue(entered.await(3, TimeUnit.SECONDS))
        main { StreamPlayback.pause() }
        val paused = StreamPlayback.state.value
        assertTrue(paused.ready && paused.serviceDetached)
        assertFalse(paused.resolving || paused.buffering || paused.playing)
        main { requireNotNull(reply)(video) }
        Thread.sleep(2_100L)
        assertEquals(paused, StreamPlayback.state.value)
        assertEquals(1, requests.get()) // only the explicit pause command
    }

    @Test fun stoppingWhileResolvingPreventsTheLateReplyFromRestoringThePlayer() {
        val entered = CountDownLatch(1)
        var reply: ((BotVideo) -> Unit)? = null
        BotPlaybackTestHooks.resolver = BotPlaybackResolver { _, _, _, resolved ->
            reply = resolved
            entered.countDown()
        }
        main { BotRuntime.play(inertContext, video, 42_000L) }
        assertTrue(entered.await(3, TimeUnit.SECONDS))
        main { StreamPlayback.stop(); requireNotNull(reply)(video) }
        Thread.sleep(400L)
        assertEquals(StreamingState(), StreamPlayback.state.value)
        assertEquals(1, requests.get()) // only the explicit stop command
    }

    @Test fun pausingADetachedPresentationDoesNotStartAService() {
        main {
            StreamPlayback.beginBotResolution(inertContext, video, 42_000L)
            StreamPlayback.publish(StreamPlayback.state.value.copy(resolving = false,
                buffering = false, ready = true, playing = false, serviceDetached = true))
            StreamPlayback.pause()
        }
        assertEquals(0, requests.get())
        assertEquals(42_000L, StreamPlayback.state.value.positionMs)
        assertFalse(StreamPlayback.state.value.resolving || StreamPlayback.state.value.playing)
    }

    @Test fun anOldResolutionCannotOverwriteANewerRequest() {
        val firstEntered = CountDownLatch(1)
        val nextEntered = CountDownLatch(1)
        var oldReply: ((BotVideo) -> Unit)? = null
        var nextFailure: ((String) -> Unit)? = null
        BotPlaybackTestHooks.resolver = BotPlaybackResolver { _, selected, failure, resolved ->
            if (selected.fileId == video.fileId) {
                oldReply = resolved
                firstEntered.countDown()
            } else {
                nextFailure = failure
                nextEntered.countDown()
            }
        }
        main { BotRuntime.play(inertContext, video, 42_000L) }
        assertTrue(firstEntered.await(3, TimeUnit.SECONDS))
        val newer = video.copy(fileId = 790, messageId = 43L)
        main { BotRuntime.play(inertContext, newer, 12_000L) }
        assertTrue(nextEntered.await(3, TimeUnit.SECONDS))
        main { requireNotNull(nextFailure)("Fixture failure"); requireNotNull(oldReply)(video) }
        await("The newer request did not settle") { StreamPlayback.state.value.error == "Fixture failure" }
        assertEquals(newer.fileId, StreamPlayback.state.value.botFileId)
        assertEquals(12_000L, StreamPlayback.state.value.positionMs)
        assertEquals(0, requests.get())
    }

    @Test fun aStalledLoaderEndsWithAnErrorAndANewRequestCanReallyPlay() {
        val directory = File(context.filesDir, "audio").apply { mkdirs() }
        val fixture = File(directory, "deadline-${System.nanoTime()}.wav").also(fixtures::add)
        val session = FFmpegKit.executeWithArguments(arrayOf("-y", "-f", "lavfi", "-i",
            "sine=frequency=440:duration=90", "-c:a", "pcm_s16le", fixture.absolutePath))
        assertTrue(ReturnCode.isSuccess(session.returnCode))
        val access = StalledAccess(fixture)
        StreamingTestHooks.tdlibAccessOverride = access
        StreamingTestHooks.bufferingTimeoutMs = 1_000L
        main { StreamPlayback.playBot(context, video, 42_000L) }
        assertTrue("The fixture never entered the real data source", access.entered.await(5, TimeUnit.SECONDS))
        await("Buffering never ended") { StreamPlayback.state.value.error != null }
        assertFalse(StreamPlayback.state.value.resolving || StreamPlayback.state.value.buffering)
        assertEquals(42_000L, StreamPlayback.state.value.positionMs)
        access.stalled.set(false)
        StreamingTestHooks.bufferingTimeoutMs = 10_000L
        main { StreamPlayback.playBot(context, video, 42_000L) }
        await("A fresh request did not start playback") {
            StreamPlayback.state.value.playing && StreamPlayback.state.value.positionMs >= 41_000L
        }
        assertNull(StreamPlayback.state.value.error)
        assertTrue(StreamPlayback.state.value.positionMs < 46_000L)
    }

    private class StalledAccess(private val media: File) : TdlibFileAccess {
        val entered = CountDownLatch(1)
        val stalled = AtomicBoolean(true)
        private val bytes = media.readBytes()
        override fun acquireFile(fileId: Int) = TdApi.File().apply {
            id = fileId
            size = media.length()
            expectedSize = size
            local = TdApi.LocalFile(media.absolutePath, true, true, true, true, 0, size, size)
            remote = TdApi.RemoteFile()
        }
        override fun beginPlayback(fileId: Int) = Unit
        override fun endPlayback(fileId: Int) = Unit
        override fun readAt(fileId: Int, offset: Long, buffer: ByteArray, length: Int, cancelled: () -> Boolean): Int {
            entered.countDown()
            while (stalled.get()) {
                if (cancelled() || Thread.currentThread().isInterrupted) throw IOException("Cancelled stalled fixture")
                try { Thread.sleep(10L) } catch (_: InterruptedException) { throw IOException("Interrupted stalled fixture") }
            }
            if (offset >= bytes.size) return -1
            val count = minOf(length, (bytes.size - offset).toInt())
            System.arraycopy(bytes, offset.toInt(), buffer, 0, count)
            return count
        }
    }
}
