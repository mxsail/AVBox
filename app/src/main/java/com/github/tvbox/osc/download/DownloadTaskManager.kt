package com.github.tvbox.osc.download

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.github.tvbox.osc.api.ApiConfig
import com.github.tvbox.osc.data.AppDataManager
import com.github.tvbox.osc.data.DownloadEpisode
import com.github.tvbox.osc.util.AppContextHolder
import com.github.tvbox.osc.util.KV
import com.github.tvbox.osc.util.KVKeys
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import kotlin.math.max
import kotlin.math.min

/**
 * 应用内缓存（离线下载）总调度：
 * - 队列：支持配置同时下载 1~5 集，集内 HLS 分片并发下载
 * - 状态机：等待 -> 解析中 -> 下载中 -> (合并) -> 完成 / 暂停 / 失败
 * - 支持暂停/继续/取消/重试，断点续传精确到分片
 * - 通过 StateFlow/SharedFlow 暴露任务列表、实时进度与服务事件
 */
object DownloadTaskManager {
    data class DownloadProgress(
        val episodeId: Int,
        val downloadedBytes: Long = 0L,
        val totalBytes: Long = 0L,
        val speedBytes: Long = 0L,
        val segmentsDone: Int = -1,
        val segmentsTotal: Int = -1,
        val merging: Boolean = false,
    )

    sealed class DownloadEvent {
        data class Progress(val progress: DownloadProgress, val title: String) : DownloadEvent()
        data class Merging(val episodeId: Int, val title: String) : DownloadEvent()
        data class Done(val episodeId: Int, val title: String, val totalBytes: Long) : DownloadEvent()
        data object TasksChanged : DownloadEvent()
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val scheduler = Executors.newSingleThreadExecutor()
    private val workerPool = Executors.newFixedThreadPool(5)

    private val runningIds = ConcurrentHashMap.newKeySet<Int>()
    private val pauseIds = ConcurrentHashMap<Int, Boolean>()
    private val cancelIds = ConcurrentHashMap<Int, Boolean>()
    private val lastBytes = ConcurrentHashMap<Int, Long>()
    private val lastTime = ConcurrentHashMap<Int, Long>()
    private val lastCheckTimes = ConcurrentHashMap<Int, Long>()
    private val retryCounts = ConcurrentHashMap<Int, Int>()
    private val retryUntil = ConcurrentHashMap<Int, Long>()
    private val retryHandler = Handler(Looper.getMainLooper())

    private val _tasks = MutableStateFlow<List<DownloadEpisode>>(emptyList())
    val tasks: StateFlow<List<DownloadEpisode>> = _tasks.asStateFlow()

    private val _progress = MutableStateFlow<Map<Int, DownloadProgress>>(emptyMap())
    val progress: StateFlow<Map<Int, DownloadProgress>> = _progress.asStateFlow()

    private val _events = MutableSharedFlow<DownloadEvent>(extraBufferCapacity = 64)
    val events: SharedFlow<DownloadEvent> = _events.asSharedFlow()

    private val _pausedAll = MutableStateFlow(false)
    val pausedAll: StateFlow<Boolean> = _pausedAll.asStateFlow()

    @Volatile
    var tempAllowCellular: Boolean = false
        private set

    private const val MAX_AUTO_RETRY = 6
    private const val RETRY_DELAY_MS = 5000L
    private val RETRY_DELAYS_THROTTLED = longArrayOf(
        20_000L, 60_000L, 180_000L, 300_000L, 600_000L, 600_000L,
    )
    private const val LOW_STORAGE_LIMIT = 500L * 1024L * 1024L

    private fun dao() = AppDataManager.get().getDownloadEpisodeDao()

    @JvmStatic
    fun recoverOnStart() {
        scheduler.execute {
            try {
                val all = runBlocking { dao().getAll() }
                for (t in all) {
                    if (t.status == DownloadEpisode.STATUS_DOWNLOADING ||
                        t.status == DownloadEpisode.STATUS_RESOLVING
                    ) {
                        t.status = DownloadEpisode.STATUS_PAUSED
                        t.updateTime = System.currentTimeMillis()
                        runBlocking { dao().update(t) }
                    }
                }
                val fixed = sanitizeDoneEpisodes()
                refreshTasksSnapshot()
                val hasWaiting = nextWaitingTask() != null
                if ((hasWaiting || fixed > 0) && !_pausedAll.value) {
                    kickWhenSourceReady()
                }
            } catch (th: Throwable) {
                th.printStackTrace()
            }
        }
    }

    private fun sanitizeDoneEpisodes(): Int {
        var fixed = 0
        try {
            val all = runBlocking { dao().getAll() }
            for (t in all) {
                if (t.status != DownloadEpisode.STATUS_DONE || t.localFilePath.isEmpty()) continue
                if (DownloadStorage.isSafUri(t.localFilePath)) continue
                val reason = if (t.localFilePath.endsWith(".m3u8")) {
                    segmentPartsBroken(t)
                } else {
                    val f = File(t.localFilePath)
                    if (!f.exists() || f.length() <= 0) {
                        null
                    } else {
                        val head = ContentSniff.sniff(f, 512)
                        when {
                            ContentSniff.isM3u8(head) || ContentSniff.isHtml(head) -> "内容非视频"
                            ContentSniff.isImageHead(head) -> {
                                if (ContentSniff.stripImageWrapper(f) < 0) "内容非视频" else null
                            }
                            else -> null
                        }
                    }
                }
                if (reason == null) continue
                if (!t.localFilePath.endsWith(".m3u8")) {
                    File(t.localFilePath).delete()
                }
                t.status = DownloadEpisode.STATUS_WAITING
                t.errMsg = ""
                t.totalBytes = 0L
                t.downloadedBytes = 0L
                t.localFilePath = ""
                t.resolvedUrl = ""
                t.headersJson = ""
                t.updateTime = System.currentTimeMillis()
                runBlocking { dao().update(t) }
                fixed++
                Log.w("DownloadTask", "自检重置假完成条目($reason): ${t.displayTitle()}")
            }
        } catch (th: Throwable) {
            th.printStackTrace()
        }
        if (fixed > 0) postChanged()
        return fixed
    }

    private fun segmentPartsBroken(t: DownloadEpisode): String? {
        val index = File(t.localFilePath)
        if (!index.exists() || index.length() <= 0) return "索引缺失"
        val files = File(index.parentFile, "parts").listFiles() ?: return "分片缺失"
        val segs = files.filter { it.name.startsWith("seg_") }
        if (segs.isEmpty()) return "分片缺失"
        val samples = min(6, segs.size)
        for (i in 0 until samples) {
            val idx = if (samples == 1) 0 else Math.round(i * (segs.size - 1) / (samples - 1).toFloat())
            val pick = segs[idx]
            if (pick.length() <= 0 || ContentSniff.isGarbageHead(ContentSniff.sniff(pick, 16))) {
                return "分片内容非视频"
            }
        }
        return null
    }

    private fun kickWhenSourceReady() {
        scheduler.execute {
            for (i in 0 until 60) {
                if (ApiConfig.get().getSourceBeanList().isNotEmpty()) break
                try {
                    Thread.sleep(1000)
                } catch (_: InterruptedException) {
                    Thread.currentThread().interrupt()
                    return@execute
                }
            }
            DownloadService.start()
            kick()
        }
    }

    fun enqueue(tasksToAdd: List<DownloadEpisode>) {
        if (tasksToAdd.isEmpty()) return
        scope.launch {
            val now = System.currentTimeMillis()
            val existingKeys = HashSet<String>()
            for (e in dao().getAll()) {
                if (e.status == DownloadEpisode.STATUS_FAILED) continue
                existingKeys.add("${e.sourceKey}|${e.vodId}|${e.flag}|${e.episodeIndex}")
            }
            val accepted = ArrayList<DownloadEpisode>()
            for (t in tasksToAdd) {
                if (existingKeys.add("${t.sourceKey}|${t.vodId}|${t.flag}|${t.episodeIndex}")) {
                    accepted.add(t)
                }
            }
            if (accepted.isEmpty()) return@launch
            _pausedAll.value = false
            for (t in accepted) {
                pauseIds.remove(t.id)
                cancelIds.remove(t.id)
                clearRetryState(t.id)
                t.status = DownloadEpisode.STATUS_WAITING
                if (t.createTime <= 0) t.createTime = now
                t.updateTime = now
                val rowId = dao().insert(t)
                if (t.id == 0) t.id = rowId.toInt()
            }
            postChanged()
            DownloadService.start()
            kick()
        }
    }

    fun pause(episodeId: Int) {
        pauseIds[episodeId] = true
        DownloadHttp.cancelTag(episodeId)
        scope.launch {
            val t = dao().get(episodeId)
            if (t != null && t.status == DownloadEpisode.STATUS_WAITING) {
                pauseIds.remove(episodeId)
                t.status = DownloadEpisode.STATUS_PAUSED
                t.updateTime = System.currentTimeMillis()
                dao().update(t)
                postChanged()
            }
        }
    }

    fun resume(episodeId: Int) {
        pauseIds.remove(episodeId)
        clearRetryState(episodeId)
        scope.launch {
            val t = dao().get(episodeId) ?: return@launch
            if (t.status == DownloadEpisode.STATUS_PAUSED || t.status == DownloadEpisode.STATUS_FAILED) {
                if (t.status == DownloadEpisode.STATUS_FAILED) {
                    t.resolvedUrl = ""
                    t.headersJson = ""
                }
                t.status = DownloadEpisode.STATUS_WAITING
                t.errMsg = ""
                t.updateTime = System.currentTimeMillis()
                dao().update(t)
                _pausedAll.value = false
                postChanged()
                DownloadService.start()
                kick()
            }
        }
    }

    fun cancel(episodeId: Int) {
        cancelIds[episodeId] = true
        pauseIds.remove(episodeId)
        DownloadHttp.cancelTag(episodeId)
        scope.launch {
            val t = dao().get(episodeId)
            if (t != null && t.status != DownloadEpisode.STATUS_DOWNLOADING && t.status != DownloadEpisode.STATUS_RESOLVING) {
                removeTask(t)
                postChanged()
            }
        }
    }

    fun deleteVod(sourceKey: String, vodId: String, flag: String) {
        scope.launch {
            val list = dao().getByVod(sourceKey, vodId, flag)
            for (t in list) {
                cancelIds[t.id] = true
                pauseIds.remove(t.id)
                DownloadHttp.cancelTag(t.id)
                if (t.status != DownloadEpisode.STATUS_DOWNLOADING && t.status != DownloadEpisode.STATUS_RESOLVING) {
                    removeTask(t)
                }
            }
            postChanged()
        }
    }

    fun clearAll() {
        _pausedAll.value = true
        DownloadHttp.cancelAll()
        scope.launch {
            val all = dao().getAll()
            for (t in all) {
                cancelIds[t.id] = true
                removeTask(t)
            }
            _progress.value = emptyMap()
            postChanged()
        }
    }

    fun pauseAll() {
        _pausedAll.value = true
        DownloadHttp.cancelAll()
        scope.launch {
            val all = dao().getAll()
            val now = System.currentTimeMillis()
            var changed = false
            for (t in all) {
                if (t.status == DownloadEpisode.STATUS_WAITING) {
                    t.status = DownloadEpisode.STATUS_PAUSED
                    t.updateTime = now
                    dao().update(t)
                    changed = true
                }
            }
            if (changed) postChanged()
        }
    }

    fun resumeAll() {
        _pausedAll.value = false
        scope.launch {
            val all = dao().getAll()
            val now = System.currentTimeMillis()
            var hasWaiting = false
            for (t in all) {
                if (t.status == DownloadEpisode.STATUS_PAUSED || t.status == DownloadEpisode.STATUS_FAILED) {
                    clearRetryState(t.id)
                    if (t.status == DownloadEpisode.STATUS_FAILED) {
                        t.resolvedUrl = ""
                        t.headersJson = ""
                    }
                    t.status = DownloadEpisode.STATUS_WAITING
                    t.errMsg = ""
                    t.updateTime = now
                    dao().update(t)
                }
                if (t.status == DownloadEpisode.STATUS_WAITING) hasWaiting = true
            }
            postChanged()
            if (hasWaiting) {
                DownloadService.start()
                kick()
            }
        }
    }

    fun retryAllFailed() {
        scope.launch {
            val all = dao().getAll()
            var count = 0
            val now = System.currentTimeMillis()
            for (t in all) {
                if (t.status != DownloadEpisode.STATUS_FAILED) continue
                clearRetryState(t.id)
                t.resolvedUrl = ""
                t.headersJson = ""
                t.status = DownloadEpisode.STATUS_WAITING
                t.errMsg = ""
                t.updateTime = now
                dao().update(t)
                count++
            }
            if (count > 0) {
                _pausedAll.value = false
                postChanged()
                DownloadService.start()
                kick()
            }
        }
    }

    fun isPausedAll(): Boolean = _pausedAll.value

    fun hasActiveTasks(): Boolean {
        val list = runBlocking { dao().getAll() }
        return list.any {
            it.status == DownloadEpisode.STATUS_WAITING ||
                it.status == DownloadEpisode.STATUS_RESOLVING ||
                it.status == DownloadEpisode.STATUS_DOWNLOADING
        }
    }

    fun onConfigChanged() {
        kick()
    }

    fun getMaxConcurrent(): Int = KV.get(KVKeys.DOWNLOAD_CONCURRENT, 2).coerceIn(1, 5)

    fun getUsableStorage(): Long = try {
        DownloadStorage.baseDir().usableSpace
    } catch (_: Throwable) {
        Long.MAX_VALUE
    }

    fun getRunningEpisodeIds(): Set<Int> = HashSet(runningIds)

    fun kick() {
        if (scheduler.isShutdown) return
        scheduler.execute { scheduleNext() }
    }

    private fun scheduleNext() {
        if (_pausedAll.value) return
        if (isWifiOnly() && !isWifi() && !tempAllowCellular) {
            Log.d("DownloadTask", "scheduleNext: 仅Wi-Fi模式且当前非Wi-Fi, 等待网络")
            return
        }
        if (getUsableStorage() < LOW_STORAGE_LIMIT) {
            Log.w("DownloadTask", "scheduleNext: 磁盘可用空间低于警戒阈值, 暂停调度新任务")
            return
        }
        val availableSlots = getMaxConcurrent() - runningIds.size
        for (i in 0 until availableSlots) {
            val task = nextWaitingTask(runningIds) ?: break
            val id = task.id
            runningIds.add(id)
            workerPool.execute {
                try {
                    processTask(task)
                } catch (th: Throwable) {
                    Log.e("DownloadTask", "processTask crashed: ${task.displayTitle()}", th)
                    if (!failOrRetry(task, "内部错误:${th.message}")) {
                        task.status = DownloadEpisode.STATUS_FAILED
                        task.errMsg = "内部错误:${th.message}"
                        touch(task)
                        postChanged()
                    }
                } finally {
                    runningIds.remove(id)
                    lastBytes.remove(id)
                    lastTime.remove(id)
                    lastCheckTimes.remove(id)
                    removeProgressEntry(id)
                    kick()
                }
            }
        }
    }

    private fun nextWaitingTask(excludeIds: Set<Int>? = runningIds): DownloadEpisode? {
        val all = runBlocking { dao().getAll() }
        val now = System.currentTimeMillis()
        var first: DownloadEpisode? = null
        for (t in all) {
            if (t.status != DownloadEpisode.STATUS_WAITING) continue
            if (excludeIds != null && excludeIds.contains(t.id)) continue
            val until = retryUntil[t.id]
            if (until != null && until > now) continue
            if (first == null || t.createTime < first.createTime) {
                first = t
            }
        }
        return first
    }

    private fun shouldAbort(id: Int): Boolean {
        if (_pausedAll.value || pauseIds.containsKey(id) || cancelIds.containsKey(id)) return true
        val now = System.currentTimeMillis()
        val last = lastCheckTimes[id]
        if (last == null || now - last > 3000L) {
            lastCheckTimes[id] = now
            if (isWifiOnly() && !isWifi() && !tempAllowCellular) {
                pauseIds[id] = true
                return true
            }
            if (getUsableStorage() < LOW_STORAGE_LIMIT) {
                pauseIds[id] = true
                return true
            }
        }
        return false
    }

    private fun processTask(task: DownloadEpisode) {
        val id = task.id
        if (pauseIds.containsKey(id) || _pausedAll.value) {
            pauseIds.remove(id)
            task.status = DownloadEpisode.STATUS_PAUSED
            touch(task)
            postChanged()
            return
        }
        if (cancelIds.containsKey(id)) {
            removeTaskSync(task)
            postChanged()
            return
        }
        task.status = DownloadEpisode.STATUS_RESOLVING
        task.errMsg = ""
        touch(task)
        postChanged()

        if (isSessionProxyUrl(task.resolvedUrl)) {
            task.resolvedUrl = ""
        }
        if (task.resolvedUrl.isEmpty()) {
            val resolved = PlayUrlResolver.resolve(task.sourceKey, task.flag, task.rawUrl)
            if (cancelIds.containsKey(id)) {
                removeTaskSync(task)
                postChanged()
                return
            }
            if (pauseIds.containsKey(id) || _pausedAll.value) {
                pauseIds.remove(id)
                task.status = DownloadEpisode.STATUS_PAUSED
                touch(task)
                postChanged()
                return
            }
            if (!resolved.ok) {
                if (failOrRetry(task, resolved.errMsg)) return
                task.status = DownloadEpisode.STATUS_FAILED
                task.errMsg = resolved.errMsg
                touch(task)
                postChanged()
                return
            }
            task.resolvedUrl = resolved.url
            task.headersJson = PlayUrlResolver.headersToJson(resolved.headers)
        }
        task.mediaType = if (task.resolvedUrl.contains(".m3u8")) {
            DownloadEpisode.TYPE_HLS
        } else {
            DownloadEpisode.TYPE_PROGRESSIVE
        }

        val dir = DownloadStorage.episodeDir(task.vodId, task.vodName, task.flag, task.episodeIndex, task.episodeName)
        task.localDir = dir.absolutePath

        task.status = DownloadEpisode.STATUS_DOWNLOADING
        touch(task)
        postChanged()

        val headers = PlayUrlResolver.headersFromJson(task.headersJson)
        if (task.mediaType == DownloadEpisode.TYPE_HLS) {
            runHlsTask(task, dir, headers, id)
            return
        }

        val ext = ProgressiveDownloader.guessExt(task.resolvedUrl)
        val target = File(dir, "source.$ext")
        var lastPostTime = 0L
        val listener = ProgressiveDownloader.ProgressListener { bytes, total ->
            val now = System.currentTimeMillis()
            if (now - lastPostTime > 500L) {
                lastPostTime = now
                postProgress(task, bytes, total, 0L, -1, -1)
            }
        }
        val r = ProgressiveDownloader.download(id, task.resolvedUrl, headers, target, { shouldAbort(id) }, listener)
        if (r.cancelled || cancelIds.containsKey(id)) {
            removeTaskSync(task)
            postChanged()
            return
        }
        if (r.playlistContent) {
            target.delete()
            task.mediaType = DownloadEpisode.TYPE_HLS
            touch(task)
            runHlsTask(task, dir, headers, id)
            return
        }
        if (r.paused || pauseIds.containsKey(id) || _pausedAll.value) {
            pauseIds.remove(id)
            task.status = DownloadEpisode.STATUS_PAUSED
            task.downloadedBytes = if (target.exists()) target.length() else 0L
            task.totalBytes = r.totalBytes
            touch(task)
            postChanged()
            return
        }
        if (!r.success) {
            if (failOrRetry(task, r.errMsg)) return
            task.status = DownloadEpisode.STATUS_FAILED
            task.errMsg = r.errMsg
            touch(task)
            postChanged()
            return
        }
        val stripped = ContentSniff.stripImageWrapper(target)
        if (stripped < 0) {
            target.delete()
            if (failOrRetry(task, "内容无效,非视频文件")) return
            task.status = DownloadEpisode.STATUS_FAILED
            task.errMsg = "内容无效,非视频文件"
            touch(task)
            postChanged()
            return
        }
        val shouldMerge = KV.get(KVKeys.DOWNLOAD_MERGE_MP4, true)
        if (ext == "mp4" || !shouldMerge) {
            task.localFilePath = target.absolutePath
            task.totalBytes = target.length()
        } else {
            val outFile = File(dir, "index.mp4")
            postMerging(task)
            if (MediaMerger.remuxToMp4(target, outFile)) {
                target.delete()
                task.localFilePath = outFile.absolutePath
                task.totalBytes = outFile.length()
            } else {
                outFile.delete()
                task.localFilePath = target.absolutePath
                task.totalBytes = target.length()
            }
        }
        task.downloadedBytes = task.totalBytes
        finishTask(task)
    }

    private fun runHlsTask(task: DownloadEpisode, dir: File, headers: Map<String, String>?, id: Int) {
        var lastPostTime = 0L
        val listener = HlsDownloader.ProgressListener { done, total, bytes ->
            val now = System.currentTimeMillis()
            if (now - lastPostTime > 500L) {
                lastPostTime = now
                postProgress(task, bytes, 0L, bytes, done, total)
            }
        }
        val refresher = HlsDownloader.PlaylistRefresher {
            val rr = PlayUrlResolver.resolve(task.sourceKey, task.flag, task.rawUrl)
            if (!rr.ok || rr.url.isEmpty()) return@PlaylistRefresher null
            task.resolvedUrl = rr.url
            task.headersJson = PlayUrlResolver.headersToJson(rr.headers)
            HlsDownloader.Refreshed(rr.url, rr.headers)
        }
        val r = HlsDownloader.download(id, task.resolvedUrl, headers, dir, { shouldAbort(id) }, listener, refresher)
        if (r.cancelled || cancelIds.containsKey(id)) {
            removeTaskSync(task)
            postChanged()
            return
        }
        if (r.paused || pauseIds.containsKey(id) || _pausedAll.value) {
            pauseIds.remove(id)
            task.status = DownloadEpisode.STATUS_PAUSED
            task.downloadedBytes = DownloadStorage.dirSize(dir)
            touch(task)
            postChanged()
            return
        }
        if (!r.success) {
            if (failOrRetry(task, r.errMsg, r.segmentsDone)) return
            task.status = DownloadEpisode.STATUS_FAILED
            task.errMsg = r.errMsg
            touch(task)
            postChanged()
            return
        }
        val shouldMerge = KV.get(KVKeys.DOWNLOAD_MERGE_MP4, true)
        val playlistFile = File(r.localPlaylistPath)
        val mergeInput = File(r.mergeInputPath)
        val outFile = File(dir, "index.mp4")
        if (shouldMerge) {
            postMerging(task)
            val merged = MediaMerger.mergeToMp4(mergeInput, outFile)
            if (cancelIds.containsKey(id)) {
                removeTaskSync(task)
                postChanged()
                return
            }
            if (pauseIds.containsKey(id) || _pausedAll.value) {
                pauseIds.remove(id)
                task.status = DownloadEpisode.STATUS_PAUSED
                touch(task)
                postChanged()
                return
            }
            if (merged) {
                DownloadStorage.deleteRecursive(DownloadStorage.partsDir(dir))
                playlistFile.delete()
                task.localFilePath = outFile.absolutePath
                task.totalBytes = outFile.length()
            } else {
                Log.w("DownloadTask", "HLS合并回退分片模式: ${task.displayTitle()} 原因: ${MediaMerger.lastError()}")
                mergeInput.delete()
                task.localFilePath = playlistFile.absolutePath
                task.totalBytes = DownloadStorage.dirSize(dir)
            }
        } else {
            mergeInput.delete()
            task.localFilePath = playlistFile.absolutePath
            task.totalBytes = DownloadStorage.dirSize(dir)
        }
        task.downloadedBytes = task.totalBytes
        finishTask(task)
    }

    private fun finishTask(task: DownloadEpisode) {
        maybeExportToSaf(task)
        task.status = DownloadEpisode.STATUS_DONE
        task.errMsg = ""
        clearRetryState(task.id)
        touch(task)
        _events.tryEmit(DownloadEvent.Done(task.id, task.displayTitle(), task.totalBytes))
        postChanged()
    }

    private fun maybeExportToSaf(task: DownloadEpisode) {
        try {
            val custom = KV.get(KVKeys.DOWNLOAD_CUSTOM_PATH, "")
            if (!DownloadStorage.isSafUri(custom)) return
            if (task.localFilePath.isEmpty() || !task.localFilePath.endsWith(".mp4")) return
            val localFile = File(task.localFilePath)
            if (!localFile.exists()) return
            val subDirName = task.vodName.ifEmpty { "AVBox" }
            val fileName = String.format("%03d_%s.mp4", task.episodeIndex + 1, DownloadStorage.sanitize(task.episodeName))
            val safUri = DownloadStorage.exportFileToSaf(AppContextHolder.context(), localFile, custom, subDirName, fileName)
            if (safUri != null) {
                localFile.delete()
                task.localFilePath = safUri.toString()
            }
        } catch (th: Throwable) {
            th.printStackTrace()
        }
    }

    private suspend fun removeTask(task: DownloadEpisode) {
        cancelIds.remove(task.id)
        pauseIds.remove(task.id)
        clearRetryState(task.id)
        if (task.localDir.isNotEmpty()) {
            DownloadStorage.deleteRecursive(File(task.localDir))
            DownloadStorage.cleanEmptyParents(File(task.localDir))
        }
        if (DownloadStorage.isSafUri(task.localFilePath)) {
            DownloadStorage.deleteSafFile(AppContextHolder.context(), task.localFilePath)
        }
        dao().delete(task)
    }

    private fun removeTaskSync(task: DownloadEpisode) = runBlocking { removeTask(task) }

    private fun touch(task: DownloadEpisode) {
        task.updateTime = System.currentTimeMillis()
        runBlocking { dao().update(task) }
    }

    private fun isSessionProxyUrl(url: String): Boolean =
        url.startsWith("http://127.0.0.1") || url.startsWith("http://localhost") ||
            url.startsWith("https://127.0.0.1") || url.startsWith("https://localhost")

    private fun failOrRetry(task: DownloadEpisode, errMsg: String, attemptSegments: Int = -1): Boolean {
        val id = task.id
        if (pauseIds.containsKey(id) || cancelIds.containsKey(id) || _pausedAll.value) return false
        val count = retryCounts.merge(id, 1, Int::plus) ?: 1
        if (count > MAX_AUTO_RETRY) {
            clearRetryState(id)
            return false
        }
        val delay = if (isThrottledFailure(errMsg, attemptSegments)) {
            RETRY_DELAYS_THROTTLED[min(count - 1, RETRY_DELAYS_THROTTLED.size - 1)]
        } else {
            RETRY_DELAY_MS
        }
        task.resolvedUrl = ""
        task.headersJson = ""
        task.status = DownloadEpisode.STATUS_WAITING
        task.errMsg = "下载失败,自动重试($count/$MAX_AUTO_RETRY)" + if (errMsg.isEmpty()) "" else " · $errMsg"
        retryUntil[id] = System.currentTimeMillis() + delay
        touch(task)
        postChanged()
        retryHandler.postDelayed({ kick() }, delay)
        return true
    }

    private fun isThrottledFailure(errMsg: String, attemptSegments: Int): Boolean {
        if (errMsg.contains("HTTP 401") || errMsg.contains("HTTP 404") ||
            errMsg.contains("HTTP 403") || errMsg.contains("内容无效")
        ) return true
        return attemptSegments >= 20
    }

    private fun clearRetryState(episodeId: Int) {
        retryCounts.remove(episodeId)
        retryUntil.remove(episodeId)
    }

    private fun postProgress(
        task: DownloadEpisode,
        downloaded: Long,
        total: Long,
        hlsBytes: Long,
        segmentsDone: Int,
        segmentsTotal: Int,
    ) {
        val effectiveBytes = if (total > 0) downloaded else hlsBytes
        val preBytes = lastBytes[task.id]
        val preTime = lastTime[task.id]
        val now = System.currentTimeMillis()
        val speed = if (preBytes != null && preTime != null && now > preTime) {
            max(0L, (downloaded - preBytes) * 1000L / (now - preTime))
        } else {
            0L
        }
        lastBytes[task.id] = downloaded
        lastTime[task.id] = now
        val p = DownloadProgress(
            episodeId = task.id,
            downloadedBytes = effectiveBytes,
            totalBytes = total,
            speedBytes = speed,
            segmentsDone = segmentsDone,
            segmentsTotal = segmentsTotal,
            merging = false,
        )
        _progress.value = _progress.value.toMutableMap().apply { put(task.id, p) }
        _events.tryEmit(DownloadEvent.Progress(p, task.displayTitle()))
    }

    private fun postMerging(task: DownloadEpisode) {
        val current = _progress.value[task.id] ?: DownloadProgress(task.id)
        _progress.value = _progress.value.toMutableMap().apply {
            put(task.id, current.copy(merging = true))
        }
        _events.tryEmit(DownloadEvent.Merging(task.id, task.displayTitle()))
    }

    private fun removeProgressEntry(episodeId: Int) {
        if (_progress.value.containsKey(episodeId)) {
            _progress.value = _progress.value.toMutableMap().apply { remove(episodeId) }
        }
    }

    private fun postChanged() {
        refreshTasksSnapshot()
        _events.tryEmit(DownloadEvent.TasksChanged)
    }

    fun refreshTasksSnapshot() {
        try {
            _tasks.value = runBlocking { dao().getAll() }
        } catch (_: Throwable) {
        }
    }

    suspend fun getCompletedEpisode(sourceKey: String, vodId: String, flag: String, episodeIndex: Int): DownloadEpisode? {
        val ep = dao().getCompleted(sourceKey, vodId, flag, episodeIndex) ?: return null
        return if (isCompletedFileValid(ep.localFilePath)) ep else null
    }

    suspend fun getCompletedByUrl(url: String): DownloadEpisode? {
        if (url.isEmpty()) return null
        val ep = dao().getCompletedByUrl(url) ?: return null
        return if (isCompletedFileValid(ep.localFilePath)) ep else null
    }

    suspend fun getEpisodesByVod(sourceKey: String, vodId: String, flag: String): List<DownloadEpisode> =
        dao().getByVod(sourceKey, vodId, flag)

    private fun isCompletedFileValid(path: String): Boolean {
        if (path.isEmpty()) return false
        return if (DownloadStorage.isSafUri(path)) {
            DownloadStorage.isSafFileExist(AppContextHolder.context(), path)
        } else {
            val f = File(path)
            f.exists() && f.length() > 0
        }
    }

    fun setTempAllowCellular(allow: Boolean) {
        tempAllowCellular = allow
        if (allow) kick()
    }

    fun isWifiOnly(): Boolean = !KV.get(KVKeys.DOWNLOAD_ALLOW_CELLULAR, false)

    fun needsCellularConfirm(): Boolean = isWifiOnly() && !isWifi() && !tempAllowCellular

    fun isWifi(): Boolean {
        return try {
            val context = AppContextHolder.context() ?: return true
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return true
            val caps = cm.getNetworkCapabilities(cm.activeNetwork)
            val wifi = caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
            if (wifi && tempAllowCellular) tempAllowCellular = false
            wifi
        } catch (_: Throwable) {
            true
        }
    }
}
