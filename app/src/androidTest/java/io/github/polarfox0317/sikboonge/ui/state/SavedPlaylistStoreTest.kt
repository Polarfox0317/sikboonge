package io.github.polarfox0317.sikboonge.ui.state

import android.content.Context
import android.content.ContextWrapper
import android.database.DatabaseErrorHandler
import android.database.sqlite.SQLiteDatabase
import android.os.Bundle
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.polarfox0317.sikboonge.PlaybackSource
import java.io.File
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertArrayEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SavedPlaylistStoreTest {
    @Test fun bundleQueueCheckpointPreservesOriginAndMediaIdentity() {
        val item = QueueItemUi(
            key = "local:/audio/a.m4a",
            title = "A",
            sourceKind = PlaybackSource.LOCAL_AUDIO,
            localAudioPath = "/audio/a.m4a",
            libraryId = "library-a",
            botScopeId = "scope-a",
            originPlaylistId = "playlist-a",
            originEntryId = "entry-a",
        )
        val bundle = Bundle()
        saveQueueRows(bundle, listOf(item))
        val restored = readQueueRows(bundle).single()
        assertEquals(item.entryId, restored.entryId)
        assertEquals(item.libraryId, restored.libraryId)
        assertEquals(item.botScopeId, restored.botScopeId)
        assertEquals(item.originPlaylistId, restored.originPlaylistId)
        assertEquals(item.originEntryId, restored.originEntryId)
    }

    @Test fun encryptedCrudPreservesDuplicateOccurrencesAndCursorIdentity() = isolatedContext { context ->
        val store = SavedPlaylistStore(context)
        assertEquals(emptyList<SavedPlaylist>(), store.state.value)
        val playlist = store.create("  Road mix  ")
        val first = SavedPlaylistEntry(media = local("stable-a"), title = "private title")
        val duplicate = SavedPlaylistEntry(media = local("stable-a"), title = "private title")
        val third = SavedPlaylistEntry(media = local("stable-b"), title = "third")
        store.addEntries(playlist.id, listOf(first, duplicate, third))
        val storedPlaylistRecord = playlistPayload(context, playlist.id)
        assertTrue(!storedPlaylistRecord.toString(Charsets.ISO_8859_1).contains("private title"))
        val rows = store.state.value.single().entries
        assertEquals(3, rows.size)
        assertNotEquals(rows[0].id, rows[1].id)
        store.updateCursor(playlist.id, PlaylistCursor(rows[1].id, 8_000L, completed = false))
        assertArrayEquals(storedPlaylistRecord, playlistPayload(context, playlist.id))

        store.moveEntry(playlist.id, 2, 0)
        val moved = store.state.value.single()
        assertEquals(listOf(third.id, rows[0].id, rows[1].id), moved.entries.map { it.id })
        assertEquals(rows[1].id, moved.cursor?.entryId)
        assertEquals(8_000L, moved.cursor?.positionMs)

        store.removeEntries(playlist.id, setOf(rows[1].id))
        val afterRemove = store.state.value.single()
        assertEquals(listOf(third.id, rows[0].id), afterRemove.entries.map { it.id })
        assertEquals(third.id, afterRemove.cursor?.entryId)
        assertEquals(0L, afterRemove.cursor?.positionMs)

        store.load()
        assertEquals(afterRemove, store.state.value.single())
        store.rename(playlist.id, "New mix")
        assertEquals("New mix", store.state.value.single().name)
        store.delete(playlist.id)
        assertTrue(store.state.value.isEmpty())
    }

    @Test fun missingItemPolicyKeepsSnapshotOrRemovesAllMatchingRows() = isolatedContext { context ->
        val keepStore = SavedPlaylistStore(context)
        val playlist = keepStore.create("Missing item")
        val ref = local("deleted-library-id")
        val entry = SavedPlaylistEntry(media = ref, title = "Saved snapshot", artworkPath = "/saved/art.jpg")
        keepStore.addEntries(playlist.id, listOf(entry, entry.copy(id = UUID.randomUUID().toString())))
        keepStore.markSourceDeleted(ref, PlaylistMissingItemPolicy.KeepUnavailable)
        assertTrue(keepStore.state.value.single().entries.all { it.sourceDeleted })
        assertEquals("Saved snapshot", keepStore.state.value.single().entries.first().title)
        assertEquals("/saved/art.jpg", keepStore.state.value.single().entries.first().artworkPath)

        val removeStore = SavedPlaylistStore(context)
        removeStore.load()
        removeStore.markSourceDeleted(ref, PlaylistMissingItemPolicy.Remove)
        assertTrue(removeStore.state.value.single().entries.isEmpty())
    }

    private fun local(id: String) = PlaylistMediaRef(PlaybackSource.LOCAL_AUDIO, libraryId = id)

    private fun playlistPayload(context: Context, id: String): ByteArray =
        SQLiteDatabase.openDatabase(context.getDatabasePath("saved_playlists.db").path, null, SQLiteDatabase.OPEN_READONLY).use { database ->
            database.rawQuery("SELECT payload FROM playlists WHERE id = ?", arrayOf(id)).use { cursor ->
                check(cursor.moveToFirst())
                cursor.getBlob(0)
            }
        }

    private inline fun isolatedContext(block: (Context) -> Unit) {
        val base = InstrumentationRegistry.getInstrumentation().targetContext
        val cacheRoot = base.cacheDir.canonicalFile
        val uniqueRoot = File(cacheRoot, "saved-playlist-test-${UUID.randomUUID()}").canonicalFile
        require(uniqueRoot.path.startsWith(cacheRoot.path + File.separator))
        val dbRoot = File(uniqueRoot, "databases").apply { mkdirs() }
        val context = object : ContextWrapper(base) {
            override fun getDatabasePath(name: String): File = File(dbRoot, name)
            override fun openOrCreateDatabase(name: String, mode: Int, factory: SQLiteDatabase.CursorFactory?): SQLiteDatabase =
                SQLiteDatabase.openOrCreateDatabase(getDatabasePath(name), factory)
            override fun openOrCreateDatabase(name: String, mode: Int, factory: SQLiteDatabase.CursorFactory?, errorHandler: DatabaseErrorHandler): SQLiteDatabase =
                SQLiteDatabase.openOrCreateDatabase(getDatabasePath(name), factory, errorHandler)
            override fun getApplicationContext(): Context = this
        }
        block(context)
    }
}
