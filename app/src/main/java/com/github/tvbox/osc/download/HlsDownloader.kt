package com.github.tvbox.osc.download

import android.util.Log
import com.github.tvbox.osc.util.KV
import com.github.tvbox.osc.util.KVKeys
import com.github.tvbox.osc.util.MD5
import okhttp3.Request
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.regex.Pattern
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlin.math.max
import kotlin.math.min

/**
 * HLS (m3u8 + ts/fMP4 分片) 下载器：
 * - 支持 master 播放列表（自动选最高码率）
 * - 支持 AES-128 加密（密钥一并下载，重写为本地相对路径，保留 IV）
 * - 支持 #EXT-X-MAP (init 段)
 * - 分片按序号命名，已存在且非空的分片直接跳过 -> 断点续传
 * - 分片被 401/404 拒绝时经 PlaylistRefresher 重新解析续传
 * - 输出本地 index.m3u8，分片/密钥引用全部重写为相对路径
 */
object HlsDownloader {
    fun interface AbortChecker {
        fun shouldAbort(): Boolean
    }

    fun interface ProgressListener {
        fun onProgress(segmentsDone: Int, segmentsTotal: Int, bytesDone: Long)
    }

    fun interface PlaylistRefresher {
        fun refresh(): Refreshed?
    }

    data class Refreshed(
        val url: String,
        val headers: Map<String, String>?,
    )

    class Result {
        var success: Boolean = false
        var paused: Boolean = false
        var cancelled: Boolean = false
        var errMsg: String = ""
        var segmentsDone: Int = 0
        var refreshable: Boolean = false
        var localPlaylistPath: String = ""
        var mergeInputPath: String = ""
        var totalBytes: Long = 0L
    }

    private class Segment(
        val remoteUrl: String,
        val localName: String,
        val keyLocalName: String?,
        val iv: String?,
        val initLocalName: String?,
        val sequence: Long,
    )

    private const val SEGMENT_RETRY = 2
    private const val MAX_PLAYLIST_REFRESH = 3
    private const val DEFAULT_UA =
        "Mozilla/5.0 (Linux; Android 11) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"
    private val ATTR_URI = Pattern.compile("URI=\"([^\"\\s]+)\"")
    private val IV_PATTERN = Pattern.compile("IV=0[xX]([0-9a-fA-F]+)")
    private val BANDWIDTH_PATTERN = Pattern.compile("BANDWIDTH=(\\d+)")

    @JvmStatic
    fun getThreads(): Int = KV.get(KVKeys.DOWNLOAD_HLS_THREADS, 3).coerceIn(2, 8)

    @JvmStatic
    fun download(
        tag: Any?,
        playlistUrl: String,
        headers: Map<String, String>?,
        episodeDir: File,
        abort: AbortChecker,
        listener: ProgressListener?,
        refresher: PlaylistRefresher?,
    ): Result {
        var currentUrl = playlistUrl
        var currentHeaders = headers
        var result: Result
        for (refresh in 0..MAX_PLAYLIST_REFRESH) {
            result = downloadOnce(tag, currentUrl, currentHeaders, episodeDir, abort, listener)
            if (result.success || result.paused || !result.refreshable || refresher == null) {
                return result
            }
            if (refresh >= MAX_PLAYLIST_REFRESH || abort.shouldAbort()) {
                return if (abort.shouldAbort()) aborted(result) else result
            }
            Log.w(
                "HlsDownloader",
                "分片链接失效,刷新播放列表重试(${refresh + 1}/$MAX_PLAYLIST_REFRESH) 已推进分片 ${result.segmentsDone}"
            )
            val fresh = refresher.refresh()
            if (fresh == null || fresh.url.isEmpty()) {
                Log.w("HlsDownloader", "刷新播放列表失败,按原失败返回")
                return result
            }
            currentUrl = fresh.url
            currentHeaders = fresh.headers
        }
        return Result().apply { errMsg = "分片下载失败" }
    }

    private fun downloadOnce(
        tag: Any?,
        initialUrl: String,
        headers: Map<String, String>?,
        episodeDir: File,
        abort: AbortChecker,
        listener: ProgressListener?,
    ): Result {
        val result = Result()
        val partsDir = DownloadStorage.partsDir(episodeDir)
        try {
            var playlistUrl = initialUrl
            if (abort.shouldAbort()) return aborted(result)
            var content = fetchText(tag, playlistUrl, headers)
            if (abort.shouldAbort()) return aborted(result)
            if (content.isNullOrEmpty() || !content.contains("#EXTM3U")) {
                result.errMsg = "播放列表获取失败(可能已失效,重试会重新解析)"
                result.refreshable = true
                return result
            }
            if (content.contains("#EXT-X-STREAM-INF")) {
                val child = pickBestVariant(content, playlistUrl)
                if (child.isNullOrEmpty()) {
                    result.errMsg = "未找到可用的播放列表"
                    return result
                }
                playlistUrl = child
                content = fetchText(tag, playlistUrl, headers)
                if (abort.shouldAbort()) return aborted(result)
                if (content.isNullOrEmpty() || !content.contains("#EXTM3U")) {
                    result.errMsg = "播放列表获取失败(可能已失效,重试会重新解析)"
                    result.refreshable = true
                    return result
                }
            }
            if (!content.contains("#EXT-X-ENDLIST")) {
                result.errMsg = "直播流暂不支持缓存"
                return result
            }

            val newline = if (content.contains("\r\n")) "\r\n" else "\n"
            val lines = content.split(newline)
            val playlistBase = playlistUrl.substring(0, playlistUrl.lastIndexOf('/') + 1)

            val segments = ArrayList<Segment>()
            val rewritten = ArrayList<String>()
            val keyLocalNames = LinkedHashMap<String, String>()
            val mapLocalNames = LinkedHashMap<String, String>()
            var mediaSequence = 0L
            var currentKeyLocal: String? = null
            var currentIv: String? = null
            var currentInitLocal: String? = null

            for (rawLine in lines) {
                var line = rawLine
                if (line.startsWith("#EXT-X-BYTERANGE")) {
                    result.errMsg = "该播放列表使用了暂不支持的分片方式"
                    return result
                }
                if (line.startsWith("#EXT-X-MEDIA-SEQUENCE:")) {
                    mediaSequence = line.substringAfter(':').trim().toLongOrNull() ?: mediaSequence
                } else if (line.startsWith("#EXT-X-KEY")) {
                    currentKeyLocal = null
                    currentIv = null
                    if (!line.contains("METHOD=NONE")) {
                        if (line.contains("SAMPLE-AES")) {
                            result.errMsg = "暂不支持 SAMPLE-AES 加密流"
                            return result
                        }
                        val m = ATTR_URI.matcher(line)
                        if (m.find()) {
                            val rawUri = m.group(1) ?: ""
                            val keyUri = resolveUrl(playlistBase, rawUri)
                            val localName = keyLocalNames.getOrPut(keyUri) {
                                "keys/${MD5.encode(keyUri) ?: keyUri.hashCode().toString()}.key"
                            }
                            currentKeyLocal = localName
                            line = line.replace("URI=\"$rawUri\"", "URI=\"$localName\"")
                        }
                        val iv = IV_PATTERN.matcher(line)
                        if (iv.find()) {
                            currentIv = iv.group(1)
                        }
                    }
                } else if (line.startsWith("#EXT-X-MAP")) {
                    currentInitLocal = null
                    val m = ATTR_URI.matcher(line)
                    if (m.find()) {
                        val rawUri = m.group(1) ?: ""
                        val mapUri = resolveUrl(playlistBase, rawUri)
                        val localName = mapLocalNames.getOrPut(mapUri) {
                            val ext = guessExt(mapUri, "mp4")
                            "init_${MD5.encode(mapUri) ?: mapUri.hashCode().toString()}.$ext"
                        }
                        currentInitLocal = localName
                        line = line.replace("URI=\"$rawUri\"", "URI=\"$localName\"")
                    }
                } else if (line.isNotEmpty() && !line.startsWith('#')) {
                    val segUri = resolveUrl(playlistBase, line)
                    val ext = guessExt(segUri, "ts")
                    val seg = Segment(
                        remoteUrl = segUri,
                        localName = "seg_${segments.size}.$ext",
                        keyLocalName = currentKeyLocal,
                        iv = currentIv,
                        initLocalName = currentInitLocal,
                        sequence = mediaSequence,
                    )
                    segments.add(seg)
                    mediaSequence++
                    line = "parts/${seg.localName}"
                }
                rewritten.add(line)
            }

            if (segments.isEmpty()) {
                result.errMsg = "播放列表中没有可下载的分片"
                return result
            }

            for ((remote, local) in keyLocalNames) {
                if (abort.shouldAbort()) return aborted(result)
                val keyFile = File(partsDir, local)
                if (!keyFile.exists() || keyFile.length() <= 0) {
                    keyFile.parentFile?.mkdirs()
                    val code = downloadToFile(tag, remote, headers, keyFile, abort)
                    if (code != 200 && code != 206 && !abort.shouldAbort()) {
                        result.errMsg = "密钥下载失败(${httpText(code)})"
                        return result
                    }
                    if (abort.shouldAbort()) return aborted(result)
                }
            }

            for ((remote, local) in mapLocalNames) {
                if (abort.shouldAbort()) return aborted(result)
                val initFile = File(partsDir, local)
                if (!initFile.exists() || initFile.length() <= 0) {
                    val code = downloadToFile(tag, remote, headers, initFile, abort)
                    if (code != 200 && code != 206 && !abort.shouldAbort()) {
                        result.errMsg = "init 段下载失败(${httpText(code)})"
                        return result
                    }
                    if (abort.shouldAbort()) return aborted(result)
                }
            }

            val total = segments.size
            val doneCount = AtomicInteger(0)
            val bytesCount = AtomicLong(0)
            val failed = AtomicBoolean(false)
            val failMsg = StringBuilder("分片下载失败")
            val pool = Executors.newFixedThreadPool(getThreads())
            val futures = ArrayList<Future<*>>(segments.size)
            for (seg in segments) {
                futures.add(
                    pool.submit {
                        if (failed.get() || abort.shouldAbort()) return@submit
                        val target = File(partsDir, seg.localName)
                        var ok = target.exists() && target.length() > 0 &&
                            !(seg.localName.startsWith("seg_") && isGarbageHead(target))
                        var lastCode = -1
                        var retry = 0
                        while (!ok && retry <= SEGMENT_RETRY) {
                            if (failed.get() || abort.shouldAbort()) return@submit
                            lastCode = downloadToFile(tag, seg.remoteUrl, headers, target, abort)
                            if ((lastCode == 200 || lastCode == 206) && seg.localName.startsWith("seg_")) {
                                val stripped = ContentSniff.stripImageWrapper(target)
                                if (stripped < 0) {
                                    target.delete()
                                    lastCode = -2
                                }
                            }
                            ok = lastCode == 200 || lastCode == 206
                            retry++
                        }
                        if (!ok) {
                            if (abort.shouldAbort()) return@submit
                            failed.set(true)
                            failMsg.append(": ").append(seg.localName).append("(").append(httpText(lastCode)).append(")")
                            if (lastCode == 401 || lastCode == 404) {
                                result.refreshable = true
                            }
                            return@submit
                        }
                        bytesCount.addAndGet(target.length())
                        val done = doneCount.incrementAndGet()
                        if (listener != null && !failed.get()) {
                            listener.onProgress(done, total, bytesCount.get())
                        }
                    }
                )
            }
            try {
                for (f in futures) {
                    while (!f.isDone) {
                        if (abort.shouldAbort() || failed.get()) {
                            pool.shutdownNow()
                            result.segmentsDone = doneCount.get()
                            if (abort.shouldAbort()) return aborted(result)
                            result.errMsg = failMsg.toString()
                            return result
                        }
                        Thread.sleep(150)
                    }
                    f.get()
                }
            } catch (_: InterruptedException) {
                pool.shutdownNow()
                return aborted(result)
            } catch (th: Throwable) {
                pool.shutdownNow()
                result.errMsg = "分片下载失败: ${th.message}"
                return result
            } finally {
                pool.shutdown()
            }

            if (failed.get()) {
                result.segmentsDone = doneCount.get()
                result.errMsg = failMsg.toString()
                return result
            }
            if (abort.shouldAbort()) return aborted(result)

            val playlistFile = File(episodeDir, "index.m3u8")
            FileOutputStream(playlistFile).use { fos ->
                fos.write(rewritten.joinToString(newline, postfix = newline).toByteArray(Charsets.UTF_8))
            }

            val concatFile = try {
                buildConcatFile(segments, partsDir)
            } catch (th: Throwable) {
                th.printStackTrace()
                result.errMsg = "合并准备失败: ${th.message}"
                return result
            }

            result.success = true
            result.localPlaylistPath = playlistFile.absolutePath
            result.mergeInputPath = concatFile.absolutePath
            result.totalBytes = DownloadStorage.dirSize(episodeDir)
            return result
        } catch (th: Throwable) {
            th.printStackTrace()
            result.errMsg = "下载异常: ${th.message}"
            return result
        }
    }

    private fun aborted(result: Result): Result = result.apply { paused = true }

    private fun buildConcatFile(segments: List<Segment>, partsDir: File): File {
        val fmp4 = segments.any { it.initLocalName != null }
        val concat = File(partsDir, if (fmp4) "concat.mp4" else "concat.ts")
        FileOutputStream(concat).use { out ->
            if (fmp4) {
                segments.firstOrNull()?.initLocalName?.let { initName ->
                    writeFileTo(File(partsDir, initName), out)
                }
            }
            for (seg in segments) {
                val segFile = File(partsDir, seg.localName)
                if (!segFile.exists() || segFile.length() <= 0) {
                    throw IllegalStateException("分片缺失: ${seg.localName}")
                }
                var data = readFileBytes(segFile)
                if (seg.keyLocalName != null) {
                    val key = readFileBytes(File(partsDir, seg.keyLocalName))
                    if (key.size < 16) throw IllegalStateException("密钥文件无效")
                    val iv = ByteArray(16)
                    if (seg.iv != null) {
                        val parsed = hexToBytes(seg.iv)
                        System.arraycopy(parsed, 0, iv, max(0, 16 - parsed.size), min(16, parsed.size))
                    } else {
                        var seq = seg.sequence
                        for (i in 15 downTo 8) {
                            iv[i] = (seq and 0xFF).toByte()
                            seq = seq ushr 8
                        }
                    }
                    val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
                    cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, 0, 16, "AES"), IvParameterSpec(iv))
                    data = cipher.doFinal(data)
                }
                out.write(data)
            }
        }
        return concat
    }

    private fun readFileBytes(file: File): ByteArray {
        val cap = min(file.length(), (Int.MAX_VALUE / 2).toLong()).toInt().coerceAtLeast(1024)
        val bos = ByteArrayOutputStream(cap)
        FileInputStream(file).use { fis ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val len = fis.read(buf)
                if (len == -1) break
                bos.write(buf, 0, len)
            }
        }
        return bos.toByteArray()
    }

    private fun writeFileTo(src: File, out: FileOutputStream) {
        FileInputStream(src).use { fis ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val len = fis.read(buf)
                if (len == -1) break
                out.write(buf, 0, len)
            }
        }
    }

    private fun hexToBytes(rawHex: String): ByteArray {
        var hex = rawHex.trim()
        if (hex.length % 2 != 0) hex = "0$hex"
        return ByteArray(hex.length / 2) { i ->
            hex.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
    }

    private fun pickBestVariant(content: String, baseUrl: String): String? {
        val newline = if (content.contains("\r\n")) "\r\n" else "\n"
        var bestBandwidth = -1L
        var bestUrl: String? = null
        var currentBandwidth = -1L
        val base = baseUrl.substring(0, baseUrl.lastIndexOf('/') + 1)
        for (line in content.split(newline)) {
            if (line.startsWith("#EXT-X-STREAM-INF")) {
                val m = BANDWIDTH_PATTERN.matcher(line)
                currentBandwidth = if (m.find()) m.group(1)?.toLongOrNull() ?: 0L else 0L
            } else if (line.isNotEmpty() && !line.startsWith('#')) {
                if (currentBandwidth > bestBandwidth) {
                    bestBandwidth = currentBandwidth
                    bestUrl = resolveUrl(base, line)
                }
                currentBandwidth = -1L
            }
        }
        return bestUrl
    }

    private fun resolveUrl(base: String, url: String): String {
        if (url.startsWith("http://") || url.startsWith("https://")) return url
        if (url.startsWith("/")) {
            val i = base.indexOf('/', 9)
            return if (i > 0) base.substring(0, i) + url else base + url
        }
        return base + url
    }

    private fun guessExt(url: String, def: String): String {
        try {
            val path = url.substringBefore('?')
            val dot = path.lastIndexOf('.')
            val slash = path.lastIndexOf('/')
            if (dot > slash && dot >= 0 && dot < path.length - 1) {
                val ext = path.substring(dot + 1).lowercase()
                if (ext.length <= 5 && ext.matches(Regex("[a-z0-9]+"))) return ext
            }
        } catch (_: Throwable) {
        }
        return def
    }

    private fun downloadToFile(
        tag: Any?,
        url: String,
        headers: Map<String, String>?,
        target: File,
        abort: AbortChecker,
    ): Int {
        val client = DownloadHttp.hlsClient()
        val builder = Request.Builder().url(url)
        if (tag != null) builder.tag(tag)
        builder.header("User-Agent", DEFAULT_UA)
        headers?.forEach { (k, v) ->
            if (k.equals("user-agent", ignoreCase = true)) {
                builder.header("User-Agent", v)
            } else {
                builder.header(k, v)
            }
        }
        val tmp = File("${target.absolutePath}.tmp")
        try {
            client.newCall(builder.build()).execute().use { response ->
                val code = response.code
                val body = response.body
                if (!response.isSuccessful || body == null) {
                    return code
                }
                body.byteStream().use { input ->
                    FileOutputStream(tmp).use { fos ->
                        val buf = ByteArray(64 * 1024)
                        while (true) {
                            val len = input.read(buf)
                            if (len == -1) break
                            if (abort.shouldAbort()) {
                                tmp.delete()
                                return -1
                            }
                            fos.write(buf, 0, len)
                        }
                    }
                }
                if (!tmp.renameTo(target)) {
                    tmp.delete()
                    return -1
                }
                return code
            }
        } catch (_: Throwable) {
            tmp.delete()
            return -1
        }
    }

    private fun httpText(code: Int): String = when {
        code == -2 -> "内容无效,非视频分片"
        code > 0 -> "HTTP $code"
        else -> "网络异常"
    }

    private fun isGarbageHead(file: File): Boolean =
        ContentSniff.isGarbageHead(ContentSniff.sniff(file, 16))

    private fun fetchText(tag: Any?, url: String, headers: Map<String, String>?): String? {
        val client = DownloadHttp.hlsClient()
        val builder = Request.Builder().url(url)
        if (tag != null) builder.tag(tag)
        builder.header("User-Agent", DEFAULT_UA)
        headers?.forEach { (k, v) ->
            if (k.equals("user-agent", ignoreCase = true)) {
                builder.header("User-Agent", v)
            } else {
                builder.header(k, v)
            }
        }
        client.newCall(builder.build()).execute().use { response ->
            return response.body?.string()
        }
    }
}
