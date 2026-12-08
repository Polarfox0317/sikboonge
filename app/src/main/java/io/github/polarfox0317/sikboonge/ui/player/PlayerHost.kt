package io.github.polarfox0317.sikboonge.ui.player

import androidx.annotation.DrawableRes
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.polarfox0317.sikboonge.PlayerArtwork
import io.github.polarfox0317.sikboonge.R
import io.github.polarfox0317.sikboonge.StreamingState
import io.github.polarfox0317.sikboonge.PlaybackSource
import io.github.polarfox0317.sikboonge.UserFacingErrors
import io.github.polarfox0317.sikboonge.ui.components.rememberMediaArtworkShape
import io.github.polarfox0317.sikboonge.ui.state.AppActions
import io.github.polarfox0317.sikboonge.ui.state.AppUiState
import io.github.polarfox0317.sikboonge.ui.state.QueueItemUi
import io.github.polarfox0317.sikboonge.ui.theme.AppDimens
import io.github.polarfox0317.sikboonge.ui.theme.WindowTier
import java.io.File
import kotlinx.coroutines.delay

// app choice: only genuinely low windows (landscape phones) scroll the artwork/title section.
private val CompactPlayerHeight = 480.dp
// app choice: artwork fits a mini row alongside three accessible controls.
private val MiniArtworkSize = 56.dp
// app choice: emphasize artwork in a full-height player without displacing transport.
private val ExpandedArtworkSize = 240.dp
// app choice: preserve room for transport in low-height windows.
private val CompactArtworkSize = 88.dp
// app choice: reserve extra height for a noninteractive progress line below the mini row. The line
// uses the official wave envelope height so crests never clip, and keeps that height when flat.
private val MiniPlayerProgressHeight = WavyProgressIndicatorDefaults.LinearContainerHeight
private val MiniPlayerProgressBottomPadding = 6.dp
private val MiniPlayerExtraHeight = 8.dp
private val MiniPlayerHeight = MiniArtworkSize + AppDimens.itemSpacing * 2 + MiniPlayerExtraHeight
private val PlayerHeaderHeight = TopAppBarDefaults.TopAppBarExpandedHeight
private const val WAVE_PLAYBACK_INTENT_TIMEOUT_MS = 1_000L

internal data class PendingWavePlaybackIntent(
    val sourceIdentity: String,
    val requestedPlaying: Boolean,
    val startingPlaying: Boolean,
    val revision: Int,
)

internal fun resolveWavePlaybackPresentation(
    stream: StreamingState,
    sourceIdentity: String,
    intent: PendingWavePlaybackIntent?,
): Boolean = intent
    ?.takeIf {
        it.sourceIdentity == sourceIdentity && stream.source != PlaybackSource.NONE && stream.ready &&
            stream.error == null && !stream.buffering && !stream.resolving && !stream.ended
    }
    ?.requestedPlaying ?: stream.playing

internal fun shouldClearWavePlaybackIntent(
    stream: StreamingState,
    sourceIdentity: String,
    intent: PendingWavePlaybackIntent,
): Boolean = intent.sourceIdentity != sourceIdentity || stream.source == PlaybackSource.NONE ||
    stream.error != null || !stream.ready || stream.buffering || stream.resolving || stream.ended ||
    (intent.requestedPlaying != intent.startingPlaying && stream.playing == intent.requestedPlaying)

/** The controller owns this preference; gestures and the shared visual transition stay here. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun PlayerHost(
    state: AppUiState,
    actions: AppActions,
    tier: WindowTier,
    modifier: Modifier = Modifier,
    miniBottomPadding: Dp = 0.dp,
) {
    val stream = state.stream
    // Same source/active visibility gate as the old Activity, including a paused session.
    val visible = state.playerVisible
    if (!visible) {
        if (state.queueVisible) PlayerQueueSheet(state, actions)
        return
    }
    val displayStream = state.playerDisplayStream
    val waveSourceIdentity = remember(stream.source, stream.localAudioPath, stream.botFileId, stream.serviceGeneration) {
        playerWaveSourceIdentity(stream)
    }
    var pendingWaveIntent by remember(waveSourceIdentity) { mutableStateOf<PendingWavePlaybackIntent?>(null) }
    var waveIntentRevision by remember { mutableIntStateOf(0) }
    val wavePlayingPresentation = resolveWavePlaybackPresentation(stream, waveSourceIdentity, pendingWaveIntent)
    val waveActive = wavePlayingPresentation && stream.ready && !stream.buffering &&
        !stream.resolving && !stream.ended && stream.error == null
    LaunchedEffect(
        stream.source,
        stream.localAudioPath,
        stream.botFileId,
        stream.serviceGeneration,
        stream.playing,
        stream.ready,
        stream.buffering,
        stream.resolving,
        stream.ended,
        stream.error,
        waveSourceIdentity,
        pendingWaveIntent,
    ) {
        val intent = pendingWaveIntent ?: return@LaunchedEffect
        if (shouldClearWavePlaybackIntent(stream, waveSourceIdentity, intent)) {
            pendingWaveIntent = null
            return@LaunchedEffect
        }
        delay(WAVE_PLAYBACK_INTENT_TIMEOUT_MS)
        if (pendingWaveIntent?.revision == intent.revision) pendingWaveIntent = null
    }
    val onWavePlayingRequested: (Boolean) -> Unit = { requestedPlaying ->
        waveIntentRevision += 1
        pendingWaveIntent = PendingWavePlaybackIntent(
            sourceIdentity = waveSourceIdentity,
            requestedPlaying = requestedPlaying,
            startingPlaying = stream.playing,
            revision = waveIntentRevision,
        )
    }
    val timelineBounds = remember { mutableStateOf<Rect?>(null) }
    val collapseBounds = remember { mutableStateOf<Rect?>(null) }
    val collapseScrollBounds = remember { mutableStateOf<Rect?>(null) }
    val titleScrollState = rememberScrollState()
    // Free space left for artwork after title and controls, in the player surface coordinates.
    val artworkSlot = remember { mutableStateOf<Rect?>(null) }
    val hostCoordinates = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val swipe = rememberPlayerSwipeModifier(
        stream = stream,
        expanded = state.playerExpanded,
        onStop = actions::onStop,
        onCollapse = { actions.setPlayerExpanded(false) },
        timelineBounds = timelineBounds,
        collapseBounds = collapseBounds,
        collapseScrollBounds = collapseScrollBounds,
        canCollapseScroll = { titleScrollState.value == 0 },
    )
    BoxWithConstraints(
        modifier.fillMaxSize()
            .windowInsetsPadding(WindowInsets.statusBars.only(WindowInsetsSides.Top))
            .testTag("streamFeedback"),
    ) {
        val compact = maxHeight < CompactPlayerHeight
        val expandedArtworkMaxWidth = maxWidth - AppDimens.sectionSpacing * 2
        val spatial = MaterialTheme.motionScheme.defaultSpatialSpec<Dp>()
        val bottom by animateDpAsState(
            if (state.playerExpanded) 0.dp else miniBottomPadding,
            spatial, label = "playerDockPosition",
        )
        val side by animateDpAsState(
            if (state.playerExpanded) 0.dp else AppDimens.contentHorizontalPadding(tier),
            spatial, label = "playerSurfaceWidth",
        )
        val height by animateDpAsState(
            if (state.playerExpanded) maxHeight else MiniPlayerHeight.coerceAtMost(maxHeight),
            spatial, label = "playerSurfaceHeight",
        )
        val density = LocalDensity.current
        val surfaceWidth = (maxWidth - side * 2).coerceAtLeast(0.dp)
        val expandedContentWidth = minOf(surfaceWidth, AppDimens.maxFormWidth)
        val expandedInnerWidth = (expandedContentWidth - AppDimens.contentHorizontalPadding(tier) * 2).coerceAtLeast(0.dp)
        val slot = artworkSlot.value
        val fallbackArtwork = if (compact) CompactArtworkSize.coerceAtMost(expandedInnerWidth)
            else ExpandedArtworkSize.coerceAtMost(expandedInnerWidth)
        // The largest square that fits the measured free space; small sources are scaled up (Crop).
        val slotSide = slot?.let { minOf(it.width, it.height).coerceAtLeast(0f) }
        val artworkSize by animateDpAsState(
            if (state.playerExpanded) slotSide?.let { with(density) { it.toDp() } } ?: fallbackArtwork
            else MiniArtworkSize,
            spatial, label = "playerArtworkSize",
        )
        val artworkX by animateDpAsState(
            if (state.playerExpanded) {
                if (slot != null && slotSide != null) with(density) { (slot.left + (slot.width - slotSide) / 2).toDp() }
                else (surfaceWidth - expandedContentWidth) / 2 + AppDimens.contentHorizontalPadding(tier) +
                    (expandedInnerWidth - fallbackArtwork) / 2
            } else AppDimens.itemSpacing,
            spatial, label = "playerArtworkX",
        )
        val artworkY by animateDpAsState(
            if (state.playerExpanded) {
                if (slot != null && slotSide != null) with(density) { (slot.top + (slot.height - slotSide) / 2).toDp() }
                else AppDimens.itemSpacing + PlayerHeaderHeight + AppDimens.selectionBadgeInset
            } else AppDimens.itemSpacing,
            spatial, label = "playerArtworkY",
        )
        val artworkSwipe = rememberPlayerArtworkSwipeState(
            source = playerSourceKey(displayStream),
            expanded = state.playerExpanded,
            canPrevious = canPlayPrevious(state, playerPosition(stream)),
            canNext = canPlayNext(state),
            surfaceWidth = surfaceWidth,
            currentArtwork = PlayerArtworkSwipeNeighbor(
                displayStream.artworkPath,
                displayStream.artworkBase64,
                0,
            ),
            artworkForDirection = { direction ->
                val index = if (state.queueIndex >= 0) state.queueIndex else state.queueResumeIndex
                val item = when {
                    direction > 0 -> state.queue.getOrNull(
                        if (state.queueIndex >= 0) state.queueIndex + 1 else state.queueResumeIndex,
                    )
                    playerPosition(stream) > 3_000L -> null
                    else -> state.queue.getOrNull(index - 1)
                }
                if (direction > 0 && !canPlayNext(state)) null
                else if (direction < 0 && !canPlayPrevious(state, playerPosition(stream))) null
                else if (direction < 0 && playerPosition(stream) > 3_000L) {
                    PlayerArtworkSwipeNeighbor(displayStream.artworkPath, displayStream.artworkBase64, direction)
                } else item?.let {
                    PlayerArtworkSwipeNeighbor(it.artworkPath, it.artworkBase64, direction)
                }
            },
            onPlayPrevious = actions::onPlayPrevious,
            onPlayNext = actions::onPlayNext,
        )
        Surface(
            modifier = Modifier.align(Alignment.BottomCenter)
                // Spring motion can overshoot below zero when collapsing to the edge.
                .padding(
                    start = side.coerceAtLeast(0.dp),
                    end = side.coerceAtLeast(0.dp),
                    bottom = bottom.coerceAtLeast(0.dp),
                )
                .fillMaxWidth().height(height).then(swipe),
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surfaceContainerHighest,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ) {
            Box(Modifier.fillMaxSize().onGloballyPositioned { hostCoordinates[0] = it }) {
                Crossfade(
                    targetState = state.playerExpanded,
                    modifier = Modifier.fillMaxSize(),
                    animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
                    label = "playerContent",
                ) { expanded ->
                    Box(Modifier.fillMaxSize().then(
                        if (expanded != state.playerExpanded) Modifier.clearAndSetSemantics { } else Modifier,
                    )) {
                        if (expanded) {
                            ExpandedPlayer(
                                state = state.copy(stream = displayStream),
                                actions = actions,
                                compact = compact,
                                wavePlayingPresentation = wavePlayingPresentation,
                                onWavePlayingRequested = onWavePlayingRequested,
                                waveActive = waveActive,
                                artworkSize = if (compact) CompactArtworkSize else ExpandedArtworkSize.coerceAtMost(expandedArtworkMaxWidth),
                                timelineBounds = timelineBounds,
                                collapseBounds = collapseBounds,
                                collapseScrollBounds = collapseScrollBounds,
                                titleScrollState = titleScrollState,
                                artworkSlot = artworkSlot,
                                hostCoordinates = hostCoordinates,
                                tier = tier,
                                isPreview = state.playerPreview != null,
                                entry = state.playerPreview ?: state.queue.getOrNull(state.queueIndex),
                            )
                        } else {
                            MiniPlayer(
                                displayStream,
                                actions,
                                wavePlayingPresentation,
                                onWavePlayingRequested,
                                waveActive,
                            )
                        }
                    }
                }
                // One artwork composable survives expansion; its bounds and shape follow spatial motion.
                val swipeNeighbor = artworkSwipe.neighbor.value
                val swipeOffsetX = artworkSwipe.offsetX.value
                val currentArtwork = artworkSwipe.outgoing.value ?: PlayerArtworkSwipeNeighbor(
                    displayStream.artworkPath,
                    displayStream.artworkBase64,
                    0,
                )
            if (state.playerExpanded && swipeOffsetX != 0f && swipeNeighbor != null) {
                    val shape = rememberMediaArtworkShape(displayStream.playing)
                    PlayerArtwork(
                        artworkPath = swipeNeighbor.artworkPath,
                        artworkBase64 = swipeNeighbor.artworkBase64,
                        modifier = Modifier.offset(
                            x = artworkX + surfaceWidth * swipeNeighbor.direction,
                            y = artworkY,
                        ).size(artworkSize)
                            .graphicsLayer { translationX = swipeOffsetX }
                            .clip(shape)
                            .clearAndSetSemantics { },
                    )
                }
                PlayerArtwork(
                    artworkPath = currentArtwork.artworkPath,
                    artworkBase64 = currentArtwork.artworkBase64,
                    modifier = Modifier.offset(x = artworkX, y = artworkY).size(artworkSize)
                        .then(if (state.playerExpanded) {
                            artworkSwipe.modifier
                        } else {
                            Modifier.clickable(
                                role = Role.Button,
                                onClickLabel = "플레이어 펼치기",
                            ) { actions.setPlayerExpanded(true) }
                        })
                        .clip(rememberMediaArtworkShape(displayStream.playing))
                        .testTag("streamArtwork"),
                )
            }
        }
    }
    if (state.queueVisible) PlayerQueueSheet(state, actions)
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun MiniPlayer(
    stream: StreamingState,
    actions: AppActions,
    wavePlayingPresentation: Boolean,
    onWavePlayingRequested: (Boolean) -> Unit,
    waveActive: Boolean,
    modifier: Modifier = Modifier,
) {
    val empty = stream.source == PlaybackSource.NONE
    Column(modifier.fillMaxSize()) {
        Row(
            Modifier.weight(1f).fillMaxWidth()
                .clickable(role = Role.Button, onClickLabel = "플레이어 펼치기") {
                    actions.setPlayerExpanded(true)
                }
                .padding(start = AppDimens.itemSpacing, end = AppDimens.itemSpacing,
                    top = AppDimens.itemSpacing,
                    bottom = AppDimens.itemSpacing + MiniPlayerExtraHeight - MiniPlayerProgressHeight - MiniPlayerProgressBottomPadding)
                .testTag("streamMiniPlayerRow"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AppDimens.selectionBadgeInset),
        ) {
            Row(
                Modifier.weight(1f).clickable(role = Role.Button, onClickLabel = "플레이어 펼치기") {
                    actions.setPlayerExpanded(true)
                }.testTag("streamMiniExpand"),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Spacer(Modifier.width(MiniArtworkSize + AppDimens.itemSpacing))
                Text(
                    if (empty) "오디오 없음" else stream.title, modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            PlayerTransport(
                stream = stream,
                actions = actions,
                large = false,
                wavePlayingPresentation = wavePlayingPresentation,
                onWavePlayingRequested = onWavePlayingRequested,
            )
            PlayerIconAction("재생 대기열", R.drawable.ic_media_queue, actions::onShowQueue,
                modifier = Modifier.testTag("streamMiniQueue"))
        }
        Box(Modifier.fillMaxWidth().padding(horizontal = AppDimens.itemSpacing)
            .padding(bottom = MiniPlayerProgressBottomPadding).height(MiniPlayerProgressHeight)
            .clearAndSetSemantics { }) {
            if (stream.ready && stream.durationMs > 0L) {
                PlayerWavyProgressIndicator(
                    progress = { playerPosition(stream).toFloat() / stream.durationMs.toFloat() },
                    waveActive = waveActive,
                    modifier = Modifier.fillMaxSize().clearAndSetSemantics { },
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ExpandedPlayer(
    state: AppUiState,
    actions: AppActions,
    compact: Boolean,
    wavePlayingPresentation: Boolean,
    onWavePlayingRequested: (Boolean) -> Unit,
    waveActive: Boolean,
    artworkSize: Dp,
    timelineBounds: MutableState<Rect?>,
    collapseBounds: MutableState<Rect?>,
    collapseScrollBounds: MutableState<Rect?>,
    titleScrollState: ScrollState,
    artworkSlot: MutableState<Rect?>,
    hostCoordinates: Array<LayoutCoordinates?>,
    tier: WindowTier,
    isPreview: Boolean,
    entry: QueueItemUi?,
    modifier: Modifier = Modifier,
) {
    val reportArtworkSlot = Modifier.onGloballyPositioned { slot ->
        hostCoordinates[0]?.takeIf { it.isAttached }?.let { host ->
            artworkSlot.value = host.localBoundingBoxOf(slot, clipBounds = false)
        }
    }
    val statusBounds = remember { mutableStateOf<Rect?>(null) }
    val titleViewport = remember { mutableStateOf<Rect?>(null) }
    fun reportCollapseRegion() {
        val bottom = statusBounds.value?.bottom ?: return
        val viewport = titleViewport.value
        collapseBounds.value = Rect(0f, 0f, hostCoordinates[0]?.size?.width?.toFloat() ?: viewport?.right ?: statusBounds.value!!.right,
            if (compact && viewport != null) minOf(bottom, viewport.bottom) else bottom)
    }
    val reportStatus = Modifier.onGloballyPositioned { coordinates ->
        hostCoordinates[0]?.takeIf { it.isAttached }?.let { host ->
            statusBounds.value = host.localBoundingBoxOf(coordinates, clipBounds = false)
            reportCollapseRegion()
        }
    }
    val reportTitleViewport = Modifier.onGloballyPositioned { coordinates ->
        hostCoordinates[0]?.takeIf { it.isAttached }?.let { host ->
            val rect = host.localBoundingBoxOf(coordinates, clipBounds = false)
            titleViewport.value = rect
            collapseScrollBounds.value = rect.takeIf { compact }
            reportCollapseRegion()
        }
    }
    val stream = state.stream
    val empty = stream.source == PlaybackSource.NONE
    val media = remember(entry, state.bot, state.history, state.conversion.result, stream.localAudioPath, actions) {
        playerMenuMedia(state, entry, actions)
    }
    val canUseVideo = media.video?.let { state.bot.connected && !state.bot.busy && !it.needsForward } == true
    val playlistName = remember(entry?.originPlaylistId, state.playlists) {
        state.playlists.firstOrNull { it.id == entry?.originPlaylistId }?.name
    }
    val tags = media.audio?.tags ?: media.video?.tags.orEmpty()
    val currentPlayerSourceKey = playerSourceKey(stream)
    val botFileId = media.video?.fileId ?: stream.botFileId
    val matchingBotDownload = botFileId?.let { id -> state.downloads.firstOrNull { it.sourceBotFileId == id } }
    val saving = state.preparingPlayerSaveSourceKey == currentPlayerSourceKey || matchingBotDownload != null ||
        media.video?.messageId in state.preparingBotSaveMessageIds
    val saveProgressText = matchingBotDownload?.let(::libraryDownloadProgressText)
    Box(
        modifier.fillMaxSize()
            .then(if (empty) Modifier.testTag("streamEmptyPlayer") else Modifier),
        contentAlignment = Alignment.TopCenter,
    ) {
      Column(
        Modifier.widthIn(max = AppDimens.maxFormWidth).fillMaxWidth()
            .padding(horizontal = AppDimens.contentHorizontalPadding(tier), vertical = AppDimens.itemSpacing),
        verticalArrangement = Arrangement.spacedBy(AppDimens.selectionBadgeInset),
      ) {
        CenterAlignedTopAppBar(
            title = {
                PlayerSourceTitle(entry?.sourceKind ?: stream.source, entry?.originPlaylistId != null, playlistName, tags)
            },
            modifier = Modifier.fillMaxWidth().testTag("streamPlayerHeader"),
            navigationIcon = {
                PlayerIconAction("플레이어 접기", R.drawable.ic_media_minimize,
                    { actions.setPlayerExpanded(false) }, modifier = Modifier.testTag("streamMinimize"))
            },
            actions = {
                key(entry?.entryId) {
                    PlayerOptionsMenu(state, actions, entry, media, saving, canUseVideo)
                }
            },
            expandedHeight = PlayerHeaderHeight,
            windowInsets = WindowInsets(0, 0, 0, 0),
            colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
        )
        // Regular windows: artwork takes every bit of height the title and controls leave free.
        if (!compact) Box(Modifier.weight(1f).fillMaxWidth().then(reportArtworkSlot).testTag("streamArtworkSlot"))
        Column(
            (if (compact) Modifier.weight(1f) else Modifier).fillMaxWidth().then(reportTitleViewport)
                .then(if (compact) Modifier.verticalScroll(titleScrollState) else Modifier),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(AppDimens.selectionBadgeInset),
        ) {
            if (compact) Spacer(Modifier.fillMaxWidth().height(artworkSize).then(reportArtworkSlot))
            if (!empty) {
                Text(
                    stream.title,
                    style = MaterialTheme.typography.headlineSmallEmphasized,
                    maxLines = if (compact) 1 else 2,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.testTag("streamTrackTitle"),
                )
            }
            Text(
                if (empty) "재생할 오디오를 선택해 주세요" else if (isPreview && state.pausedDisplay == null) {
                    "선택한 항목"
                } else playerStatus(stream),
                style = MaterialTheme.typography.bodyMedium,
                modifier = reportStatus,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            stream.error?.let { raw ->
                val context = when {
                    stream.source == PlaybackSource.LOCAL_AUDIO -> UserFacingErrors.Context.LOCAL_MEDIA
                    stream.source == PlaybackSource.BOT -> UserFacingErrors.Context.TELEGRAM
                    else -> UserFacingErrors.Context.GENERAL
                }
                UserFacingErrors.fromErrorString(raw, context)?.let { text ->
                    Text(text, color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.fillMaxWidth().testTag("streamPlayerError"))
                }
                TextButton(onClick = actions::onRetryStream, modifier = Modifier.testTag("streamRetry")) {
                    Text("다시 시도")
                }
            }
        }
        // Keep seek and transport outside the scrollable artwork/title section in low windows.
        if (stream.error == null && stream.ready) PlayerTimeline(stream, actions, timelineBounds, waveActive)
        if (!empty && stream.error == null && (stream.resolving || stream.buffering || !stream.ready)) {
            LoadingIndicator(modifier = Modifier.align(Alignment.CenterHorizontally)
                .size(LoadingIndicatorDefaults.IndicatorSize).testTag("streamProgress"))
        }
        if (!empty && stream.error == null) PlayerTransportGroup(
            state,
            actions,
            wavePlayingPresentation = wavePlayingPresentation,
            onWavePlayingRequested = onWavePlayingRequested,
        )
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (media.audio != null || media.video != null || (!empty && !isPreview)) {
                PlayerIconAction(
                    "다른 앱으로 재생",
                    R.drawable.ic_media_external,
                    onClick = {
                        when {
                            media.audio != null -> actions.onExternalPlayAudio(media.audio)
                            media.video != null -> actions.onExternalPlayBotVideo(media.video)
                            else -> actions.onExternalPlayStream()
                        }
                    },
                    modifier = Modifier.testTag("streamExternalPlay"),
                    enabled = media.video == null || canUseVideo,
                )
            }
            PlayerIconAction("재생 대기열", R.drawable.ic_media_queue, actions::onShowQueue,
                modifier = Modifier.testTag("streamQueue"))
        }
        if (!saveProgressText.isNullOrBlank()) Text(
            saveProgressText, style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.fillMaxWidth().testTag("streamSaveProgress"),
        )
      }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PlayerTimeline(
    stream: StreamingState,
    actions: AppActions,
    timelineBounds: MutableState<Rect?>,
    waveActive: Boolean,
    modifier: Modifier = Modifier,
) {
    val duration = stream.durationMs.coerceAtLeast(0L)
    val position = playerPosition(stream)
    val source = playerSourceKey(stream)
    val slider = key(source, duration) {
        rememberSliderState(value = position.toFloat(), trackRange = 0f..duration.toFloat().coerceAtLeast(1f))
    }
    var seeking by remember(source, duration) { mutableStateOf(false) }
    LaunchedEffect(source, duration, position) {
        if (!seeking) slider.value = position.toFloat()
    }
    DisposableEffect(source) { onDispose { timelineBounds.value = null } }
    Column(modifier.fillMaxWidth()
        .onGloballyPositioned { timelineBounds.value = it.boundsInRoot() }.testTag("streamSeekRow")) {
        if (duration > 0L) {
            Slider(
                state = slider,
                onValueChange = { value -> seeking = true; slider.value = value },
                onValueChangeFinished = {
                    actions.onSeek(slider.value.toLong().coerceIn(0L, duration))
                    seeking = false
                },
                enabled = !stream.resolving,
                modifier = Modifier.fillMaxWidth().testTag("streamSeek"),
                track = { sliderState ->
                    WavySeekTrack(
                        state = sliderState,
                        waveActive = waveActive && !seeking,
                    )
                },
            )
        }
        val timeStyle = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum")
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(formatTime(if (seeking) slider.value.toLong() else position), style = timeStyle)
            Text(if (duration > 0L) formatTime(duration) else "실시간 오디오",
                style = timeStyle, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
internal fun PlayerTransportGroup(
    state: AppUiState,
    actions: AppActions,
    wavePlayingPresentation: Boolean = state.stream.playing,
    onWavePlayingRequested: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val stream = state.stream
    val enabled = canUsePlayerTransport(stream)
    val previousSource = remember { MutableInteractionSource() }
    val nextSource = remember { MutableInteractionSource() }
    val backSource = remember { MutableInteractionSource() }
    val playSource = remember { MutableInteractionSource() }
    val forwardSource = remember { MutableInteractionSource() }
    val position = playerPosition(stream)
    val back = (position - 10_000L).coerceAtLeast(0L)
    val requestedForward = if (position > Long.MAX_VALUE - 10_000L) Long.MAX_VALUE else position + 10_000L
    val forward = if (stream.durationMs > 0L) requestedForward.coerceAtMost(stream.durationMs) else requestedForward
    BoxWithConstraints(modifier.fillMaxWidth().testTag("streamPlayerTransportRow")) {
        // Keep one row when five accessible touch targets fit.
        val naturalActionSize = IconButtonDefaults.mediumContainerSize()
        val naturalWidth = naturalActionSize.width * 4 + 80.dp + 4.dp * 4
        // Fit in whole pixels: Row rounds each button and gap, so the sum must use the same rounding.
        val fitWidth = constraints.maxWidth
        val nominalScale = (maxWidth / naturalWidth).coerceIn(0f, 1f)
        val pixelDensity = LocalDensity.current
        fun fittedWidth(scale: Float): Int = with(pixelDensity) {
            val side = maxOf((naturalActionSize.width * scale).roundToPx(), 48.dp.roundToPx())
            val play = maxOf((80.dp * scale).roundToPx(), 48.dp.roundToPx())
            side * 4 + play + (4.dp * scale).roundToPx() * 4
        }
        val minimumTargetScale = 0.6f // At this scale all five visual sizes are at most 48dp.
        val targetSize = 48.dp
        val minimumButtonWidth = with(pixelDensity) { targetSize.roundToPx() } * 5
        val wraps = fitWidth < minimumButtonWidth
        val scale = if (fitWidth < fittedWidth(minimumTargetScale)) {
            minimumTargetScale
        } else if (fittedWidth(nominalScale) > fitWidth) {
            var low = minimumTargetScale
            var high = nominalScale
            repeat(24) {
                val mid = (low + high) / 2f
                if (fittedWidth(mid) <= fitWidth) low = mid else high = mid
            }
            if (fittedWidth(low) <= fitWidth && low > 0f) low else nominalScale
        } else nominalScale
        val sideLayoutSize = maxOf(naturalActionSize.width * scale, targetSize)
        val playLayoutSize = maxOf(80.dp * scale, targetSize)
        val gap = if (wraps) 4.dp else with(pixelDensity) {
            val remaining = (fitWidth - sideLayoutSize.roundToPx() * 4 - playLayoutSize.roundToPx()).coerceAtLeast(0)
            minOf((4.dp * scale).roundToPx(), remaining / 4).toDp()
        }
        val actionSize = Modifier.size(sideLayoutSize, sideLayoutSize)
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(gap, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(AppDimens.metadataSpacing),
            itemVerticalAlignment = Alignment.CenterVertically,
            maxItemsInEachRow = if (wraps) 3 else 5,
        ) {
            PlayerIconAction("10초 뒤로", R.drawable.ic_media_seek_back_10, { actions.onSeek(back) },
                modifier = actionSize.align(Alignment.CenterVertically).testTag("streamSeekBack10"),
                enabled = enabled, interactionSource = backSource, iconSize = 28.dp * scale)
            PlayerIconAction("이전", R.drawable.ic_media_skip_previous, actions::onPlayPrevious,
                modifier = actionSize.align(Alignment.CenterVertically).testTag("streamPrevious"),
                enabled = canPlayPrevious(state, position), interactionSource = previousSource, iconSize = 28.dp * scale)
            PlayerTransport(
                stream = stream,
                actions = actions,
                modifier = Modifier.align(Alignment.CenterVertically).size(playLayoutSize),
                large = true,
                interactionSource = playSource,
                scale = scale,
                wavePlayingPresentation = wavePlayingPresentation,
                onWavePlayingRequested = onWavePlayingRequested,
            )
            PlayerIconAction("다음", R.drawable.ic_media_skip_next, actions::onPlayNext,
                modifier = actionSize.align(Alignment.CenterVertically).testTag("streamNext"),
                enabled = canPlayNext(state),
                interactionSource = nextSource, iconSize = 28.dp * scale)
            PlayerIconAction("10초 앞으로", R.drawable.ic_media_seek_forward_10, { actions.onSeek(forward) },
                modifier = actionSize.align(Alignment.CenterVertically).testTag("streamSeekForward10"),
                enabled = enabled, interactionSource = forwardSource, iconSize = 28.dp * scale)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PlayerTransport(
    stream: StreamingState,
    actions: AppActions,
    modifier: Modifier = Modifier,
    large: Boolean = false,
    interactionSource: MutableInteractionSource? = null,
    scale: Float = 1f,
    wavePlayingPresentation: Boolean = stream.playing,
    onWavePlayingRequested: (Boolean) -> Unit = {},
) {
    val label = when {
        wavePlayingPresentation -> "일시정지"
        stream.ended -> "처음부터 재생"
        else -> "계속 듣기"
    }
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(),
        tooltip = { PlainTooltip { Text(label) } }, state = rememberTooltipState(),
    ) {
        FilledIconToggleButton(
            checked = wavePlayingPresentation,
            onCheckedChange = {
                onWavePlayingRequested(it)
                if (it) actions.onResume() else actions.onPause()
            },
            shapes = IconButtonDefaults.toggleableShapes(),
            modifier = modifier.then(if (large) Modifier.size(80.dp * scale) else Modifier.size(IconButtonDefaults.mediumContainerSize()))
                .semantics { contentDescription = label; stateDescription = playerStatus(stream) }
                .testTag("streamTransport"),
            enabled = canUsePlayerTransport(stream),
            interactionSource = interactionSource,
        ) {
            Crossfade(wavePlayingPresentation, animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
                label = "playerTransportIcon") { playing ->
                Icon(painterResource(if (playing) R.drawable.ic_media_pause else R.drawable.ic_media_play), null,
                    Modifier.size((if (large) IconButtonDefaults.largeIconSize else IconButtonDefaults.mediumIconSize) * scale))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PlayerIconAction(
    label: String,
    @DrawableRes icon: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    busy: Boolean = false,
    stateDescription: String? = null,
    interactionSource: MutableInteractionSource? = null,
    iconSize: Dp = IconButtonDefaults.smallIconSize,
) {
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(),
        tooltip = { PlainTooltip { Text(label) } }, state = rememberTooltipState(),
    ) {
        IconButton(onClick = onClick, enabled = enabled && !busy,
            modifier = modifier.semantics {
                contentDescription = label
                stateDescription?.let { this.stateDescription = it }
            }, interactionSource = interactionSource) {
            if (busy) LoadingIndicator(Modifier.size(IconButtonDefaults.smallIconSize))
            else Icon(painterResource(icon), null, Modifier.size(iconSize))
        }
    }
}

internal fun playerStatus(stream: StreamingState): String = when {
    stream.error != null -> "재생 오류"
    stream.resolving -> "재생 준비 중"
    stream.buffering -> "버퍼링 중"
    stream.playing -> "재생 중"
    stream.ended -> "재생 종료"
    stream.ready -> "일시정지됨"
    else -> "재생 준비 중"
}

private fun playerPosition(stream: StreamingState): Long =
    if (stream.durationMs > 0L) stream.positionMs.coerceIn(0L, stream.durationMs)
    else stream.positionMs.coerceAtLeast(0L)

internal fun canUsePlayerTransport(stream: StreamingState): Boolean =
    stream.error == null && stream.ready && !stream.resolving

internal fun canPlayPrevious(state: AppUiState, position: Long = playerPosition(state.stream)): Boolean =
    canUsePlayerTransport(state.stream) &&
        ((if (state.queueIndex >= 0) state.queueIndex else state.queueResumeIndex) > 0 || position > 3_000L)

internal fun canPlayNext(state: AppUiState): Boolean =
    canUsePlayerTransport(state.stream) &&
        (if (state.queueIndex >= 0) state.queueIndex + 1 else state.queueResumeIndex) in state.queue.indices

private fun playerSourceKey(stream: StreamingState): String = when {
    stream.source == PlaybackSource.LOCAL_AUDIO -> stream.localAudioPath?.let { "local:${runCatching { File(it).canonicalPath }.getOrDefault(File(it).absolutePath)}" } ?: "local:invalid"
    stream.source == PlaybackSource.BOT -> stream.botFileId?.let { "bot:$it" } ?: "bot:invalid"
    else -> ""
}

internal fun playerWaveSourceIdentity(stream: StreamingState): String =
    "${playerSourceKey(stream)}:service:${stream.serviceGeneration}"

private fun formatTime(ms: Long): String {
    val totalSeconds = (ms.coerceAtLeast(0L) / 1000L).toInt()
    val hours = totalSeconds / 3600
    val minutes = totalSeconds / 60 % 60
    val seconds = totalSeconds % 60
    return if (hours > 0) {
        "%d:%02d:%02d".format(hours, minutes, seconds)
    } else {
        "%d:%02d".format(totalSeconds / 60, seconds)
    }
}

private fun libraryDownloadProgressText(download: io.github.polarfox0317.sikboonge.LibraryDownload): String = when {
    download.stage == "대기 중" -> "저장 대기 중"
    download.bytesPerSecond != null -> io.github.polarfox0317.sikboonge.DownloadProgress.format(
        io.github.polarfox0317.sikboonge.DownloadMetrics(
            progress = download.progress,
            bytesPerSecond = download.bytesPerSecond,
            remainingSeconds = download.remainingSeconds,
        ),
    ).let { metrics -> listOfNotNull(metrics.percent, metrics.details).joinToString(" · ").ifBlank { "저장 중" } }
    download.progress != null -> io.github.polarfox0317.sikboonge.DownloadProgress.format(
        io.github.polarfox0317.sikboonge.DownloadMetrics(progress = download.progress),
    ).percent?.let { "저장 중 · $it" } ?: "저장 중"
    else -> download.stage.ifBlank { "저장 중" }
}
