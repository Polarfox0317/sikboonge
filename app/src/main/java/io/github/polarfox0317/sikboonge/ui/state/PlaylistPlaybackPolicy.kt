package io.github.polarfox0317.sikboonge.ui.state

/** A selection in the independent queue snapshot, with the seek carried by the start request. */
internal data class PlaylistStartTarget(val index: Int, val positionMs: Long)

internal fun playlistStartTarget(
    playlist: SavedPlaylist,
    queue: List<QueueItemUi>,
    entryId: String?,
    mode: PlaylistStartMode,
    forceRestart: Boolean,
    bookmarkPosition: (String) -> Long?,
): PlaylistStartTarget? {
    if (queue.isEmpty()) return null
    val cursor = playlist.cursor?.takeUnless { it.completed }
    val desired = entryId ?: cursor?.entryId?.takeIf { !forceRestart && mode == PlaylistStartMode.ResumeLast }
    // An explicit row press must not silently play another row when that source is unavailable.
    if (entryId != null && queue.none { it.originEntryId == entryId }) return null
    val originalIndex = playlist.entries.indexOfFirst { it.id == desired }.coerceAtLeast(0)
    val selected = if (desired == null) 0 else queue.indexOfFirst { it.originEntryId == desired }
        .takeIf { it >= 0 } ?: queue.indexOfFirst { row ->
            playlist.entries.indexOfFirst { it.id == row.originEntryId } > originalIndex
        }.takeIf { it >= 0 } ?: 0
    val row = queue[selected]
    val position = when {
        forceRestart -> 0L
        entryId != null -> bookmarkPosition(row.key) ?: 0L
        mode == PlaylistStartMode.ResumeLast && row.originEntryId == cursor?.entryId -> cursor?.positionMs ?: 0L
        else -> 0L
    }
    return PlaylistStartTarget(selected, position.coerceAtLeast(0L))
}
