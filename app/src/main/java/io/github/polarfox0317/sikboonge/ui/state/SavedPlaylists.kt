package io.github.polarfox0317.sikboonge.ui.state

import android.content.Context
import android.database.DatabaseErrorHandler
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteDatabaseCorruptException
import android.database.sqlite.SQLiteOpenHelper
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import io.github.polarfox0317.sikboonge.PlaybackSource
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.nio.ByteBuffer
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlin.LazyThreadSafetyMode

data class PlaylistMediaRef(
    val sourceKind: PlaybackSource,
    val libraryId: String? = null,
    val botScopeId: String? = null,
    val botChatId: Long? = null,
    val botMessageId: Long? = null,
)

data class SavedPlaylistEntry(
    val id: String = UUID.randomUUID().toString(),
    val media: PlaylistMediaRef,
    val title: String,
    val artworkPath: String? = null,
    val sourceDeleted: Boolean = false,
)

data class PlaylistCursor(
    val entryId: String,
    val positionMs: Long,
    val updatedAt: Long = System.currentTimeMillis(),
    val completed: Boolean = false,
)

data class SavedPlaylist(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val entries: List<SavedPlaylistEntry> = emptyList(),
    val cursor: PlaylistCursor? = null,
    val updatedAt: Long = System.currentTimeMillis(),
)

data class PlaylistItemUi(
    val entry: SavedPlaylistEntry,
    val title: String,
    val artworkPath: String? = null,
    val unavailableReason: String? = null,
    val durationMs: Long? = null,
)

enum class PlaylistStartMode { Restart, ResumeLast }
enum class PlaylistMissingItemPolicy { KeepUnavailable, Remove }

/** Encrypted, transactional saved-playlist records, kept separate from the bot catalog database. */
class SavedPlaylistStore(context: Context) {
    private val db = PlaylistDatabase(context.applicationContext)
    private val key by lazy(LazyThreadSafetyMode.SYNCHRONIZED) { PlaylistCrypto.key() }
    private val mutableState = MutableStateFlow<List<SavedPlaylist>>(emptyList())
    val state: StateFlow<List<SavedPlaylist>> = mutableState

    fun load() = synchronized(WRITE_LOCK) {
        val loaded = db.readableDatabase.rawQuery(
            "SELECT id, payload FROM playlists ORDER BY rowid", null,
        ).use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    val id = cursor.getString(0)
                    val payload = PlaylistCrypto.decrypt(key, cursor.getBlob(1), "playlist:$id")
                    val playlist = decodePlaylist(id, payload)
                    val cursorRecord = db.readableDatabase.rawQuery(
                        "SELECT payload FROM playlist_cursors WHERE playlist_id = ?", arrayOf(id),
                    ).use { rows ->
                        if (rows.moveToFirst()) PlaylistCrypto.decrypt(key, rows.getBlob(0), "cursor:$id") else null
                    }
                    add(playlist.copy(cursor = cursorRecord?.let(::decodeCursor)))
                }
            }
        }
        mutableState.value = loaded
    }

    fun create(name: String): SavedPlaylist = synchronized(WRITE_LOCK) {
        val playlist = SavedPlaylist(name = validName(name))
        db.writableDatabase.transaction {
            insertOrThrow("playlists", null, android.content.ContentValues().apply {
                put("id", playlist.id)
                put("payload", PlaylistCrypto.encrypt(key, encodePlaylist(playlist), "playlist:${playlist.id}"))
            })
        }
        publishAfterCommit()
        playlist
    }

    fun rename(id: String, name: String) = mutatePlaylist(id) { it.copy(name = validName(name), updatedAt = System.currentTimeMillis()) }

    fun delete(id: String) = synchronized(WRITE_LOCK) {
        db.writableDatabase.transaction {
            delete("playlists", "id = ?", arrayOf(id))
            delete("playlist_cursors", "playlist_id = ?", arrayOf(id))
        }
        publishAfterCommit()
    }

    fun addEntries(id: String, entries: List<SavedPlaylistEntry>) = mutatePlaylist(id) { playlist ->
        val known = playlist.entries.mapTo(mutableSetOf()) { it.id }
        val newEntries = entries.map { entry ->
            if (entry.id !in known) entry.also { known += it.id } else entry.copy(id = UUID.randomUUID().toString()).also { known += it.id }
        }
        playlist.copy(entries = playlist.entries + newEntries, updatedAt = System.currentTimeMillis())
    }

    fun removeEntries(id: String, entryIds: Set<String>) = synchronized(WRITE_LOCK) {
        val db = db.writableDatabase
        db.transaction {
            val old = requirePlaylist(id)
            val kept = old.entries.filterNot { it.id in entryIds }
            val cursor = old.cursor?.let { current ->
                if (current.entryId !in entryIds) current else {
                    val oldIndex = old.entries.indexOfFirst { it.id == current.entryId }
                    val next = old.entries.drop(oldIndex + 1).firstOrNull { it.id !in entryIds }
                        ?: old.entries.firstOrNull { it.id !in entryIds }
                    next?.let { PlaylistCursor(it.id, 0L, completed = false) }
                }
            }
            putPlaylist(old.copy(entries = kept, cursor = cursor, updatedAt = System.currentTimeMillis()))
            putCursor(id, cursor)
        }
        publishAfterCommit()
    }

    fun moveEntry(id: String, from: Int, to: Int) = mutatePlaylist(id) { playlist ->
        require(from in playlist.entries.indices && to in playlist.entries.indices) { "Playlist position out of range" }
        val rows = playlist.entries.toMutableList()
        val row = rows.removeAt(from)
        rows.add(to, row)
        playlist.copy(entries = rows, updatedAt = System.currentTimeMillis())
    }

    fun updateCursor(id: String, cursor: PlaylistCursor?) = synchronized(WRITE_LOCK) {
        val db = db.writableDatabase
        db.transaction {
            val playlist = requirePlaylist(id)
            require(cursor == null || playlist.entries.any { it.id == cursor.entryId }) { "Cursor entry does not exist" }
            putCursor(id, cursor)
        }
        mutableState.value = mutableState.value.map { playlist ->
            if (playlist.id == id) playlist.copy(cursor = cursor) else playlist
        }
    }

    fun markSourceDeleted(media: PlaylistMediaRef, policy: PlaylistMissingItemPolicy) = synchronized(WRITE_LOCK) {
        val database = db.writableDatabase
        database.transaction {
            val records = database.rawQuery("SELECT id, payload FROM playlists", null).use { rows ->
                buildList { while (rows.moveToNext()) add(rows.getString(0) to rows.getBlob(1)) }
            }
            records.forEach { (id, encryptedPayload) ->
                val playlist = decodePlaylist(id, PlaylistCrypto.decrypt(key, encryptedPayload, "playlist:$id"))
                val playlistWithCursor = playlist.copy(cursor = databaseCursor(id))
                val matching = playlistWithCursor.entries.filter { sameMedia(it.media, media) }
                if (matching.isEmpty()) return@forEach
                if (policy == PlaylistMissingItemPolicy.Remove) {
                    val ids = matching.mapTo(mutableSetOf()) { it.id }
                    val remaining = playlistWithCursor.entries.filterNot { it.id in ids }
                    val cursor = when (val current = playlistWithCursor.cursor) {
                        null -> null
                        else -> if (current.entryId !in ids) current else {
                            val index = playlistWithCursor.entries.indexOfFirst { it.id == current.entryId }
                            val next = playlistWithCursor.entries.drop(index + 1).firstOrNull { it.id !in ids }
                                ?: playlistWithCursor.entries.firstOrNull { it.id !in ids }
                            next?.let { PlaylistCursor(it.id, 0L, completed = false) }
                        }
                    }
                    putPlaylist(playlistWithCursor.copy(entries = remaining, cursor = cursor, updatedAt = System.currentTimeMillis()))
                    putCursor(id, cursor)
                } else {
                    putPlaylist(playlistWithCursor.copy(
                        entries = playlistWithCursor.entries.map { entry ->
                            if (sameMedia(entry.media, media)) entry.copy(sourceDeleted = true) else entry
                        },
                        updatedAt = System.currentTimeMillis(),
                    ))
                }
            }
        }
        publishAfterCommit()
    }

    private fun mutatePlaylist(id: String, transform: (SavedPlaylist) -> SavedPlaylist) = synchronized(WRITE_LOCK) {
        db.writableDatabase.transaction {
            val old = requirePlaylist(id)
            putPlaylist(transform(old))
        }
        publishAfterCommit()
    }

    private fun SQLiteDatabase.requirePlaylist(id: String): SavedPlaylist {
        rawQuery("SELECT payload FROM playlists WHERE id = ?", arrayOf(id)).use { rows ->
            check(rows.moveToFirst()) { "Playlist not found: $id" }
            val playlist = decodePlaylist(id, PlaylistCrypto.decrypt(key, rows.getBlob(0), "playlist:$id"))
            return rawQuery("SELECT payload FROM playlist_cursors WHERE playlist_id = ?", arrayOf(id)).use { cursorRows ->
                playlist.copy(cursor = if (cursorRows.moveToFirst()) decodeCursor(PlaylistCrypto.decrypt(key, cursorRows.getBlob(0), "cursor:$id")) else null)
            }
        }
    }

    private fun SQLiteDatabase.databaseCursor(id: String): PlaylistCursor? =
        rawQuery("SELECT payload FROM playlist_cursors WHERE playlist_id = ?", arrayOf(id)).use { rows ->
            if (rows.moveToFirst()) decodeCursor(PlaylistCrypto.decrypt(key, rows.getBlob(0), "cursor:$id")) else null
        }

    private fun SQLiteDatabase.putPlaylist(playlist: SavedPlaylist) {
        val values = android.content.ContentValues().apply {
            put("id", playlist.id)
            put("payload", PlaylistCrypto.encrypt(key, encodePlaylist(playlist.copy(cursor = null)), "playlist:${playlist.id}"))
        }
        insertWithOnConflict("playlists", null, values, SQLiteDatabase.CONFLICT_REPLACE)
    }

    private fun SQLiteDatabase.putCursor(id: String, cursor: PlaylistCursor?) {
        if (cursor == null) delete("playlist_cursors", "playlist_id = ?", arrayOf(id))
        else insertWithOnConflict("playlist_cursors", null, android.content.ContentValues().apply {
            put("playlist_id", id)
            put("payload", PlaylistCrypto.encrypt(key, encodeCursor(cursor), "cursor:$id"))
        }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    private fun publishAfterCommit() = load()

    private fun validName(value: String): String {
        val normalized = value.trim()
        require(normalized.isNotEmpty()) { "Playlist name must not be blank" }
        val codePoints = normalized.codePointCount(0, normalized.length)
        require(codePoints <= MAX_NAME_CODEPOINTS) { "Playlist name is too long" }
        return normalized
    }

    private fun sameMedia(left: PlaylistMediaRef, right: PlaylistMediaRef): Boolean = when {
        left.sourceKind != right.sourceKind -> false
        left.sourceKind == PlaybackSource.LOCAL_AUDIO -> left.libraryId != null && left.libraryId == right.libraryId
        left.sourceKind == PlaybackSource.BOT -> left.botChatId != null && left.botMessageId != null &&
            left.botChatId == right.botChatId && left.botMessageId == right.botMessageId &&
            (right.botScopeId == null || left.botScopeId == right.botScopeId)
        else -> false
    }

    private fun encodePlaylist(value: SavedPlaylist) = JSONObject().apply {
        put("name", value.name)
        put("updatedAt", value.updatedAt)
        put("entries", JSONArray().apply { value.entries.forEach { entry ->
            put(JSONObject().apply {
                put("id", entry.id); put("title", entry.title); put("artworkPath", entry.artworkPath)
                put("sourceDeleted", entry.sourceDeleted)
                put("media", JSONObject().apply {
                    put("sourceKind", entry.media.sourceKind.name); put("libraryId", entry.media.libraryId)
                    put("botScopeId", entry.media.botScopeId); put("botChatId", entry.media.botChatId)
                    put("botMessageId", entry.media.botMessageId)
                })
            })
        } })
    }.toString()

    private fun decodePlaylist(id: String, value: String): SavedPlaylist {
        val json = JSONObject(value)
        val entries = json.getJSONArray("entries").let { array -> (0 until array.length()).map { index ->
            val row = array.getJSONObject(index)
            val media = row.getJSONObject("media")
            SavedPlaylistEntry(
                id = row.getString("id"),
                media = PlaylistMediaRef(
                    sourceKind = PlaybackSource.valueOf(media.getString("sourceKind")),
                    libraryId = media.optNullableString("libraryId"), botScopeId = media.optNullableString("botScopeId"),
                    botChatId = media.optNullableLong("botChatId"), botMessageId = media.optNullableLong("botMessageId"),
                ),
                title = row.getString("title"), artworkPath = row.optNullableString("artworkPath"),
                sourceDeleted = row.optBoolean("sourceDeleted", false),
            )
        } }
        return SavedPlaylist(id, json.getString("name"), entries, updatedAt = json.optLong("updatedAt", 0L))
    }

    private fun encodeCursor(cursor: PlaylistCursor) = JSONObject().apply {
        put("entryId", cursor.entryId); put("positionMs", cursor.positionMs)
        put("updatedAt", cursor.updatedAt); put("completed", cursor.completed)
    }.toString()

    private fun decodeCursor(value: String) = JSONObject(value).let {
        PlaylistCursor(it.getString("entryId"), it.optLong("positionMs").coerceAtLeast(0L), it.optLong("updatedAt"), it.optBoolean("completed"))
    }

    private fun JSONObject.optNullableString(key: String): String? = if (isNull(key)) null else optString(key).takeIf(String::isNotEmpty)
    private fun JSONObject.optNullableLong(key: String): Long? = if (isNull(key)) null else optLong(key)

    private inner class PlaylistDatabase(context: Context) : SQLiteOpenHelper(
        context,
        DATABASE_NAME,
        null,
        1,
        DatabaseErrorHandler {
            throw SQLiteDatabaseCorruptException("Saved playlist database is corrupted; existing records were preserved")
        },
    ) {
        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL("CREATE TABLE playlists (id TEXT PRIMARY KEY NOT NULL, payload BLOB NOT NULL)")
            db.execSQL("CREATE TABLE playlist_cursors (playlist_id TEXT PRIMARY KEY NOT NULL, payload BLOB NOT NULL, FOREIGN KEY(playlist_id) REFERENCES playlists(id) ON DELETE CASCADE)")
        }
        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
    }

    private companion object {
        const val DATABASE_NAME = "saved_playlists.db"
        const val MAX_NAME_CODEPOINTS = 120
        val WRITE_LOCK = Any()
    }
}

private object PlaylistCrypto {
    private const val KEYSTORE = "AndroidKeyStore"
    private const val ALIAS = "sikboonge.saved-playlists.v1"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"

    fun key(): SecretKey {
        val store = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        generator.init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setRandomizedEncryptionRequired(true)
            .build())
        return generator.generateKey()
    }

    fun encrypt(key: SecretKey, text: String, aad: String): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key)
        cipher.updateAAD(aad.toByteArray(Charsets.UTF_8))
        val encrypted = cipher.doFinal(text.toByteArray(Charsets.UTF_8))
        return ByteBuffer.allocate(1 + cipher.iv.size + encrypted.size).put(cipher.iv.size.toByte()).put(cipher.iv).put(encrypted).array()
    }

    fun decrypt(key: SecretKey, record: ByteArray, aad: String): String {
        try {
            val buffer = ByteBuffer.wrap(record)
            val nonceSize = buffer.get().toInt() and 0xff
            require(nonceSize in 12..16 && buffer.remaining() > nonceSize) { "Invalid encrypted playlist record" }
            val nonce = ByteArray(nonceSize).also(buffer::get)
            val encrypted = ByteArray(buffer.remaining()).also(buffer::get)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, nonce))
            cipher.updateAAD(aad.toByteArray(Charsets.UTF_8))
            return cipher.doFinal(encrypted).toString(Charsets.UTF_8)
        } catch (error: Exception) {
            throw IllegalStateException("Saved playlist data could not be decrypted; existing records were preserved", error)
        }
    }
}

private inline fun SQLiteDatabase.transaction(block: SQLiteDatabase.() -> Unit) {
    beginTransaction()
    try {
        block()
        setTransactionSuccessful()
    } finally {
        endTransaction()
    }
}
