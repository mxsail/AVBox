package com.tvbox.sync.adapter

import com.github.tvbox.osc.data.AppDataManager
import com.github.tvbox.osc.data.AppGraph
import com.github.tvbox.osc.data.CacheEntry
import com.github.tvbox.osc.data.VodCollect
import com.github.tvbox.osc.data.VodRecord
import com.github.tvbox.osc.util.HistoryHelper
import com.github.tvbox.osc.util.KV
import com.github.tvbox.osc.util.KVKeys
import com.google.gson.Gson
import com.tvbox.sync.SyncOpLog
import com.tvbox.sync.SyncProtocol
import com.tvbox.sync.SyncTrigger
import com.tvbox.sync.model.SyncCollect
import com.tvbox.sync.model.SyncConfigGroup
import com.tvbox.sync.model.SyncHistory
import com.tvbox.sync.model.SyncPlayer
import com.tvbox.sync.model.SyncProgress
import com.tvbox.sync.model.SyncSnapshot
import kotlinx.coroutines.runBlocking

object AppRoomSyncAdapter {

    private val gson = Gson()
    private const val SUB_SPLIT = "\t"

    private fun currentCid(): String {
        val apiUrl = KV.get(KVKeys.API_URL, "")
        val lineSource = KV.get(KVKeys.API_LINE_SOURCE, "")
        if (!lineSource.isNullOrEmpty() && HistoryHelper.isApiLineUrl(apiUrl)) {
            return lineSource
        }
        return apiUrl
    }

    private fun currentSpaceId(): String =
        KV.get(KVKeys.WEBDAV_SPACE_ID, SyncProtocol.DEFAULT_SPACE_ID)
            .ifBlank { SyncProtocol.DEFAULT_SPACE_ID }

    fun exportDirty(opLog: SyncOpLog, spaceId: String) {
        val apiUrl = KV.get(KVKeys.API_URL, "")
        val cid = currentCid()

        if (KV.get(KVKeys.WEBDAV_SCOPE_CONFIG, true)) {
            val contentGroup = SyncConfigGroup.ContentGroup().apply {
                this.apiUrl = apiUrl
                homeApi = KV.get(KVKeys.HOME_API, "")
                liveUrl = KV.get(KVKeys.LIVE_API_URL, "")
                epgUrl = KV.get(KVKeys.EPG_URL, "")
                defaultParse = KV.get(KVKeys.DEFAULT_PARSE, "")
                subscriptions = readSubscriptions(apiUrl)
            }
            opLog.record(
                SyncOpLog.SyncOp(
                    0, spaceId, "config.content", null, "upsert",
                    gson.toJson(contentGroup), System.currentTimeMillis(),
                ),
            )
        }

        if (KV.get(KVKeys.WEBDAV_SCOPE_PLAYER_SETTINGS, false)) {
            val sp = buildSyncPlayer()
            opLog.record(
                SyncOpLog.SyncOp(
                    0, spaceId, "config.player", null, "upsert",
                    gson.toJson(sp), System.currentTimeMillis(),
                ),
            )
        }

        runBlocking {
            if (KV.get(KVKeys.WEBDAV_SCOPE_HISTORY, true)) {
                val hisNum = HistoryHelper.getHisNum(KV.get(KVKeys.HISTORY_NUM, 0))
                val recordList = AppDataManager.get().getVodRecordDao().getAll(cid, hisNum)
                for (r in recordList) {
                    val h = SyncHistory().apply {
                        configHash = SyncProtocol.configHash(apiUrl)
                        sourceKey = r.sourceKey
                        vodId = r.vodId
                        id = SyncProtocol.makeId(apiUrl, r.sourceKey, r.vodId)
                        updatedAt = r.updateTime
                        payload = r.dataJson
                    }
                    opLog.record(
                        SyncOpLog.SyncOp(
                            0, spaceId, "history", h.id, "upsert",
                            gson.toJson(h), r.updateTime,
                        ),
                    )
                }
            }

            if (KV.get(KVKeys.WEBDAV_SCOPE_COLLECT, true)) {
                val collectList = AppDataManager.get().getVodCollectDao().getAll()
                for (c in collectList) {
                    val sc = SyncCollect().apply {
                        configHash = SyncProtocol.configHash(apiUrl)
                        sourceKey = c.sourceKey
                        vodId = c.vodId
                        id = SyncProtocol.makeId(apiUrl, c.sourceKey, c.vodId)
                        title = c.name
                        pic = c.pic
                        updatedAt = c.updateTime
                    }
                    opLog.record(
                        SyncOpLog.SyncOp(
                            0, spaceId, "collect", sc.id, "upsert",
                            gson.toJson(sc), c.updateTime,
                        ),
                    )
                }
            }
        }
    }

    private fun readSubscriptions(activeApiUrl: String): List<SyncConfigGroup.SubscriptionItem> {
        val raw = KV.get(KVKeys.SUBSCRIBE_LIST, ArrayList<String>())
        val items = ArrayList<SyncConfigGroup.SubscriptionItem>(raw.size)
        for (entry in raw) {
            val idx = entry.indexOf(SUB_SPLIT)
            val name = if (idx < 0) "" else entry.substring(0, idx)
            val url = (if (idx < 0) entry else entry.substring(idx + SUB_SPLIT.length)).trim()
            if (url.isEmpty()) continue
            items.add(
                SyncConfigGroup.SubscriptionItem(
                    name.ifBlank { url },
                    url,
                    url == activeApiUrl,
                    false,
                    false,
                ),
            )
        }
        return items
    }

    private fun buildSyncPlayer(): SyncPlayer = SyncPlayer().apply {
        render = KV.get(KVKeys.PLAY_RENDER, 0)
        scale = KV.get(KVKeys.PLAY_SCALE, 0)
        subtitleSize = KV.get(KVKeys.SUBTITLE_TEXT_SIZE, 24)
        timeStep = 1
        background = KV.get(KVKeys.PLAY_BACKGROUND_MODE, 0)
    }

    fun recordPlayerSettingsUpsert() {
        if (!KV.get(KVKeys.WEBDAV_SCOPE_PLAYER_SETTINGS, false)) return
        runCatching {
            val spaceId = currentSpaceId()
            val sp = buildSyncPlayer()
            SyncTrigger.get().opLog.record(
                SyncOpLog.SyncOp(
                    0, spaceId, "config.player", null, "upsert",
                    gson.toJson(sp), System.currentTimeMillis(),
                ),
            )
            SyncTrigger.get().triggerDebouncedSync()
        }
    }

    fun recordContentConfigUpsert() {
        if (!KV.get(KVKeys.WEBDAV_SCOPE_CONFIG, true)) return
        runCatching {
            val apiUrl = KV.get(KVKeys.API_URL, "")
            val spaceId = currentSpaceId()
            val contentGroup = SyncConfigGroup.ContentGroup().apply {
                this.apiUrl = apiUrl
                homeApi = KV.get(KVKeys.HOME_API, "")
                liveUrl = KV.get(KVKeys.LIVE_API_URL, "")
                epgUrl = KV.get(KVKeys.EPG_URL, "")
                defaultParse = KV.get(KVKeys.DEFAULT_PARSE, "")
                subscriptions = readSubscriptions(apiUrl)
            }
            SyncTrigger.get().opLog.record(
                SyncOpLog.SyncOp(
                    0, spaceId, "config.content", null, "upsert",
                    gson.toJson(contentGroup), System.currentTimeMillis(),
                ),
            )
            SyncTrigger.get().triggerDebouncedSync()
        }
    }

    fun recordHistoryUpsert(sourceKey: String, vodId: String, updateTime: Long, dataJson: String?) {
        if (!KV.get(KVKeys.WEBDAV_SCOPE_HISTORY, true)) return
        runCatching {
            val apiUrl = KV.get(KVKeys.API_URL, "")
            val spaceId = currentSpaceId()
            val h = SyncHistory().apply {
                configHash = SyncProtocol.configHash(apiUrl)
                this.sourceKey = sourceKey
                this.vodId = vodId
                id = SyncProtocol.makeId(apiUrl, sourceKey, vodId)
                updatedAt = updateTime
                payload = dataJson
            }
            SyncTrigger.get().opLog.record(
                SyncOpLog.SyncOp(
                    0, spaceId, "history", h.id, "upsert",
                    gson.toJson(h), updateTime,
                ),
            )
            SyncTrigger.get().triggerDebouncedSync()
        }
    }

    fun recordHistoryDelete(sourceKey: String, vodId: String) {
        if (!KV.get(KVKeys.WEBDAV_SCOPE_HISTORY, true)) return
        runCatching {
            val apiUrl = KV.get(KVKeys.API_URL, "")
            val spaceId = currentSpaceId()
            val id = SyncProtocol.makeId(apiUrl, sourceKey, vodId)
            SyncTrigger.get().opLog.record(
                SyncOpLog.SyncOp(
                    0, spaceId, "history", id, "delete", null, System.currentTimeMillis(),
                ),
            )
            SyncTrigger.get().triggerDebouncedSync()
        }
    }

    fun recordHistoryClear() {
        if (!KV.get(KVKeys.WEBDAV_SCOPE_HISTORY, true)) return
        runCatching {
            val spaceId = currentSpaceId()
            SyncTrigger.get().opLog.record(
                SyncOpLog.SyncOp(
                    0, spaceId, "history", null, "clear", null, System.currentTimeMillis(),
                ),
            )
            SyncTrigger.get().triggerFlushSync()
        }
    }

    fun recordCollectUpsert(sourceKey: String, vodId: String, name: String?, pic: String?, updateTime: Long) {
        if (!KV.get(KVKeys.WEBDAV_SCOPE_COLLECT, true)) return
        runCatching {
            val apiUrl = KV.get(KVKeys.API_URL, "")
            val spaceId = currentSpaceId()
            val sc = SyncCollect().apply {
                configHash = SyncProtocol.configHash(apiUrl)
                this.sourceKey = sourceKey
                this.vodId = vodId
                id = SyncProtocol.makeId(apiUrl, sourceKey, vodId)
                title = name
                this.pic = pic
                updatedAt = updateTime
            }
            SyncTrigger.get().opLog.record(
                SyncOpLog.SyncOp(
                    0, spaceId, "collect", sc.id, "upsert",
                    gson.toJson(sc), updateTime,
                ),
            )
            SyncTrigger.get().triggerDebouncedSync()
        }
    }

    fun recordCollectDelete(sourceKey: String, vodId: String) {
        if (!KV.get(KVKeys.WEBDAV_SCOPE_COLLECT, true)) return
        runCatching {
            val apiUrl = KV.get(KVKeys.API_URL, "")
            val spaceId = currentSpaceId()
            val id = SyncProtocol.makeId(apiUrl, sourceKey, vodId)
            SyncTrigger.get().opLog.record(
                SyncOpLog.SyncOp(
                    0, spaceId, "collect", id, "delete", null, System.currentTimeMillis(),
                ),
            )
            SyncTrigger.get().triggerDebouncedSync()
        }
    }

    fun recordCollectClear() {
        if (!KV.get(KVKeys.WEBDAV_SCOPE_COLLECT, true)) return
        runCatching {
            val spaceId = currentSpaceId()
            SyncTrigger.get().opLog.record(
                SyncOpLog.SyncOp(
                    0, spaceId, "collect", null, "clear", null, System.currentTimeMillis(),
                ),
            )
            SyncTrigger.get().triggerFlushSync()
        }
    }

    fun recordProgressUpsert(progressKey: String, position: Long, duration: Long) {
        if (!KV.get(KVKeys.WEBDAV_SCOPE_PROGRESS, true)) return
        runCatching {
            val spaceId = currentSpaceId()
            val p = SyncProgress().apply {
                key = progressKey
                this.position = position
                this.duration = duration
                updatedAt = System.currentTimeMillis()
            }
            SyncTrigger.get().opLog.record(
                SyncOpLog.SyncOp(
                    0, spaceId, "progress", progressKey, "upsert",
                    gson.toJson(p), p.updatedAt,
                ),
            )
            SyncTrigger.get().triggerDebouncedSync()
        }
    }

    fun recordProgressDelete(progressKey: String) {
        if (!KV.get(KVKeys.WEBDAV_SCOPE_PROGRESS, true)) return
        runCatching {
            val spaceId = currentSpaceId()
            SyncTrigger.get().opLog.record(
                SyncOpLog.SyncOp(
                    0, spaceId, "progress", progressKey, "delete", null, System.currentTimeMillis(),
                ),
            )
        }
    }

    fun apply(snapshot: SyncSnapshot?, onConfigChanged: (() -> Unit)? = null): Boolean {
        if (snapshot == null) return false
        val cid = currentCid()
        val db = AppDataManager.get()
        val recordDao = db.getVodRecordDao()
        val collectDao = db.getVodCollectDao()
        val cacheDao = db.getCacheDao()

        runBlocking {
            if (KV.get(KVKeys.WEBDAV_SCOPE_HISTORY, true)) {
                snapshot.clears?.get("history")?.let { historyClear ->
                    val localHistory = recordDao.getAll(cid, 1000)
                    for (r in localHistory) {
                        if (r.updateTime <= historyClear.updatedAt) {
                            recordDao.delete(r)
                        }
                    }
                }
                snapshot.history?.let { list ->
                    val sorted = list.sortedByDescending { it.updatedAt }
                    val hisNum = HistoryHelper.getHisNum(KV.get(KVKeys.HISTORY_NUM, 0))
                    var activeCount = 0
                    for (h in sorted) {
                        if (h.deleted) {
                            val existing = recordDao.getVodRecord(cid, h.sourceKey, h.vodId)
                            if (existing != null) recordDao.delete(existing)
                        } else if (activeCount < hisNum) {
                            val existing = recordDao.getVodRecord(cid, h.sourceKey, h.vodId) ?: VodRecord()
                            existing.cid = cid
                            existing.sourceKey = h.sourceKey
                            existing.vodId = h.vodId
                            existing.updateTime = h.updatedAt
                            if (!h.payload.isNullOrEmpty()) {
                                existing.dataJson = h.payload
                            }
                            recordDao.insert(existing)
                            activeCount++
                        }
                    }
                    recordDao.reserver(cid, hisNum)
                }
            }

            if (KV.get(KVKeys.WEBDAV_SCOPE_COLLECT, true)) {
                val collectClear = snapshot.clears?.get("collect") ?: snapshot.clears?.get("collects")
                if (collectClear != null) {
                    val localCollects = collectDao.getAll()
                    for (c in localCollects) {
                        if (c.updateTime <= collectClear.updatedAt) {
                            collectDao.delete(c)
                        }
                    }
                }
                snapshot.collects?.let { list ->
                    for (c in list) {
                        if (c.deleted) {
                            val existing = collectDao.getVodCollect(cid, c.sourceKey, c.vodId)
                            if (existing != null) collectDao.delete(existing)
                        } else {
                            val existing = collectDao.getVodCollect(cid, c.sourceKey, c.vodId) ?: VodCollect()
                            existing.cid = cid
                            existing.sourceKey = c.sourceKey
                            existing.vodId = c.vodId
                            existing.name = c.title
                            existing.pic = c.pic
                            existing.updateTime = c.updatedAt
                            collectDao.insert(existing)
                        }
                    }
                }
            }

            if (KV.get(KVKeys.WEBDAV_SCOPE_PROGRESS, true)) {
                snapshot.progress?.let { list ->
                    for (p in list) {
                        val key = p.key
                        if (key.isNullOrEmpty()) continue
                        if (p.deleted) {
                            cacheDao.delete(CacheEntry().apply { this.key = key })
                        } else {
                            AppGraph.cacheRepository.save(key, p.position)
                        }
                    }
                }
            }
        }

        var configChanged = false
        val groups = snapshot.config?.groups
        if (groups != null) {
            if (KV.get(KVKeys.WEBDAV_SCOPE_CONFIG, true) && groups.containsKey("content")) {
                val obj = groups["content"]
                val cg = (obj as? SyncConfigGroup.ContentGroup)
                    ?: gson.fromJson(gson.toJson(obj), SyncConfigGroup.ContentGroup::class.java)
                if (cg != null && !cg.apiUrl.isNullOrBlank() &&
                    (cg.apiUrl.startsWith("http://") || cg.apiUrl.startsWith("https://"))
                ) {
                    val currentApi = KV.get(KVKeys.API_URL, "")
                    if (cg.apiUrl != currentApi) {
                        KV.put(KVKeys.API_URL, cg.apiUrl)
                        configChanged = true
                    }
                    if (!cg.homeApi.isNullOrBlank()) KV.put(KVKeys.HOME_API, cg.homeApi)
                    if (!cg.liveUrl.isNullOrBlank()) KV.put(KVKeys.LIVE_API_URL, cg.liveUrl)
                    if (!cg.epgUrl.isNullOrBlank()) KV.put(KVKeys.EPG_URL, cg.epgUrl)
                    if (!cg.defaultParse.isNullOrBlank()) KV.put(KVKeys.DEFAULT_PARSE, cg.defaultParse)

                    if (!cg.subscriptions.isNullOrEmpty()) {
                        val localList = ArrayList(KV.get(KVKeys.SUBSCRIBE_LIST, ArrayList<String>()))
                        val existingUrls = localList.map { entry ->
                            val idx = entry.indexOf(SUB_SPLIT)
                            (if (idx < 0) entry else entry.substring(idx + SUB_SPLIT.length)).trim()
                        }.toHashSet()
                        var added = false
                        for (item in cg.subscriptions) {
                            val url = item?.url?.trim().orEmpty()
                            if (url.isEmpty() || existingUrls.contains(url)) continue
                            val name = item?.name?.trim().orEmpty().ifEmpty { url }
                            localList.add("$name$SUB_SPLIT$url")
                            existingUrls.add(url)
                            added = true
                        }
                        if (added) {
                            KV.put(KVKeys.SUBSCRIBE_LIST, localList)
                        }
                    }
                }
            }

            if (KV.get(KVKeys.WEBDAV_SCOPE_PLAYER_SETTINGS, false) && groups.containsKey("player")) {
                val obj = groups["player"]
                val sp = (obj as? SyncPlayer)
                    ?: gson.fromJson(gson.toJson(obj), SyncPlayer::class.java)
                if (sp != null) {
                    if (sp.render in 0..1) KV.put(KVKeys.PLAY_RENDER, sp.render)
                    if (sp.scale in 0..5) KV.put(KVKeys.PLAY_SCALE, sp.scale)
                    if (sp.subtitleSize in 12..60) KV.put(KVKeys.SUBTITLE_TEXT_SIZE, sp.subtitleSize)
                    if (sp.background in 0..2) KV.put(KVKeys.PLAY_BACKGROUND_MODE, sp.background)
                }
            }
        }

        if (configChanged) {
            onConfigChanged?.invoke()
        }
        return true
    }
}
