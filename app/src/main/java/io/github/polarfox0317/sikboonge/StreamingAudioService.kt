package io.github.polarfox0317.sikboonge

import android.content.Context
import android.content.Intent
import android.app.PendingIntent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.Process
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.FlagSet
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.CommandButton
import androidx.media3.session.SessionCommands
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.core.content.FileProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.IdentityHashMap

/** Test seam for Bot media access; local playback uses the production content resolver. */
internal object StreamingTestHooks {
    @Volatile var tdlibAccessOverride: TdlibFileAccess? = null
    @Volatile var bufferingTimeoutMs: Long? = null
    @Volatile var onServiceCreated: ((StreamingAudioService) -> Unit)? = null
}

@OptIn(UnstableApi::class)
class StreamingAudioService : MediaSessionService() {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val positionTicker = object : Runnable {
        override fun run() {
            val activePlayer = player ?: return
            publishPlayerState(activePlayer)
            if (activePlayer.isPlaying || activePlayer.playbackState == Player.STATE_BUFFERING) {
                mainHandler.postDelayed(this, POSITION_UPDATE_MS)
            }
        }
    }
    private var mediaSession: MediaSession? = null
    private var mediaSessionScope: CoroutineScope? = null
    private var player: ExoPlayer? = null
    private var sessionPlayer: QueueAwareForwardingPlayer? = null
    private var trackSelector: DefaultTrackSelector? = null
    private var hasSelectedAudio = false
    private var currentBotFileId: Int? = null
    private var currentTitle = "Telegram 오디오"
    private var currentLocalAudioPath: String? = null
    private var currentLocalAudioMime: String? = null
    private var currentArtworkPath: String? = null
    private var currentArtworkBase64: String = ""
    private var currentArtworkSourceIdentity: String = ""
    private var systemArtworkBytes: ByteArray? = null
    private var systemArtworkGeneration = 0L
    private var systemArtworkLoadJob: Job? = null
    @Volatile private var localMediaUri: Uri? = null
    private var currentSourceBytes = 0L
    private var leasedBotFileId: Int? = null
    private var botAccess: TdlibFileAccess = BotRuntime
    private var replacingMediaSource = false
    private var terminalShutdown = false
    // Bumped by every new play request and by each STOP, so a queued teardown cannot outlive it.
    private var stopGeneration = 0
    // Nonzero for the first media start after a resume request; it is applied once on prepare.
    private var pendingStartPositionMs = C.TIME_UNSET
    private var appliedStartPositionMs = false
    private var pendingStartLocalTitle: String? = null
    private var currentServiceGeneration = 0
    private var bufferingDeadline: Runnable? = null

    override fun onCreate() {
        super.onCreate()
        currentServiceGeneration = StreamPlayback.consumeServiceGeneration()
        initializePlaybackResources()
    }

    private fun initializePlaybackResources() {
        terminalShutdown = false
        SystemMediaArtworkStore.initialize(this)
        val selector = DefaultTrackSelector(this).apply {
            parameters = buildUponParameters()
                .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, true)
                .build()
        }
        trackSelector = selector
        botAccess = StreamingTestHooks.tdlibAccessOverride ?: BotRuntime
        val localFactory = DefaultDataSource.Factory(this)
        val sourceFactory = DataSource.Factory {
            StreamingDataSource(TdlibMediaDataSource.Factory(botAccess), localFactory) { uri ->
                uri == localMediaUri
            }
        }
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMsForStreaming(
                MIN_STREAM_BUFFER_MS,
                MAX_STREAM_BUFFER_MS,
                STARTUP_BUFFER_MS,
                REBUFFER_STARTUP_BUFFER_MS
            )
            .build()
        val activePlayer = ExoPlayer.Builder(this)
            .setTrackSelector(selector)
            .setMediaSourceFactory(DefaultMediaSourceFactory(sourceFactory))
            .setLoadControl(loadControl)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .setSeekBackIncrementMs(SEEK_INCREMENT_MS)
            .setSeekForwardIncrementMs(SEEK_INCREMENT_MS)
            .build()
            .apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(C.USAGE_MEDIA)
                        .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                        .build(),
                    true
                )
                setHandleAudioBecomingNoisy(true)
                addListener(playerListener)
            }
        player = activePlayer
        val connectedPlayer = QueueAwareForwardingPlayer(activePlayer)
        sessionPlayer = connectedPlayer
        val appPendingIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val createdSession = MediaSession.Builder(this, connectedPlayer)
            .setSessionActivity(appPendingIntent)
            .setCallback(mediaSessionCallback)
            .build()
        mediaSession = createdSession
        mediaSessionScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate).also { scope ->
            scope.launch {
                PlaybackQueueTransport.availability.collect { availability ->
                    updateQueuePlayerCommands(createdSession, availability)
                    connectedPlayer.notifyQueueAvailabilityChanged()
                }
            }
            scope.launch {
                SystemMediaArtworkStore.enabled.collect(::onSystemArtworkPreferenceChanged)
            }
        }
        createdSession.setMediaButtonPreferences(mediaButtonPreferences())
        addSession(createdSession)
        StreamingTestHooks.onServiceCreated?.invoke(this)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        AppDiagnostics.event("playback", "action=${intent?.action.orEmpty()}")
        val baseResult = super.onStartCommand(intent, flags, startId)
        // A new play (or an internal restart of one) invalidates any STOP teardown still queued.
        when (intent?.action) {
            ACTION_PLAY_LOCAL, BotRuntime.ACTION_PLAY_TDLIB, ACTION_RESUME, ACTION_SEEK -> stopGeneration++
        }
        if (player == null) {
            when (intent?.action) {
                ACTION_PLAY_LOCAL -> {
                    // A cold start resumes only the item this exact request names.
                    if (!intent.acceptsColdStart()) return START_NOT_STICKY
                    initializePlaybackResources()
                }
                BotRuntime.ACTION_PLAY_TDLIB -> {
                    if (!intent.acceptsColdStart()) return START_NOT_STICKY
                    initializePlaybackResources()
                }
                ACTION_RESUME, ACTION_SEEK -> {
                    // A restarted process may only re-open the item the request carries.
                    if (!intent.acceptsColdStart()) return START_NOT_STICKY
                    initializePlaybackResources()
                }
            }
        }
        when (intent?.action) {
            ACTION_PLAY_LOCAL -> beginLocalAudio(intent)
            BotRuntime.ACTION_PLAY_TDLIB -> beginBot(intent)
            BotRuntime.ACTION_STOP_TDLIB -> if (currentBotFileId != null) stopPlayback()
            ACTION_PAUSE -> player?.pause()
            ACTION_RESUME -> {
                // A restarted service keeps the requested position and local title until prepare.
                intent.getLongExtra(EXTRA_POSITION, -1L).takeIf { it >= 0L }
                    ?.let { pendingStartPositionMs = it }
                intent.getStringExtra(EXTRA_LOCAL_AUDIO_TITLE)?.takeIf { it.isNotBlank() }
                    ?.let { pendingStartLocalTitle = it }
                val requestedBot = intent.getIntExtra(BotRuntime.EXTRA_TDLIB_FILE_ID, 0)
                if (player != null && requestedBot > 0) {
                    // A restarted process re-opens the bot item this request names.
                    beginBot(intent)
                } else {
                    resumePlayback()
                }
            }
            ACTION_STOP -> stopPlayback()
            ACTION_SEEK -> player?.let { activePlayer ->
                val requested = intent.getLongExtra(EXTRA_POSITION, 0L).coerceAtLeast(0L)
                val duration = activePlayer.duration.takeIf { it != C.TIME_UNSET && it > 0L }
                activePlayer.seekTo(duration?.let { requested.coerceAtMost(it) } ?: requested)
            }
        }
        val handled = when (intent?.action) {
            ACTION_PLAY_LOCAL, ACTION_PAUSE, ACTION_RESUME, ACTION_STOP, ACTION_SEEK, BotRuntime.ACTION_PLAY_TDLIB, BotRuntime.ACTION_STOP_TDLIB -> true
            else -> false
        }
        return if (handled) START_NOT_STICKY else baseResult
    }

    private fun beginBot(intent: Intent) {
        val fileId = intent.getIntExtra(BotRuntime.EXTRA_TDLIB_FILE_ID, 0)
        val bytes = intent.getLongExtra(BotRuntime.EXTRA_TDLIB_SIZE, 0)
        if (fileId <= 0 || bytes < 0L) {
            fail("봇 영상 정보를 확인할 수 없어요."); return
        }
        val selected = StreamPlayback.state.value
        if (selected.source != PlaybackSource.BOT || selected.botFileId != fileId) return
        replacingMediaSource = true
        try {
            clearSystemArtworkSource()
            player?.apply { stop(); clearMediaItems() }
            releaseBotLease()
            currentBotFileId = fileId
            currentLocalAudioPath = null
            currentLocalAudioMime = null
            currentArtworkPath = intent.getStringExtra(EXTRA_ARTWORK_PATH)
            currentArtworkBase64 = intent.getStringExtra(EXTRA_ARTWORK_BASE64).orEmpty()
            switchArtworkSource("bot:$fileId")
            localMediaUri = null
            currentTitle = intent.getStringExtra(BotRuntime.EXTRA_TDLIB_NAME).orEmpty().ifBlank { "Telegram 영상" }
            currentSourceBytes = bytes
            botAccess.beginPlayback(fileId)
            leasedBotFileId = fileId
        } finally {
            replacingMediaSource = false
        }
        armStartPosition(intent.positionExtraOrNull())
        startMedia(Uri.parse("tdlib://file/$fileId"))
    }

    /** A request's own start position, or null for a fresh item that must begin at its start. */
    private fun Intent.positionExtraOrNull(): Long? = StartPositionPolicy.fromRequest(getLongExtra(EXTRA_POSITION, -1L))

    /**
     * One media request owns one start position. A new request always replaces whatever the
     * previous item left behind: [positionMs] when the request names one, otherwise none.
     */
    private fun armStartPosition(positionMs: Long?) {
        pendingStartPositionMs = StartPositionPolicy.armedPosition(positionMs)
        appliedStartPositionMs = false
    }

    private fun beginLocalAudio(intent: Intent) {
        // The request may name a start position; it never reuses the previous item's one.
        armStartPosition(intent.positionExtraOrNull())
        val file = LocalPlaybackPolicy.ownedAudioFile(
            filesDir,
            intent.getStringExtra(EXTRA_LOCAL_AUDIO_PATH)
        )
        if (file == null) {
            stopPlayback()
            StreamPlayback.publish(StreamingState(
                source = PlaybackSource.LOCAL_AUDIO,
                title = "Telegram 오디오",
                error = LocalPlaybackPolicy.INVALID_AUDIO_ERROR
            ))
            return
        }
        val contentUri = runCatching {
            FileProvider.getUriForFile(this, "$packageName.files", file)
        }.getOrNull()
        if (contentUri == null) {
            stopPlayback()
            StreamPlayback.publish(StreamingState(
                source = PlaybackSource.LOCAL_AUDIO,
                title = file.name,
                error = LocalPlaybackPolicy.INVALID_AUDIO_ERROR
            ))
            return
        }

        replacingMediaSource = true
        try {
            clearSystemArtworkSource()
            player?.apply { stop(); clearMediaItems() }
            releaseBotLease()
            currentBotFileId = null
            currentLocalAudioPath = file.absolutePath
            currentLocalAudioMime = LocalPlaybackPolicy.audioMime(intent.getStringExtra(EXTRA_LOCAL_AUDIO_MIME))
            currentArtworkPath = intent.getStringExtra(EXTRA_ARTWORK_PATH)
            currentArtworkBase64 = ""
            switchArtworkSource("local:${file.canonicalPath}")
            localMediaUri = contentUri
            currentTitle = intent.getStringExtra(EXTRA_LOCAL_AUDIO_TITLE)?.takeIf { it.isNotBlank() } ?: file.name
            currentSourceBytes = file.length()
            hasSelectedAudio = false
        } finally {
            replacingMediaSource = false
        }
        startMedia(contentUri, currentLocalAudioMime)
    }

    private fun releaseBotLease() {
        leasedBotFileId?.let { botAccess.endPlayback(it) }
        leasedBotFileId = null
    }

    private fun switchArtworkSource(identity: String) {
        systemArtworkLoadJob?.cancel()
        systemArtworkLoadJob = null
        systemArtworkGeneration += 1
        currentArtworkSourceIdentity = identity
        systemArtworkBytes = null
        if (SystemMediaArtworkStore.enabled.value) loadSystemArtwork()
    }

    private fun onSystemArtworkPreferenceChanged(enabled: Boolean) {
        systemArtworkLoadJob?.cancel()
        systemArtworkLoadJob = null
        systemArtworkGeneration += 1
        if (enabled) {
            loadSystemArtwork()
        } else {
            systemArtworkBytes = null
            publishSystemArtwork()
        }
    }

    private fun loadSystemArtwork() {
        val scope = mediaSessionScope ?: return
        val source = currentArtworkSourceIdentity
        if (source.isBlank()) return
        val generation = ++systemArtworkGeneration
        val path = currentArtworkPath
        val base64 = currentArtworkBase64
        systemArtworkLoadJob = scope.launch {
            val bytes = withContext(Dispatchers.IO) {
                SystemMediaArtworkLoader.load(this@StreamingAudioService, path, base64)
            }
            if (SystemMediaArtworkPolicy.isCurrentRequest(
                    enabled = SystemMediaArtworkStore.enabled.value,
                    requestGeneration = generation,
                    activeGeneration = systemArtworkGeneration,
                    requestSource = source,
                    activeSource = currentArtworkSourceIdentity,
                )
            ) {
                systemArtworkBytes = bytes
                publishSystemArtwork()
            }
        }
    }

    /** Update the real timeline item so MediaSession's internal controller receives native events. */
    private fun publishSystemArtwork() {
        val activePlayer = player ?: return
        if (currentArtworkSourceIdentity.isBlank()) return
        val index = activePlayer.currentMediaItemIndex
        if (index !in 0 until activePlayer.mediaItemCount) return
        val item = activePlayer.currentMediaItem ?: return
        val updatedItem = SystemMediaArtworkPolicy.mediaItem(
            item,
            SystemMediaArtworkStore.enabled.value,
            systemArtworkBytes,
        )
        // Only metadata changes: URI and local configuration are copied unchanged. Progressive
        // MediaSource can update this item in place, preserving position and playWhenReady.
        activePlayer.replaceMediaItem(index, updatedItem)
    }

    private fun exposedSystemMetadata(metadata: MediaMetadata): MediaMetadata =
        SystemMediaArtworkPolicy.metadata(
            source = metadata,
            enabled = SystemMediaArtworkStore.enabled.value,
            importedArtwork = systemArtworkBytes,
        )

    private fun startMedia(mediaItemUri: Uri, mimeType: String? = null) {
        cancelBufferingDeadline()
        val activePlayer = player ?: return
        hasSelectedAudio = false
        appliedStartPositionMs = false
        pendingStartLocalTitle?.let { title -> if (currentLocalAudioPath != null) currentTitle = title }
        pendingStartLocalTitle = null
        StreamPlayback.publish(StreamingState(
            source = if (currentBotFileId != null) PlaybackSource.BOT else PlaybackSource.LOCAL_AUDIO,
            title = currentTitle,
            resolving = false,
            buffering = true,
            botFileId = currentBotFileId,
            sourceBytes = currentSourceBytes,
            localAudioPath = currentLocalAudioPath,
            localAudioMime = currentLocalAudioMime,
            artworkPath = currentArtworkPath,
            artworkBase64 = currentArtworkBase64,
            serviceGeneration = currentServiceGeneration,
            positionMs = pendingStartPositionMs.takeIf { it != C.TIME_UNSET } ?: 0L,
        ))
        val itemBuilder = MediaItem.Builder()
            .setUri(mediaItemUri)
            .setMediaMetadata(MediaMetadata.Builder()
                .setTitle(currentTitle)
                .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
                .build())
        mimeType?.let(itemBuilder::setMimeType)
        val item = itemBuilder.build()
        activePlayer.setMediaItem(item)
        activePlayer.prepare()
        activePlayer.play()
        updateBufferingDeadline(activePlayer)
        mainHandler.removeCallbacks(positionTicker)
        mainHandler.post(positionTicker)
    }

    /**
     * Resumes the current source. A live player just plays again (no needless seek); a service
     * that has no player rebuilds the item it last served, starting where it stopped.
     */
    private fun resumePlayback() {
        val activePlayer = player
        if (activePlayer != null && activePlayer.mediaItemCount > 0) {
            if (activePlayer.playbackState == Player.STATE_ENDED) {
                activePlayer.seekToDefaultPosition()
                appliedStartPositionMs = false
            }
            activePlayer.play()
            updateBufferingDeadline(activePlayer)
            schedulePositionTicker()
            return
        }
        val lastState = StreamPlayback.state.value
        // A named start position wins; otherwise keep where playback stopped, unless it ended.
        val resumePositionMs = StartPositionPolicy.fallbackResumeMs(
            requestedMs = pendingStartPositionMs.takeIf { it != C.TIME_UNSET },
            lastPositionMs = lastState.positionMs,
            lastEnded = lastState.ended,
        )
        if (lastState.botFileId != null) {
            beginBot(Intent().putExtra(BotRuntime.EXTRA_TDLIB_FILE_ID, lastState.botFileId)
                .putExtra(BotRuntime.EXTRA_TDLIB_NAME, pendingStartLocalTitle ?: lastState.title)
                .putExtra(BotRuntime.EXTRA_TDLIB_SIZE, lastState.sourceBytes)
                .putExtra(EXTRA_ARTWORK_PATH, lastState.artworkPath)
                .putExtra(EXTRA_ARTWORK_BASE64, lastState.artworkBase64)
                .putExtra(EXTRA_POSITION, resumePositionMs ?: -1L))
            return
        }
        if (lastState.localAudioPath != null) {
            pendingStartLocalTitle = pendingStartLocalTitle ?: lastState.title
            beginLocalAudio(Intent()
                .putExtra(EXTRA_LOCAL_AUDIO_PATH, lastState.localAudioPath)
                .putExtra(EXTRA_LOCAL_AUDIO_MIME, lastState.localAudioMime)
                .putExtra(EXTRA_LOCAL_AUDIO_TITLE, pendingStartLocalTitle)
                .putExtra(EXTRA_ARTWORK_PATH, lastState.artworkPath)
                .putExtra(EXTRA_POSITION, resumePositionMs ?: -1L))
            return
        }
    }

    private fun applyPendingStartPosition(activePlayer: ExoPlayer) {
        if (appliedStartPositionMs) return
        val requested = pendingStartPositionMs
        appliedStartPositionMs = true
        pendingStartPositionMs = C.TIME_UNSET
        if (requested == C.TIME_UNSET) return
        val duration = activePlayer.duration.takeIf { it != C.TIME_UNSET && it > 0L }
        if (duration != null && requested >= duration) return
        activePlayer.seekTo(requested.coerceAtLeast(0L))
    }

    private fun stopPlayback() {
        if (terminalShutdown) return
        cancelBufferingDeadline()
        terminalShutdown = true
        pendingStartPositionMs = C.TIME_UNSET
        pendingStartLocalTitle = null
        BotRuntime.cancelPendingPlayback()
        clearSystemArtworkSource()
        currentBotFileId = null
        currentLocalAudioPath = null
        currentLocalAudioMime = null
        currentArtworkPath = null
        currentArtworkBase64 = ""
        localMediaUri = null
        currentTitle = "Telegram 오디오"
        currentSourceBytes = 0L
        hasSelectedAudio = false
        StreamPlayback.publish(StreamingState())
        player?.apply { stop(); clearMediaItems() }
        releaseBotLease()
        mainHandler.removeCallbacks(positionTicker)
        releasePlaybackResources()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun releasePlaybackResources() {
        cancelBufferingDeadline()
        clearSystemArtworkSource()
        mediaSessionScope?.cancel()
        mediaSessionScope = null
        mainHandler.removeCallbacks(positionTicker)
        player?.removeListener(playerListener)
        mediaSession?.release()
        mediaSession = null
        player?.release()
        player = null
        sessionPlayer = null
        trackSelector = null
    }

    private fun fail(message: String) {
        cancelBufferingDeadline()
        val failedState = StreamPlayback.state.value
        clearSystemArtworkSource()
        replacingMediaSource = true
        try {
            player?.apply { stop(); clearMediaItems() }
        } finally {
            replacingMediaSource = false
        }
        releaseBotLease()
        mainHandler.removeCallbacks(positionTicker)
        hasSelectedAudio = false
        StreamPlayback.publish(
            failedState.copy(
                resolving = false,
                playing = false,
                buffering = false,
                ready = false,
                error = message
            )
        )
        stopSelf()
    }

    /** A single deadline per buffering episode; a silent loader cannot keep the UI busy forever. */
    private fun updateBufferingDeadline(activePlayer: ExoPlayer) {
        if (activePlayer.playbackState != Player.STATE_BUFFERING || !activePlayer.playWhenReady) {
            cancelBufferingDeadline()
            return
        }
        if (bufferingDeadline != null) return
        val selectedBot = currentBotFileId
        val selectedLocal = currentLocalAudioPath
        val deadline = Runnable {
            bufferingDeadline = null
            if (player !== activePlayer || terminalShutdown || selectedBot != currentBotFileId ||
                selectedLocal != currentLocalAudioPath || !activePlayer.playWhenReady ||
                activePlayer.playbackState != Player.STATE_BUFFERING ||
                !ownsPublishedSource(StreamPlayback.state.value)) return@Runnable
            fail("재생 준비가 지연되고 있어요. 잠시 후 다시 시도해 주세요.")
        }
        bufferingDeadline = deadline
        mainHandler.postDelayed(deadline, StreamingTestHooks.bufferingTimeoutMs ?: BUFFERING_TIMEOUT_MS)
    }

    private fun cancelBufferingDeadline() {
        bufferingDeadline?.let(mainHandler::removeCallbacks)
        bufferingDeadline = null
    }

    private fun publishPlayerState(activePlayer: ExoPlayer?) {
        if (activePlayer == null) return
        val previous = StreamPlayback.state.value
        if (!ownsPublishedSource(previous)) return
        if (botAccess === BotRuntime && currentArtworkPath.isNullOrBlank()) {
            leasedBotFileId?.let { fileId ->
                BotRuntime.cachedFramePath(fileId)?.let { path ->
                    currentArtworkPath = path
                    switchArtworkSource("bot:$fileId")
                }
            }
        }
        val duration = activePlayer.duration.takeIf { it != C.TIME_UNSET && it >= 0L } ?: 0L
        val position = when {
            !appliedStartPositionMs && pendingStartPositionMs != C.TIME_UNSET -> pendingStartPositionMs
            duration > 0L && activePlayer.playbackState == Player.STATE_ENDED -> duration
            duration > 0L -> activePlayer.currentPosition.coerceIn(0L, duration)
            else -> activePlayer.currentPosition.coerceAtLeast(0L)
        }
        StreamPlayback.publish(
            previous.copy(
                source = when {
                    currentBotFileId != null -> PlaybackSource.BOT
                    currentLocalAudioPath != null -> PlaybackSource.LOCAL_AUDIO
                    else -> previous.source
                },
                title = currentTitle,
                playing = activePlayer.isPlaying && hasSelectedAudio,
                buffering = activePlayer.playbackState == Player.STATE_BUFFERING,
                ready = hasSelectedAudio && activePlayer.playbackState != Player.STATE_IDLE,
                positionMs = position,
                durationMs = duration,
                localAudioPath = currentLocalAudioPath,
                localAudioMime = currentLocalAudioMime,
                artworkPath = currentArtworkPath,
                artworkBase64 = currentArtworkBase64,
                ended = activePlayer.playbackState == Player.STATE_ENDED
            )
        )
    }

    private fun matchesServiceSource(stream: StreamingState): Boolean = when {
        currentBotFileId != null -> stream.source == PlaybackSource.BOT && stream.botFileId == currentBotFileId
        currentLocalAudioPath != null -> stream.source == PlaybackSource.LOCAL_AUDIO &&
            stream.localAudioPath == currentLocalAudioPath
        else -> false
    }

    private fun ownsPublishedSource(stream: StreamingState): Boolean =
        !replacingMediaSource && !stream.resolving && matchesServiceSource(stream)

    private fun schedulePositionTicker() {
        mainHandler.removeCallbacks(positionTicker)
        mainHandler.post(positionTicker)
    }

    private fun clearSystemArtworkSource() {
        systemArtworkLoadJob?.cancel()
        systemArtworkLoadJob = null
        systemArtworkGeneration += 1
        currentArtworkSourceIdentity = ""
        systemArtworkBytes = null
    }

    private fun hasAudioTrack(tracks: Tracks): Boolean = tracks.groups.any { group ->
        group.type == C.TRACK_TYPE_AUDIO && group.isSelected
    }

    private val playerListener = object : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) {
            if (!ownsPublishedSource(StreamPlayback.state.value)) return
            val activePlayer = player ?: return
            updateBufferingDeadline(activePlayer)
            if (playbackState == Player.STATE_READY || playbackState == Player.STATE_ENDED) {
                // Apply the resume position before any state publication can report 0 ms.
                if (playbackState == Player.STATE_READY) applyPendingStartPosition(activePlayer)
                hasSelectedAudio = hasAudioTrack(activePlayer.currentTracks)
                if (!hasSelectedAudio) {
                    fail("이 영상에는 오디오가 없어요.")
                    return
                }
            }
            publishPlayerState(activePlayer)
            if (playbackState == Player.STATE_BUFFERING || activePlayer.isPlaying) schedulePositionTicker()
            else mainHandler.removeCallbacks(positionTicker)
            if (playbackState == Player.STATE_ENDED) mainHandler.removeCallbacks(positionTicker)
        }

        override fun onTracksChanged(tracks: Tracks) {
            if (!ownsPublishedSource(StreamPlayback.state.value)) return
            val activePlayer = player ?: return
            val hasAnyAudioTrack = tracks.groups.any { it.type == C.TRACK_TYPE_AUDIO }
            if (tracks.groups.isNotEmpty() && !hasAnyAudioTrack) {
                fail("이 영상에는 오디오가 없어요.")
                return
            }
            if (activePlayer.playbackState == Player.STATE_READY || activePlayer.playbackState == Player.STATE_ENDED) {
                hasSelectedAudio = hasAudioTrack(tracks)
                if (!hasSelectedAudio) {
                    fail("이 영상에는 오디오가 없어요.")
                    return
                }
            }
            publishPlayerState(activePlayer)
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (!ownsPublishedSource(StreamPlayback.state.value)) return
            if (isPlaying && botAccess === BotRuntime) leasedBotFileId?.let(BotRuntime::requestFramePreview)
            player?.let { activePlayer ->
                publishPlayerState(activePlayer)
                if (isPlaying || activePlayer.playbackState == Player.STATE_BUFFERING) schedulePositionTicker()
                else mainHandler.removeCallbacks(positionTicker)
            }
        }

        override fun onEvents(eventPlayer: Player, events: Player.Events) {
            if (!ownsPublishedSource(StreamPlayback.state.value)) return
            player?.let(::updateBufferingDeadline)
            if (events.contains(Player.EVENT_POSITION_DISCONTINUITY)) {
                publishPlayerState(player)
            }
        }

        override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
            if (!ownsPublishedSource(StreamPlayback.state.value)) return
            AppDiagnostics.failure("playback", error)
            fail(if (currentLocalAudioPath != null) {
                LocalPlaybackPolicy.INVALID_AUDIO_ERROR
            } else {
                "오디오를 재생하지 못했어요. Telegram 연결을 확인하고 다시 시도해 주세요."
            })
        }
    }

    private val mediaSessionCallback = object : MediaSession.Callback {
        @OptIn(UnstableApi::class)
        override fun onConnect(
            session: MediaSession,
            controller: MediaSession.ControllerInfo
        ): MediaSession.ConnectionResult {
            if (!controller.canControlPlayback()) return MediaSession.ConnectionResult.reject()
            val sessionCommands = MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS
            val playerCommands = playerCommandsFor(PlaybackQueueTransport.availability.value)
            return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                .setAvailableSessionCommands(sessionCommands)
                .setAvailablePlayerCommands(playerCommands)
                .setMediaButtonPreferences(mediaButtonPreferences())
                .build()
        }

    }

    private fun MediaSession.ControllerInfo.canControlPlayback(): Boolean =
        MediaControlPolicy.canControlPlayback(uid, Process.myUid(), isTrusted)

    private fun playerCommandsFor(availability: QueueTransportAvailability): Player.Commands =
        MediaControlPolicy.withQueueNavigation(
            MediaSession.ConnectionResult.DEFAULT_PLAYER_COMMANDS.buildUpon()
                .remove(Player.COMMAND_SET_MEDIA_ITEM)
                .remove(Player.COMMAND_CHANGE_MEDIA_ITEMS)
                .remove(Player.COMMAND_SEEK_TO_MEDIA_ITEM)
                .build(),
            availability.hasPrevious,
            availability.hasNext
        )

    private inner class QueueAwareForwardingPlayer(player: Player) : ForwardingPlayer(player) {
        private val availabilityListeners = LinkedHashSet<Player.Listener>()
        private val listenerWrappers = IdentityHashMap<Player.Listener, Player.Listener>()

        override fun getMediaMetadata(): MediaMetadata = exposedSystemMetadata(super.getMediaMetadata())

        override fun getAvailableCommands(): Player.Commands {
            val queue = PlaybackQueueTransport.availability.value
            return MediaControlPolicy.withQueueNavigation(
                super.getAvailableCommands(),
                queue.hasPrevious,
                queue.hasNext
            )
        }

        override fun isCommandAvailable(command: Int): Boolean =
            availableCommands.contains(command)

        override fun addListener(listener: Player.Listener) {
            if (listenerWrappers.containsKey(listener)) return
            availabilityListeners.add(listener)
            val wrapper = SystemMediaArtworkListener(this, listener, ::exposedSystemMetadata)
            listenerWrappers[listener] = wrapper
            super.addListener(wrapper)
        }

        override fun removeListener(listener: Player.Listener) {
            availabilityListeners.remove(listener)
            listenerWrappers.remove(listener)?.let { wrapper -> super.removeListener(wrapper) }
        }

        fun notifyQueueAvailabilityChanged() {
            val commands = availableCommands
            availabilityListeners.toList().forEach { listener ->
                listener.onAvailableCommandsChanged(commands)
                listener.onEvents(
                    this,
                    Player.Events(FlagSet.Builder()
                        .add(Player.EVENT_AVAILABLE_COMMANDS_CHANGED)
                        .build())
                )
            }
        }

        override fun play() {
            // A platform play arrives through this forwarder, not only through onStartCommand, so it
            // must also cancel a teardown still queued by an earlier STOP.
            stopGeneration++
            if (player?.playbackState == Player.STATE_ENDED) player?.seekToDefaultPosition()
            super.play()
        }

        override fun stop() {
            // A system/media-button STOP is a terminal close, but it arrives inside Media3's own
            // command dispatch (platformSession -> legacy stub). Releasing the MediaSession and the
            // ExoPlayer synchronously here leaves that dispatch a null behind and crashes the main
            // thread, so pause now and finish the teardown once the caller unwinds.
            //
            // The pending teardown is cancelled by any newer play request: a stop followed closely
            // by a new play must leave the new session running.
            player?.pause()
            val generation = ++stopGeneration
            mainHandler.post {
                if (generation != stopGeneration) return@post
                stopPlayback()
            }
        }

        override fun seekToNextMediaItem() {
            PlaybackQueueTransport.next()
        }

        override fun seekToNext() {
            PlaybackQueueTransport.next()
        }

        override fun seekToPreviousMediaItem() {
            PlaybackQueueTransport.previous()
        }

        override fun seekToPrevious() {
            PlaybackQueueTransport.previous()
        }
    }

    private fun mediaButtonPreferences(): List<CommandButton> = listOf(
        CommandButton.Builder(CommandButton.ICON_SKIP_BACK_10)
            .setDisplayName("10초 뒤로")
            .setPlayerCommand(Player.COMMAND_SEEK_BACK)
            .setSlots(CommandButton.SLOT_OVERFLOW)
            .build(),
        CommandButton.Builder(CommandButton.ICON_PREVIOUS)
            .setDisplayName("이전")
            .setPlayerCommand(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
            .setSlots(CommandButton.SLOT_BACK)
            .build(),
        CommandButton.Builder(CommandButton.ICON_NEXT)
            .setDisplayName("다음")
            .setPlayerCommand(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
            .setSlots(CommandButton.SLOT_FORWARD)
            .build(),
        CommandButton.Builder(CommandButton.ICON_SKIP_FORWARD_10)
            .setDisplayName("10초 앞으로")
            .setPlayerCommand(Player.COMMAND_SEEK_FORWARD)
            .setSlots(CommandButton.SLOT_OVERFLOW)
            .build()
    )

    private fun updateQueuePlayerCommands(
        session: MediaSession,
        availability: QueueTransportAvailability
    ) {
        val sessionCommands = MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS
        val playerCommands = playerCommandsFor(availability)
        session.connectedControllers.forEach { controller ->
            if (controller.canControlPlayback()) {
                session.setAvailableCommands(controller, sessionCommands, playerCommands)
            } else {
                session.setAvailableCommands(controller, SessionCommands.EMPTY, Player.Commands.EMPTY)
            }
        }
    }

    /** The same shutdown routine serves actual destruction and deterministic lifecycle tests. */
    internal fun releaseForServiceShutdown() {
        // A teardown queued by this instance must not run against the next instance's player.
        stopGeneration++
        val ownsActiveStream = !terminalShutdown && ownsPublishedSource(StreamPlayback.state.value)
        releasePlaybackResources()
        if (ownsActiveStream && ownsPublishedSource(StreamPlayback.state.value)) {
            // Not a user close: keep the source, its handles and its position resumable.
            StreamPlayback.publish(StreamPlayback.state.value.copy(
                resolving = false,
                playing = false,
                buffering = false,
                ready = StreamPlayback.state.value.error == null,
                serviceDetached = true,
            ))
        }
        releaseBotLease()
    }

    override fun onDestroy() {
        releaseForServiceShutdown()
        super.onDestroy()
    }

    /**
     * Everything a fresh process needs to rebuild one paused item: which media to open, the
     * metadata to show and the position to start from. A resume of a restored session names
     * its media instead of relying on state that did not survive the process.
     */
    internal data class ResumeSpec(
        val positionMs: Long,
        val localAudioPath: String? = null,
        val mime: String? = null,
        val title: String? = null,
        val artworkPath: String? = null,
        val artworkBase64: String = "",
        val botFileId: Int? = null,
        val botBytes: Long = 0L,
    )

    companion object {
        internal const val ACTION_PLAY_LOCAL = "io.github.polarfox0317.sikboonge.stream.PLAY_LOCAL"
        internal const val ACTION_PAUSE = "io.github.polarfox0317.sikboonge.stream.PAUSE"
        internal const val ACTION_RESUME = "io.github.polarfox0317.sikboonge.stream.RESUME"
        internal const val ACTION_STOP = "io.github.polarfox0317.sikboonge.stream.STOP"
        internal const val ACTION_SEEK = "io.github.polarfox0317.sikboonge.stream.SEEK"
        internal const val EXTRA_POSITION = "position_ms"
        internal const val EXTRA_LOCAL_AUDIO_PATH = "local_audio_path"
        internal const val EXTRA_LOCAL_AUDIO_MIME = "local_audio_mime"
        internal const val EXTRA_LOCAL_AUDIO_TITLE = "local_audio_title"
        internal const val EXTRA_ARTWORK_PATH = "artwork_path"
        internal const val EXTRA_ARTWORK_BASE64 = "artwork_base64"
        private const val POSITION_UPDATE_MS = 250L
        private const val BUFFERING_TIMEOUT_MS = 60_000L
        private const val SEEK_INCREMENT_MS = 10_000L
        private const val MIN_STREAM_BUFFER_MS = 5_000
        private const val MAX_STREAM_BUFFER_MS = 30_000
        private const val STARTUP_BUFFER_MS = 1_000
        private const val REBUFFER_STARTUP_BUFFER_MS = 1_500
        internal fun localAudioIntent(context: Context, path: String, mime: String, artworkPath: String? = null, title: String? = null): Intent =
            Intent(context, StreamingAudioService::class.java)
                .setAction(ACTION_PLAY_LOCAL)
                .putExtra(EXTRA_LOCAL_AUDIO_PATH, path)
                .putExtra(EXTRA_LOCAL_AUDIO_MIME, mime)
                .putExtra(EXTRA_ARTWORK_PATH, artworkPath)
                .putExtra(EXTRA_LOCAL_AUDIO_TITLE, title)

        internal fun resumeIntent(context: Context, spec: ResumeSpec): Intent = Intent(context, StreamingAudioService::class.java)
            .setAction(
                when {
                    spec.localAudioPath != null -> ACTION_PLAY_LOCAL
                    spec.botFileId != null && spec.botFileId > 0 -> BotRuntime.ACTION_PLAY_TDLIB
                    else -> ACTION_RESUME
                },
            )
            .putExtra(EXTRA_POSITION, spec.positionMs.coerceAtLeast(0L))
            .putStringExtraOrNull(EXTRA_LOCAL_AUDIO_PATH, spec.localAudioPath)
            .putStringExtraOrNull(EXTRA_LOCAL_AUDIO_MIME, spec.mime)
            .putStringExtraOrNull(EXTRA_LOCAL_AUDIO_TITLE, spec.title)
            .putStringExtraOrNull(EXTRA_ARTWORK_PATH, spec.artworkPath)
            .putExtra(EXTRA_ARTWORK_BASE64, spec.artworkBase64)
            .putExtra(BotRuntime.EXTRA_TDLIB_FILE_ID, spec.botFileId ?: 0)
            .putExtra(BotRuntime.EXTRA_TDLIB_NAME, spec.title.orEmpty())
            .putExtra(BotRuntime.EXTRA_TDLIB_SIZE, spec.botBytes)

        private fun Intent.putStringExtraOrNull(name: String, value: String?): Intent =
            if (value == null) this else putExtra(name, value)

        /**
         * A request that re-opens media in a fresh process must name that media. Service-internal
         * actions keep their historical in-process behavior and never re-open anything cold.
         */
        private fun Intent.acceptsColdStart(): Boolean = when (action) {
            ACTION_PLAY_LOCAL -> getStringExtra(EXTRA_LOCAL_AUDIO_PATH) != null
            BotRuntime.ACTION_PLAY_TDLIB -> getIntExtra(BotRuntime.EXTRA_TDLIB_FILE_ID, 0) > 0
            else -> getStringExtra(EXTRA_LOCAL_AUDIO_PATH) != null ||
                getIntExtra(BotRuntime.EXTRA_TDLIB_FILE_ID, 0) > 0
        }
    }
}
