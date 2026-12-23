package io.github.polarfox0317.sikboonge

import android.graphics.Bitmap
import android.media.MediaDataSource
import android.media.MediaMetadataRetriever
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile

/** Only expose verified bytes. A sparse TDLib file's length is not proof that a range exists. */
internal data class FrameWindow(val size: Long, val prefix: Long, val tail: Long) {
    fun readable(position: Long, requested: Int): Int {
        if (position < 0 || position >= size) return -1
        val end = if (position >= tail) size else prefix
        return minOf(end - position, requested.toLong()).takeIf { it > 0 }?.toInt() ?: -1
    }
}

/** One lease, one file. Keep the header and trailing MP4 index across seeks. */
internal class FrameRanges {
    private var current = FrameWindow(0, 0, 0)
    private var path = ""
    private var attempted = 0

    fun observe(source: String, size: Long, offset: Long, length: Long, complete: Boolean) {
        if (source.isBlank() || size <= 0) return
        if (source != path || size != current.size) {
            path = source
            current = FrameWindow(size, 0, size)
            attempted = 0
        }
        if (complete) {
            current = FrameWindow(size, size, 0)
            return
        }
        if (offset !in 0 until size || length <= 0) return
        val end = offset + minOf(length, size - offset)
        val prefix = if (offset <= current.prefix) maxOf(current.prefix, end) else current.prefix
        val tail = if (end >= current.tail) minOf(current.tail, offset) else current.tail
        current = if (prefix >= tail) FrameWindow(size, size, 0) else FrameWindow(size, prefix, tail)
    }

    fun next(): Pair<String, FrameWindow>? {
        val tier = when {
            current.prefix <= 0 -> 0
            current.prefix == current.size -> 4
            current.prefix < 512 * 1024 -> 0
            current.tail < current.size -> 3
            current.prefix >= 2 * 1024 * 1024 -> 2
            else -> 1
        }
        if (tier <= attempted) return null
        attempted = tier
        return path to current
    }
}

internal fun BotVideo.needsFramePreview(): Boolean =
    thumbnailFileId == 0 && thumbnailRemoteFileId.isBlank() && thumbnailBase64.isBlank()

internal object BotFramePreview {
    private class LocalSource(file: File, private val window: FrameWindow) : MediaDataSource() {
        private val input = RandomAccessFile(file, "r")
        private var remaining = 8 * 1024 * 1024
        override fun getSize() = window.size
        @Synchronized override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
            if (size == 0) return 0
            val count = window.readable(position, minOf(size, remaining))
            if (count <= 0) return -1
            input.seek(position)
            return input.read(buffer, offset, count).also { if (it > 0) remaining -= it }
        }
        override fun close() = input.close()
    }

    fun jpeg(root: File, source: String, window: FrameWindow): ByteArray? = runCatching {
        val file = File(source).canonicalFile
        if (!file.path.startsWith(root.canonicalPath + File.separator) ||
            !file.isFile || file.length() < window.prefix) return null
        LocalSource(file, window).use { data ->
            val reader = MediaMetadataRetriever()
            try {
                reader.setDataSource(data)
                val frame = reader.getScaledFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 320, 320)
                    ?: return null
                try {
                    val output = ByteArrayOutputStream()
                    if (!frame.compress(Bitmap.CompressFormat.JPEG, 82, output)) return null
                    output.toByteArray()
                } finally { frame.recycle() }
            } finally { reader.release() }
        }
    }.getOrNull()
}
