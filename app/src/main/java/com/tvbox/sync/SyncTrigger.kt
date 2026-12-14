package com.tvbox.sync

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Handler
import android.os.Looper
import com.github.tvbox.osc.net.HttpClients
import com.github.tvbox.osc.util.AppContextHolder
import com.github.tvbox.osc.util.HistoryHelper
import com.github.tvbox.osc.util.KV
import com.github.tvbox.osc.util.KVKeys
import com.github.tvbox.osc.util.SyncHooks
import com.tvbox.sync.adapter.AppRoomSyncAdapter
import com.tvbox.sync.model.SyncSnapshot
import okhttp3.Credentials
import okhttp3.OkHttpClient
import java.util.concurrent.Executors

class SyncTrigger private constructor(context: Context) {

    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val executor = Executors.newSingleThreadExecutor()

    val opLog = SyncOpLog()
    val store = SharedPrefsSyncStore(appContext)

    private val debounceRunnable = Runnable {
        store.saveOpLog(opLog)
        performSync(SyncEngine.SyncMode.BIDIRECTIONAL, null)
    }

    init {
        store.loadOpLog(opLog)
    }

    private fun bindHooks() {
        SyncHooks.onHistoryUpsert = { sourceKey, vodId, updateTime, dataJson ->
            AppRoomSyncAdapter.recordHistoryUpsert(sourceKey, vodId, updateTime, dataJson)
        }
        SyncHooks.onHistoryDelete = { sourceKey, vodId ->
            AppRoomSyncAdapter.recordHistoryDelete(sourceKey, vodId)
        }
        SyncHooks.onHistoryClear = {
            AppRoomSyncAdapter.recordHistoryClear()
        }
        SyncHooks.onCollectUpsert = { sourceKey, vodId, name, pic, updateTime ->
            AppRoomSyncAdapter.recordCollectUpsert(sourceKey, vodId, name, pic, updateTime)
        }
        SyncHooks.onCollectDelete = { sourceKey, vodId ->
            AppRoomSyncAdapter.recordCollectDelete(sourceKey, vodId)
        }
        SyncHooks.onCollectClear = {
            AppRoomSyncAdapter.recordCollectClear()
        }
        SyncHooks.onProgressUpsert = { progressKey, positionMs, durationMs ->
            AppRoomSyncAdapter.recordProgressUpsert(progressKey, positionMs, durationMs)
        }
        SyncHooks.onProgressDelete = { progressKey ->
            AppRoomSyncAdapter.recordProgressDelete(progressKey)
        }
        SyncHooks.onContentConfigChanged = {
            AppRoomSyncAdapter.recordContentConfigUpsert()
        }
        SyncHooks.onPlayerSettingsChanged = {
            AppRoomSyncAdapter.recordPlayerSettingsUpsert()
        }
    }

    private fun scheduleStartup() {
        mainHandler.postDelayed(
            {
                if (isSyncAllowed()) {
                    performSync(SyncEngine.SyncMode.BIDIRECTIONAL, null)
                }
            },
            2000L,
        )
    }

    fun isSyncAllowed(): Boolean {
        if (!KV.get(KVKeys.WEBDAV_ENABLED, false)) return false
        if (HistoryHelper.isIncognito()) return false
        if (KV.get(KVKeys.WEBDAV_WIFI_ONLY, false) && !isWifiConnected()) return false
        return KV.get(KVKeys.WEBDAV_URL, "").isNotBlank()
    }

    private fun isWifiConnected(): Boolean {
        val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
    }

    fun createStorage(
        rawUrl: String,
        dir: String,
        spaceId: String,
        user: String,
        pass: String,
    ): WebDavStorage {
        val url = SyncProtocol.buildSyncUrl(rawUrl, dir)
        val effectiveSpace = spaceId.trim().ifEmpty { SyncProtocol.DEFAULT_SPACE_ID }
        val auth = if (user.isNotEmpty() || pass.isNotEmpty()) {
            Credentials.basic(user, pass)
        } else {
            ""
        }
        val client = HttpClients.defaultClient ?: OkHttpClient()
        return WebDavStorage(OkHttpSyncHttp(client), url, effectiveSpace, auth)
    }

    private fun createEngine(): SyncEngine {
        val rawUrl = KV.get(KVKeys.WEBDAV_URL, "")
        val dir = KV.get(KVKeys.WEBDAV_DIR, "tvbox")
        val spaceId = KV.get(KVKeys.WEBDAV_SPACE_ID, SyncProtocol.DEFAULT_SPACE_ID)
            .ifBlank { SyncProtocol.DEFAULT_SPACE_ID }
        val user = KV.get(KVKeys.WEBDAV_USER, "")
        val pass = KV.get(KVKeys.WEBDAV_PASS, "")
        val storage = createStorage(rawUrl, dir, spaceId, user, pass)
        val deviceId = store.getOrCreateDeviceId()
        val deviceName = store.deviceName
        return SyncEngine(storage, opLog, deviceId, "mobile", deviceName, spaceId)
    }

    fun triggerDebouncedSync() {
        if (!isSyncAllowed()) return
        mainHandler.removeCallbacks(debounceRunnable)
        mainHandler.postDelayed(debounceRunnable, 30_000L)
    }

    fun triggerFlushSync() {
        if (!isSyncAllowed()) return
        mainHandler.removeCallbacks(debounceRunnable)
        store.saveOpLog(opLog)
        performSync(SyncEngine.SyncMode.BIDIRECTIONAL, null)
    }

    fun performSync(mode: SyncEngine.SyncMode, callback: SyncEngine.SyncCallback?) {
        executor.execute {
            try {
                if (mode != SyncEngine.SyncMode.DOWNLOAD_ONLY) {
                    val spaceId = KV.get(KVKeys.WEBDAV_SPACE_ID, SyncProtocol.DEFAULT_SPACE_ID)
                        .ifBlank { SyncProtocol.DEFAULT_SPACE_ID }
                    AppRoomSyncAdapter.exportDirty(opLog, spaceId)
                }
                val engine = createEngine()
                engine.sync(
                    mode,
                    object : SyncEngine.SyncCallback {
                        override fun onApplied(snapshot: SyncSnapshot) {
                            AppRoomSyncAdapter.apply(snapshot)
                            val now = System.currentTimeMillis()
                            store.setLastSyncTs(now)
                            KV.put(KVKeys.WEBDAV_LAST_SYNC, now)
                            callback?.onApplied(snapshot)
                        }

                        override fun onError(message: String, error: Throwable?) {
                            callback?.onError(message, error)
                        }
                    },
                )
                store.saveOpLog(opLog)
            } catch (e: Exception) {
                callback?.onError(e.message ?: "Sync failed", e)
            }
        }
    }

    companion object {
        @Volatile
        private var instance: SyncTrigger? = null

        @JvmStatic
        fun get(): SyncTrigger {
            val existing = instance
            if (existing != null) return existing
            return synchronized(this) {
                instance ?: SyncTrigger(
                    requireNotNull(AppContextHolder.context()) { "app context not initialized" },
                ).also { instance = it }
            }
        }

        @JvmStatic
        fun init(context: Context) {
            val trigger = synchronized(this) {
                instance ?: SyncTrigger(context).also { instance = it }
            }
            trigger.bindHooks()
            trigger.scheduleStartup()
        }
    }
}
