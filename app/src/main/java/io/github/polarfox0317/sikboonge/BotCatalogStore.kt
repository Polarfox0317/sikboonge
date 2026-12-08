package io.github.polarfox0317.sikboonge

import android.content.Context
import android.database.DatabaseErrorHandler
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteDatabaseCorruptException
import android.database.sqlite.SQLiteOpenHelper
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import org.json.JSONArray
import org.json.JSONObject

/** Encrypted, account-scoped durable catalog. The SQL columns contain only routing/order data. */
internal class BotCatalogStore(context: Context, databaseName: String = DATABASE_NAME) {
    private val app = context.applicationContext
    private val helperKey = "${app.filesDir.absolutePath}:$databaseName"
    private val helper = synchronized(HELPERS) { HELPERS.getOrPut(helperKey) { Helper(app, databaseName) } }

    fun close() = synchronized(HELPERS) {
        if (HELPERS[helperKey] === helper) { HELPERS.remove(helperKey); helper.close() }
    }

    fun ensureLegacyMigrated(scopeId: String, legacy: BotPrivateStore, allowImport: Boolean = true): Unit = synchronized(LOCK) {
        require(scopeId.isNotBlank())
        val db = helper.writableDatabase
        db.rawQuery("SELECT scope FROM migrations WHERE source=?", arrayOf("legacy_v3")).use { if (it.moveToFirst()) return }
        if (!allowImport) return
        // Read strictly first. A decrypt/parse failure throws and leaves both source and marker intact.
        val snapshot = legacy.legacyCatalogMigrationSnapshot()
        val rows = snapshot.videos
        val tombstones = snapshot.tombstones
        db.beginTransaction()
        try {
            db.rawQuery("SELECT scope FROM migrations WHERE source=?", arrayOf("legacy_v3")).use {
                if (it.moveToFirst()) { db.setTransactionSuccessful(); return }
            }
            rows.forEach { row -> putRow(db, scopeId, row) }
            tombstones.forEach { putTombstone(db, scopeId, it) }
            db.execSQL("INSERT INTO migrations(scope,source) VALUES(?,?)", arrayOf(scopeId, "legacy_v3"))
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
        // Legacy encrypted preferences remain as the recovery source; no cleanup is performed.
    }

    fun upsert(scopeId: String, video: BotVideo): Boolean = synchronized(LOCK) {
        require(scopeId.isNotBlank())
        val db = helper.writableDatabase
        db.beginTransaction()
        try {
            val accepted = putRow(db, scopeId, video)
            db.setTransactionSuccessful()
            accepted
        } finally { db.endTransaction() }
    }

    fun upsertAll(scopeId: String, videos: List<BotVideo>) = synchronized(LOCK) {
        require(scopeId.isNotBlank())
        helper.writableDatabase.beginTransaction()
        try {
            videos.forEach { putRow(helper.writableDatabase, scopeId, it) }
            helper.writableDatabase.setTransactionSuccessful()
        } finally { helper.writableDatabase.endTransaction() }
    }

    fun get(scopeId: String, chatId: Long, messageId: Long): BotVideo? = synchronized(LOCK) {
        if (isDeletedLocked(helper.readableDatabase, scopeId, chatId, messageId)) return null
        helper.readableDatabase.rawQuery("SELECT payload FROM videos WHERE scope=? AND chat=? AND message=?", arrayOf(scopeId, chatId.toString(), messageId.toString())).use { c ->
            if (!c.moveToFirst()) null else requireNotNull(decode(scopeId, chatId, messageId, false, c.getBlob(0)))
        }
    }

    fun all(scopeId: String): List<BotVideo> = synchronized(LOCK) {
        val db = helper.readableDatabase
        db.rawQuery("SELECT payload,chat,message FROM videos WHERE scope=? ORDER BY date DESC,message DESC", arrayOf(scopeId)).use { c ->
            buildList { while (c.moveToNext()) {
                val chat = c.getLong(1); val message = c.getLong(2)
                if (!isDeletedLocked(db, scopeId, chat, message)) add(requireNotNull(decode(scopeId, chat, message, false, c.getBlob(0))))
            } }
        }
    }

    fun page(scopeId: String, offset: Int, limit: Int): List<BotVideo> = pageWithMore(scopeId, offset, limit).first

    fun pageWithMore(scopeId: String, offset: Int, limit: Int): Pair<List<BotVideo>, Boolean> = synchronized(LOCK) {
        val safeLimit = limit.coerceAtLeast(0)
        if (safeLimit == 0) return emptyList<BotVideo>() to false
        helper.readableDatabase.rawQuery(
            "SELECT v.payload,v.chat,v.message FROM videos v WHERE v.scope=? AND NOT EXISTS(SELECT 1 FROM tombstones t WHERE t.scope=v.scope AND t.chat=v.chat AND t.message=v.message) ORDER BY v.date DESC,v.message DESC LIMIT ? OFFSET ?",
            arrayOf(scopeId, (safeLimit + 1).toString(), offset.coerceAtLeast(0).toString()),
        ).use { c ->
            val rows = buildList { while (c.moveToNext()) add(requireNotNull(decode(scopeId, c.getLong(1), c.getLong(2), false, c.getBlob(0)))) }
            rows.take(safeLimit) to (rows.size > safeLimit)
        }
    }

    fun isDeleted(scopeId: String, chatId: Long, messageId: Long): Boolean = synchronized(LOCK) {
        isDeletedLocked(helper.readableDatabase, scopeId, chatId, messageId)
    }

    fun delete(scopeId: String, chatId: Long, messageIds: Set<Long>): List<BotVideo> = synchronized(LOCK) {
        if (scopeId.isBlank() || chatId <= 0) return emptyList()
        val db = helper.writableDatabase
        db.beginTransaction()
        try {
            val removed = messageIds.filter { it > 0 }.mapNotNull { id -> get(scopeId, chatId, id) }
            messageIds.filter { it > 0 }.forEach { id ->
                db.delete("videos", "scope=? AND chat=? AND message=?", arrayOf(scopeId, chatId.toString(), id.toString()))
                putTombstone(db, scopeId, BotMessageKey(chatId, id))
            }
            db.setTransactionSuccessful(); removed
        } finally { db.endTransaction() }
    }

    fun update(scopeId: String, chatId: Long, messageId: Long, transform: (BotVideo) -> BotVideo): BotVideo? = synchronized(LOCK) {
        val existing = get(scopeId, chatId, messageId) ?: return null
        transform(existing).also { upsert(scopeId, it) }
    }

    private fun putRow(db: SQLiteDatabase, scope: String, video: BotVideo): Boolean {
        if (video.chatId <= 0 || video.messageId <= 0 || isDeletedLocked(db, scope, video.chatId, video.messageId)) return false
        val values = android.content.ContentValues().apply {
            put("scope", scope); put("chat", video.chatId); put("message", video.messageId); put("date", video.date)
            put("payload", encode(scope, video.chatId, video.messageId, false, serialize(video)))
        }
        check(db.insertWithOnConflict("videos", null, values, SQLiteDatabase.CONFLICT_REPLACE) != -1L)
        return true
    }

    private fun putTombstone(db: SQLiteDatabase, scope: String, key: BotMessageKey) {
        if (key.chatId <= 0 || key.messageId <= 0) return
        db.delete("videos", "scope=? AND chat=? AND message=?", arrayOf(scope, key.chatId.toString(), key.messageId.toString()))
        val values = android.content.ContentValues().apply {
            put("scope", scope); put("chat", key.chatId); put("message", key.messageId)
            put("payload", encode(scope, key.chatId, key.messageId, true, ByteArray(0)))
        }
        check(db.insertWithOnConflict("tombstones", null, values, SQLiteDatabase.CONFLICT_REPLACE) != -1L)
    }

    private fun isDeletedLocked(db: SQLiteDatabase, scope: String, chat: Long, message: Long): Boolean =
        db.rawQuery("SELECT payload FROM tombstones WHERE scope=? AND chat=? AND message=?", arrayOf(scope, chat.toString(), message.toString())).use { c ->
            if (!c.moveToFirst()) false else { decode(scope, chat, message, true, c.getBlob(0)); true }
        }

    private fun encode(scope: String, chat: Long, message: Long, tombstone: Boolean, plain: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key())
        cipher.updateAAD(aad(scope, chat, message, tombstone))
        return try { cipher.iv + cipher.doFinal(plain) } finally { plain.fill(0) }
    }

    private fun decode(scope: String, chat: Long, message: Long, tombstone: Boolean, packed: ByteArray): BotVideo? {
        require(packed.size > IV_BYTES) { "Invalid encrypted catalog row" }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key(), javax.crypto.spec.GCMParameterSpec(TAG_BITS, packed.copyOfRange(0, IV_BYTES)))
        cipher.updateAAD(aad(scope, chat, message, tombstone))
        val bytes = cipher.doFinal(packed.copyOfRange(IV_BYTES, packed.size))
        return if (tombstone) null else deserialize(bytes, chat, message)
    }

    private fun aad(scope: String, chat: Long, message: Long, tombstone: Boolean) = "$scope|$chat|$message|${if (tombstone) 1 else 0}".toByteArray(Charsets.UTF_8)

    private fun serialize(v: BotVideo): ByteArray = JSONObject().put("id", v.fileId).put("name", v.name).put("bytes", v.bytes)
        .put("duration", v.durationSeconds).put("date", v.date).put("remote", v.remoteFileId).put("needs_forward", v.needsForward)
        .put("mime", v.mimeType).put("thumb_remote", v.thumbnailRemoteFileId).put("thumb_id", v.thumbnailFileId)
        .put("thumb_mini", v.thumbnailBase64).put("thumb_path", v.thumbnailPath.orEmpty()).put("custom_title", v.customTitle.orEmpty())
        .put("tags", JSONArray(TagPolicy.normalizeTags(v.tags))).toString().toByteArray(Charsets.UTF_8)

    private fun deserialize(bytes: ByteArray, chat: Long, message: Long): BotVideo {
        val o = JSONObject(bytes.toString(Charsets.UTF_8))
        return BotVideo(o.getInt("id"), chat, message, o.getString("name"), o.getLong("bytes"), o.getInt("duration"), o.getLong("date"),
            o.optString("remote"), o.optBoolean("needs_forward"), o.optString("mime", "video/mp4"), o.optString("thumb_remote"),
            o.optInt("thumb_id"), o.optString("thumb_mini"), o.optString("thumb_path").takeIf(String::isNotBlank),
            o.optString("custom_title").takeIf(String::isNotBlank), o.optJSONArray("tags")?.let { a -> (0 until a.length()).map { a.getString(it) } }.orEmpty())
    }

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val hasEncryptedRows = helper.readableDatabase.rawQuery(
            "SELECT EXISTS(SELECT 1 FROM videos LIMIT 1) OR EXISTS(SELECT 1 FROM tombstones LIMIT 1)", null,
        ).use { it.moveToFirst() && it.getInt(0) != 0 }
        check(!hasEncryptedRows) { "The encrypted bot catalog key is unavailable; catalog rows were retained." }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build())
        }.generateKey()
    }

    private class Helper(context: Context, databaseName: String) :
        SQLiteOpenHelper(context, databaseName, null, 1, FailClosedDatabaseErrorHandler) {
        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL("CREATE TABLE videos(scope TEXT NOT NULL, chat INTEGER NOT NULL, message INTEGER NOT NULL, date INTEGER NOT NULL, payload BLOB NOT NULL, PRIMARY KEY(scope,chat,message))")
            db.execSQL("CREATE INDEX videos_order ON videos(scope,date DESC,message DESC)")
            db.execSQL("CREATE TABLE tombstones(scope TEXT NOT NULL, chat INTEGER NOT NULL, message INTEGER NOT NULL, payload BLOB NOT NULL, PRIMARY KEY(scope,chat,message))")
            db.execSQL("CREATE TABLE migrations(scope TEXT NOT NULL, source TEXT NOT NULL UNIQUE)")
        }
        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
    }

    companion object {
        val LOCK = Any()
        private val HELPERS = mutableMapOf<String, Helper>()
        const val KEY_ALIAS = "io.github.polarfox0317.sikboonge.telegram.bot.catalog.v1"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_BYTES = 12
        const val TAG_BITS = 128
        const val DATABASE_NAME = "telegram_bot_catalog.db"
    }

    private object FailClosedDatabaseErrorHandler : DatabaseErrorHandler {
        override fun onCorruption(db: SQLiteDatabase) {
            throw SQLiteDatabaseCorruptException("Bot catalog database is corrupt; retained for recovery.")
        }
    }
}
