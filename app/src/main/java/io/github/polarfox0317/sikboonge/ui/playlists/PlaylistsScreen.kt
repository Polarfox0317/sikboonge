package io.github.polarfox0317.sikboonge.ui.playlists

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.background
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items as lazyItems
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.MediumFloatingActionButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.SearchBar
import androidx.compose.material3.SearchBarDefaults
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonSize
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.material3.rememberSearchBarState
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.mapSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import io.github.polarfox0317.sikboonge.AudioResult
import io.github.polarfox0317.sikboonge.PlaybackSource
import io.github.polarfox0317.sikboonge.PlayerArtwork
import io.github.polarfox0317.sikboonge.R
import io.github.polarfox0317.sikboonge.ui.components.EmptyState
import io.github.polarfox0317.sikboonge.ui.components.ScrollJumpBubbles
import io.github.polarfox0317.sikboonge.ui.state.AppActions
import io.github.polarfox0317.sikboonge.ui.state.AppUiState
import io.github.polarfox0317.sikboonge.ui.state.DateRange
import io.github.polarfox0317.sikboonge.ui.state.ListQuery
import io.github.polarfox0317.sikboonge.ui.state.PlaylistDialog
import io.github.polarfox0317.sikboonge.ui.state.PlaylistItemUi
import io.github.polarfox0317.sikboonge.ui.state.PlaylistStartMode
import io.github.polarfox0317.sikboonge.ui.state.SavedPlaylist
import io.github.polarfox0317.sikboonge.ui.state.SortKey
import io.github.polarfox0317.sikboonge.ui.state.filterLibrary
import io.github.polarfox0317.sikboonge.ui.theme.AppDimens
import io.github.polarfox0317.sikboonge.ui.theme.WindowTier
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.distinctUntilChanged

private const val PLAYLIST_ROOT_KEY = "saved-playlist-root"

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun PlaylistsScreen(
    state: AppUiState,
    actions: AppActions,
    tier: WindowTier,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    reselectionToken: Int = 0,
    onScrollJump: (Boolean) -> Unit = {},
    onDetailChromeState: (playlistId: String, titleVisible: Boolean) -> Unit = { _, _ -> },
) {
    val stateHolder = rememberSaveableStateHolder()
    val spatialSpec = MaterialTheme.motionScheme.defaultSpatialSpec<IntOffset>()
    val effectsSpec = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
    AnimatedContent(
        targetState = state.selectedPlaylistId,
        contentKey = { id -> id ?: PLAYLIST_ROOT_KEY },
        transitionSpec = {
            val toDetail = initialState == null && targetState != null
            (fadeIn(effectsSpec) + slideInHorizontally(spatialSpec) { if (toDetail) it / 10 else -it / 10 })
                .togetherWith(fadeOut(effectsSpec) + slideOutHorizontally(spatialSpec) { if (toDetail) -it / 10 else it / 10 })
        },
        modifier = modifier.fillMaxSize(),
        label = "playlistListDetail",
    ) { selectedId ->
        val selectedPlaylist = state.playlists.firstOrNull { it.id == selectedId }
        if (selectedId == null || selectedPlaylist == null) {
            stateHolder.SaveableStateProvider(PLAYLIST_ROOT_KEY) {
                PlaylistGrid(
                    state = state,
                    actions = actions,
                    tier = tier,
                    contentPadding = contentPadding,
                    reselectionToken = reselectionToken,
                    onScrollJump = onScrollJump,
                )
            }
        } else {
            stateHolder.SaveableStateProvider("playlist-detail:$selectedId") {
                PlaylistDetail(
                    playlist = selectedPlaylist,
                    rows = state.playlistItems,
                    state = state,
                    actions = actions,
                    tier = tier,
                    contentPadding = contentPadding,
                    onScrollJump = onScrollJump,
                    onDetailChromeState = onDetailChromeState,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PlaylistGrid(
    state: AppUiState,
    actions: AppActions,
    tier: WindowTier,
    contentPadding: PaddingValues,
    reselectionToken: Int,
    onScrollJump: (Boolean) -> Unit,
) {
    val gridState = rememberLazyGridState()
    val direction = LocalLayoutDirection.current
    val horizontalPadding = AppDimens.contentHorizontalPadding(tier)
    val showCreateFab = !state.selectionMode
    val fabReserve = if (showCreateFab) 16.dp + 80.dp + AppDimens.itemSpacing else AppDimens.itemSpacing
    val gridPadding = PaddingValues(
        start = contentPadding.calculateStartPadding(direction) + horizontalPadding,
        top = contentPadding.calculateTopPadding() + AppDimens.itemSpacing,
        end = contentPadding.calculateEndPadding(direction) + horizontalPadding,
        bottom = contentPadding.calculateBottomPadding() + fabReserve,
    )
    LaunchedEffect(reselectionToken) {
        if (reselectionToken != 0) gridState.animateScrollToItem(0)
    }
    Box(Modifier.fillMaxSize().consumeWindowInsets(contentPadding)) {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(AppDimens.minimumGridColumnWidth(LocalDensity.current.fontScale)),
            state = gridState,
            modifier = Modifier.fillMaxSize().testTag("playlistsGrid"),
            contentPadding = gridPadding,
            horizontalArrangement = Arrangement.spacedBy(AppDimens.itemSpacing),
            verticalArrangement = Arrangement.spacedBy(AppDimens.itemSpacing),
        ) {
            if (state.playlistsLoading && state.playlists.isEmpty()) {
                item(key = "playlists-loading", span = { GridItemSpan(maxLineSpan) }) {
                    Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
            } else if (state.playlists.isEmpty()) {
                item(key = "playlists-empty", span = { GridItemSpan(maxLineSpan) }) {
                    EmptyState(
                        title = "아직 재생목록이 없어요.",
                        body = "봇이나 보관함에서 나만의 재생 순서를 만들어 보세요.",
                        actionLabel = "새 재생목록 만들기",
                        onAction = actions::onRequestCreatePlaylist,
                        modifier = Modifier.testTag("playlistsEmpty").padding(vertical = AppDimens.itemSpacing),
                    )
                }
            }
            gridItems(state.playlists, key = { it.id }) { playlist ->
                PlaylistCard(playlist, actions)
            }
        }
        if (showCreateFab) {
            Box(
                Modifier.align(Alignment.BottomEnd)
                    .padding(end = horizontalPadding, bottom = contentPadding.calculateBottomPadding() + 16.dp)
                    .testTag("createPlaylistFab"),
            ) {
                PlaylistTooltip("새 재생목록") {
                    MediumFloatingActionButton(
                        onClick = actions::onRequestCreatePlaylist,
                    ) {
                        Icon(
                            painterResource(R.drawable.ic_playlist_add),
                            contentDescription = "새 재생목록",
                            modifier = Modifier.size(FloatingActionButtonDefaults.MediumIconSize),
                        )
                    }
                }
            }
        }
        ScrollJumpBubbles(
            state = gridState,
            enabled = !state.selectionMode,
            onJump = onScrollJump,
            modifier = Modifier.align(Alignment.BottomCenter)
                .padding(bottom = contentPadding.calculateBottomPadding() + 16.dp)
                .testTag("playlistScrollJump"),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PlaylistCard(playlist: SavedPlaylist, actions: AppActions) {
    var menuExpanded by remember(playlist.id) { mutableStateOf(false) }
    val firstEntry = playlist.entries.firstOrNull()
    val counts = playlist.entries.groupingBy { it.media.sourceKind }.eachCount()
    val countLine = buildList {
        add("${playlist.entries.size}개 항목")
        val library = counts[PlaybackSource.LOCAL_AUDIO] ?: 0
        val bot = counts[PlaybackSource.BOT] ?: 0
        if (library > 0) add("보관함 $library")
        if (bot > 0) add("봇 $bot")
    }.joinToString(" · ")
    val resumableCursor = playlist.cursor?.takeIf { !it.completed }
    Card(
        onClick = { actions.onOpenPlaylist(playlist.id) },
        modifier = Modifier.fillMaxWidth().testTag("playlistCard_${playlist.id}"),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        shape = MaterialTheme.shapes.large,
    ) {
        Row(
            Modifier.fillMaxWidth().padding(AppDimens.itemSpacing),
            horizontalArrangement = Arrangement.spacedBy(AppDimens.itemSpacing),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PlayerArtwork(
                firstEntry?.artworkPath,
                "",
                Modifier.size(64.dp).clip(MaterialTheme.shapes.medium),
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(playlist.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(countLine, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                resumableCursor?.let { cursor ->
                    val index = playlist.entries.indexOfFirst { it.id == cursor.entryId }
                    if (index >= 0) {
                        Text(
                            "마지막 위치 · ${index + 1}번째 항목 ${formatPlaylistTime(cursor.positionMs)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            Box {
                PlaylistTooltip("재생목록 메뉴") {
                    IconButton(onClick = { menuExpanded = true }, modifier = Modifier.testTag("playlistMenu_${playlist.id}")) {
                        Icon(painterResource(R.drawable.ic_more_vert), contentDescription = "재생목록 메뉴")
                    }
                }
                DropdownMenuPopup(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                    DropdownMenuGroup(shapes = MenuDefaults.groupShape(0, 1)) {
                        DropdownMenuItem(
                            onClick = { menuExpanded = false; actions.onRequestRenamePlaylist(playlist.id) },
                            text = { Text("이름 변경") },
                            leadingIcon = { Icon(painterResource(R.drawable.ic_media_edit), contentDescription = null) },
                            shape = MenuDefaults.itemShape(0, 2).shape,
                            modifier = Modifier.testTag("playlistMenuItem_${playlist.id}_0"),
                        )
                        DropdownMenuItem(
                            onClick = { menuExpanded = false; actions.onRequestDeletePlaylist(playlist.id) },
                            text = { Text("재생목록 삭제") },
                            leadingIcon = { Icon(painterResource(R.drawable.ic_media_delete), contentDescription = null) },
                            shape = MenuDefaults.itemShape(1, 2).shape,
                            colors = MenuDefaults.itemColors(
                                textColor = MaterialTheme.colorScheme.error,
                                leadingIconColor = MaterialTheme.colorScheme.error,
                            ),
                            modifier = Modifier.testTag("playlistMenuItem_${playlist.id}_1"),
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PlaylistDetail(
    playlist: SavedPlaylist,
    rows: List<PlaylistItemUi>,
    state: AppUiState,
    actions: AppActions,
    tier: WindowTier,
    contentPadding: PaddingValues,
    onScrollJump: (Boolean) -> Unit,
    onDetailChromeState: (playlistId: String, titleVisible: Boolean) -> Unit,
) {
    val listState = rememberLazyListState()
    var localRows by remember(playlist.id) { mutableStateOf(rows) }
    var originalBotQuery by rememberSaveable(playlist.id, stateSaver = PlaylistQuerySaver) { mutableStateOf(state.botQuery) }
    val detailSearchState = rememberTextFieldState()
    val detailSearchBarState = rememberSearchBarState()
    var dragStartRows by remember { mutableStateOf<List<PlaylistItemUi>?>(null) }
    var draggedEntryId by remember { mutableStateOf<String?>(null) }
    var draggedTop by remember { mutableFloatStateOf(0f) }
    var activeDragInteraction by remember { mutableStateOf<DragInteraction.Start?>(null) }
    var activeDragSource by remember { mutableStateOf<MutableInteractionSource?>(null) }
    val latestLocalRows by rememberUpdatedState(localRows)
    val latestActions by rememberUpdatedState(actions)
    val latestPlaylist by rememberUpdatedState(playlist)
    val latestDraggedId by rememberUpdatedState(draggedEntryId)
    val latestChromeCallback by rememberUpdatedState(onDetailChromeState)
    val density = LocalDensity.current
    val effectsSpec = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
    val spatialSpec = MaterialTheme.motionScheme.defaultSpatialSpec<IntOffset>()
    val currentEntryId = remember(playlist.id, state.queue, state.queueIndex, state.stream.playing) {
        if (!state.stream.playing) null else state.queue.getOrNull(state.queueIndex)
            ?.takeIf { it.originPlaylistId == playlist.id }
            ?.originEntryId
    }
    LaunchedEffect(playlist.id, listState) {
        snapshotFlow {
            val visible = listState.layoutInfo.visibleItemsInfo
            visible.isEmpty() || visible.any { it.key == "playlist-title-meta" }
        }.distinctUntilChanged().collect { titleVisible ->
            latestChromeCallback(playlist.id, titleVisible)
        }
    }
    val rowIds = rows.map { it.entry.id }
    val query = detailSearchState.text.toString()
    val displayedRows = if (state.playlistReordering) localRows else localRows.filter { it.title.contains(query, ignoreCase = true) }
    LaunchedEffect(playlist.id, rowIds, rows) {
        if (draggedEntryId == null) localRows = rows
    }
    LaunchedEffect(draggedEntryId) {
        if (draggedEntryId == null) return@LaunchedEffect
        val edgeSize = with(density) { 64.dp.toPx() }
        val maxScrollStep = with(density) { 12.dp.toPx() }
        while (latestDraggedId != null) {
            androidx.compose.runtime.withFrameNanos { }
            val info = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == latestDraggedId } ?: continue
            val layout = listState.layoutInfo
            val center = draggedTop + info.size / 2f
            val start = layout.viewportStartOffset.toFloat()
            val end = layout.viewportEndOffset.toFloat()
            val speed = when {
                center < start + edgeSize -> -maxScrollStep * ((start + edgeSize - center) / edgeSize).coerceIn(0f, 1f)
                center > end - edgeSize -> maxScrollStep * ((center - end + edgeSize) / edgeSize).coerceIn(0f, 1f)
                else -> 0f
            }
            if (speed != 0f) listState.scrollBy(speed)
        }
    }
    val horizontalPadding = AppDimens.contentHorizontalPadding(tier)
    val fontScale = LocalDensity.current.fontScale
    BoxWithConstraints(
        Modifier.fillMaxSize().consumeWindowInsets(contentPadding),
        contentAlignment = Alignment.TopCenter,
    ) {
        val compactWindow = maxHeight < 520.dp
        val compactHeader = state.selectionMode || state.playlistReordering
        val showPlayFab = !state.selectionMode && !state.playlistReordering
        val fabReserve = if (showPlayFab) 16.dp + 80.dp + AppDimens.itemSpacing else AppDimens.itemSpacing
        val coverWidth = (maxWidth - horizontalPadding * 2).coerceAtLeast(0.dp)
        val coverSize = if (compactWindow || compactHeader) {
            minOf(coverWidth * 0.72f, 144.dp)
        } else {
            minOf(coverWidth * 0.72f, 280.dp)
        }
        LazyColumn(
            state = listState,
            modifier = Modifier.widthIn(max = AppDimens.maxFormWidth).fillMaxSize()
                .padding(top = contentPadding.calculateTopPadding())
                .clipToBounds()
                .testTag("playlistDetail"),
            contentPadding = PaddingValues(
                start = horizontalPadding,
                top = AppDimens.itemSpacing,
                end = horizontalPadding,
                bottom = contentPadding.calculateBottomPadding() + fabReserve,
            ),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            item(key = "playlist-cover") {
                val firstEntryId = playlist.entries.firstOrNull()?.id
                val cover = rows.firstOrNull { it.entry.id == firstEntryId }?.artworkPath
                    ?: playlist.entries.firstOrNull()?.artworkPath
                Column(
                    Modifier.fillMaxWidth()
                        .graphicsLayer {
                            val coverItem = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == "playlist-cover" }
                            val collapseProgress = coverItem?.let { item ->
                                ((-item.offset).toFloat() / item.size.coerceAtLeast(1))
                                    .coerceIn(0f, 1f)
                            } ?: 0f
                            val minimumCoverScale = 0.4f
                            val coverScale = maxOf(minimumCoverScale, 1f - collapseProgress)
                            scaleX = coverScale
                            scaleY = coverScale
                            alpha = if (collapseProgress <= 1f - minimumCoverScale) 1f else {
                                ((1f - collapseProgress) / minimumCoverScale).coerceIn(0f, 1f)
                            }
                            transformOrigin = TransformOrigin(0.5f, 1f)
                        }
                        .padding(bottom = AppDimens.listItemSpacing),
                    verticalArrangement = Arrangement.spacedBy(AppDimens.listItemSpacing),
                ) {
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        PlaylistCover(cover, coverSize, Modifier.testTag("playlistCover"))
                    }
                }
            }
            item(key = "playlist-title-meta") {
                Column(
                    Modifier.fillMaxWidth().padding(bottom = AppDimens.listItemSpacing),
                    verticalArrangement = Arrangement.spacedBy(AppDimens.listItemSpacing),
                ) {
                    Text(
                        playlist.name,
                        modifier = Modifier.fillMaxWidth().testTag("playlistDetailName"),
                        style = if (compactHeader) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineSmall,
                        maxLines = if (compactHeader) 2 else Int.MAX_VALUE,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        playlistHeaderSummary(playlist),
                        modifier = Modifier.fillMaxWidth().testTag("playlistDetailSummary"),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    playlist.cursor?.takeIf { cursor ->
                        !cursor.completed && playlist.entries.any { it.id == cursor.entryId }
                    }?.let { cursor ->
                        val index = playlist.entries.indexOfFirst { it.id == cursor.entryId }
                        val cursorTitle = rows.firstOrNull { it.entry.id == cursor.entryId }?.title
                            ?: playlist.entries.getOrNull(index)?.title
                        Text(
                            "마지막 위치 · ${index + 1}번째 항목${cursorTitle?.let { " · $it" } ?: ""} · ${formatPlaylistTime(cursor.positionMs)}",
                            modifier = Modifier.fillMaxWidth().testTag("playlistHeaderCursor"),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            stickyHeader(key = "playlist-search-and-actions") {
                Column(
                    Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (!state.playlistReordering) {
                        SearchBar(
                            state = detailSearchBarState,
                            modifier = Modifier.fillMaxWidth().testTag("playlistTitleSearch"),
                            colors = SearchBarDefaults.colors(
                                containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.24f),
                            ),
                            inputField = {
                                SearchBarDefaults.InputField(
                                    textFieldState = detailSearchState,
                                    searchBarState = detailSearchBarState,
                                    onSearch = {},
                                    placeholder = { Text("재생목록에서 찾기") },
                                    leadingIcon = { Icon(painterResource(R.drawable.ic_search), contentDescription = null) },
                                    trailingIcon = if (query.isNotEmpty()) ({
                                        IconButton(onClick = { detailSearchState.setTextAndPlaceCursorAtEnd("") }) {
                                            Icon(painterResource(R.drawable.ic_close), contentDescription = "검색어 지우기")
                                        }
                                    }) else null,
                                )
                            },
                        )
                    }
                    if (!state.selectionMode && !state.playlistReordering) {
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = AppDimens.listItemSpacing),
                            horizontalArrangement = Arrangement.spacedBy(AppDimens.listItemSpacing),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            AssistChip(
                                onClick = { originalBotQuery = state.botQuery; actions.onRequestPlaylistItemPicker() },
                                label = { Text("추가") },
                                leadingIcon = { Icon(painterResource(R.drawable.ic_playlist_add), contentDescription = null) },
                                shape = CircleShape,
                                modifier = Modifier.testTag("playlistAddChip"),
                            )
                            AssistChip(
                                onClick = actions::onTogglePlaylistReordering,
                                label = { Text("수정") },
                                leadingIcon = { Icon(painterResource(R.drawable.ic_media_edit), contentDescription = null) },
                                shape = CircleShape,
                                modifier = Modifier.testTag("playlistEditChip"),
                            )
                        }
                    }
                }
            }
            if (displayedRows.isEmpty() && playlist.entries.isEmpty()) {
                item(key = "playlist-detail-empty") {
                    EmptyState("아직 항목이 없어요.", "항목 추가에서 보관함과 봇을 함께 선택할 수 있어요.")
                }
            } else if (displayedRows.isEmpty() && query.isNotBlank() && !state.playlistReordering) {
                item(key = "playlist-search-empty") {
                    Text("검색 결과가 없어요.", style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = AppDimens.itemSpacing))
                }
            } else if (displayedRows.isEmpty()) {
                item(key = "playlist-detail-loading") {
                    Row(Modifier.fillMaxWidth().padding(vertical = 20.dp), horizontalArrangement = Arrangement.spacedBy(AppDimens.itemSpacing),
                        verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(20.dp))
                        Text("재생목록 항목을 확인하고 있어요.", style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            itemsIndexed(displayedRows, key = { _, row -> row.entry.id }) { _, row ->
                val currentIndex = latestLocalRows.indexOfFirst { it.entry.id == row.entry.id }
                if (currentIndex < 0) return@itemsIndexed
                val selected = row.entry.id in state.playlistSelectedEntryIds
                val available = row.unavailableReason == null && !row.entry.sourceDeleted
                val isPlaying = currentEntryId == row.entry.id
                val cursor = playlist.cursor?.takeIf { !it.completed && it.entryId == row.entry.id }
                val positionMs = if (isPlaying) state.stream.positionMs else cursor?.positionMs
                val infoParts = buildList {
                    add(if (row.entry.media.sourceKind == PlaybackSource.LOCAL_AUDIO) "보관함" else "봇")
                    row.durationMs?.takeIf { it > 0L }?.let { add(formatPlaylistTime(it)) }
                    positionMs?.let { add(formatPlaylistTime(it)) }
                    if (isPlaying) add("재생 중")
                }
                val interactionSource = remember(row.entry.id) { MutableInteractionSource() }
                val rowShapes = ListItemDefaults.shapes(
                    shape = MaterialTheme.shapes.medium,
                    draggedShape = MaterialTheme.shapes.large,
                )
                val rowElevation = ListItemDefaults.elevation(draggedElevation = 8.dp)
                val movementActions = if (state.playlistReordering) buildList {
                    if (currentIndex > 0) add(CustomAccessibilityAction("위로 이동") {
                        moveLocalAndPersist(playlist.id, row.entry.id, currentIndex - 1, latestLocalRows, latestActions) { localRows = it }
                        true
                    })
                    if (currentIndex < localRows.lastIndex) add(CustomAccessibilityAction("아래로 이동") {
                        moveLocalAndPersist(playlist.id, row.entry.id, currentIndex + 1, latestLocalRows, latestActions) { localRows = it }
                        true
                    })
                } else emptyList()
                val trailing: @Composable () -> Unit = {
                    when {
                        state.playlistReordering -> Box(
                            Modifier.size(48.dp)
                                .semantics { customActions = movementActions }
                                .pointerInput(playlist.id, row.entry.id, state.playlistReordering) {
                                    detectDragGestures(
                                        onDragStart = {
                                            val currentRows = latestLocalRows
                                            val from = currentRows.indexOfFirst { it.entry.id == row.entry.id }
                                            val itemInfo = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == row.entry.id }
                                            if (from >= 0 && itemInfo != null) {
                                                dragStartRows = currentRows
                                                draggedEntryId = row.entry.id
                                                draggedTop = itemInfo.offset.toFloat()
                                                activeDragSource = interactionSource
                                                DragInteraction.Start().also { interaction ->
                                                    activeDragInteraction = interaction
                                                    interactionSource.tryEmit(interaction)
                                                }
                                            }
                                        },
                                        onDragEnd = {
                                            val startRows = dragStartRows.orEmpty()
                                            val from = startRows.indexOfFirst { it.entry.id == row.entry.id }
                                            val to = latestLocalRows.indexOfFirst { it.entry.id == row.entry.id }
                                            if (from >= 0 && to >= 0 && from != to) latestActions.onMovePlaylistEntry(latestPlaylist.id, from, to)
                                            activeDragInteraction?.let { activeDragSource?.tryEmit(DragInteraction.Stop(it)) }
                                            activeDragInteraction = null
                                            activeDragSource = null
                                            dragStartRows = null
                                            draggedEntryId = null
                                        },
                                        onDragCancel = {
                                            dragStartRows?.let { localRows = it }
                                            activeDragInteraction?.let { activeDragSource?.tryEmit(DragInteraction.Cancel(it)) }
                                            activeDragInteraction = null
                                            activeDragSource = null
                                            dragStartRows = null
                                            draggedEntryId = null
                                        },
                                        onDrag = { change, delta ->
                                            change.consume()
                                            draggedTop += delta.y
                                            val currentRows = latestLocalRows
                                            val from = currentRows.indexOfFirst { it.entry.id == row.entry.id }
                                            if (from >= 0) {
                                                val itemHeight = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == row.entry.id }?.size ?: 64
                                                val center = draggedTop + itemHeight / 2f
                                                val target = listState.layoutInfo.visibleItemsInfo.firstOrNull { visible ->
                                                    visible.key != row.entry.id && visible.index in 1..currentRows.size &&
                                                        center in visible.offset.toFloat()..(visible.offset + visible.size).toFloat()
                                                }?.index?.minus(1)
                                                if (target != null && target in currentRows.indices && target != from) {
                                                    localRows = movePlaylistRow(currentRows, from, target)
                                                }
                                            }
                                        },
                                    )
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(painterResource(R.drawable.ic_drag_handle), contentDescription = "순서 바꾸기",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        state.selectionMode -> Checkbox(checked = selected, onCheckedChange = null)
                        else -> PlaylistEntryMenu(row, playlist.id, actions)
                    }
                }
                val leading: @Composable () -> Unit = {
                    PlayerArtwork(row.artworkPath, "", Modifier.size(48.dp).clip(MaterialTheme.shapes.medium))
                }
                val rowModifier = Modifier.fillMaxWidth().animateItem(
                    fadeInSpec = effectsSpec,
                    placementSpec = spatialSpec,
                    fadeOutSpec = effectsSpec,
                ).zIndex(if (draggedEntryId == row.entry.id) 1f else 0f)
                    .graphicsLayer {
                        val info = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == row.entry.id }
                        translationY = if (draggedEntryId == row.entry.id && info != null) draggedTop - info.offset else 0f
                    }
                    .semantics { customActions = movementActions }
                    .testTag("playlistEntry_${row.entry.id}")
                val clickAction = {
                    when {
                        state.playlistReordering -> Unit
                        state.selectionMode -> actions.onTogglePlaylistSelection(row.entry.id)
                        !available -> actions.onTogglePlaylistSelection(row.entry.id)
                        else -> actions.onPlayPlaylist(playlist.id, row.entry.id)
                    }
                }
                val longClickAction: (() -> Unit)? = if (!state.playlistReordering && !state.selectionMode) {
                    { actions.onTogglePlaylistSelection(row.entry.id) }
                } else null
                val supporting: @Composable () -> Unit = {
                    Text(
                        infoParts.joinToString(" · ") + (row.unavailableReason?.let { " · $it" } ?: ""),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (row.unavailableReason != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                val content: @Composable () -> Unit = {
                    Text(row.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (state.selectionMode) {
                    ListItem(
                        checked = selected,
                        onCheckedChange = { actions.onTogglePlaylistSelection(row.entry.id) },
                        modifier = rowModifier,
                        enabled = !state.playlistReordering,
                        leadingContent = leading,
                        trailingContent = trailing,
                        supportingContent = supporting,
                        shapes = rowShapes,
                        colors = ListItemDefaults.colors(
                            containerColor = if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
                            draggedContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        ),
                        elevation = rowElevation,
                        contentPadding = PaddingValues(horizontal = AppDimens.itemSpacing, vertical = 4.dp),
                        interactionSource = interactionSource,
                        content = content,
                    )
                } else {
                    ListItem(
                        onClick = clickAction,
                        onLongClick = longClickAction,
                        onLongClickLabel = if (longClickAction != null) "선택" else null,
                        modifier = rowModifier.semantics { this.selected = selected },
                        enabled = !state.playlistReordering,
                        leadingContent = leading,
                        trailingContent = trailing,
                        supportingContent = supporting,
                        shapes = rowShapes,
                        colors = ListItemDefaults.colors(
                            containerColor = if (isPlaying) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
                            draggedContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        ),
                        elevation = rowElevation,
                        contentPadding = PaddingValues(horizontal = AppDimens.itemSpacing, vertical = 4.dp),
                        interactionSource = interactionSource,
                        content = content,
                    )
                }
            }
        }
        if (showPlayFab) {
            PlaylistPlayFab(
                playlist = playlist,
                rows = localRows,
                state = state,
                actions = actions,
                modifier = Modifier.align(Alignment.BottomEnd)
                    .padding(end = horizontalPadding, bottom = contentPadding.calculateBottomPadding() + 16.dp)
                    .testTag("playlistPlayFab"),
            )
        }
        ScrollJumpBubbles(
            state = listState,
            enabled = !state.selectionMode && !state.playlistReordering,
            onJump = onScrollJump,
            modifier = Modifier.align(Alignment.BottomCenter)
                .padding(bottom = contentPadding.calculateBottomPadding() + 16.dp)
                .testTag("playlistDetailScrollJump"),
        )
    }
    PlaylistItemPickerSheet(state, actions, originalBotQuery)
}

@Composable
private fun PlaylistCover(artworkPath: String?, size: androidx.compose.ui.unit.Dp, modifier: Modifier = Modifier) {
    if (artworkPath.isNullOrBlank()) {
        Box(
            modifier.size(size).clip(MaterialTheme.shapes.extraSmall)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painterResource(R.drawable.ic_media_audio),
                contentDescription = "재생목록 표지",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(if (size >= 200.dp) 72.dp else 48.dp),
            )
        }
    } else {
        PlayerArtwork(artworkPath, "", modifier.size(size).clip(MaterialTheme.shapes.extraSmall))
    }
}

private fun playlistHeaderSummary(playlist: SavedPlaylist): String {
    val libraryCount = playlist.entries.count { it.media.sourceKind == PlaybackSource.LOCAL_AUDIO }
    val botCount = playlist.entries.count { it.media.sourceKind == PlaybackSource.BOT }
    return buildList {
        add("${playlist.entries.size}개 항목")
        if (libraryCount > 0) add("보관함 $libraryCount")
        if (botCount > 0) add("봇 $botCount")
    }.joinToString(" · ")
}

private data class PlaylistPlayPresentation(
    val label: String,
    val forceRestart: Boolean,
    val enabled: Boolean,
)

private fun playlistPlayPresentation(
    playlist: SavedPlaylist,
    rows: List<PlaylistItemUi>,
    state: AppUiState,
): PlaylistPlayPresentation {
    val cursor = playlist.cursor?.takeIf { value ->
        !value.completed && rows.any { row ->
            row.entry.id == value.entryId && row.unavailableReason == null && !row.entry.sourceDeleted
        }
    }
    val resume = state.playlistStartMode == PlaylistStartMode.ResumeLast && cursor != null
    return PlaylistPlayPresentation(
        label = if (resume) "이어서 재생" else "처음부터 재생",
        forceRestart = !resume,
        enabled = !state.playlistReordering && rows.any { it.unavailableReason == null && !it.entry.sourceDeleted },
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PlaylistPlayFab(
    playlist: SavedPlaylist,
    rows: List<PlaylistItemUi>,
    state: AppUiState,
    actions: AppActions,
    modifier: Modifier = Modifier,
) {
    val presentation = playlistPlayPresentation(playlist, rows, state)
    Box(modifier) {
        PlaylistTooltip(presentation.label) {
            MediumFloatingActionButton(
                onClick = {
                    if (presentation.enabled) actions.onPlayPlaylist(playlist.id, forceRestart = presentation.forceRestart)
                },
                modifier = Modifier.semantics { if (!presentation.enabled) disabled() },
                containerColor = if (presentation.enabled) MaterialTheme.colorScheme.primaryContainer
                    else MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = if (presentation.enabled) MaterialTheme.colorScheme.onPrimaryContainer
                    else MaterialTheme.colorScheme.onSurfaceVariant,
            ) {
                Icon(painterResource(R.drawable.ic_media_play), contentDescription = presentation.label,
                    modifier = Modifier.size(FloatingActionButtonDefaults.MediumIconSize))
            }
        }
    }
}


@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PlaylistEntryMenu(row: PlaylistItemUi, playlistId: String, actions: AppActions) {
    var expanded by remember(row.entry.id) { mutableStateOf(false) }
    Box {
        PlaylistTooltip("항목 메뉴") {
            IconButton(onClick = { expanded = true }, modifier = Modifier.testTag("playlistEntryMenu_${row.entry.id}")) {
                Icon(painterResource(R.drawable.ic_more_vert), contentDescription = "항목 메뉴")
            }
        }
        DropdownMenuPopup(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuGroup(shapes = MenuDefaults.groupShape(0, 1)) {
                DropdownMenuItem(
                    onClick = { expanded = false; actions.onPlayPlaylist(playlistId, row.entry.id, forceRestart = true) },
                    enabled = row.unavailableReason == null && !row.entry.sourceDeleted,
                    text = { Text("처음부터 재생") },
                    leadingIcon = { Icon(painterResource(R.drawable.ic_media_play), contentDescription = null) },
                    shape = MenuDefaults.itemShape(0, 3).shape,
                )
                DropdownMenuItem(
                    onClick = { expanded = false; actions.onAppendPlaylistEntryToQueue(playlistId, row.entry.id) },
                    enabled = row.unavailableReason == null && !row.entry.sourceDeleted,
                    text = { Text("재생 대기열에 추가") },
                    leadingIcon = { Icon(painterResource(R.drawable.ic_playlist_add), contentDescription = null) },
                    shape = MenuDefaults.itemShape(1, 3).shape,
                )
                DropdownMenuItem(
                    onClick = { expanded = false; actions.onTogglePlaylistSelection(row.entry.id) },
                    text = { Text("선택") },
                    leadingIcon = { Icon(painterResource(R.drawable.ic_menu_select), contentDescription = null) },
                    shape = MenuDefaults.itemShape(2, 3).shape,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun PlaylistPickerSheet(state: AppUiState, actions: AppActions) {
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    ModalBottomSheet(
        onDismissRequest = actions::onDismissPlaylistPicker,
        sheetState = sheetState,
        modifier = Modifier.testTag("playlistChooser"),
    ) {
        Column(
            Modifier.fillMaxWidth().fillMaxHeight(0.92f).padding(horizontal = AppDimens.compactHorizontalPadding),
            verticalArrangement = Arrangement.spacedBy(AppDimens.itemSpacing),
        ) {
            SheetHeading("재생목록에 추가", "추가할 목록을 선택해 주세요.", actions::onDismissPlaylistPicker)
            if (state.playlistsLoading && state.playlists.isEmpty()) {
                Box(Modifier.weight(1f, fill = false).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            } else if (state.playlists.isEmpty()) {
                EmptyState("저장된 재생목록이 없어요.", "새 재생목록을 만들어 항목을 저장할 수 있어요.", modifier = Modifier.weight(1f, fill = false))
            } else {
                LazyColumn(
                    Modifier.weight(1f, fill = false).fillMaxWidth().testTag("playlistChooserList"),
                    verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
                ) {
                    lazyItems(state.playlists, key = { it.id }) { playlist ->
                        SegmentedListItem(
                            selected = false,
                            onClick = { actions.onChoosePlaylist(playlist.id) },
                            shapes = ListItemDefaults.segmentedShapes(index = state.playlists.indexOf(playlist), count = state.playlists.size),
                            modifier = Modifier.fillMaxWidth().testTag("choosePlaylist_${playlist.id}"),
                            leadingContent = { Icon(painterResource(R.drawable.ic_saved_playlists), contentDescription = null) },
                            trailingContent = { Icon(painterResource(R.drawable.ic_playlist_add), contentDescription = "추가") },
                            supportingContent = { Text("${playlist.entries.size}개 항목") },
                            colors = ListItemDefaults.segmentedColors(),
                        ) { Text(playlist.name, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    }
                }
            }
            TextButton(onClick = actions::onRequestCreatePlaylist, modifier = Modifier.fillMaxWidth().testTag("createPlaylistFromPicker")) {
                Icon(painterResource(R.drawable.ic_playlist_add), contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("새 재생목록")
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun PlaylistItemPickerSheet(state: AppUiState, actions: AppActions, originalBotQuery: ListQuery) {
    val playlistId = state.selectedPlaylistId ?: return
    var source by rememberSaveable(playlistId) { mutableStateOf(PlaylistSource.Library) }
    var query by rememberSaveable(playlistId) { mutableStateOf("") }
    var libraryIds by rememberSaveable(playlistId) { mutableStateOf(emptyList<String>()) }
    var botIds by rememberSaveable(playlistId) { mutableStateOf(emptyList<Long>()) }
    var changedBotQuery by remember { mutableStateOf(false) }
    val latestActions by rememberUpdatedState(actions)
    val latestOriginalQuery by rememberUpdatedState(originalBotQuery)
    val latestChangedBotQuery by rememberUpdatedState(changedBotQuery)
    LaunchedEffect(query, source) {
        if (source == PlaylistSource.Bot) {
            changedBotQuery = true
            actions.onBotQueryChanged(ListQuery(text = query))
        }
    }
    DisposableEffect(playlistId) {
        onDispose {
            if (latestChangedBotQuery) latestActions.onBotQueryChanged(latestOriginalQuery)
        }
    }
    LaunchedEffect(state.playlistItemPickerVisible) {
        if (!state.playlistItemPickerVisible) {
            if (changedBotQuery) actions.onBotQueryChanged(originalBotQuery)
            changedBotQuery = false
            libraryIds = emptyList()
            botIds = emptyList()
            source = PlaylistSource.Library
            query = ""
        }
    }
    if (!state.playlistItemPickerVisible) return
    val textFieldState = rememberTextFieldState(initialText = query)
    val searchBarState = rememberSearchBarState()
    LaunchedEffect(query) {
        if (textFieldState.text.toString() != query) textFieldState.setTextAndPlaceCursorAtEnd(query)
    }
    LaunchedEffect(textFieldState) {
        snapshotFlow { textFieldState.text.toString() }.collect { text -> if (text != query) query = text }
    }
    val visibleLibrary = filterLibrary(state.history, ListQuery(text = query))
    val visibleBot = state.visibleBotVideos
    val selectedCount = libraryIds.size + botIds.size
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    ModalBottomSheet(
        onDismissRequest = actions::onDismissPlaylistItemPicker,
        sheetState = sheetState,
        modifier = Modifier.testTag("playlistItemPicker"),
    ) {
        Column(
            Modifier.fillMaxWidth().fillMaxHeight(0.92f).padding(horizontal = AppDimens.compactHorizontalPadding),
            verticalArrangement = Arrangement.spacedBy(AppDimens.itemSpacing),
        ) {
            SheetHeading("항목 추가", null, actions::onDismissPlaylistItemPicker)
            Row(
                Modifier.fillMaxWidth().selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
            ) {
                listOf(PlaylistSource.Library to "보관함", PlaylistSource.Bot to "봇").forEachIndexed { index, (target, label) ->
                    ToggleButton(
                        checked = source == target,
                        onCheckedChange = { source = target },
                        modifier = Modifier.weight(1f).semantics { role = Role.RadioButton }
                            .testTag("playlistSource_${target.name}"),
                        buttonSize = ToggleButtonSize.Medium,
                        shapes = if (index == 0) ButtonGroupDefaults.connectedLeadingButtonShapes()
                        else ButtonGroupDefaults.connectedTrailingButtonShapes(),
                        icon = { if (source == target) Icon(painterResource(R.drawable.ic_check), contentDescription = null) },
                    ) { Text(label, maxLines = 1) }
                }
            }
            SearchBar(
                state = searchBarState,
                modifier = Modifier.fillMaxWidth().testTag("playlistItemSearch"),
                inputField = {
                    SearchBarDefaults.InputField(
                        textFieldState = textFieldState,
                        searchBarState = searchBarState,
                        onSearch = { query = it },
                        placeholder = { Text("검색") },
                        leadingIcon = { Icon(painterResource(R.drawable.ic_search), contentDescription = null) },
                        trailingIcon = if (query.isNotEmpty()) ({
                            IconButton(onClick = { textFieldState.setTextAndPlaceCursorAtEnd(""); query = "" }) {
                                Icon(painterResource(R.drawable.ic_close), contentDescription = "검색어 지우기")
                            }
                        }) else null,
                    )
                },
            )
            LazyColumn(
                Modifier.weight(1f).fillMaxWidth().testTag("playlistItemPickerList"),
                verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
            ) {
                when (source) {
                    PlaylistSource.Library -> itemsIndexed(visibleLibrary, key = { _, audio -> "library:${audio.libraryId}" }) { index, audio ->
                        val checked = audio.libraryId in libraryIds
                        val durationMs = state.playlistItems.firstOrNull {
                            it.entry.media.sourceKind == PlaybackSource.LOCAL_AUDIO && it.entry.media.libraryId == audio.libraryId
                        }?.durationMs
                        val supporting = durationMs?.let { "보관함 · ${formatPlaylistTime(it)}" } ?: "보관함"
                        SegmentedListItem(
                            checked = checked,
                            onCheckedChange = { isChecked -> libraryIds = libraryIds.toggle(audio.libraryId, isChecked) },
                            shapes = ListItemDefaults.segmentedShapes(index = index, count = visibleLibrary.size),
                            leadingContent = {
                                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Checkbox(checked = checked, onCheckedChange = null)
                                    PlayerArtwork(audio.artworkPath, "", Modifier.size(40.dp).clip(MaterialTheme.shapes.small))
                                }
                            },
                            modifier = Modifier.fillMaxWidth().testTag("playlistPickerLibrary_${audio.libraryId}"),
                            supportingContent = { Text(supporting) },
                            colors = ListItemDefaults.segmentedColors(),
                        ) {
                            Text(audio.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    PlaylistSource.Bot -> itemsIndexed(visibleBot, key = { _, video -> "bot:${video.chatId}:${video.messageId}" }) { index, video ->
                        val checked = video.messageId in botIds
                        val durationMs = state.playlistItems.firstOrNull {
                            it.entry.media.sourceKind == PlaybackSource.BOT &&
                                it.entry.media.botChatId == video.chatId && it.entry.media.botMessageId == video.messageId
                        }?.durationMs
                        val supporting = durationMs?.let { "봇 · ${formatPlaylistTime(it)}" } ?: "봇"
                        SegmentedListItem(
                            checked = checked,
                            onCheckedChange = { isChecked -> botIds = botIds.toggle(video.messageId, isChecked) },
                            shapes = ListItemDefaults.segmentedShapes(index = index, count = visibleBot.size),
                            leadingContent = {
                                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Checkbox(checked = checked, onCheckedChange = null)
                                    PlayerArtwork(video.thumbnailPath, video.thumbnailBase64, Modifier.size(40.dp).clip(MaterialTheme.shapes.small))
                                }
                            },
                            modifier = Modifier.fillMaxWidth().testTag("playlistPickerBot_${video.messageId}"),
                            supportingContent = { Text(supporting) },
                            colors = ListItemDefaults.segmentedColors(),
                        ) {
                            Text(video.displayName, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                if (source == PlaylistSource.Bot && state.bot.catalogHasMore) {
                    item(key = "playlist-picker-bot-load-more") {
                        TextButton(onClick = actions::onLoadMoreBotVideos, enabled = !state.bot.catalogLoading,
                            modifier = Modifier.fillMaxWidth().testTag("playlistPickerBotLoadMore")) {
                            if (state.bot.catalogLoading) CircularProgressIndicator(Modifier.size(20.dp)) else Text("이전 영상 더 불러오기")
                        }
                    }
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(AppDimens.itemSpacing),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("${selectedCount}개 선택", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                TextButton(onClick = actions::onDismissPlaylistItemPicker) { Text("취소") }
                Button(
                    onClick = { actions.onAddPlaylistItems(playlistId, libraryIds.toSet(), botIds.toSet()); actions.onDismissPlaylistItemPicker() },
                    enabled = selectedCount > 0,
                    modifier = Modifier.testTag("confirmPlaylistItems"),
                ) { Text("추가 ($selectedCount)") }
            }
        }
    }
}

@Composable
internal fun PlaylistDialogs(state: AppUiState, actions: AppActions) {
    when (val dialog = state.playlistDialog) {
        null -> Unit
        PlaylistDialog.Create -> PlaylistNameDialog(
            key = "create",
            title = "새 재생목록",
            confirmLabel = "만들기",
            initialName = "",
            saving = state.playlistSaving,
            onConfirm = actions::onCreatePlaylist,
            onDismiss = actions::onDismissPlaylistDialog,
        )
        is PlaylistDialog.Rename -> state.playlists.firstOrNull { it.id == dialog.playlistId }?.let { playlist ->
            PlaylistNameDialog(
                key = "rename:${playlist.id}",
                title = "이름 변경",
                confirmLabel = "저장",
                initialName = playlist.name,
                saving = state.playlistSaving,
                onConfirm = { actions.onRenamePlaylist(playlist.id, it) },
                onDismiss = actions::onDismissPlaylistDialog,
            )
        }
        is PlaylistDialog.Delete -> state.playlists.firstOrNull { it.id == dialog.playlistId }?.let { playlist ->
            AlertDialog(
                onDismissRequest = actions::onDismissPlaylistDialog,
                title = { Text("재생목록을 삭제할까요?") },
                text = { Text("${playlist.name} 목록과 저장된 항목 구성이 삭제돼요. 원본 오디오와 봇 영상은 삭제되지 않아요.") },
                confirmButton = {
                    TextButton(
                        onClick = { actions.onDeletePlaylist(playlist.id) },
                        enabled = !state.playlistSaving,
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    ) { Text("삭제") }
                },
                dismissButton = { TextButton(onClick = actions::onDismissPlaylistDialog) { Text("취소") } },
            )
        }
    }
}

@Composable
private fun PlaylistNameDialog(
    key: String,
    title: String,
    confirmLabel: String,
    initialName: String,
    saving: Boolean,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var value by rememberSaveable(key, initialName) { mutableStateOf(initialName) }
    val trimmed = value.trim()
    val codePoints = trimmed.codePointCount(0, trimmed.length)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            androidx.compose.material3.OutlinedTextField(
                value = value,
                onValueChange = { value = it },
                label = { Text("이름") },
                singleLine = true,
                supportingText = { Text("120자까지 입력할 수 있어요.") },
                modifier = Modifier.fillMaxWidth().testTag("playlistNameField"),
            )
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(trimmed) }, enabled = !saving && codePoints in 1..120) {
                Text(confirmLabel)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("취소") } },
    )
}

@Composable
private fun SheetHeading(title: String, subtitle: String?, onClose: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge)
            subtitle?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        IconButton(onClick = onClose, modifier = Modifier.testTag("playlistSheetClose")) {
            Icon(painterResource(R.drawable.ic_close), contentDescription = "닫기")
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PlaylistTooltip(label: String, content: @Composable () -> Unit) {
    TooltipBox(positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
        tooltip = { PlainTooltip { Text(label) } }, state = rememberTooltipState(), content = content)
}

private enum class PlaylistSource { Library, Bot }

private fun <T> List<T>.toggle(value: T, checked: Boolean): List<T> =
    if (checked) if (value in this) this else this + value else this - value

private fun movePlaylistRow(rows: List<PlaylistItemUi>, from: Int, to: Int): List<PlaylistItemUi> {
    if (from !in rows.indices || to !in rows.indices || from == to) return rows
    return rows.toMutableList().apply { add(to, removeAt(from)) }
}

private fun moveLocalAndPersist(
    playlistId: String,
    entryId: String,
    target: Int,
    rows: List<PlaylistItemUi>,
    actions: AppActions,
    onLocalRows: (List<PlaylistItemUi>) -> Unit,
) {
    val from = rows.indexOfFirst { it.entry.id == entryId }
    if (from < 0 || target !in rows.indices || from == target) return
    onLocalRows(movePlaylistRow(rows, from, target))
    actions.onMovePlaylistEntry(playlistId, from, target)
}

private val PlaylistQuerySaver: Saver<ListQuery, Any> = mapSaver(
    save = { query ->
        mapOf(
            "text" to query.text,
            "sortKey" to query.sortKey.name,
            "ascending" to query.ascending,
            "range" to query.range.name,
            "tags" to query.tags.toList(),
        )
    },
    restore = { saved ->
        ListQuery(
            text = saved["text"] as? String ?: "",
            sortKey = SortKey.valueOf(saved["sortKey"] as? String ?: SortKey.Date.name),
            ascending = saved["ascending"] as? Boolean ?: false,
            range = DateRange.valueOf(saved["range"] as? String ?: DateRange.All.name),
            tags = (saved["tags"] as? List<*>)?.mapNotNull { it as? String }?.toSet().orEmpty(),
        )
    },
)

private fun formatPlaylistTime(positionMs: Long): String {
    val totalSeconds = positionMs.coerceAtLeast(0L) / 1_000L
    val seconds = totalSeconds % 60L
    val totalMinutes = totalSeconds / 60L
    val minutes = totalMinutes % 60L
    val hours = totalMinutes / 60L
    return if (hours > 0L) "%d:%02d:%02d".format(hours, minutes, seconds)
    else "%d:%02d".format(totalMinutes, seconds)
}
