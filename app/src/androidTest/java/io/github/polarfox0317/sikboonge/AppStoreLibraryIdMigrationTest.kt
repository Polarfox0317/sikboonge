package io.github.polarfox0317.sikboonge

import android.content.Context
import android.content.ContextWrapper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AppStoreLibraryIdMigrationTest {
    @Test fun legacyRowsGetStableUniqueIdsOnceAndRenamePreservesIdentity() = isolatedContext { context, audioDir ->
        val firstFile = File(audioDir, "one.mp3").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val secondFile = File(audioDir, "two.mp3").apply { writeBytes(byteArrayOf(4, 5, 6)) }
        val reusedId = "11111111-1111-1111-1111-111111111111"
        val rows = JSONArray().apply {
            put(legacyRow(firstFile, reusedId)); put(legacyRow(secondFile, reusedId)); put(legacyRow(secondFile))
        }
        File(context.filesDir, "history.json").writeText(rows.toString())

        AppStore.load(context)
        val migrated = AppStore.history.value
        assertEquals(3, migrated.size)
        assertEquals(3, migrated.map { it.libraryId }.toSet().size)
        assertTrue(migrated.all { runCatching { UUID.fromString(it.libraryId) }.isSuccess })
        val persisted = JSONArray(File(context.filesDir, "history.json").readText())
        assertEquals(migrated.map { it.libraryId }, (0 until persisted.length()).map { persisted.getJSONObject(it).getString("libraryId") })

        AppStore.load(context)
        assertEquals(migrated.map { it.libraryId }, AppStore.history.value.map { it.libraryId })

        val beforeRename = migrated.first { it.path == firstFile.canonicalPath }
        val renamed = AppStore.rename(context, beforeRename, "renamed")
        assertEquals(beforeRename.libraryId, renamed.libraryId)
        AppStore.load(context)
        assertEquals(beforeRename.libraryId, AppStore.history.value.single { it.path == renamed.path }.libraryId)
    }

    private fun legacyRow(file: File, libraryId: String? = null) = JSONObject().apply {
        put("path", file.canonicalPath); put("name", file.name); put("mime", "audio/mpeg")
        put("bytes", file.length()); put("date", 10L); put("artworkPath", JSONObject.NULL)
        put("tags", JSONArray(listOf("keep")))
        if (libraryId != null) put("libraryId", libraryId)
    }

    private inline fun isolatedContext(block: (Context, File) -> Unit) {
        val base = InstrumentationRegistry.getInstrumentation().targetContext
        val cacheRoot = base.cacheDir.canonicalFile
        val uniqueRoot = File(cacheRoot, "appstore-library-id-${UUID.randomUUID()}").canonicalFile
        require(uniqueRoot.path.startsWith(cacheRoot.path + File.separator))
        val filesRoot = File(uniqueRoot, "files").apply { mkdirs() }
        val context = object : ContextWrapper(base) {
            override fun getFilesDir(): File = filesRoot
            override fun getApplicationContext(): Context = this
        }
        val audioDir = File(filesRoot, "audio").apply { mkdirs() }
        val previousHistory = AppStore.history.value
        val previousState = AppStore.state.value
        try {
            AppStore.history.value = emptyList()
            AppStore.state.value = ConversionState()
            block(context, audioDir)
        } finally {
            AppStore.history.value = previousHistory
            AppStore.state.value = previousState
        }
    }
}
