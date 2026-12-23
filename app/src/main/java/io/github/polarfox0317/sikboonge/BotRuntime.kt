package io.github.polarfox0317.sikboonge

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Base64
import android.util.Log
import java.io.File
import java.security.SecureRandom
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.drinkless.tdlib.Client
import org.drinkless.tdlib.TdApi

internal class BotPlaybackRequestGeneration {
    private val generation = AtomicLong()

    fun issue(): Long = generation.incrementAndGet()
    fun invalidate() { generation.incrementAndGet() }
    fun isCurrent(requestGeneration: Long): Boolean = generation.get() == requestGeneration
}

/** How a playback reconnect request was handled, so the caller knows whether to wait on it. */
internal enum class ReconnectStart {
    /** A new attempt was claimed and started. */
    STARTED,

    /** An attempt was already running (reconnect or authentication); the request joined it. */
    JOINED,

    /** No reconnect can run now, for example while the account is being cleared. */
    UNAVAILABLE,
}

/** Offline tests can stall resolution without using account credentials or the Telegram network. */
internal fun interface BotPlaybackResolver {
    fun resolve(context: Context, video: BotVideo, onFailure: (String) -> Unit, onResolved: (BotVideo) -> Unit)
}

internal object BotPlaybackTestHooks {
    @Volatile var resolver: BotPlaybackResolver? = null
    @Volatile var resolutionTimeoutMs: Long? = null
}

/**
 * Staged native Bot API session. This is a bot-token MTProto client, not a user-phone login and not
 * the HTTP Bot API getFile path. Copy into app source only together with the integration notes.
 */
object BotRuntime : TdlibFileAccess, BotSavedFileAccess {
    private const val ROOT_DIR = "telegram-bot"
    private const val MAX_SAVE_VIDEO_BYTES = 1024L * 1024L * 1024L
    private const val READ_CHUNK_BYTES = 1024L * 1024L
    private const val READ_TIMEOUT_MS = 45_000L
    private const val RECEIVE_LOG_TAG = "VideoAudioBot"
    private const val THUMBNAIL_LOG_TAG = "VideoAudioThumbQA"
    private val lock = Object()
    private val io: ExecutorService = Executors.newSingleThreadExecutor { r -> Thread(r, "telegram-bot-runtime") }
    private val authScheduler = Executors.newSingleThreadScheduledExecutor { r -> Thread(r, "telegram-bot-auth-timeout").apply { isDaemon = true } }
    private val mutableState = MutableStateFlow(BotUiState())
    private val setupLoadInFlight = AtomicBoolean(false)
    private val playbackRequestGeneration = BotPlaybackRequestGeneration()
    val state: StateFlow<BotUiState> = mutableState.asStateFlow()

    @Volatile private var appContext: Context? = null
    @Volatile private var client: Client? = null
    @Volatile private var clientGeneration = 0L
    @Volatile private var credentials: BotCredentials? = null
    @Volatile private var ready = false
    @Volatile private var authStarted = false
    private var connectionHasBeenReady = false
    private var connectionIsReady = false
    @Volatile private var pendingNonce: String? = null
    private var waitingParametersContext: Context? = null
    @Volatile private var pairedUserId = 0L
    @Volatile private var pairedChatId = 0L
    @Volatile private var botUsername: String? = null
    @Volatile private var botDisplayName: String? = null
    @Volatile private var botUserId = 0L
    @Volatile private var legacyCatalogImportAllowed = true
    private var catalogRequestGeneration = 0L
    private val chatTypes = mutableMapOf<Long, TdApi.ChatType>()
    private val files = mutableMapOf<Int, TdApi.File>()
    private val videos = linkedMapOf<Long, BotVideo>()
    private val restoredVideoMessages = mutableSetOf<Long>()
    private val tombstonedMessages = mutableSetOf<BotMessageKey>()
    private val pendingDeletions = mutableListOf<Set<BotMessageKey>>()
    private val protectedSharedFiles = mutableSetOf<Int>()
    private val deleteAfterLease = mutableSetOf<Int>()
    private val mainHandler by lazy { Handler(Looper.getMainLooper()) }
    private data class RangeRequest(val offset: Long, val limit: Long, val sentAtNanos: Long)
    private data class InboxRefreshRequest(
        val owner: Client,
        val chatId: Long,
        val userId: Long,
        val generation: Long,
        val requestId: Long,
    )
    private data class CachedPrivateState(
        val pairedUserId: Long,
        val pairedChatId: Long,
        val botUserId: Long,
        val botTokenFingerprint: String?,
        val tombstones: Set<BotMessageKey>,
        val videos: List<BotVideo>,
    )
    private val activeRange = mutableMapOf<Int, RangeRequest>()
    private val rangeLocks = ConcurrentHashMap<Int, Any>()
    private val playbackLeases = mutableMapOf<Int, Int>()
    private val saveLeases = mutableSetOf<Int>()
    private val frameWorker = Executors.newSingleThreadExecutor { task ->
        Thread({
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND)
            task.run()
        }, "bot-frame-preview")
    }
    private class FrameCapture(val generation: Long) {
        val ranges = FrameRanges()
        @Volatile var target: BotVideo? = null
        var running = false
        var finished = false
    }
    private val frameCaptures = mutableMapOf<Int, FrameCapture>()
    private val thumbnailDownloads = ThumbnailRecovery { delay, task ->
        authScheduler.schedule({ io.execute { task() } }, delay, TimeUnit.MILLISECONDS)
    }
    private val thumbnailRefresh = ThumbnailRefreshQueue()
    private var visibleBatch: Any? = null
    private val interruptedThumbnails = mutableSetOf<Int>()

    private fun resetThumbnailRequests(disconnected: Boolean = false) {
        if (disconnected) interruptedThumbnails.addAll(thumbnailDownloads.pendingIds())
        else interruptedThumbnails.clear()
        thumbnailDownloads.clear()
        thumbnailRefresh.clear()
        visibleBatch = null
    }
    private val transferErrors = mutableMapOf<Int, String>()
    private var inboxRefreshInFlight = false
    private var reconnectInFlight = false
    private var reconnectRequestGeneration = 0L
    private var inboxRefreshRequestId = 0L
    private var lastInboxRefreshStartedMs = 0L
    private var inboxRefreshTimeout: java.util.concurrent.ScheduledFuture<*>? = null
    private var authWatchdog: java.util.concurrent.ScheduledFuture<*>? = null
    private val closeLatches = ConcurrentHashMap<Long, java.util.concurrent.CountDownLatch>()
    private var closingClient: Client? = null
    private var closingGeneration = 0L
    private var closingClearAccount = false
    private var pendingReconnectContext: Context? = null

    /** Stable opaque key; it contains no token, hash, or other credential text. */
    fun catalogScopeId(): String? = synchronized(lock) {
        val identity = botUserId.takeIf { it > 0L }
            ?: credentials?.token?.substringBefore(':')?.toLongOrNull()?.takeIf { it > 0L }
        scopeId(identity, pairedUserId, pairedChatId)
    }

    private fun scopeId(botId: Long?, pairedId: Long, chatId: Long): String? {
        if (botId == null || pairedId <= 0L || chatId <= 0L) return null
        val bytes = "$botId:$pairedId:$chatId".toByteArray(Charsets.UTF_8)
        return java.security.MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
    }

    /** Caller must use an IO thread: the first call performs strict legacy migration. */
    fun catalogVideo(context: Context, scopeId: String, chatId: Long, messageId: Long): BotVideo? {
        if (scopeId.isBlank() || scopeId != catalogScopeId()) return null
        val row = BotPrivateStore(context.applicationContext).catalogVideo(scopeId, chatId, messageId, legacyCatalogImportAllowed)
        return row.takeIf { scopeId == catalogScopeId() }
    }

    /** Caller must use an IO thread. This returns every row in the selected account catalog. */
    fun catalogVideos(context: Context, scopeId: String): List<BotVideo> {
        if (scopeId.isBlank() || scopeId != catalogScopeId()) return emptyList()
        val rows = BotPrivateStore(context.applicationContext).catalogVideos(scopeId, legacyCatalogImportAllowed)
        return rows.takeIf { scopeId == catalogScopeId() }.orEmpty()
    }

    fun isCatalogDeleted(context: Context, scopeId: String, chatId: Long, messageId: Long): Boolean {
        if (scopeId.isBlank() || scopeId != catalogScopeId()) return false
        val deleted = BotPrivateStore(context.applicationContext).isCatalogDeleted(scopeId, chatId, messageId, legacyCatalogImportAllowed)
        return deleted && scopeId == catalogScopeId()
    }

    /** Caller must use an IO thread; writes the catalog row after migration and before returning. */
    fun setCatalogVideoTags(context: Context, chatId: Long, messageId: Long, tags: List<String>): BotVideo? {
        val scope = catalogScopeId() ?: return null
        val updated = BotPrivateStore(context.applicationContext)
            .setCatalogVideoTags(scope, chatId, messageId, tags, legacyCatalogImportAllowed) ?: return null
        if (scope != catalogScopeId()) return null
        publish {
            if (scope != catalogScopeId()) return@publish this
            synchronized(lock) {
                BotRuntime.videos[messageId]?.takeIf { it.chatId == chatId }?.let { BotRuntime.videos[messageId] = it.copy(tags = updated.tags) }
            }
            copy(videos = this.videos.map { row ->
                if (row.chatId == chatId && row.messageId == messageId) row.copy(tags = updated.tags) else row
            })
        }
        return updated.takeIf { scope == catalogScopeId() }
    }

    /** IO entrypoint for local tag edits, including rows that are outside the loaded inbox page. */
    fun setVideoTags(context: Context, chatId: Long, messageId: Long, tags: List<String>): BotVideo? =
        setCatalogVideoTags(context, chatId, messageId, tags)

    /** Loads the next catalog page on the bot IO executor and publishes it into [state]. */
    fun loadMoreCatalog(context: Context) {
        val current = state.value
        if (current.catalogLoading || !current.catalogHasMore) return
        loadCatalogPage(context.applicationContext, reset = false)
    }

    private fun loadInitialCatalog(context: Context) = loadCatalogPage(context.applicationContext, reset = true)

    private fun loadCatalogPage(context: Context, reset: Boolean) {
        val scope = catalogScopeId() ?: return
        val allowLegacyImport = legacyCatalogImportAllowed
        val request = synchronized(lock) {
            val current = mutableState.value
            if (!reset && (current.catalogLoading || !current.catalogHasMore)) return
            val offset = if (reset) 0 else current.videos.size
            if (reset) catalogRequestGeneration++
            mutableState.value = current.copy(catalogLoading = true, error = null)
            catalogRequestGeneration to offset
        }
        io.execute {
            val result = runCatching { BotPrivateStore(context).catalogPageWithMore(scope, request.second, CATALOG_PAGE_SIZE, allowLegacyImport) }
            publish {
                if (catalogRequestGeneration != request.first || catalogScopeId() != scope) return@publish this
                val page = result.getOrNull()
                if (page == null) copy(catalogLoading = false, error = "Could not load the saved bot video catalog.")
                else {
                    synchronized(lock) {
                        page.first.forEach { row ->
                            val key = BotMessageKey(row.chatId, row.messageId)
                            if (!isMessageBlockedLocked(key)) {
                                val current = BotRuntime.videos[row.messageId]
                                when {
                                    current?.chatId != row.chatId -> BotRuntime.videos[row.messageId] = row
                                    current != null && row.messageId in restoredVideoMessages -> {
                                        val sameMedia = if (current.remoteFileId.isNotBlank() && row.remoteFileId.isNotBlank()) {
                                            current.remoteFileId == row.remoteFileId
                                        } else current.fileId == row.fileId
                                        if (sameMedia) {
                                            BotRuntime.videos[row.messageId] = row.mergeThumbnailMetadata(current).copy(
                                                fileId = current.fileId,
                                                needsForward = current.needsForward,
                                            )
                                        } else {
                                            BotRuntime.videos[row.messageId] = row
                                            restoredVideoMessages.remove(row.messageId)
                                        }
                                    }
                                    else -> BotRuntime.videos[row.messageId] = row.mergeThumbnailMetadata(current)
                                }
                            }
                        }
                    }
                    val pageRows = page.first.mapNotNull { row ->
                        if (isMessageBlockedLocked(BotMessageKey(row.chatId, row.messageId))) null
                        else BotRuntime.videos[row.messageId]?.takeIf { it.chatId == row.chatId } ?: row
                    }
                    val merged = if (reset) pageRows else {
                        (videos + pageRows).distinctBy { BotMessageKey(it.chatId, it.messageId) }
                    }.sortedWith(compareByDescending<BotVideo> { it.date }.thenByDescending { it.messageId })
                    copy(videos = merged, catalogHasMore = page.second, catalogLoading = false)
                }
            }
        }
    }

    private fun persistCatalogVideo(context: Context, video: BotVideo) {
        val scope = catalogScopeId() ?: return
        BotPrivateStore(context.applicationContext).upsertCatalogVideo(scope, video, legacyCatalogImportAllowed)
    }

    private fun tokenFingerprint(token: String): String =
        java.security.MessageDigest.getInstance("SHA-256").digest(token.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    /** Call when the app returns to the foreground; this does not start an always-on service. */
    fun setup(context: Context) {
        val app = context.applicationContext
        appContext = app
        if (client != null) {
            publish { BotInboxRecoveryPolicy.initialStateLoaded(this) }
            return
        }
        if (!setupLoadInFlight.compareAndSet(false, true)) return
        io.execute {
            try {
                if (client != null) {
                    publish { BotInboxRecoveryPolicy.initialStateLoaded(this) }
                    return@execute
                }
                publishPersistedInboxSnapshot(app)
                when (val result = runCatching { BotCredentialsStore(app).loadResult() }
                    .getOrElse { BotCredentialsReadResult.Unreadable }) {
                    BotCredentialsReadResult.Missing -> publishCredentialRecoveryState(app, unreadable = false)
                    BotCredentialsReadResult.Unreadable -> publishCredentialRecoveryState(app, unreadable = true)
                    is BotCredentialsReadResult.Available -> connectInternal(app, result.credentials, persistCredentials = false)
                }
            } finally {
                setupLoadInFlight.set(false)
            }
        }
    }

    private fun startupRows(
        store: BotPrivateStore,
        tombstones: Set<BotMessageKey>,
        scope: String? = scopeId(store.botUserId, store.pairedUserId, store.pairedChatId),
    ): List<BotVideo> = BotInboxRecoveryPolicy.startupRows(
        scope, tombstones, INITIAL_CATALOG_PAGE,
        catalog = { id, limit -> store.catalogPageWithMore(id, 0, limit).first },
        legacy = { store.videos },
    )

    /** Publish the encrypted inbox before credential migration or TDLib startup can take time. */
    private fun publishPersistedInboxSnapshot(context: Context) {
        val restored = runCatching {
            val store = BotPrivateStore(context)
            val tombstones = store.deletedMessageKeys
            CachedPrivateState(
                store.pairedUserId,
                store.pairedChatId,
                store.botUserId,
                store.botTokenFingerprint,
                tombstones,
                startupRows(store, tombstones),
            )
        }.getOrNull() ?: return
        val hasPairing = restored.pairedUserId > 0L && restored.pairedChatId > 0L
        if (!hasPairing && restored.videos.isEmpty()) return
        synchronized(lock) {
            pairedUserId = restored.pairedUserId
            pairedChatId = restored.pairedChatId
            tombstonedMessages.clear()
            tombstonedMessages.addAll(restored.tombstones)
            videos.clear()
            restored.videos.forEach { videos[it.messageId] = it }
        }
        publish {
            copy(
                paired = hasPairing,
                setupComplete = setupComplete || hasPairing,
                videos = restored.videos,
            ).let(BotInboxRecoveryPolicy::initialStateLoaded)
        }
    }

    private fun publishCredentialRecoveryState(context: Context, unreadable: Boolean) {
        val restored = runCatching {
            val store = BotPrivateStore(context)
            val tombstones = store.deletedMessageKeys
            CachedPrivateState(
                store.pairedUserId,
                store.pairedChatId,
                store.botUserId,
                store.botTokenFingerprint,
                tombstones,
                startupRows(store, tombstones),
            )
        }.getOrNull()
        val snapshot = synchronized(lock) {
            if (restored != null) {
                credentials = null
                pairedUserId = restored.pairedUserId
                pairedChatId = restored.pairedChatId
                botUserId = restored.botUserId
                legacyCatalogImportAllowed = true
                tombstonedMessages.clear()
                tombstonedMessages.addAll(restored.tombstones)
                videos.clear()
                restored.videos.forEach { videos[it.messageId] = it }
            }
            val current = mutableState.value
            val paired = (pairedUserId > 0L && pairedChatId > 0L) || current.paired
            Triple(paired, current.setupComplete || paired, videos.values.toList().ifEmpty { current.videos })
        }
        val status = when {
            unreadable -> "연결 정보를 읽지 못했어요"
            snapshot.first -> "연결 정보를 찾지 못했어요"
            else -> "연결 전"
        }
        val error = when {
            unreadable -> "저장된 봇 연결 정보를 읽을 수 없어 자동 연결을 멈췄어요. 인증 정보와 받은 영상은 삭제하지 않았어요. Android 잠금을 해제한 뒤 앱을 다시 열어 주세요."
            snapshot.first -> "저장된 봇 연결 정보가 없어요. 받은 영상과 Telegram 연결 정보는 보존했어요. 설정에서 연결 정보를 다시 입력해 주세요."
            else -> null
        }
        publish {
            copy(
                status = status,
                busy = false,
                connected = false,
                paired = snapshot.first,
                setupComplete = snapshot.second,
                videos = snapshot.third,
                error = error,
                needsReconnect = !unreadable && snapshot.first,
            ).let(BotInboxRecoveryPolicy::initialStateLoaded)
        }
        if (catalogScopeId() != null) loadInitialCatalog(context)
    }

    fun connect(context: Context, value: BotCredentials) {
        val app = context.applicationContext
        appContext = app
        io.execute {
            if (value.apiId <= 0 || value.apiHash.isBlank() || value.token.isBlank()) {
                publish { copy(busy = false, error = "api_id, api_hash, 봇 token을 확인해 주세요.") }
                return@execute
            }
            if (synchronized(lock) { playbackLeases.isNotEmpty() || saveLeases.isNotEmpty() }) {
                publish { copy(error = "봇 재생과 저장을 중지한 뒤 다시 연결해 주세요.") }
                return@execute
            }
            val switchingAccount = credentials != null && credentials != value
            if (switchingAccount) {
                try {
                    val store = BotPrivateStore(app)
                    val owner = catalogScopeId() ?: scopeId(
                        store.botUserId.takeIf { it > 0L }
                            ?: credentials?.token?.substringBefore(':')?.toLongOrNull(),
                        store.pairedUserId,
                        store.pairedChatId,
                    )
                    if (owner != null) store.migrateLegacyCatalog(owner)
                    else if (store.videos.isNotEmpty() || store.deletedMessageKeys.isNotEmpty()) {
                        throw IllegalStateException("The legacy bot catalog has no verified account scope.")
                    }
                } catch (_: Exception) {
                    publish { copy(error = "Could not preserve the previous bot catalog before switching accounts.") }
                    return@execute
                }
            }
            if (!closeClient(app, clearAccount = switchingAccount)) return@execute
            connectInternal(app, value, persistCredentials = true)
        }
    }

    private fun connectInternal(context: Context, value: BotCredentials, persistCredentials: Boolean) {
        synchronized(lock) {
            catalogRequestGeneration++
            mutableState.value = mutableState.value.copy(catalogLoading = false, catalogHasMore = false)
        }
        var setupComplete = false
        try {
            val stateStore = BotPrivateStore(context)
            val storedFingerprint = stateStore.botTokenFingerprint
            val accountMatchesStoredCatalog = storedFingerprint == null || storedFingerprint == tokenFingerprint(value.token)
            if (!accountMatchesStoredCatalog) {
                val previousBotId = stateStore.botUserId.takeIf { it > 0L }
                    ?: credentials?.token?.substringBefore(':')?.toLongOrNull()
                val previousScope = scopeId(previousBotId, stateStore.pairedUserId, stateStore.pairedChatId)
                if (previousScope != null) stateStore.migrateLegacyCatalog(previousScope)
            }
            if (persistCredentials) BotCredentialsStore(context).save(value)
            legacyCatalogImportAllowed = accountMatchesStoredCatalog
            val restoredTombstones = if (accountMatchesStoredCatalog) stateStore.deletedMessageKeys else emptySet()
            val restoredBotUserId = stateStore.botUserId.takeIf { accountMatchesStoredCatalog } ?: 0L
            val restoredVideos = if (accountMatchesStoredCatalog) {
                val scope = scopeId(
                    restoredBotUserId.takeIf { it > 0L } ?: value.token.substringBefore(':').toLongOrNull(),
                    stateStore.pairedUserId, stateStore.pairedChatId,
                )
                startupRows(stateStore, restoredTombstones, scope)
            } else emptyList()
            setupComplete = accountMatchesStoredCatalog && stateStore.pairedUserId > 0L && stateStore.pairedChatId > 0L
            val dataRoot = ownRoot(context)
            File(dataRoot, "tdlib").mkdirs()
            File(dataRoot, "files").mkdirs()
            synchronized(lock) {
                credentials = value
                pendingNonce = stateStore.pendingNonce.takeIf {
                    it != null && System.currentTimeMillis() - stateStore.pendingCreatedMs in 0..PAIRING_NONCE_TTL_MS
                }
                pairedUserId = stateStore.pairedUserId.takeIf { accountMatchesStoredCatalog } ?: 0L
                pairedChatId = stateStore.pairedChatId.takeIf { accountMatchesStoredCatalog } ?: 0L
                botUserId = restoredBotUserId
                tombstonedMessages.clear()
                tombstonedMessages.addAll(restoredTombstones)
                pendingDeletions.clear()
                inboxRefreshInFlight = false
                inboxRefreshRequestId++
                inboxRefreshTimeout?.cancel(false)
                inboxRefreshTimeout = null
                videos.clear()
                restoredVideos.forEach {
                    videos[it.messageId] = it.copy(
                        needsForward = it.remoteFileId.isBlank(),
                        thumbnailFileId = 0,
                    )
                }
                restoredVideoMessages.clear()
                files.clear()
                frameCaptures.clear()
                resetThumbnailRequests()
                protectedSharedFiles.clear()
                deleteAfterLease.clear()
                chatTypes.clear()
                authStarted = false
                ready = false
                connectionHasBeenReady = false
                connectionIsReady = false
            }
            publish { BotInboxRecoveryPolicy.connectingState(this, setupComplete, restoredVideos).copy(needsReconnect = false, catalogLoading = false, catalogHasMore = false) }
            val key = stateStore.databaseKey()
            databaseKey = key
            Client.setLogMessageHandler(0) { _, _ ->
                // Native diagnostics can contain request data. Do not mirror TDLib logs or tokens.
            }
            runCatching {
                Client.execute(TdApi.SetLogStream(TdApi.LogStreamEmpty()))
                Client.execute(TdApi.SetLogVerbosityLevel(0))
            }
            val generation = synchronized(lock) { ++clientGeneration }
            authWatchdog?.cancel(false)
            authWatchdog = authScheduler.schedule({
                if (generation == clientGeneration && !ready) {
                    finishReconnectAttempt()
                    publish { copy(busy = false, connected = false, status = "연결 시간이 초과됐어요", error = "네트워크를 확인하고 다시 연결해 주세요.") }
                }
            }, 60, TimeUnit.SECONDS)
            val tdClient = Client.create(
                Client.ResultHandler { obj ->
                    if (obj is TdApi.UpdateAuthorizationState && obj.authorizationState is TdApi.AuthorizationStateClosed) {
                        closeLatches[generation]?.countDown()
                        io.execute { if (closingGeneration == generation) finishClosing(context) }
                    }
                    io.execute { if (generation == clientGeneration) onObject(context, obj) }
                },
                Client.ExceptionHandler {
                    if (generation == clientGeneration) {
                        finishReconnectAttempt()
                        publish { copy(busy = false, connected = false, error = "Telegram 연결을 시작하지 못했어요.") }
                    }
                },
                Client.ExceptionHandler {
                    if (generation == clientGeneration) {
                        finishReconnectAttempt()
                        publish { copy(busy = false, connected = false, error = "Telegram 내부 통신에 문제가 있어요.") }
                    }
                },
            )
            val waitingContext = synchronized(lock) {
                client = tdClient
                waitingParametersContext.also { waitingParametersContext = null }
            }
            if (waitingContext != null) initializeTdlib(waitingContext)
            // The initial state update will trigger setTdlibParameters in onObject below.
        } catch (_: UnsatisfiedLinkError) {
            publishConnectionFailure("연결하지 못했어요", "Telegram 구성 요소를 불러오지 못했어요. 앱을 다시 설치해 주세요.", setupComplete)
            closeClient(context, clearAccount = false)
        } catch (error: IllegalStateException) {
            if (error.message?.startsWith("The Telegram database key is damaged") == true) {
                publishConnectionFailure("연결 정보를 읽지 못했어요", "이전 Telegram 연결 정보를 읽지 못했어요. 저장된 인증 정보와 받은 영상은 보존했어요.", setupComplete)
            } else {
                publishConnectionFailure("연결하지 못했어요", "봇 연결 정보를 안전하게 읽지 못했어요. 저장된 인증 정보와 받은 영상은 보존했어요. Android 잠금을 해제한 뒤 다시 시도해 주세요.", setupComplete)
            }
            closeClient(context, clearAccount = false)
        } catch (_: Exception) {
            publishConnectionFailure("연결하지 못했어요", "봇 설정을 확인하고 다시 시도해 주세요.", setupComplete)
            closeClient(context, clearAccount = false)
        } finally {
            publish { BotInboxRecoveryPolicy.initialStateLoaded(this) }
        }
    }

    private fun publishConnectionFailure(status: String, error: String, setupCompleteFallback: Boolean) {
        publish {
            val paired = paired || (pairedUserId > 0L && pairedChatId > 0L) || setupCompleteFallback
            copy(
                status = status,
                busy = false,
                connected = false,
                paired = paired,
                setupComplete = setupComplete || paired,
                videos = synchronized(lock) { BotRuntime.videos.values.toList().ifEmpty { this.videos } },
                error = error,
            )
        }
    }

    @Volatile private var databaseKey: ByteArray? = null

    private fun onObject(context: Context, value: TdApi.Object) {
        when (value) {
            is TdApi.UpdateAuthorizationState -> when (val auth = value.authorizationState) {
                is TdApi.AuthorizationStateWaitTdlibParameters -> initializeTdlib(context)
                is TdApi.AuthorizationStateWaitPhoneNumber -> authenticateBot()
                is TdApi.AuthorizationStateReady -> onReady(context)
                is TdApi.AuthorizationStateClosed -> {
                    cancelInboxRefresh()
                    authWatchdog?.cancel(false); authWatchdog = null
                    ready = false
                    client = null
                    finishReconnectAttempt()
                    publish { copy(connected = false, busy = false, refreshing = false, status = "연결 해제됨") }
                }
            }
            is TdApi.UpdateConnectionState -> {
                val isConnectionReady = value.state is TdApi.ConnectionStateReady
                val recovered = synchronized(lock) {
                    val shouldRefresh = BotInboxRecoveryPolicy.shouldRefreshAfterReconnect(
                        hasBeenReady = connectionHasBeenReady,
                        wasReady = connectionIsReady,
                        isReady = isConnectionReady,
                    )
                    connectionIsReady = isConnectionReady
                    if (isConnectionReady) connectionHasBeenReady = true
                    shouldRefresh
                }
                if (isConnectionReady) {
                    if (ready) publish { copy(connected = true, busy = false, needsReconnect = false, status = "봇 연결됨") }
                    if (ready && interruptedThumbnails.isNotEmpty()) {
                        val interrupted = interruptedThumbnails.toList()
                        interruptedThumbnails.clear()
                        for (id in interrupted) {
                            val file = synchronized(lock) { files[id] } ?: continue
                            val row = videosReferencingThumbnail(id).firstOrNull {
                                it.chatId == pairedChatId && !isMessageBlocked(it.chatId, it.messageId)
                            } ?: continue
                            startThumbnailDownload(context, row, file)
                        }
                    }
                    if (recovered && ready) appContext?.let(::requestPairedChatSnapshot)
                } else if (ready) {
                    resetThumbnailRequests(disconnected = true)
                    cancelInboxRefresh()
                    publish { copy(connected = false, status = "Telegram 연결을 다시 시도하는 중") }
                }
            }
            is TdApi.UpdateUser -> {
                val ownUserId = botUserId.takeIf { it > 0L }
                    ?: credentials?.token?.substringBefore(':')?.toLongOrNull()
                if (value.user.id == ownUserId) updateBotIdentity(value.user)
            }
            is TdApi.UpdateNewChat -> {
                synchronized(lock) { chatTypes[value.chat.id] = value.chat.type }
                if (value.chat.id == pairedChatId) {
                    value.chat.lastMessage?.let { onNewMessage(context, it, "대화 스냅샷") }
                }
            }
            is TdApi.UpdateNewMessage -> {
                if (pairedChatId > 0L && value.message.chatId != pairedChatId) {
                    recordReceiveDiagnostic("${BotMediaClassifier.contentKind(value.message.content)} · 연결한 비공개 대화 외에서 수신돼 제외했어요.")
                }
                onNewMessage(context, value.message, "새 메시지 업데이트")
            }
            is TdApi.UpdateChatLastMessage -> {
                if (value.chatId == pairedChatId) {
                    val lastMessage = value.lastMessage
                    if (lastMessage == null) {
                        recordReceiveDiagnostic("최근 메시지 알림은 받았지만 메시지 내용은 비어 있어요.")
                    } else {
                        onNewMessage(context, lastMessage, "최근 메시지 업데이트")
                    }
                }
            }
            is TdApi.UpdateMessageContent -> onMessageContentChanged(context, value)
            is TdApi.UpdateFile -> {
                val thumbnailVideos = synchronized(lock) {
                    files[value.file.id] = value.file
                    transferErrors.remove(value.file.id)
                    activeRange[value.file.id]?.let { request ->
                        val local = value.file.local
                        val readyEnd = local.downloadOffset + local.downloadedPrefixSize
                        if (local.isDownloadingCompleted || (local.downloadOffset <= request.offset && readyEnd >= request.offset + request.limit)) {
                            activeRange.remove(value.file.id)
                        }
                    }
                    lock.notifyAll()
                    if (value.file.local.isDownloadingCompleted) {
                        interruptedThumbnails.remove(value.file.id)
                        thumbnailDownloads.complete(value.file.id)
                    }
                    if (value.file.local.isDownloadingCompleted && value.file.local.path.isNotBlank()) {
                        BotThumbnailPolicy.rowsForCompletedFile(videos.values.toList(), value.file.id)
                    } else emptyList()
                }
                observeFrameBytes(value.file)
                thumbnailVideos.forEach { cacheCompletedThumbnail(appContext, it, value.file) }
            }
            is TdApi.Error -> publish {
                copy(busy = false, error = when (value.code) {
                    401 -> "봇 token이 올바르지 않아요. @BotFather에서 token을 확인해 주세요."
                    else -> "Telegram 요청이 실패했어요. 연결 상태를 확인해 주세요."
                })
            }
        }
    }

    private fun initializeTdlib(context: Context) {
        val values = synchronized(lock) {
            if (authStarted) return
            val currentClient = client
            if (currentClient == null) {
                waitingParametersContext = context
                return
            }
            val value = credentials ?: return
            val key = databaseKey ?: return
            authStarted = true
            Triple(currentClient, value, key)
        }
        val root = ownRoot(context)
        sendOwned(values.first,
            TdApi.SetTdlibParameters(
                false,
                File(root, "tdlib").absolutePath,
                File(root, "files").absolutePath,
                values.third,
                true,
                true,
                true,
                false,
                values.second.apiId,
                values.second.apiHash,
                "ko",
                Build.MODEL.ifBlank { "Android" },
                "Android ${Build.VERSION.RELEASE}",
                "VideoAudio/1.15",
            ),
        ) { result -> if (result is TdApi.Error) authFailure(result.code) }
    }

    private fun authenticateBot() {
        val token = credentials?.token ?: return
        val owner = client ?: return
        sendOwned(owner, TdApi.CheckAuthenticationBotToken(token)) { result ->
            if (result is TdApi.Error) authFailure(result.code)
        }
    }

    private fun authFailure(code: Int) {
        cancelInboxRefresh()
        finishReconnectAttempt()
        publish {
            copy(
                busy = false,
                connected = false,
                status = "연결하지 못했어요",
                error = if (code == 401) "봇 token 또는 Telegram API credentials가 올바르지 않아요." else "Telegram 인증을 완료하지 못했어요. 설정을 확인해 주세요.",
                needsReconnect = true,
            )
        }
    }

    private fun onReady(context: Context) {
        ready = true
        finishReconnectAttempt()
        authWatchdog?.cancel(false)
        authWatchdog = null
        val saved = BotPrivateStore(context)
        val owner = client ?: return
        sendOwned(owner, TdApi.GetMe()) { result ->
            // A failed GetMe request must not erase identity already received through UpdateUser.
            if (result is TdApi.User) updateBotIdentity(result)
            publish {
                copy(
                    busy = false,
                    connected = true,
                    needsReconnect = false,
                    status = "봇 연결됨",
                    username = botUsername,
                    botName = botDisplayName,
                    pairingUrl = pendingNonce?.let { nonce -> botUsername?.let { "https://t.me/$it?start=$nonce" } },
                    paired = pairedUserId != 0L && pairedChatId != 0L,
                    setupComplete = pairedUserId > 0L && pairedChatId > 0L,
                    videos = synchronized(lock) { BotRuntime.videos.values.toList() },
                    error = null,
                )
            }
            if (saved.pairedUserId != 0L && saved.pairedChatId != 0L) {
                requestCachedFileRefresh(context)
                restoreThumbnailRemotes(context, synchronized(lock) {
                    videos.values.sortedWith(compareByDescending<BotVideo> { it.date }.thenByDescending { it.messageId }).take(METADATA_REFRESH_LIMIT)
                }, owner)
                requestPairedChatSnapshot(context)
            }
        }
    }

    /** GetMe and own-user updates share identity extraction without relying on an active alias. */
    private fun updateBotIdentity(user: TdApi.User) {
        synchronized(lock) {
            botUserId = user.id
            botDisplayName = user.firstName?.trim()?.takeIf(String::isNotBlank) ?: botDisplayName
            botUsername = user.usernames?.activeUsernames?.firstOrNull { it.isNotBlank() }
                ?: user.usernames?.editableUsername?.takeIf(String::isNotBlank)
                ?: botUsername
            publish {
                copy(
                    botName = botDisplayName,
                    username = botUsername,
                    pairingUrl = pendingNonce?.let { nonce -> botUsername?.let { "https://t.me/$it?start=$nonce" } },
                )
            }
        }
        val value = credentials
        if (value != null && legacyCatalogImportAllowed) {
            BotPrivateStore(appContext ?: return).apply {
                botUserId = user.id
                botTokenFingerprint = tokenFingerprint(value.token)
            }
        }
        appContext?.takeIf { pairedUserId > 0L && pairedChatId > 0L }?.let(::loadInitialCatalog)
    }

    fun pair(context: Context): String? {
        appContext = context.applicationContext
        if (!ready) {
            publish { copy(error = "먼저 봇에 연결해 주세요.") }
            return null
        }
        val username = botUsername
        if (username.isNullOrBlank()) {
            publish { copy(error = "봇 username을 확인한 뒤 다시 시도해 주세요.") }
            return null
        }
        val random = ByteArray(18).also(SecureRandom()::nextBytes)
        val nonce = Base64.encodeToString(random, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
        random.fill(0)
        val pairingUrl = "https://t.me/$username?start=$nonce"
        pendingNonce = nonce
        BotPrivateStore(context).apply { pendingNonce = nonce; pendingCreatedMs = System.currentTimeMillis() }
        publish {
            copy(
                pairingUrl = pairingUrl,
                paired = false,
                status = "Telegram에서 내 계정으로 시작을 눌러 연결하세요.",
                error = null,
            )
        }
        return pairingUrl
    }

    /** Rename one cached inbox card locally; no Telegram message is edited. */
    fun renameVideo(
        context: Context,
        video: BotVideo,
        title: String,
        onComplete: (String?) -> Unit = {},
    ) {
        val app = context.applicationContext
        appContext = app
        val customTitle = BotVideoTitlePolicy.normalize(title)

        io.execute {
            val scope = catalogScopeId()
            val store = BotPrivateStore(app)
            val catalogRow = if (scope != null) runCatching {
                store.catalogVideo(scope, video.chatId, video.messageId, legacyCatalogImportAllowed)
            }.getOrNull() else null
            val targetExists = synchronized(lock) {
                video.chatId > 0L && video.chatId == pairedChatId && video.messageId > 0L &&
                    !isMessageBlockedLocked(BotMessageKey(video.chatId, video.messageId)) &&
                    catalogRow?.chatId == video.chatId && catalogRow.messageId == video.messageId
            }
            if (!targetExists) {
                val error = "받은 영상 목록에서 이 항목을 찾지 못했어요. 새로고침한 뒤 다시 시도해 주세요."
                publish { copy(error = error) }
                mainHandler.post { onComplete(error) }
                return@execute
            }

            val persisted = try {
                val exactScope = scope ?: throw IllegalStateException("paired account unavailable")
                store.renameCatalogVideo(exactScope, video.chatId, video.messageId, customTitle, legacyCatalogImportAllowed)
            } catch (_: Exception) {
                null
            }
            if (persisted == null) {
                val error = "영상 제목을 저장하지 못했어요. 목록을 새로고침한 뒤 다시 시도해 주세요."
                publish { copy(error = error) }
                mainHandler.post { onComplete(error) }
                return@execute
            }

            val rows = synchronized(lock) {
                videos[video.messageId]?.takeIf { it.chatId == video.chatId }?.let {
                    videos[video.messageId] = it.copy(customTitle = persisted.customTitle)
                }
                mutableState.value.videos.map { row ->
                    if (row.chatId == video.chatId && row.messageId == video.messageId) row.copy(customTitle = persisted.customTitle) else row
                }
            }
            publish { copy(videos = rows, error = null) }
            mainHandler.post { onComplete(null) }
        }
    }

    /** Read only the paired chat's last-message snapshot; this is not a history request. */
    private fun requestPairedChatSnapshot(context: Context) {
        val chatId = pairedChatId
        val owner = client
        if (chatId <= 0L || owner == null) return
        recordReceiveDiagnostic("연결된 대화의 최근 메시지를 확인하고 있어요.")
        sendOwned(owner, TdApi.GetChat(chatId)) { result ->
            io.execute {
                if (client !== owner || pairedChatId != chatId) return@execute
                val chat = result as? TdApi.Chat
                if (chat == null || chat.id != chatId) {
                    logReceiveDiagnostic("snapshot result=${result.javaClass.simpleName} errorCode=${(result as? TdApi.Error)?.code ?: 0}")
                    recordReceiveDiagnostic("최근 메시지 조회를 확인할 수 없어 새 수신 업데이트를 기다리고 있어요.")
                    return@execute
                }
                val chatType = chat.type as? TdApi.ChatTypePrivate
                if (chatType == null || chatType.userId != pairedUserId) {
                    recordReceiveDiagnostic("연결된 대화 정보를 비공개 대화로 확인하지 못했어요.")
                    return@execute
                }
                synchronized(lock) { chatTypes[chat.id] = chat.type }
                val lastMessage = chat.lastMessage
                requestIndexedMessageMetadata(context, owner, chatId)
                if (lastMessage == null) {
                    recordReceiveDiagnostic("최근 메시지 내용을 조회하지 못해 새 수신 업데이트를 기다리고 있어요.")
                } else {
                    onNewMessage(context, lastMessage, "연결 후 최근 메시지 확인")
                }
            }
        }
    }

    /** Refresh only the paired chat snapshot and known inbox rows; this never scans chat history. */
    /**
     * TDLib authentication, independent of the network connection: it stays true while the network
     * drops, so a caller can tell "authenticated but offline" from "never connected".
     */
    internal fun isAuthenticated(): Boolean = ready

    /** Whether a client was ever built; false means only a fresh connect from saved settings helps. */
    internal fun hasClient(): Boolean = synchronized(lock) { client != null }

    /** Whether a reconnect/authentication attempt is running right now. */
    internal fun isReconnecting(): Boolean = synchronized(lock) {
        reconnectInFlight || (mutableState.value.busy && client != null && authWatchdog?.isDone == false)
    }

    /**
     * Starts the existing safe reconnect for an explicit playback retry, or joins the attempt that is
     * already running. It never creates a second client or a second request.
     *
     * This deliberately does not go through [refreshInbox], which refuses to reconnect while the
     * client is unauthenticated. The guard and generation mirror [refreshInbox] so duplicate requests
     * join instead of racing; the existing lease and close protection is untouched. The caller
     * observes [BotUiState] for the outcome and owns its own bounded wait, so no callback or polling
     * lives here.
     */
    internal fun reconnectForPlayback(context: Context): ReconnectStart {
        val app = context.applicationContext
        appContext = app
        val decision = synchronized(lock) {
            val ui = mutableState.value
            when {
                ui.busy && client != null && authWatchdog?.isDone == false -> ReconnectStart.JOINED
                reconnectInFlight -> ReconnectStart.JOINED
                closingClearAccount -> ReconnectStart.UNAVAILABLE
                else -> {
                    // Claim the shared guard with the same generation bump refreshInbox uses, so any
                    // concurrent reconnect observes that its attempt was superseded.
                    reconnectInFlight = true
                    reconnectRequestGeneration++
                    ReconnectStart.STARTED
                }
            }
        }
        // Nothing is actually reconnecting when it is unavailable, so no progress state is published.
        if (decision == ReconnectStart.UNAVAILABLE) return decision
        publish {
            copy(
                busy = true,
                connected = false,
                needsReconnect = false,
                status = "Telegram에 다시 연결하는 중",
                receiveDiagnostic = "재생을 위해 저장된 봇 설정으로 Telegram에 다시 연결하고 있어요.",
                error = null,
                videos = synchronized(lock) { BotRuntime.videos.values.toList().ifEmpty { videos } },
            )
        }
        if (decision == ReconnectStart.STARTED) {
            io.execute { runCatching { reconnectForInboxRefresh(app) } }
        }
        return decision
    }

    fun refreshInbox(context: Context) {
        val app = context.applicationContext
        appContext = app
        var request: InboxRefreshRequest? = null
        var shouldReconnect = false
        var diagnostic: String? = null
        var error: String? = null
        var clearRefreshing = false
        synchronized(lock) {
            val ui = mutableState.value
            when {
                inboxRefreshInFlight -> diagnostic = "받은 영상 새로고침을 진행하고 있어요."
                reconnectInFlight -> diagnostic = "Telegram 연결을 다시 시도하고 있어요."
                ui.busy && client != null && authWatchdog?.isDone == false ->
                    diagnostic = "Telegram 인증 연결을 진행하고 있어요."
                BotInboxRecoveryPolicy.shouldReconnectOnRefresh(
                    isConnected = ready && client != null && ui.connected,
                    reconnectInFlight = reconnectInFlight,
                ) -> {
                    reconnectInFlight = true
                    reconnectRequestGeneration++
                    shouldReconnect = true
                    diagnostic = "저장된 봇 설정과 받은 영상을 유지하며 Telegram에 다시 연결하고 있어요."
                }
                !ready || client == null || !ui.connected -> {
                    diagnostic = "저장된 봇 설정을 사용해 다시 연결하고 있어요."
                    error = "Telegram 봇에 연결한 뒤 다시 시도해 주세요."
                    clearRefreshing = true
                }
                pairedUserId <= 0L || pairedChatId <= 0L || !ui.paired -> {
                    diagnostic = "연결한 Telegram 계정을 확인해 주세요."
                    error = "먼저 내 Telegram 계정을 봇에 연결해 주세요."
                    clearRefreshing = true
                }
                ui.busy -> {
                    diagnostic = "봇 연결이 완료된 뒤 새로고침할 수 있어요."
                    error = "봇 연결이 끝난 뒤 다시 시도해 주세요."
                    clearRefreshing = true
                }
                System.currentTimeMillis() - lastInboxRefreshStartedMs < REFRESH_COOLDOWN_MS -> {
                    diagnostic = "잠시 후 다시 새로고침해 주세요."
                }
                else -> {
                    inboxRefreshInFlight = true
                    inboxRefreshRequestId += 1L
                    lastInboxRefreshStartedMs = System.currentTimeMillis()
                    val currentOwner = requireNotNull(client)
                    val requestId = inboxRefreshRequestId
                    request = InboxRefreshRequest(currentOwner, pairedChatId, pairedUserId, clientGeneration, requestId)
                    inboxRefreshTimeout?.cancel(false)
                    inboxRefreshTimeout = authScheduler.schedule({
                        finishInboxRefresh(
                            requestId,
                            "새로고침 응답을 받지 못했어요. 연결 상태를 확인해 주세요.",
                            "새로고침 시간이 초과됐어요. 연결 상태를 확인하고 다시 시도해 주세요.",
                        )
                    }, REFRESH_TIMEOUT_MS, TimeUnit.MILLISECONDS)
                }
            }
        }
        if (shouldReconnect) {
            publish {
                copy(
                    busy = true,
                    connected = false,
                    refreshing = false,
                    status = "Telegram에 다시 연결하는 중",
                    receiveDiagnostic = diagnostic ?: receiveDiagnostic,
                    error = null,
                    videos = synchronized(lock) { BotRuntime.videos.values.toList().ifEmpty { videos } },
                )
            }
            io.execute { reconnectForInboxRefresh(app) }
            return
        }
        val ticket = request
        if (ticket == null) {
            publish {
                copy(
                    refreshing = if (clearRefreshing) false else refreshing,
                    receiveDiagnostic = diagnostic ?: receiveDiagnostic,
                    error = error ?: this.error,
                )
            }
            return
        }

        publish { copy(refreshing = true, error = null, receiveDiagnostic = "최근 받은 영상 정보를 새로고침하고 있어요.") }
        try {
            sendOwned(ticket.owner, TdApi.GetChat(ticket.chatId)) { result ->
                io.execute {
                    if (!isCurrentInboxRefresh(ticket)) {
                        finishInboxRefresh(
                            ticket.requestId,
                            "연결이 바뀌어 새로고침을 중단했어요.",
                            "Telegram 연결이 바뀌어 새로고침을 완료하지 못했어요.",
                        )
                        return@execute
                    }
                    val chat = result as? TdApi.Chat
                    if (chat == null || chat.id != ticket.chatId) {
                        logReceiveDiagnostic("refresh chat result=${result.javaClass.simpleName} errorCode=${(result as? TdApi.Error)?.code ?: 0}")
                        finishInboxRefresh(
                            ticket.requestId,
                            "Telegram에서 최근 메시지를 확인하지 못했어요.",
                            "최근 메시지를 새로고침하지 못했어요. 연결 상태를 확인해 주세요.",
                        )
                        return@execute
                    }
                    val privateChat = chat.type as? TdApi.ChatTypePrivate
                    if (privateChat == null || privateChat.userId != ticket.userId) {
                        finishInboxRefresh(
                            ticket.requestId,
                            "연결한 계정의 비공개 대화를 확인하지 못했어요.",
                            "연결한 Telegram 계정의 비공개 대화를 확인할 수 없어요.",
                        )
                        return@execute
                    }
                    synchronized(lock) { chatTypes[chat.id] = chat.type }
                    chat.lastMessage?.let { onNewMessage(app, it, "목록 새로고침", metadataRefresh = true) }

                    // Refresh stable remote identifiers and only request bounded thumbnail bytes.
                    requestCachedFileRefresh(app, forceRefresh = true)
                    val rows = synchronized(lock) {
                        videos.values.filter {
                            it.chatId == ticket.chatId && !isMessageBlockedLocked(BotMessageKey(it.chatId, it.messageId))
                        }.sortedWith(compareByDescending<BotVideo> { it.date }.thenByDescending { it.messageId })
                            .take(METADATA_REFRESH_LIMIT)
                    }
                    restoreThumbnailRemotes(app, rows, ticket.owner)
                    requestIndexedMessageMetadata(app, ticket.owner, ticket.chatId, forceRefresh = true) { successful, total ->
                        if (isCurrentInboxRefresh(ticket)) {
                            val (completed, refreshError) = when {
                                total == 0 && chat.lastMessage == null ->
                                    "최근 메시지가 없어요. 저장된 영상도 없어요." to null
                                total == 0 ->
                                    "최근 메시지를 확인했어요. 다시 가져올 저장된 영상 정보가 없어요." to null
                                successful == 0 ->
                                    "최근 메시지는 확인했지만 저장된 영상 정보 응답을 받지 못했어요." to
                                        "일부 영상 정보를 새로고침하지 못했어요. 연결 상태를 확인해 주세요."
                                successful < total ->
                                    "최근 메시지와 일부 저장된 영상 정보를 확인했어요." to
                                        "몇 개 영상 정보를 새로고침하지 못했어요. 다시 시도해 주세요."
                                chat.lastMessage == null ->
                                    "최근 메시지가 없어요. 저장된 영상 정보를 새로 확인했어요." to null
                                else ->
                                    "최근 메시지와 저장된 영상 정보를 새로 확인했어요." to null
                            }
                            finishInboxRefresh(ticket.requestId, completed, refreshError)
                        }
                    }
                }
            }
        } catch (_: Exception) {
            finishInboxRefresh(
                ticket.requestId,
                "새로고침을 시작하지 못했어요. 연결 상태를 확인해 주세요.",
                "새로고침을 시작하지 못했어요. 잠시 후 다시 시도해 주세요.",
            )
        }
    }

    /** Retry the existing paired account without clearing its credentials, pairing, or inbox. */
    private fun reconnectForInboxRefresh(context: Context) {
        var keepReconnectGuard = false
        try {
            val value = credentials ?: when (val result = runCatching { BotCredentialsStore(context).loadResult() }
                .getOrElse { BotCredentialsReadResult.Unreadable }) {
                is BotCredentialsReadResult.Available -> result.credentials.also { credentials = it }
                BotCredentialsReadResult.Missing, BotCredentialsReadResult.Unreadable -> {
                    publish {
                        copy(
                            busy = false,
                            connected = false,
                            paired = paired || pairedUserId > 0L && pairedChatId > 0L,
                            setupComplete = setupComplete || paired,
                            videos = synchronized(lock) { BotRuntime.videos.values.toList().ifEmpty { videos } },
                            status = "연결 정보를 확인하지 못했어요",
                            error = "저장된 봇 설정을 찾거나 읽을 수 없어요. 설정에서 인증 정보를 확인해 주세요. pairing과 받은 영상은 보존돼 있어요.",
                            needsReconnect = true,
                        )
                    }
                    return
                }
            }
            val state = synchronized(lock) {
                val hasLeases = playbackLeases.isNotEmpty() || saveLeases.isNotEmpty()
                if (hasLeases && client == null && !closingClearAccount) {
                    pendingReconnectContext = context.applicationContext
                }
                Triple(hasLeases, closingClearAccount, client)
            }
            val leasedClient = state.third
            if (state.first && leasedClient != null && !state.second) {
                keepReconnectGuard = true
                val (requestGeneration, clientGenerationAtRequest) = synchronized(lock) {
                    reconnectRequestGeneration to clientGeneration
                }
                leasedClient.send(TdApi.SetNetworkType(TdApi.NetworkTypeOther())) { result ->
                    io.execute {
                        val current = synchronized(lock) {
                            reconnectRequestGeneration == requestGeneration &&
                                clientGeneration == clientGenerationAtRequest && client === leasedClient
                        }
                        if (!current) return@execute
                        finishReconnectAttempt(requestGeneration)
                        if (result is TdApi.Error) {
                            publish {
                                copy(
                                    busy = false,
                                    connected = false,
                                    paired = paired || pairedUserId > 0L && pairedChatId > 0L,
                                    setupComplete = setupComplete || paired,
                                    videos = synchronized(lock) { BotRuntime.videos.values.toList().ifEmpty { videos } },
                                    status = "네트워크 연결을 다시 확인하지 못했어요",
                                    error = "재생 또는 저장을 유지하며 Telegram 복구를 요청하지 못했어요. 잠시 후 다시 새로고침해 주세요.",
                                    needsReconnect = true,
                                )
                            }
                        } else {
                            publish {
                                copy(
                                    busy = false,
                                    status = "Telegram 네트워크 복구를 요청했어요",
                                    receiveDiagnostic = "재생 또는 저장을 유지하며 Telegram 네트워크 복구를 요청했어요.",
                                    error = null,
                                )
                            }
                        }
                    }
                }
                authScheduler.schedule({
                    if (finishReconnectAttempt(requestGeneration)) {
                        publish {
                            copy(
                                busy = false,
                                connected = false,
                                status = "Telegram 네트워크 복구 응답이 늦어지고 있어요",
                                error = "재생 또는 저장은 유지되고 있어요. 연결 상태를 확인한 뒤 다시 새로고침해 주세요.",
                                needsReconnect = true,
                            )
                        }
                    }
                }, RECONNECT_TIMEOUT_MS, TimeUnit.MILLISECONDS)
                return
            }
            if (state.first && state.third == null && !state.second) {
                keepReconnectGuard = true
                publish {
                    copy(
                        busy = false,
                        connected = false,
                        status = "재생 또는 저장이 끝나면 다시 연결해요",
                        receiveDiagnostic = "재생 또는 저장은 계속돼요. 작업이 끝나면 저장된 봇 설정으로 자동 재연결할게요.",
                        error = null,
                        needsReconnect = true,
                    )
                }
                return
            }
            if (state.first || state.second) {
                publish {
                    copy(
                        busy = false,
                        connected = false,
                        paired = paired || pairedUserId > 0L && pairedChatId > 0L,
                        setupComplete = setupComplete || paired,
                        status = "연결을 다시 시도할 수 없어요",
                        error = if (state.second) {
                            "연결 초기화가 진행 중이라 다시 연결하지 않았어요. 받은 영상은 보존돼 있어요."
                        } else {
                            "봇 영상 재생이나 저장이 끝난 뒤 다시 새로고침해 주세요. 받은 영상은 보존돼 있어요."
                        },
                        needsReconnect = true,
                    )
                }
                return
            }
            if (!closeClient(context, clearAccount = false)) return
            connectInternal(context, value, persistCredentials = false)
            keepReconnectGuard = synchronized(lock) { client != null && !ready && authWatchdog?.isDone == false }
        } catch (error: Exception) {
            val interrupted = error is InterruptedException
            if (interrupted) Thread.currentThread().interrupt()
            publish {
                copy(
                    busy = false,
                    connected = false,
                    paired = paired || pairedUserId > 0L && pairedChatId > 0L,
                    setupComplete = setupComplete || paired,
                    videos = synchronized(lock) { BotRuntime.videos.values.toList().ifEmpty { videos } },
                    status = "다시 연결하지 못했어요",
                    error = if (interrupted) {
                        "Telegram 다시 연결을 기다리는 중 중단됐어요. 저장된 연결 정보와 받은 영상은 보존했어요."
                    } else {
                        "Telegram에 다시 연결하지 못했어요. 저장된 연결 정보와 받은 영상은 보존했어요."
                    },
                    needsReconnect = true,
                )
            }
        } finally {
            if (!keepReconnectGuard) finishReconnectAttempt()
        }
    }

    private fun finishReconnectAttempt(expectedGeneration: Long? = null): Boolean = synchronized(lock) {
        if (expectedGeneration != null && reconnectRequestGeneration != expectedGeneration) return@synchronized false
        reconnectInFlight = false
        reconnectRequestGeneration++
        lock.notifyAll()
        true
    }

    private fun resumePendingReconnectAfterLease() {
        val context = synchronized(lock) {
            if (playbackLeases.isNotEmpty() || saveLeases.isNotEmpty() || closingClearAccount) null
            else pendingReconnectContext.also { pendingReconnectContext = null }
        } ?: return
        io.execute { reconnectForInboxRefresh(context) }
    }

    private fun isCurrentInboxRefresh(request: InboxRefreshRequest): Boolean = synchronized(lock) {
        inboxRefreshInFlight && BotInboxRecoveryPolicy.isCurrentRefresh(
            requestOwnerIsCurrent = client === request.owner,
            requestGeneration = request.generation,
            currentGeneration = clientGeneration,
            requestId = request.requestId,
            currentRequestId = inboxRefreshRequestId,
            requestChatId = request.chatId,
            currentChatId = pairedChatId,
            requestUserId = request.userId,
            currentUserId = pairedUserId,
            ready = ready,
        )
    }

    private fun finishInboxRefresh(requestId: Long, diagnostic: String, error: String?) {
        val finished = synchronized(lock) {
            if (!inboxRefreshInFlight || inboxRefreshRequestId != requestId) false
            else {
                inboxRefreshInFlight = false
                inboxRefreshTimeout?.cancel(false)
                inboxRefreshTimeout = null
                lock.notifyAll()
                true
            }
        }
        if (finished) publish { copy(refreshing = false, receiveDiagnostic = diagnostic, error = error) }
    }

    private fun cancelInboxRefresh() {
        val requestId = synchronized(lock) { inboxRefreshRequestId.takeIf { inboxRefreshInFlight } } ?: return
        finishInboxRefresh(
            requestId,
            "Telegram 연결이 바뀌어 새로고침을 중단했어요.",
            "Telegram 연결이 바뀌어 새로고침을 완료하지 못했어요.",
        )
    }

    private fun onMessageContentChanged(context: Context, update: TdApi.UpdateMessageContent) {
        if (update.chatId != pairedChatId || pairedChatId <= 0L || isMessageBlocked(update.chatId, update.messageId)) return
        recordReceiveDiagnostic("메시지 내용 업데이트 수신 · ${BotMediaClassifier.contentKind(update.newContent)} · 메시지 확인 중이에요.")
        val owner = client ?: run {
            recordReceiveDiagnostic("메시지 내용은 갱신됐지만 봇 연결을 확인할 수 없어요.")
            return
        }
        sendOwned(owner, TdApi.GetMessage(update.chatId, update.messageId)) { result ->
            io.execute {
                if (client !== owner) return@execute
                val message = result as? TdApi.Message
                if (message == null) {
                    logReceiveDiagnostic("content-refresh result=${result.javaClass.simpleName} errorCode=${(result as? TdApi.Error)?.code ?: 0}")
                    recordReceiveDiagnostic("메시지 내용 업데이트 후 원본 메시지를 조회하지 못했어요.")
                } else {
                    onNewMessage(context, message, "메시지 내용 업데이트 조회")
                }
            }
        }
    }

    /** Refresh metadata only for already indexed rows; never scans chat history or downloads media. */
    /** Called only for composed inbox items whose full preview could not be decoded. */
    internal fun requestVisibleThumbnail(video: BotVideo) {
        val generation = clientGeneration
        io.execute {
            if (generation != clientGeneration || !ready || video.chatId != pairedChatId) return@execute
            val current = synchronized(lock) { videos[video.messageId] } ?: return@execute
            if (current.chatId != video.chatId || current.remoteFileId != video.remoteFileId ||
                current.thumbnailPath != video.thumbnailPath || thumbnailDownloads.active(current.thumbnailFileId) ||
                isMessageBlocked(current.chatId, current.messageId)) return@execute
            thumbnailRefresh.offer(video.messageId, android.os.SystemClock.elapsedRealtime())
            drainVisibleThumbnails()
        }
    }

    private fun drainVisibleThumbnails() {
        if (visibleBatch != null || !ready) return
        val owner = client ?: return
        val context = appContext ?: return
        val ids = thumbnailRefresh.take(METADATA_REFRESH_CONCURRENCY)
        if (ids.isEmpty()) return
        val batch = Any()
        visibleBatch = batch
        fun finish() {
            if (visibleBatch !== batch) return
            visibleBatch = null
            drainVisibleThumbnails()
        }
        authScheduler.schedule({ io.execute { finish() } }, 30L, TimeUnit.SECONDS)
        requestIndexedMessageMetadata(context, owner, pairedChatId, visibleIds = ids) { _, _ -> finish() }
    }

    private fun requestIndexedMessageMetadata(
        context: Context,
        owner: Client,
        chatId: Long,
        forceRefresh: Boolean = false,
        visibleIds: List<Long>? = null,
        onComplete: ((successful: Int, total: Int) -> Unit)? = null,
    ) {
        if (!ready || client !== owner || pairedChatId != chatId) return
        val indexed = synchronized(lock) {
            val rows = visibleIds?.mapNotNull { id ->
                videos[id]?.takeIf {
                    it.chatId == chatId && !isMessageBlockedLocked(BotMessageKey(chatId, id)) &&
                        !thumbnailDownloads.active(it.thumbnailFileId)
                }
            } ?: BotInboxDeletionPolicy.refreshRows(
                videos.values.sortedWith(compareByDescending<BotVideo> { it.date }.thenByDescending { it.messageId }),
                chatId, tombstonedMessages + pendingDeletions.flatten(), METADATA_REFRESH_LIMIT,
            )
            (if (forceRefresh) rows else BotThumbnailPolicy.rowsNeedingMetadata(rows) {
                BotVideoThumbnailData.hasRenderableCache(context, it.thumbnailPath)
            })
        }
        val now = android.os.SystemClock.elapsedRealtime()
        indexed.forEach { thumbnailRefresh.queried(it.messageId, now) }
        if (indexed.isEmpty()) {
            onComplete?.invoke(0, 0)
            return
        }
        val nextIndex = AtomicInteger(0)
        val active = AtomicInteger(0)
        val remaining = AtomicInteger(indexed.size)
        val successful = AtomicInteger(0)
        lateinit var pump: () -> Unit
        pump = {
            while (active.get() < METADATA_REFRESH_CONCURRENCY) {
                val index = nextIndex.getAndIncrement()
                if (index >= indexed.size) break
                val video = indexed[index]
                active.incrementAndGet()
                sendOwned(owner, TdApi.GetMessage(chatId, video.messageId)) { result ->
                    io.execute {
                        try {
                            if (!ready || client !== owner || pairedChatId != chatId) return@execute
                            val message = result as? TdApi.Message ?: return@execute
                            if (message.chatId != chatId || message.id != video.messageId) return@execute
                            successful.incrementAndGet()
                            if (synchronized(lock) {
                                    val key = BotMessageKey(chatId, video.messageId)
                                    val current = videos[video.messageId]
                                    current == null || current.chatId != video.chatId ||
                                        current.remoteFileId != video.remoteFileId || isMessageBlockedLocked(key)
                                }) return@execute
                            onNewMessage(context, message, "저장된 미리보기 정보 확인", metadataRefresh = true)
                        } finally {
                            active.decrementAndGet()
                            if (remaining.decrementAndGet() == 0) onComplete?.invoke(successful.get(), indexed.size)
                            else pump()
                        }
                    }
                }
            }
        }
        pump()
    }

    private fun recordReceiveDiagnostic(value: String) {
        logReceiveDiagnostic(value)
        publish { copy(receiveDiagnostic = value) }
    }

    private fun logReceiveDiagnostic(value: String) {
        val flags = appContext?.applicationInfo?.flags ?: return
        if (flags and ApplicationInfo.FLAG_DEBUGGABLE != 0) Log.i(RECEIVE_LOG_TAG, value)
    }

    private fun onNewMessage(
        context: Context,
        message: TdApi.Message,
        source: String = "새 메시지 업데이트",
        metadataRefresh: Boolean = false,
    ) {
        val contentKind = BotMediaClassifier.contentKind(message.content)
        val fromPairedChat = pairedChatId > 0L && message.chatId == pairedChatId
        val knownChatType = synchronized(lock) { chatTypes[message.chatId] }
        logReceiveDiagnostic(
            "event=$source content=${message.content?.javaClass?.simpleName ?: "null"} " +
                "senderKind=${message.senderId?.javaClass?.simpleName ?: "null"} " +
                "chatKind=${knownChatType?.javaClass?.simpleName ?: "unknown"} " +
                "pairedChat=$fromPairedChat outgoing=${message.isOutgoing} saveAllowed=${message.canBeSaved}",
        )
        if (message.isOutgoing) {
            if (fromPairedChat && !metadataRefresh) recordReceiveDiagnostic("$source · $contentKind · 보낸 메시지라 제외했어요.")
            return
        }
        if (message.chatId <= 0L) {
            if (fromPairedChat && !metadataRefresh) recordReceiveDiagnostic("$source · 개인 대화 메시지가 아니어서 제외했어요.")
            return
        }
        val sender = (message.senderId as? TdApi.MessageSenderUser)?.userId ?: run {
            if (fromPairedChat && !metadataRefresh) recordReceiveDiagnostic("$source · 사용자 발신이 아닌 메시지예요.")
            return
        }
        val chatType = synchronized(lock) { chatTypes[message.chatId] }
        if (chatType == null) {
            if (fromPairedChat && !metadataRefresh) recordReceiveDiagnostic("$source · 대화 유형 정보를 확인하지 못했어요.")
            return
        }
        if (chatType !is TdApi.ChatTypePrivate) {
            if (fromPairedChat && !metadataRefresh) recordReceiveDiagnostic("$source · 비공개 대화가 아니라서 제외했어요.")
            return
        }
        if (chatType.userId != sender) {
            if (fromPairedChat && !metadataRefresh) recordReceiveDiagnostic("$source · 대화 발신자가 일치하지 않아요.")
            return
        }
        if (isMessageBlocked(message.chatId, message.id)) {
            if (!metadataRefresh) recordReceiveDiagnostic("$source · 삭제된 영상의 이전 업데이트를 무시했어요.")
            return
        }
        val text = (message.content as? TdApi.MessageText)?.text?.text.orEmpty().trim()
        val store = BotPrivateStore(context)
        val nonce = pendingNonce
        if (sender == message.chatId && BotInboxPolicy.pairingMatches(text, nonce, store.pendingCreatedMs, System.currentTimeMillis())) {
            pairedUserId = sender
            pairedChatId = message.chatId
            pendingNonce = null
            BotPrivateStore(context).apply {
                this.pendingNonce = null
                this.pendingCreatedMs = 0L
                this.pairedUserId = sender
                this.pairedChatId = message.chatId
                this.botUserId = BotRuntime.botUserId
                this.botTokenFingerprint = credentials?.token?.let(::tokenFingerprint)
            }
            publish {
                copy(
                paired = true,
                setupComplete = credentials != null && pairedUserId > 0L && pairedChatId > 0L,
                pairingUrl = null,
                    status = "내 Telegram 계정이 연결됐어요.",
                    receiveDiagnostic = "계정 연결 메시지를 확인했어요.",
                    error = null,
                )
            }
            loadInitialCatalog(context)
            return
        }
        if (!BotInboxPolicy.acceptsPairedPrivateIncoming(
                sender, message.chatId, pairedUserId, pairedChatId, privateChat = true, outgoing = message.isOutgoing,
            )) {
            if (fromPairedChat) recordReceiveDiagnostic("$source · $contentKind · 연결한 계정의 메시지가 아니어서 제외했어요.")
            return
        }
        val scope = catalogScopeId() ?: return
        if (fromPairedChat && !metadataRefresh) recordReceiveDiagnostic("$source · $contentKind · 영상 형식 확인 중이에요.")
        val media = BotMediaClassifier.classify(message.content)
        if (media == null) {
            if (metadataRefresh) return
            val textContent = message.content as? TdApi.MessageText
            if (textContent != null && BotInboxPolicy.containsPrivatePostLink(textContent.text.text)) {
                recordReceiveDiagnostic("$source · 텍스트 메시지 · 링크만 있어 제외했어요.")
                publish { copy(error = "비공개 게시물 링크만으로는 영상을 받을 수 없어요. 원본 게시물에서 영상 자체를 봇에게 전달해 주세요.") }
            } else {
                val explanation = BotMediaClassifier.rejectionReason(message.content)
                if (explanation != null) {
                    recordReceiveDiagnostic("$source · $contentKind · 지원되는 영상 파일을 찾지 못했어요.")
                    publish { copy(error = explanation) }
                } else {
                    recordReceiveDiagnostic("$source · $contentKind · 영상 메시지가 아니어서 목록에 추가하지 않았어요.")
                }
            }
            return
        }
        if (!BotInboxPolicy.acceptsVideo(
                sender, message.chatId, pairedUserId, pairedChatId, privateChat = true,
                outgoing = message.isOutgoing, canBeSaved = message.canBeSaved,
        )) {
            if (metadataRefresh) return
            recordReceiveDiagnostic("$source · $contentKind · Telegram 보호 설정으로 제외했어요.")
            publish { copy(error = "이 영상은 Telegram에서 보호되어 재생할 수 없어요.") }
            return
        }
        val video = BotVideo(
            fileId = media.file.id,
            chatId = message.chatId,
            messageId = message.id,
            name = media.name,
            bytes = BotMediaClassifier.listedFileSize(media.file),
            durationSeconds = media.durationSeconds,
            date = message.date.toLong(),
            remoteFileId = media.file.remote?.id.orEmpty(),
            mimeType = media.mimeType,
            thumbnailRemoteFileId = media.thumbnailFile?.remote?.id.orEmpty(),
            thumbnailFileId = media.thumbnailFile?.id ?: 0,
            thumbnailBase64 = BotVideoThumbnailData.encodeMini(media.minithumbnail),
        )
        val admitted = synchronized(lock) {
            val key = BotMessageKey(video.chatId, video.messageId)
            if (scope != catalogScopeId() || isMessageBlockedLocked(key)) return
            val previous = videos[video.messageId]
            val mergedVideo = video.mergeThumbnailMetadata(previous)
            // A reconnect forgets in-memory tombstones. Make the scoped catalog commit the
            // admission decision before any file, UI row or playback observer sees the message.
            val accepted = try {
                store.upsertCatalogVideo(scope, mergedVideo, legacyCatalogImportAllowed)
            } catch (_: Exception) {
                publish { copy(error = "받은 영상을 저장하지 못했어요. 잠시 후 다시 시도해 주세요.") }
                return
            }
            if (!accepted || scope != catalogScopeId()) return
            files[video.fileId] = media.file
            videos[video.messageId] = mergedVideo
            restoredVideoMessages += video.messageId
            deleteAfterLease.remove(video.fileId)
            if (video.thumbnailFileId > 0) deleteAfterLease.remove(video.thumbnailFileId)
            lock.notifyAll()
            val duplicate = previous?.fileId == video.fileId && video.fileId > 0
            val diagnostic = if (metadataRefresh) "저장된 영상의 미리보기 정보를 새로 확인했어요."
                else if (duplicate) "$source · $contentKind · 이미 목록에 등록된 메시지예요."
                else "$source · $contentKind · 영상 목록에 추가했어요."
            if (!metadataRefresh) logReceiveDiagnostic(diagnostic)
            publish {
                copy(
                    videos = BotRuntime.videos.values.toList(),
                    status = if (duplicate || metadataRefresh) status else "새 영상이 도착했어요.",
                    receiveDiagnostic = if (metadataRefresh) receiveDiagnostic else diagnostic,
                    error = if (metadataRefresh) error else null,
                )
            }
            mergedVideo to previous?.thumbnailPath
        }
        val (mergedVideo, previousThumbnail) = admitted
        previousThumbnail?.takeIf { it != mergedVideo.thumbnailPath }?.let(::deleteThumbnailCache)
        if (scope == catalogScopeId() && !BotVideoThumbnailData.hasRenderableCache(context, mergedVideo.thumbnailPath)) {
            media.thumbnailFile?.let { startThumbnailDownload(context, mergedVideo, it) }
        }
    }

    private fun constantTimeEquals(left: String, right: String): Boolean {
        val a = left.toByteArray(Charsets.UTF_8)
        val b = right.toByteArray(Charsets.UTF_8)
        return java.security.MessageDigest.isEqual(a, b)
    }

    private fun isMessageBlocked(chatId: Long, messageId: Long): Boolean = synchronized(lock) {
        isMessageBlockedLocked(BotMessageKey(chatId, messageId))
    }

    private fun isMessageBlockedLocked(key: BotMessageKey): Boolean =
        key in tombstonedMessages || pendingDeletions.any { key in it }

    /** Remove selected inbox rows locally. This never asks Telegram to delete remote messages. */
    fun removeVideos(context: Context, messageIds: Set<Long>, onComplete: (String?) -> Unit = {}) {
        val app = context.applicationContext
        appContext = app
        val ids = messageIds.filterTo(mutableSetOf()) { it > 0L }
        if (ids.isEmpty()) {
            mainHandler.post { onComplete("삭제할 영상을 선택해 주세요.") }
            return
        }

        val error = "영상을 삭제하지 못했어요. 잠시 후 다시 시도해 주세요."
        val request = synchronized(lock) {
            val scope = catalogScopeId() ?: return@synchronized null
            val keys = BotInboxDeletionPolicy.keys(pairedChatId, ids)
            pendingDeletions.add(keys)
            Triple(scope, pairedChatId, keys)
        }
        if (request == null) {
            mainHandler.post { onComplete(error) }
            return
        }
        val (scope, chatId, keys) = request
        io.execute {
            try {
                val store = BotPrivateStore(app)
                val cleanup = synchronized(lock) {
                    check(scope == catalogScopeId() && pendingDeletions.any { it === keys })
                    val persistedRemoved = store.deleteCatalogVideos(scope, chatId, ids, legacyCatalogImportAllowed)
                    // The committed catalog is authoritative. Mirror the tombstone for older startup paths.
                    runCatching { store.removeVideos(chatId, ids) }.onFailure {
                        logReceiveDiagnostic("저장된 영상 삭제 기록을 이전 보관함에 반영하지 못했어요.")
                    }
                    val removedFromRuntime = videos.values.filter { BotMessageKey(it.chatId, it.messageId) in keys }
                    val removedByKey = (persistedRemoved + removedFromRuntime)
                        .associateBy { BotMessageKey(it.chatId, it.messageId) }.values.toList()
                    keys.forEach { key ->
                        if (videos[key.messageId]?.chatId == key.chatId) videos.remove(key.messageId)
                        restoredVideoMessages.remove(key.messageId)
                    }
                    tombstonedMessages.addAll(keys)

                    val remainingRows = videos.values.toList()
                    val stillReferenced = remainingRows.asSequence()
                        .flatMap { sequenceOf(it.fileId, it.thumbnailFileId) }
                        .filter { it > 0 }
                        .toSet()
                    val candidateFiles = removedByKey.asSequence()
                        .flatMap { sequenceOf(it.fileId, it.thumbnailFileId) }
                        .filter { it > 0 }
                        .toSet()
                    val deleteNow = mutableSetOf<Int>()
                    candidateFiles.forEach { fileId ->
                        if (fileId in stillReferenced) {
                            protectedSharedFiles += fileId
                            deleteAfterLease -= fileId
                        } else {
                            protectedSharedFiles -= fileId
                            if (hasActiveFileLeaseLocked(fileId)) deleteAfterLease += fileId
                            else {
                                deleteAfterLease -= fileId
                                deleteNow += fileId
                            }
                        }
                    }
                    val remainingThumbnailPaths = remainingRows.mapNotNullTo(mutableSetOf()) { it.thumbnailPath }
                    val thumbnailPaths = removedByKey.mapNotNull { it.thumbnailPath }
                        .filterNot { it in remainingThumbnailPaths }.distinct()
                    pendingDeletions.removeAll { it === keys }
                    publish { copy(videos = remainingRows, error = null) }
                    lock.notifyAll()
                    deleteNow.toList() to thumbnailPaths
                }

                if (scope == catalogScopeId()) {
                    cleanup.second.forEach(::deleteThumbnailCache)
                    cleanup.first.forEach { fileId -> runCatching { deleteLocalFile(fileId) } }
                }
                mainHandler.post { onComplete(null) }
            } catch (_: Exception) {
                synchronized(lock) {
                    pendingDeletions.removeAll { it === keys }
                    if (scope == catalogScopeId()) publish { copy(videos = BotRuntime.videos.values.toList(), error = error) }
                    lock.notifyAll()
                }
                mainHandler.post { onComplete(error) }
            }
        }
    }

    private fun hasActiveFileLeaseLocked(fileId: Int): Boolean =
        fileId in saveLeases || (playbackLeases[fileId] ?: 0) > 0

    private fun shouldDeleteReleasedFileLocked(fileId: Int): Boolean {
        if (hasActiveFileLeaseLocked(fileId) || fileId in protectedSharedFiles) return false
        deleteAfterLease.remove(fileId)
        return true
    }

    @Volatile private var playbackResolutionDeadline: Runnable? = null

    fun play(context: Context, video: BotVideo, startPositionMs: Long = 0L) {
        cancelPendingPlayback()
        val requestGeneration = playbackRequestGeneration.issue()
        val completed = AtomicBoolean(false)
        StreamPlayback.beginBotResolution(context, video, startPositionMs)
        lateinit var deadline: Runnable
        fun finish(): Boolean {
            if (!playbackRequestGeneration.isCurrent(requestGeneration) || !completed.compareAndSet(false, true)) return false
            mainHandler.removeCallbacks(deadline)
            if (playbackResolutionDeadline === deadline) playbackResolutionDeadline = null
            return true
        }
        fun fail(message: String) {
            mainHandler.post {
                if (finish()) StreamPlayback.failBotResolution(video.fileId, message)
            }
        }
        deadline = Runnable {
            if (finish()) StreamPlayback.failBotResolution(video.fileId, "봇 연결이 변경되어 영상을 재생하지 못했어요. 다시 시도해 주세요.")
        }
        playbackResolutionDeadline = deadline
        mainHandler.postDelayed(deadline, BotPlaybackTestHooks.resolutionTimeoutMs ?: RECONNECT_TIMEOUT_MS)
        val resolved: (BotVideo) -> Unit = { selected ->
            mainHandler.post {
                if (!finish()) return@post
                if (ready && !isMessageBlocked(selected.chatId, selected.messageId)) {
                    runCatching { StreamPlayback.playBot(context, selected, startPositionMs) }.onFailure {
                        AppDiagnostics.failure("bot-playback-start", it)
                        StreamPlayback.failBotResolution(selected.fileId, "Could not start bot playback. Try again.")
                    }
                } else {
                    StreamPlayback.failBotResolution(video.fileId, "Could not start bot playback. Try again.")
                }
            }
        }
        io.execute {
            try {
                val override = BotPlaybackTestHooks.resolver
                if (override != null) override.resolve(context.applicationContext, video, ::fail, resolved)
                else resolveVideoFile(context.applicationContext, video, reportFailure = false,
                    cancelled = { completed.get() || !playbackRequestGeneration.isCurrent(requestGeneration) },
                    onFailure = ::fail, onResolved = resolved)
            } catch (error: Exception) {
                AppDiagnostics.failure("bot-playback-resolve", error)
                fail("Could not resolve bot playback. Try again.")
            }
        }
    }

    /** Invalidate pending media resolution when the user stops or switches playback sources. */
    internal fun cancelPendingPlayback() {
        playbackRequestGeneration.invalidate()
        playbackResolutionDeadline?.let(mainHandler::removeCallbacks)
        playbackResolutionDeadline = null
    }

    /** Resolve an inbox item before opening it in a compatible external video app. */
    fun resolveForExternalPlayback(context: Context, video: BotVideo, onResolved: (BotVideo) -> Unit) {
        val app = context.applicationContext
        io.execute {
            val owner = client
            if (owner == null || !ready) {
                publish { copy(error = "봇 연결이 완료된 뒤 다시 들어 주세요.") }
                return@execute
            }
            if (pairedUserId <= 0L || video.chatId != pairedChatId || isMessageBlocked(video.chatId, video.messageId)) {
                publish { copy(error = "연결한 Telegram 계정의 비공개 대화 영상만 열 수 있어요.") }
                return@execute
            }
            resolveVideoFile(app, video) { resolved ->
                val generation = clientGeneration
                mainHandler.post {
                    if (client === owner && generation == clientGeneration && ready && pairedUserId > 0L &&
                        resolved.chatId == pairedChatId && resolved.messageId == video.messageId &&
                        !isMessageBlocked(resolved.chatId, resolved.messageId)) {
                        onResolved(resolved)
                    } else {
                        publish { copy(error = "봇 연결이 변경되어 영상을 열지 못했어요. 다시 시도해 주세요.") }
                    }
                }
            }
        }
    }

    /** Explicit Save starts an audio-only conversion from the paired bot video. */
    fun save(context: Context, video: BotVideo, format: String = "ORIGINAL") {
        if (format !in setOf("ORIGINAL", "WAV", "MP3")) {
            publish { copy(error = "저장 형식을 다시 선택해 주세요.") }
            return
        }
        val app = context.applicationContext
        val currentState = synchronized(lock) { videos[video.messageId]?.takeIf { it.chatId == video.chatId } }
        val sender = (synchronized(lock) { chatTypes[video.chatId] } as? TdApi.ChatTypePrivate)?.userId
        if (!ready || pairedUserId <= 0L || video.chatId != pairedChatId ||
            isMessageBlocked(video.chatId, video.messageId) ||
            video.needsForward || currentState?.needsForward == true || sender != null && sender != pairedUserId) {
            publish { copy(error = "연결한 비공개 대화의 저장 가능한 영상을 선택해 주세요.") }
            return
        }
        publish { copy(error = null) }
        // Enqueue synchronously in click order. Remote restoration belongs to the selected worker.
        val intent = Intent(app, ConversionService::class.java)
            .putExtra(EXTRA_TDLIB_FILE_ID, video.fileId)
            .putExtra(ConversionService.EXTRA_SOURCE_BOT_CHAT_ID, video.chatId)
            .putExtra(ConversionService.EXTRA_SOURCE_BOT_MESSAGE_ID, video.messageId)
            .putExtra(ConversionService.EXTRA_SOURCE_BOT_GENERATION, clientGeneration)
            .putStringArrayListExtra(ConversionService.EXTRA_SOURCE_BOT_TAGS, ArrayList(video.tags))
            .putExtra(EXTRA_TDLIB_NAME, video.displayName)
            .putExtra("format", format)
            .putExtra(AudioArtworkStore.EXTRA_ARTWORK_PATH, video.thumbnailPath)
            .putExtra(AudioArtworkStore.EXTRA_ARTWORK_BASE64, video.thumbnailBase64)
            .putExtra(EXTRA_TDLIB_SIZE, video.bytes)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) app.startForegroundService(intent)
            else app.startService(intent)
        } catch (error: Exception) {
            AppDiagnostics.failure("bot-save-start", error)
            publish { copy(error = "오디오 저장을 시작하지 못했어요. 앱을 열고 다시 시도해 주세요.") }
        }
    }

    /** Called only after the scheduler grants this save a slot; never on button preparation. */
    internal fun resolveAudioSaveFile(context: Context, request: Intent, cancelled: () -> Boolean): Int {
        val chatId = request.getLongExtra(ConversionService.EXTRA_SOURCE_BOT_CHAT_ID, 0L)
        val messageId = request.getLongExtra(ConversionService.EXTRA_SOURCE_BOT_MESSAGE_ID, 0L)
        val generation = request.getLongExtra(ConversionService.EXTRA_SOURCE_BOT_GENERATION, clientGeneration)
        require(generation == clientGeneration) { "봇 연결이 바뀌었어요. 다시 저장해 주세요." }
        if (messageId <= 0L) return request.getIntExtra(EXTRA_TDLIB_FILE_ID, 0)
        val scope = catalogScopeId()
        val video = synchronized(lock) { videos[messageId] } ?: scope?.let {
            catalogVideo(context.applicationContext, it, chatId, messageId)
        } ?: throw java.io.IOException("The saved video is unavailable in the active bot catalog.")
        require(scope != null && scope == catalogScopeId()) { "The active bot account changed during save resolution" }
        require(video.chatId == chatId && !video.needsForward) { "저장할 영상 정보를 다시 확인해 주세요." }
        val latch = java.util.concurrent.CountDownLatch(1)
        val outcome = java.util.concurrent.atomic.AtomicReference<Result<BotVideo>?>(null)
        resolveVideoFile(context, video, reportFailure = false, restoreThumbnail = false,
            cancelled = cancelled, onFailure = { message ->
                outcome.set(Result.failure(java.io.IOException(message))); latch.countDown()
            }) { resolved -> outcome.set(Result.success(resolved)); latch.countDown() }
        val until = System.nanoTime() + TimeUnit.SECONDS.toNanos(45)
        while (!latch.await(100L, TimeUnit.MILLISECONDS)) {
            if (cancelled()) throw InterruptedException()
            if (System.nanoTime() >= until) throw java.net.SocketTimeoutException("Telegram file metadata timed out")
        }
        if (cancelled()) throw InterruptedException()
        require(generation == clientGeneration) { "봇 연결이 바뀌었어요. 다시 저장해 주세요." }
        return requireNotNull(outcome.get()).getOrThrow().fileId
    }

    internal fun audioSaveGeneration(): Long = clientGeneration

    /** ConversionService calls this on its worker thread after an explicit Save request. */
    override fun awaitCompletedFile(fileId: Int, cancelled: () -> Boolean, progress: (Long, Long) -> Unit): File {
        val tdClient = client ?: throw java.io.IOException("Telegram bot is disconnected")
        if (BotMediaClassifier.listedFileSize(getCurrentFile(fileId, tdClient)) > MAX_SAVE_VIDEO_BYTES) {
            throw java.io.IOException("Telegram full-video save exceeds the 1GB limit")
        }
        synchronized(lock) { saveLeases += fileId }
        var completedPathReturned = false
        try {
            sendOwned(tdClient, TdApi.DownloadFile(fileId, 32, 0L, 0L, false)) { result ->
                synchronized(lock) {
                    if (result is TdApi.Error) transferErrors[fileId] = "Telegram could not download this file"
                    if (result is TdApi.File) files[fileId] = result
                    lock.notifyAll()
                }
            }
            val deadline = System.nanoTime() + TimeUnit.MINUTES.toNanos(10)
            while (true) {
                if (cancelled()) throw java.io.InterruptedIOException("Telegram save cancelled")
                val file = getCurrentFile(fileId, tdClient)
                val total = BotMediaClassifier.listedFileSize(file)
                if (total > MAX_SAVE_VIDEO_BYTES) throw java.io.IOException("Telegram full-video save exceeds the 1GB limit")
                progress(file.local.downloadedSize, total)
                if (file.local.isDownloadingCompleted && file.local.path.isNotBlank()) {
                    val local = File(file.local.path)
                    if (local.isFile && local.length() > 0L) {
                        requireOwnedTdlibFile(local)
                        completedPathReturned = true
                        return local
                    }
                }
                synchronized(lock) { transferErrors.remove(fileId)?.let { throw java.io.IOException(it) } }
                if (System.nanoTime() >= deadline) throw java.net.SocketTimeoutException("Telegram file download timed out")
                synchronized(lock) { if (!cancelled()) lock.wait(500L) }
            }
        } finally {
            if (!completedPathReturned) {
                val delete = synchronized(lock) {
                    saveLeases.remove(fileId)
                    lock.notifyAll()
                    shouldDeleteReleasedFileLocked(fileId)
                }
                if (delete) deleteLocalFile(fileId)
                resumePendingReconnectAfterLease()
            }
        }
    }

    override fun endSave(fileId: Int) {
        val delete = synchronized(lock) {
            saveLeases.remove(fileId)
            lock.notifyAll()
            shouldDeleteReleasedFileLocked(fileId)
        }
        if (delete) deleteLocalFile(fileId)
        resumePendingReconnectAfterLease()
    }

    internal fun ensureFileInfo(fileId: Int): TdApi.File = getCurrentFile(
        fileId,
        client ?: throw java.io.IOException("Telegram bot is disconnected"),
    )

    override fun acquireFile(fileId: Int): TdApi.File {
        val file = ensureFileInfo(fileId)
        if (file.local.path.isNotBlank()) requireOwnedTdlibFile(File(file.local.path))
        return file
    }

    // The bot executor owns the capture's mutable state. The media loader never waits for it.
    internal fun requestFramePreview(fileId: Int) {
        val capture = synchronized(lock) { frameCaptures[fileId] } ?: return
        io.execute {
            if (!ready || capture.generation != clientGeneration || capture.finished || capture.target != null) return@execute
            val (video, file) = synchronized(lock) {
                if (frameCaptures[fileId] !== capture) return@execute
                val row = videos.values.asSequence().filter {
                    it.fileId == fileId && it.chatId == pairedChatId && it.messageId in restoredVideoMessages &&
                        it.needsFramePreview() && !isMessageBlockedLocked(BotMessageKey(it.chatId, it.messageId))
                }.minByOrNull { if (it.thumbnailPath == null) 0 else 1 } ?: return@execute
                row to files[fileId]
            }
            capture.target = video
            if (file != null) observeFrameBytes(file)
        }
    }

    private fun observeFrameBytes(file: TdApi.File) {
        val capture = synchronized(lock) { frameCaptures[file.id] } ?: return
        if (capture.finished || capture.generation != clientGeneration) return
        val local = file.local
        val size = if (local.isDownloadingCompleted) local.downloadedSize.takeIf { it > 0 } ?: file.size else file.size
        capture.ranges.observe(local.path, size, local.downloadOffset, local.downloadedPrefixSize, local.isDownloadingCompleted)
        startFrameIfReady(capture)
    }

    private fun startFrameIfReady(capture: FrameCapture) {
        val app = appContext ?: return
        val video = capture.target ?: return
        if (capture.running || capture.finished || capture.generation != clientGeneration) return
        val (path, window) = capture.ranges.next() ?: return
        capture.running = true
        frameWorker.execute {
            val cached = BotVideoThumbnailData.hasRenderableCache(app, video.thumbnailPath)
            val bytes = if (cached || capture.generation != clientGeneration ||
                synchronized(lock) { frameCaptures[video.fileId] !== capture }) null
                else BotFramePreview.jpeg(File(ownRoot(app), "files"), path, window)
            io.execute done@{
                capture.running = false
                if (!ready || capture.generation != clientGeneration) return@done
                if (bytes != null) publishFrame(app, video, bytes)
                capture.finished = cached || bytes != null
                if (!capture.finished && synchronized(lock) { frameCaptures[video.fileId] === capture }) {
                    startFrameIfReady(capture)
                }
            }
        }
    }

    private fun publishFrame(app: Context, video: BotVideo, bytes: ByteArray) {
        val scope = catalogScopeId() ?: return
        val path = BotVideoThumbnailData.cache(app, video.messageId, bytes) ?: return
        val updated = synchronized(lock) {
            videos[video.messageId]?.takeIf {
                it.chatId == pairedChatId && it.chatId == video.chatId &&
                    it.fileId == video.fileId && it.remoteFileId == video.remoteFileId &&
                    it.thumbnailPath == video.thumbnailPath && it.needsFramePreview() &&
                    !isMessageBlockedLocked(BotMessageKey(it.chatId, it.messageId))
            }?.copy(thumbnailPath = path)?.takeIf { candidate ->
                runCatching {
                    BotPrivateStore(app).upsertCatalogVideo(scope, candidate, legacyCatalogImportAllowed)
                }.getOrDefault(false)
            }?.also { videos[it.messageId] = it }
        }
        if (updated == null) {
            deleteThumbnailCache(path)
            return
        }
        publish { copy(videos = synchronized(lock) { BotRuntime.videos.values.toList() }) }
        video.thumbnailPath?.let(::deleteThumbnailCache)
    }

    internal fun cachedFramePath(fileId: Int): String? = synchronized(lock) {
        val row = frameCaptures[fileId]?.target ?: return@synchronized null
        videos[row.messageId]?.takeIf { it.fileId == fileId && it.chatId == pairedChatId &&
            it.remoteFileId == row.remoteFileId }?.thumbnailPath
    }

    override fun beginPlayback(fileId: Int) {
        synchronized(lock) {
            playbackLeases[fileId] = (playbackLeases[fileId] ?: 0) + 1
            frameCaptures.getOrPut(fileId) { FrameCapture(clientGeneration) }
        }
    }

    override fun endPlayback(fileId: Int) {
        val delete = synchronized(lock) {
            val remaining = ((playbackLeases[fileId] ?: 1) - 1).coerceAtLeast(0)
            if (remaining == 0) {
                playbackLeases.remove(fileId)
                frameCaptures.remove(fileId)
            } else playbackLeases[fileId] = remaining
            shouldDeleteReleasedFileLocked(fileId)
        }
        if (delete) deleteLocalFile(fileId)
        resumePendingReconnectAfterLease()
    }

    private fun deleteLocalFile(fileId: Int) {
        val tdClient = client ?: return
        sendOwned(tdClient, TdApi.CancelDownloadFile(fileId, false)) { }
        sendOwned(tdClient, TdApi.DeleteFile(fileId)) { result ->
            if (result is TdApi.Ok) synchronized(lock) { files.remove(fileId); activeRange.remove(fileId); lock.notifyAll() }
        }
    }

    internal fun releaseSavedFile(fileId: Int) {
        if (synchronized(lock) { shouldDeleteReleasedFileLocked(fileId) }) deleteLocalFile(fileId)
    }

    /** Close bridge readers before calling. Keep the save's cache pin until terminal removal. */
    internal fun stopAudioSaveRequests(fileId: Int) {
        val rangeLock = rangeLocks.computeIfAbsent(fileId) { Any() }
        synchronized(rangeLock) {
            val owner = client ?: return
            val stopped = java.util.concurrent.CountDownLatch(1)
            owner.send(TdApi.CancelDownloadFile(fileId, false)) { stopped.countDown() }
            awaitBotWorkerStopped(stopped)
            synchronized(lock) { activeRange.remove(fileId); lock.notifyAll() }
        }
    }

    private fun requireOwnedTdlibFile(file: File) {
        val root = File(ownRoot(requireNotNull(appContext)), "files").canonicalFile
        val canonical = file.canonicalFile
        require(canonical.path.startsWith(root.path + File.separator)) { "Telegram file path is outside the private cache" }
    }

    /** Called by the staged Media3 DataSource; it blocks only its loader thread and never buffers the whole file. */
    override fun readAt(fileId: Int, offset: Long, buffer: ByteArray, length: Int, cancelled: () -> Boolean): Int {
        val rangeLock = rangeLocks.computeIfAbsent(fileId) { Any() }
        return synchronized(rangeLock) { readAtExclusive(fileId, offset, buffer, length, cancelled) }
    }

    private fun readAtExclusive(fileId: Int, offset: Long, buffer: ByteArray, length: Int, cancelled: () -> Boolean): Int {
        val tdClient = client ?: throw java.io.IOException("Telegram 봇 연결이 끊어졌어요.")
        require(offset >= 0L && length > 0) { "Invalid file range" }
        var deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(READ_TIMEOUT_MS)
        while (true) {
            if (cancelled()) throw java.io.InterruptedIOException("Telegram audio read cancelled")
            if (client !== tdClient) throw java.io.IOException("Telegram bot is disconnected")
            val file = getCurrentFile(fileId, tdClient)
            TdlibPrefixReader.read(file, File(ownRoot(requireNotNull(appContext)), "files"), offset, buffer, length)?.let { return it }
            if (System.nanoTime() >= deadline) throw java.net.SocketTimeoutException("Telegram media timed out while buffering")
            val chunkStart = (offset / READ_CHUNK_BYTES) * READ_CHUNK_BYTES
            val range = chunkStart to READ_CHUNK_BYTES
            val shouldRequest = synchronized(lock) {
                val now = System.nanoTime()
                val previous = activeRange[fileId]
                if (previous != null && previous.offset == range.first && previous.limit == range.second && now - previous.sentAtNanos < TimeUnit.SECONDS.toNanos(2)) false
                else { activeRange[fileId] = RangeRequest(range.first, range.second, now); true }
            }
            val fullSaveOwnsFile = synchronized(lock) { fileId in saveLeases }
            if (shouldRequest && !fullSaveOwnsFile) {
                if (cancelled()) throw java.io.InterruptedIOException("Telegram audio read cancelled")
                sendOwned(tdClient, TdApi.DownloadFile(fileId, 32, range.first, range.second, false)) { result ->
                    if (result is TdApi.File) synchronized(lock) { files[fileId] = result; lock.notifyAll() }
                    else if (result is TdApi.Error) synchronized(lock) { activeRange.remove(fileId); lock.notifyAll() }
                }
            }
            synchronized(lock) {
                if (!cancelled()) lock.wait(250L)
            }
        }
    }

    internal fun fileInfo(fileId: Int): TdApi.File? = synchronized(lock) { files[fileId] }

    private fun getCurrentFile(fileId: Int, tdClient: Client): TdApi.File {
        synchronized(lock) { files[fileId] }?.let { return it }
        val monitor = Object()
        var result: TdApi.Object? = null
        sendOwned(tdClient, TdApi.GetFile(fileId)) { value -> synchronized(monitor) { result = value; monitor.notifyAll() } }
        val until = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
        synchronized(monitor) {
            while (result == null && System.nanoTime() < until) monitor.wait(250L)
        }
        return (result as? TdApi.File)?.also { synchronized(lock) { files[fileId] = it } }
            ?: throw java.io.IOException("Telegram file is unavailable")
    }

    private fun requestCachedFileRefresh(context: Context, forceRefresh: Boolean = false) {
        val rows = synchronized(lock) {
            videos.values.sortedWith(compareByDescending<BotVideo> { it.date }.thenByDescending { it.messageId })
                .take(METADATA_REFRESH_LIMIT)
        }.filter { it.remoteFileId.isNotBlank() }
        val next = AtomicInteger(0)
        val active = AtomicInteger(0)
        lateinit var pump: () -> Unit
        pump = {
            while (active.get() < METADATA_REFRESH_CONCURRENCY) {
                val index = next.getAndIncrement()
                if (index >= rows.size) break
                val video = rows[index]
                active.incrementAndGet()
                val done = {
                    active.decrementAndGet()
                    pump()
                }
                resolveVideoFile(context, video, reportFailure = false, forceRefresh = forceRefresh,
                    onFailure = { done() }, onResolved = { done() })
            }
        }
        pump()
    }

    /** Session file numbers are refreshed from the encrypted, persistent remote identifier. */
    private fun resolveVideoFile(
        context: Context,
        requested: BotVideo,
        reportFailure: Boolean = true,
        forceRefresh: Boolean = false,
        restoreThumbnail: Boolean = true,
        cancelled: () -> Boolean = { false },
        onFailure: (String) -> Unit = {},
        onResolved: (BotVideo) -> Unit,
    ) {
        fun fail(message: String) {
            if (reportFailure && !cancelled()) publish { copy(error = message) }
            onFailure(message)
        }
        if (cancelled()) { fail("Telegram save cancelled"); return }
        val owner = client
        if (owner == null || !ready) {
            fail("봇 연결이 완료된 뒤 다시 들어 주세요.")
            return
        }
        val current = synchronized(lock) { videos[requested.messageId] } ?: run {
            val scope = catalogScopeId()
            if (scope == null) {
                fail("Active Telegram account could not be confirmed.")
                return
            }
            runCatching { catalogVideo(context, scope, requested.chatId, requested.messageId) }.getOrNull()
        }
        if (current == null) {
            fail("이 영상은 현재 봇 받은 편지함에 없어요. 목록을 새로고침해 주세요.")
            return
        }
        if (isMessageBlocked(current.chatId, current.messageId)) {
            fail("삭제 중인 영상은 열 수 없어요.")
            return
        }
        if (current.chatId != pairedChatId || pairedUserId <= 0L) {
            fail("연결한 Telegram 계정의 비공개 대화 영상만 열 수 있어요.")
            return
        }
        if (!forceRefresh && synchronized(lock) { current.messageId in restoredVideoMessages }) {
            onResolved(current)
            return
        }
        if (current.remoteFileId.isBlank()) {
            fail("이전 연결의 파일 번호는 다시 사용할 수 없어요. 영상 자체를 봇에 다시 전달해 주세요.")
            return
        }
        if (cancelled()) { fail("Telegram save cancelled"); return }
        sendOwned(owner, TdApi.GetRemoteFile(current.remoteFileId, null)) { result ->
            io.execute {
                if (cancelled()) { fail("Telegram save cancelled"); return@execute }
                if (client !== owner || !ready || current.chatId != pairedChatId || pairedUserId <= 0L) {
                    fail("봇 연결이 변경되어 영상을 열지 못했어요. 다시 시도해 주세요.")
                    return@execute
                }
                val latest = synchronized(lock) {
                    videos[current.messageId]?.takeIf {
                        !isMessageBlockedLocked(BotMessageKey(it.chatId, it.messageId))
                    }
                } ?: runCatching {
                    val scope = catalogScopeId() ?: return@runCatching null
                    catalogVideo(context, scope, current.chatId, current.messageId)
                }.getOrNull()
                if (latest == null || latest.chatId != pairedChatId || latest.remoteFileId != current.remoteFileId) {
                    fail("영상 정보가 바뀌어 열지 못했어요. 목록을 새로고침해 주세요.")
                    return@execute
                }
                val file = result as? TdApi.File
                if (file == null) {
                    logReceiveDiagnostic("file-restore result=${result.javaClass.simpleName} errorCode=${(result as? TdApi.Error)?.code ?: 0}")
                    val marked = synchronized(lock) {
                        videos[current.messageId]?.takeIf {
                            it.chatId == current.chatId && !isMessageBlockedLocked(BotMessageKey(it.chatId, it.messageId))
                        }?.copy(needsForward = true)?.also { videos[current.messageId] = it }
                    }
                    if (marked == null) { fail("저장할 영상이 목록에서 제거됐어요."); return@execute }
                    publish {
                        copy(videos = synchronized(lock) { BotRuntime.videos.values.toList() },
                            error = if (reportFailure) "영상 파일을 다시 찾지 못했어요. 영상 자체를 봇에 다시 전달해 주세요." else error)
                    }
                    onFailure("영상 파일을 다시 찾지 못했어요. 영상 자체를 봇에 다시 전달해 주세요.")
                    return@execute
                }
                val restored = synchronized(lock) {
                    val live = videos[current.messageId]?.takeIf {
                        it.chatId == current.chatId && it.remoteFileId == current.remoteFileId &&
                            !isMessageBlockedLocked(BotMessageKey(it.chatId, it.messageId))
                    } ?: latest?.takeIf { it.chatId == current.chatId && it.remoteFileId == current.remoteFileId }
                        ?: return@synchronized null
                    val value = live.copy(
                        fileId = file.id,
                        bytes = BotMediaClassifier.listedFileSize(file).takeIf { it > 0L } ?: live.bytes,
                        remoteFileId = file.remote?.id?.takeIf { it.isNotBlank() } ?: live.remoteFileId,
                        needsForward = false,
                    )
                    files[file.id] = file
                    videos[current.messageId] = value
                    restoredVideoMessages += current.messageId
                    lock.notifyAll()
                    value
                } ?: run { fail("저장할 영상이 목록에서 제거됐어요."); return@execute }
                persistCatalogVideo(context, restored)
                publish { copy(videos = synchronized(lock) { BotRuntime.videos.values.toList() }) }
                logReceiveDiagnostic("file-restore success")
                if (restoreThumbnail && !cancelled()) restoreThumbnailRemote(context, restored, owner)
                if (cancelled()) { fail("Telegram save cancelled"); return@execute }
                onResolved(restored)
            }
        }
    }

    private fun startThumbnailDownload(context: Context, video: BotVideo, thumbnail: TdApi.File) {
        if (thumbnail.id <= 0 ||
            BotMediaClassifier.listedFileSize(thumbnail) > BotVideoThumbnailData.MAX_BYTES) return
        val owner = synchronized(lock) {
            val activeClient = client ?: return
            val current = videos[video.messageId]
            if (!ready || current?.chatId != video.chatId || current.thumbnailFileId != thumbnail.id ||
                isMessageBlockedLocked(BotMessageKey(video.chatId, video.messageId))) return
            files[thumbnail.id] = thumbnail
            activeClient
        }
        val id = thumbnail.id
        if (thumbnail.local.isDownloadingCompleted && thumbnail.local.path.isNotBlank()) {
            thumbnailDownloads.complete(id)
            videosReferencingThumbnail(id).forEach { cacheCompletedThumbnail(context, it, thumbnail) }
            return
        }
        val generation = clientGeneration
        thumbnailDownloads.request(id) { failed ->
            if (generation != clientGeneration || owner !== client || !ready ||
                videosReferencingThumbnail(id).none {
                    it.chatId == pairedChatId && !isMessageBlocked(it.chatId, it.messageId) &&
                        !BotVideoThumbnailData.hasRenderableCache(context, it.thumbnailPath)
                }) return@request false
            try {
                sendOwned(owner, TdApi.DownloadFile(id, 1, 0L, BotVideoThumbnailData.MAX_BYTES.toLong(), false)) { result ->
                    io.execute {
                        if (owner !== client || generation != clientGeneration || !ready) return@execute
                        if (result !is TdApi.File || result.id != id) {
                            failed()
                        } else if (result.local.isDownloadingCompleted) {
                            thumbnailDownloads.complete(id)
                            synchronized(lock) { files[id] = result }
                            videosReferencingThumbnail(id).forEach { cacheCompletedThumbnail(context, it, result) }
                        }
                        // An incomplete File acknowledges the request. UpdateFile delivers completion.
                    }
                }
            } catch (_: Exception) { failed() }
            true
        }
    }

    private fun videosReferencingThumbnail(fileId: Int): List<BotVideo> = synchronized(lock) {
        BotThumbnailPolicy.rowsForCompletedFile(videos.values.toList(), fileId)
    }

    private fun restoreThumbnailRemotes(context: Context, rows: List<BotVideo>, owner: Client) {
        val next = AtomicInteger(0)
        val active = AtomicInteger(0)
        lateinit var pump: () -> Unit
        pump = {
            while (active.get() < METADATA_REFRESH_CONCURRENCY) {
                val index = next.getAndIncrement()
                if (index >= rows.size) break
                active.incrementAndGet()
                restoreThumbnailRemote(context, rows[index], owner) {
                    active.decrementAndGet()
                    pump()
                }
            }
        }
        pump()
    }

    private fun restoreThumbnailRemote(
        context: Context,
        video: BotVideo,
        owner: Client,
        onComplete: () -> Unit = {},
    ) {
        val completed = AtomicBoolean(false)
        fun finish() { if (completed.compareAndSet(false, true)) onComplete() }
        val current = synchronized(lock) { videos[video.messageId] } ?: run { finish(); return }
        if (isMessageBlocked(current.chatId, current.messageId) ||
            BotVideoThumbnailData.hasRenderableCache(context, current.thumbnailPath)) { finish(); return }
        val remote = current.thumbnailRemoteFileId.takeIf(String::isNotBlank) ?: run { finish(); return }
        try {
            sendOwned(owner, TdApi.GetRemoteFile(remote, null)) { result ->
                val thumb = result as? TdApi.File ?: run { finish(); return@sendOwned }
                io.execute {
                    try {
                        if (client !== owner || !ready || current.messageId != video.messageId || current.chatId != pairedChatId) return@execute
                        val updated = synchronized(lock) {
                            videos[video.messageId]?.takeIf { latest ->
                                val sameMedia = if (latest.remoteFileId.isNotBlank() && current.remoteFileId.isNotBlank()) {
                                    latest.remoteFileId == current.remoteFileId
                                } else latest.fileId == current.fileId
                                !isMessageBlockedLocked(BotMessageKey(latest.chatId, latest.messageId)) &&
                                    latest.chatId == current.chatId && latest.chatId == pairedChatId &&
                                    latest.thumbnailRemoteFileId == remote && sameMedia
                            }?.let { latest -> latest.copy(thumbnailFileId = thumb.id).also { videos[video.messageId] = it } }
                        }
                        if (updated != null) {
                            persistCatalogVideo(context, updated)
                            publish { copy(videos = synchronized(lock) { BotRuntime.videos.values.toList() }) }
                            startThumbnailDownload(context, updated, thumb)
                        }
                    } finally { finish() }
                }
            }
        } catch (_: Exception) { finish() }
    }

    private fun cacheCompletedThumbnail(context: Context?, video: BotVideo, file: TdApi.File) {
        val app = context ?: return
        val owner = client ?: return
        if (!ready || file.id != video.thumbnailFileId || video.chatId != pairedChatId) return
        val current = synchronized(lock) { videos[video.messageId] } ?: return
        if (isMessageBlocked(current.chatId, current.messageId) ||
            current.thumbnailFileId != file.id || current.chatId != pairedChatId) return
        if (BotVideoThumbnailData.hasRenderableCache(app, current.thumbnailPath)) return
        val source = File(file.local.path)
        if (!BotThumbnailPathPolicy.isOwnedSource(File(app.filesDir, ROOT_DIR), source)) {
            logThumbnailCacheFailure(app, "source-path", "PATH_NOT_OWNED")
            return
        }
        if (!source.isFile || source.length() !in 1..BotVideoThumbnailData.MAX_BYTES.toLong()) {
            logThumbnailCacheFailure(app, "source-file", "MISSING_OR_OUT_OF_RANGE")
            return
        }
        val path = BotVideoThumbnailData.cache(app, video.messageId, source)
        if (path == null) {
            logThumbnailCacheFailure(app, "cache", "INVALID_IMAGE_OR_CACHE_IO")
            return
        }
        if (client !== owner || !ready) {
            deleteThumbnailCache(path)
            logThumbnailCacheFailure(app, "cache-publish", "CONNECTION_CHANGED")
            return
        }
        val update = synchronized(lock) {
            val latest = videos[video.messageId]
            if (latest == null || isMessageBlockedLocked(BotMessageKey(latest.chatId, latest.messageId)) ||
                latest.thumbnailFileId != file.id || latest.chatId != pairedChatId) null
            else latest.copy(thumbnailPath = path).also { videos[video.messageId] = it } to latest.thumbnailPath
        }
        if (update == null) {
            deleteThumbnailCache(path)
            logThumbnailCacheFailure(app, "cache-publish", "STALE_ROW")
            return
        }
        val previousPath = update.second
        persistCatalogVideo(app, update.first)
        publish { copy(videos = synchronized(lock) { BotRuntime.videos.values.toList() }) }
        previousPath?.takeIf { it != path }?.let(::deleteThumbnailCache)
    }

    private fun logThumbnailCacheFailure(context: Context, stage: String, errorKind: String) {
        if (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0) {
            Log.i(THUMBNAIL_LOG_TAG, "stage=$stage errorKind=$errorKind")
        }
    }

    private fun deleteThumbnailCache(path: String) {
        runCatching {
            val base = File(requireNotNull(appContext).filesDir, "$ROOT_DIR/thumbnails").canonicalFile
            val target = File(path).canonicalFile
            require(target.path.startsWith(base.path + File.separator))
            target.delete()
        }
    }

    fun disconnect(context: Context) {
        val app = context.applicationContext
        appContext = app
        synchronized(lock) {
            pendingReconnectContext = null
            reconnectInFlight = false
            reconnectRequestGeneration++
        }
        cancelInboxRefresh()
        runCatching { ExternalBotStreams.cancelAll(app) }
        runCatching { app.startService(Intent(app, StreamingAudioService::class.java).setAction(ACTION_STOP_TDLIB)) }
        runCatching { app.startService(Intent(app, ConversionService::class.java).setAction("cancel_bot")) }
        io.execute {
            val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20)
            synchronized(lock) {
                while ((saveLeases.isNotEmpty() || playbackLeases.isNotEmpty()) && System.nanoTime() < deadline) lock.wait(250)
                if (saveLeases.isNotEmpty() || playbackLeases.isNotEmpty()) {
                    publish { copy(error = "재생과 저장을 중지한 뒤 연결 초기화를 다시 눌러 주세요.") }
                    return@execute
                }
            }
            closeClient(app, clearAccount = true)
        }
    }

    private fun closeClient(context: Context, clearAccount: Boolean): Boolean {
        cancelInboxRefresh()
        ready = false
        authWatchdog?.cancel(false)
        authWatchdog = null
        closingClearAccount = closingClearAccount || clearAccount
        if (closingClient == null) {
            val old = client
            if (old == null) {
                if (closingClearAccount) clearAccountData(context)
                closingClearAccount = false
                return true
            }
            closingClient = old
            closingGeneration = clientGeneration
            closeLatches[closingGeneration] = java.util.concurrent.CountDownLatch(1)
            ++clientGeneration // Ignore all late updates except the old client's Closed acknowledgement.
            old.send(TdApi.Close()) { }
        }
        val closed = requireNotNull(closeLatches[closingGeneration])
        if (!closed.await(20, TimeUnit.SECONDS)) {
            // Keep the client, generation and latch: neither reconnect nor reset may delete a live database.
            publish { copy(busy = false, connected = false, status = "연결 종료 대기 중", error = "Telegram 연결 종료를 기다리고 있어요. 잠시 후 연결 초기화를 다시 눌러 주세요.") }
            return false
        }
        finishClosing(context)
        return true
    }

    private fun finishClosing(context: Context) {
        val latch = closeLatches[closingGeneration] ?: return
        if (latch.count != 0L) return
        client = null
        closingClient = null
        closeLatches.remove(closingGeneration)
        closingGeneration = 0L
        if (closingClearAccount) clearAccountData(context)
        closingClearAccount = false
        databaseKey?.fill(0); databaseKey = null
    }

    private fun clearAccountData(context: Context) {
        BotCredentialsStore(context).clear()
        BotPrivateStore(context).clear()
        deleteOwnedRoot(context)
        synchronized(lock) {
            inboxRefreshInFlight = false
            inboxRefreshRequestId++
            lastInboxRefreshStartedMs = 0L
            inboxRefreshTimeout?.cancel(false)
            inboxRefreshTimeout = null
            videos.clear(); restoredVideoMessages.clear(); tombstonedMessages.clear(); pendingDeletions.clear()
            protectedSharedFiles.clear(); deleteAfterLease.clear(); files.clear(); chatTypes.clear(); activeRange.clear()
            frameCaptures.clear()
            playbackLeases.clear(); saveLeases.clear(); resetThumbnailRequests(); transferErrors.clear()
            pendingReconnectContext = null
            reconnectInFlight = false
            reconnectRequestGeneration++
            pendingNonce = null; pairedUserId = 0L; pairedChatId = 0L; credentials = null
            botUserId = 0L; botUsername = null; botDisplayName = null
        }
        publish { BotUiState(initialStateLoaded = true, status = "연결 해제됨") }
    }

    private fun publish(transform: BotUiState.() -> BotUiState) {
        synchronized(lock) { mutableState.value = mutableState.value.transform() }
    }

    private fun sendOwned(owner: Client, request: TdApi.Function<*>, complete: (TdApi.Object) -> Unit) {
        val generation = clientGeneration
        owner.send(request) { value ->
            if (generation == clientGeneration && client === owner) complete(value)
        }
    }

    private fun ownRoot(context: Context) = File(context.filesDir, ROOT_DIR)

    private fun deleteOwnedRoot(context: Context) {
        val root = ownRoot(context).canonicalFile
        require(root.parentFile == context.filesDir.canonicalFile) { "Invalid Telegram bot cache path" }
        root.deleteRecursively()
    }

    internal const val ACTION_PLAY_TDLIB = "io.github.polarfox0317.sikboonge.action.PLAY_TDLIB"
    internal const val ACTION_STOP_TDLIB = "io.github.polarfox0317.sikboonge.action.STOP_TDLIB"
    internal const val EXTRA_TDLIB_FILE_ID = "tdlib_file_id"
    internal const val EXTRA_TDLIB_NAME = "tdlib_file_name"
    internal const val EXTRA_TDLIB_SIZE = "tdlib_file_size"
    private const val INITIAL_CATALOG_PAGE = 100
    private const val CATALOG_PAGE_SIZE = 100
    private const val METADATA_REFRESH_LIMIT = 50
    private const val METADATA_REFRESH_CONCURRENCY = 4
    private const val PAIRING_NONCE_TTL_MS = 5L * 60L * 1000L
    private const val REFRESH_COOLDOWN_MS = 1_200L
    private const val REFRESH_TIMEOUT_MS = 45_000L
    private const val RECONNECT_TIMEOUT_MS = 60_000L
}
