package io.github.polarfox0317.sikboonge

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BotCatalogStoreTest {
    @Test
    fun importsAllLegacyRowsIdempotentlyAndScopesCollidingMessageKeys() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val suffix = UUID.randomUUID().toString()
        val database = "bot_catalog_test_$suffix.db"
        val store = BotPrivateStore(
            context,
            preferencesName = "bot_catalog_prefs_$suffix",
            keyAlias = "io.github.polarfox0317.sikboonge.bot.catalog.test.$suffix",
            catalogDatabaseName = database,
        )
        val scope = "scope-$suffix"
        val otherScope = "other-$suffix"
        val rows = (1L..205L).map { id ->
            BotVideo(17, 7001L, id, "video-$id.mp4", id, 1, id, "remote-$id", thumbnailBase64 = "mini-$id", customTitle = "title-$id", tags = listOf("tag-$id"))
        }
        try {
            store.pairedUserId = 7001L
            store.pairedChatId = 7001L
            store.videos = rows
            val tombstoned = store.removeVideos(7001L, setOf(13L)).single()

            store.catalogPageWithMore(otherScope, 0, 0, allowLegacyImport = false)
            val imported = store.catalogVideos(scope)
            assertEquals(204, imported.size)
            assertNull(store.catalogVideo(scope, 7001L, 13L))
            assertTrue(store.isCatalogDeleted(scope, 7001L, 13L))
            assertEquals(imported, store.catalogVideos(scope))
            assertEquals(rows.filterNot { it.messageId == 13L }, store.videos) // Migration leaves the encrypted legacy snapshot in place.
            assertNotNull(tombstoned)

            val collision = rows[12].copy(name = "other-account.mp4")
            store.upsertCatalogVideo(otherScope, collision)
            store.upsertCatalogVideo(scope, rows.last().copy(messageId = 206L, name = "single-upsert.mp4"))
            assertEquals("video-12.mp4", store.catalogVideo(scope, 7001L, 12L)?.name)
            assertEquals("single-upsert.mp4", store.catalogVideo(scope, 7001L, 206L)?.name)
            assertEquals("other-account.mp4", store.catalogVideo(otherScope, 7001L, 13L)?.name)

            val page = store.catalogPage(scope, 100, 100)
            assertEquals(100, page.size)
            assertFalse(page.any { it.messageId == 13L })
        } finally {
            store.clear()
            store.closeCatalog()
            context.deleteDatabase(database)
        }
    }
}
