package io.github.polarfox0317.sikboonge

import org.junit.Assert.*
import org.junit.Test

class BotFramePreviewTest {
    @Test fun refusesSparseHolesAndClipsReads() {
        val window = FrameWindow(1000, 200, 800)
        assertEquals(10, window.readable(190, 500))
        assertEquals(-1, window.readable(200, 1))
        assertEquals(-1, window.readable(799, 80))
        assertEquals(200, window.readable(800, 300))
        assertEquals(-1, window.readable(1000, 1))
        assertEquals(-1, window.readable(-1, 1))
    }

    @Test fun probesOnlyAfterProgressAndRetainsIndexAfterSeek() {
        val ranges = FrameRanges()
        val size = 8_000_000L
        ranges.observe("a", size, 0, 100, false)
        assertNull(ranges.next())
        ranges.observe("a", size, 0, 600_000, false)
        assertEquals(600_000L, ranges.next()!!.second.prefix)
        assertNull(ranges.next())
        ranges.observe("a", size, 7_000_000, 1_000_000, false)
        assertEquals(FrameWindow(size, 600_000, 7_000_000), ranges.next()!!.second)
        ranges.observe("a", size, 600_000, 100_000, false)
        assertNull(ranges.next())
        ranges.observe("a", size, 0, 0, true)
        assertEquals(FrameWindow(size, size, 0), ranges.next()!!.second)
        assertNull(ranges.next())
    }

    @Test fun pathChangeDoesNotReuseEarlierBytes() {
        val ranges = FrameRanges()
        ranges.observe("a", 900000, 0, 600000, false)
        ranges.observe("b", 900000, 600000, 300000, false)
        assertNull(ranges.next())
        ranges.observe("b", 900000, 0, 600000, false)
        assertEquals(900000L, ranges.next()!!.second.prefix)
    }

    @Test fun telegramArtworkWinsAndLocalPreviewSurvivesMetadataRefresh() {
        val row = BotVideo(1, 2, 3, "test", 4, 5, 6, remoteFileId = "video")
        assertTrue(row.needsFramePreview())
        assertFalse(row.copy(thumbnailFileId = 7).needsFramePreview())
        assertFalse(row.copy(thumbnailRemoteFileId = "thumb").needsFramePreview())
        assertFalse(row.copy(thumbnailBase64 = "mini").needsFramePreview())
        val cached = row.copy(thumbnailPath = "local.jpg")
        assertEquals("local.jpg", row.mergeThumbnailMetadata(cached).thumbnailPath)
        assertNull(row.copy(thumbnailRemoteFileId = "thumb").mergeThumbnailMetadata(cached).thumbnailPath)
        assertNull(row.copy(remoteFileId = "other").mergeThumbnailMetadata(cached).thumbnailPath)
    }
}
