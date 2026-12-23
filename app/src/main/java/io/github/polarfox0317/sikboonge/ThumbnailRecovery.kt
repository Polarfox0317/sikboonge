package io.github.polarfox0317.sikboonge

/** Confined to the bot runtime executor. A late callback can only finish its own attempt. */
internal class ThumbnailRecovery(
    private val later: (Long, () -> Unit) -> Unit,
) {
    private val pending = mutableMapOf<Int, Any>()

    fun active(fileId: Int) = fileId in pending

    fun complete(fileId: Int) { pending.remove(fileId) }

    fun clear() { pending.clear() }

    fun pendingIds(): Set<Int> = pending.keys.toSet()

    fun request(fileId: Int, send: (failed: () -> Unit) -> Boolean) {
        if (active(fileId)) return
        fun attempt(index: Int) {
            val ticket = Any()
            pending[fileId] = ticket
            fun failed() {
                if (pending[fileId] !== ticket) return
                val delay = delays.getOrNull(index)
                if (delay == null) {
                    complete(fileId)
                    return
                }
                val waiting = Any()
                pending[fileId] = waiting
                later(delay) { if (pending[fileId] === waiting) attempt(index + 1) }
            }
            if (!send(::failed)) complete(fileId)
            else if (pending[fileId] === ticket) later(30_000L, ::failed)
        }
        attempt(0)
    }

    private val delays = longArrayOf(1_000, 3_000, 10_000)
}

/** Coalesce scroll churn and avoid repeatedly asking for messages with no preview. */
internal class ThumbnailRefreshQueue {
    private val queued = linkedSetOf<Long>()
    private val recent = linkedMapOf<Long, Long>()

    fun offer(id: Long, now: Long) {
        if (recent[id]?.let { now - it < 60_000L } == true) return
        queued.add(id)
        if (queued.size > 50) queued.remove(queued.first())
    }

    fun queried(id: Long, now: Long) {
        queued.remove(id)
        recent.remove(id)
        recent[id] = now
        if (recent.size > 256) recent.remove(recent.keys.first())
    }

    fun take(limit: Int): List<Long> = queued.take(limit).also { queued.removeAll(it.toSet()) }

    fun clear() {
        queued.clear()
        recent.clear()
    }
}
