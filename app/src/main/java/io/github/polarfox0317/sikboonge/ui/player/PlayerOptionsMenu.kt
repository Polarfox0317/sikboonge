package io.github.polarfox0317.sikboonge.ui.player

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import io.github.polarfox0317.sikboonge.AudioResult
import io.github.polarfox0317.sikboonge.BotVideo
import io.github.polarfox0317.sikboonge.PlaybackSource
import io.github.polarfox0317.sikboonge.R
import io.github.polarfox0317.sikboonge.ui.components.ConfirmDeleteDialog
import io.github.polarfox0317.sikboonge.ui.components.MediaMenuItem
import io.github.polarfox0317.sikboonge.ui.components.MediaMoreMenuButton
import io.github.polarfox0317.sikboonge.ui.components.RenameDialog
import io.github.polarfox0317.sikboonge.ui.components.TagEditorDialog
import io.github.polarfox0317.sikboonge.ui.state.AppActions
import io.github.polarfox0317.sikboonge.ui.state.AppUiState
import io.github.polarfox0317.sikboonge.ui.state.QueueItemUi

internal data class PlayerMenuMedia(val audio: AudioResult? = null, val video: BotVideo? = null)

internal fun playerMenuMedia(state: AppUiState, entry: QueueItemUi?, actions: AppActions): PlayerMenuMedia =
    when (entry?.sourceKind ?: state.stream.source) {
        PlaybackSource.BOT -> PlayerMenuMedia(video = entry?.let(actions::playerBotVideo))
        PlaybackSource.LOCAL_AUDIO -> {
            val path = entry?.localAudioPath ?: state.stream.localAudioPath
            val candidates = state.history + listOfNotNull(state.conversion.result)
            val audio = entry?.libraryId?.let { id -> candidates.firstOrNull { it.libraryId == id } }
                ?: path?.let { name -> candidates.firstOrNull { it.path == name } }
            PlayerMenuMedia(audio = audio)
        }
        PlaybackSource.NONE -> PlayerMenuMedia()
    }

@Composable
internal fun PlayerSourceTitle(
    source: PlaybackSource,
    fromPlaylist: Boolean,
    playlistName: String?,
    tags: List<String>,
) {
    val label = when {
        fromPlaylist -> "재생목록에서 재생"
        source == PlaybackSource.BOT -> "봇에서 재생"
        source == PlaybackSource.LOCAL_AUDIO -> "보관함에서 재생"
        else -> "플레이어"
    }
    val detail = if (fromPlaylist) playlistName
        else tags.takeIf(List<String>::isNotEmpty)?.joinToString("  ") { "#$it" }
    Column(Modifier.testTag("streamExpandedHeader"), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            label,
            style = if (detail == null) MaterialTheme.typography.titleMedium else MaterialTheme.typography.labelMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (detail != null) {
            Text(
                detail,
                style = if (fromPlaylist) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodySmall,
                color = if (fromPlaylist) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private enum class PlayerOptionDialog { Rename, Tags, DeleteSource }

@Composable
internal fun PlayerOptionsMenu(
    state: AppUiState,
    actions: AppActions,
    entry: QueueItemUi?,
    media: PlayerMenuMedia,
    savingBotAudio: Boolean,
    canUseVideo: Boolean,
) {
    val audio = media.audio
    val video = media.video
    var dialog by remember(audio?.libraryId, video?.chatId, video?.messageId) {
        mutableStateOf<PlayerOptionDialog?>(null)
    }
    val closeDialog = { dialog = null }
    // Source deletion uses the same visible catalog as the Bot tab's confirmation.
    val canDeleteVideo = video != null && state.bot.videos.any {
        it.chatId == video.chatId && it.messageId == video.messageId
    }
    val items = buildList {
        if (audio != null || video != null) {
            add(MediaMenuItem("재생 대기열에 추가", R.drawable.ic_playlist_add,
                enabled = audio != null || canUseVideo,
                onClick = {
                    if (audio != null) actions.onAddToQueue(audio)
                    else if (canUseVideo) video?.let(actions::onAddBotVideoToQueue)
                }, testTag = "playerAddToQueue"))
            add(MediaMenuItem("재생목록에 추가", R.drawable.ic_playlist_add,
                onClick = {
                    if (audio != null) actions.onRequestAddAudioToPlaylist(listOf(audio))
                    else if (video != null) actions.onRequestAddBotVideosToPlaylist(listOf(video))
                }, testTag = "playerAddToPlaylist"))
            add(MediaMenuItem(if (audio != null) "파일 이름 수정" else "영상 제목 수정",
                R.drawable.ic_media_edit, onClick = { dialog = PlayerOptionDialog.Rename }))
            add(MediaMenuItem("태그 편집", R.drawable.ic_tag, onClick = { dialog = PlayerOptionDialog.Tags }))
        }
        if (video != null) {
            add(MediaMenuItem(if (savingBotAudio) "보관함에 저장 중" else "보관함에 저장",
                R.drawable.ic_media_save, enabled = canUseVideo && !savingBotAudio,
                onClick = { actions.onSaveBotVideo(video, state.saveFormat) }, testTag = "streamSave"))
        }
        if (audio != null) {
            add(MediaMenuItem("공유", R.drawable.ic_media_share, onClick = { actions.onShareAudio(audio) }))
            add(MediaMenuItem(if (state.saving) "파일로 저장 중" else "파일로 저장", R.drawable.ic_media_save,
                enabled = !state.saving, onClick = { actions.onSaveAudioToDevice(audio) }))
        }
        if (entry != null) {
            add(MediaMenuItem("이 재생 대기열에서 삭제", R.drawable.ic_media_delete, destructive = true,
                onClick = { actions.onRemoveQueueEntry(entry.entryId) }, testTag = "playerRemoveQueueEntry"))
        }
        if (audio != null || canDeleteVideo) {
            add(MediaMenuItem(if (audio != null) "보관함에서 삭제" else "봇 목록에서 삭제", R.drawable.ic_media_delete,
                destructive = true, onClick = { dialog = PlayerOptionDialog.DeleteSource }, testTag = "playerDeleteSource"))
        }
    }
    if (items.isNotEmpty()) {
        MediaMoreMenuButton(items, modifier = Modifier.testTag("playerMore"), menuModifier = Modifier.testTag("playerMoreMenu"))
    }
    when (dialog) {
        PlayerOptionDialog.Rename -> {
            if (audio != null) {
                val dot = audio.name.lastIndexOf('.')
                val extension = audio.name.takeIf { dot > 0 && dot < it.lastIndex }?.substring(dot + 1).orEmpty()
                RenameDialog(
                    initial = if (extension.isEmpty()) audio.name else audio.name.substring(0, dot),
                    onConfirm = { closeDialog(); actions.onRenameAudio(audio, it) },
                    onDismiss = closeDialog,
                    bot = false,
                    extension = extension,
                )
            } else if (video != null) {
                RenameDialog(video.displayName, { closeDialog(); actions.onRenameBotVideo(video, it) }, closeDialog)
            }
        }
        PlayerOptionDialog.Tags -> TagEditorDialog(
            initial = audio?.tags ?: video?.tags.orEmpty(),
            suggestions = state.allTagVocabulary,
            onConfirm = {
                closeDialog()
                if (audio != null) actions.onSetAudioTags(audio, it)
                else if (video != null) actions.onSetBotVideoTags(video, it)
            },
            onDismiss = closeDialog,
            testTagPrefix = "player",
        )
        PlayerOptionDialog.DeleteSource -> {
            if (audio != null || canDeleteVideo) {
                ConfirmDeleteDialog(
                    count = 1,
                    onConfirm = {
                        closeDialog()
                        if (audio != null) actions.onConfirmLibraryDelete(listOf(audio))
                        else if (canDeleteVideo) video?.let { actions.onConfirmBotDelete(setOf(it.messageId)) }
                    },
                    onDismiss = closeDialog,
                    bot = audio == null,
                )
            }
        }
        null -> Unit
    }
}
