package io.github.polarfox0317.sikboonge.ui.state

/** Orders saves by user intent, even when IO workers reach their mutex in a different order. */
internal class PlaylistCursorWriteGate {
    private var sequence = 0L
    private val latest = mutableMapOf<String, Long>()

    @Synchronized fun issue(playlistId: String): Long = (++sequence).also { latest[playlistId] = it }
    @Synchronized fun isCurrent(playlistId: String, revision: Long): Boolean = latest[playlistId] == revision

    companion object {
        private val owners = java.util.concurrent.ConcurrentHashMap<String, PlaylistCursorWriteGate>()
        /** Controllers recreated in the same process share ordering; separate app data stays isolated. */
        fun shared(namespace: String): PlaylistCursorWriteGate = owners.getOrPut(namespace) { PlaylistCursorWriteGate() }
    }
}
