package com.github.tvbox.osc.download

import okhttp3.Request
import okhttp3.Response
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import kotlin.math.max

/**
 * 渐进式 (mp4/mkv/ts/flv 等) 单文件下载器，支持 Range 断点续传。
 */
object ProgressiveDownloader {
    fun interface AbortChecker {
        fun shouldAbort(): Boolean
    }

    fun interface ProgressListener {
        fun onProgress(downloadedBytes: Long, totalBytes: Long)
    }

    class Result {
        var success: Boolean = false
        var paused: Boolean = false
        var cancelled: Boolean = false
        internal var restart: Boolean = false
        var playlistContent: Boolean = false
        var errMsg: String = ""
        var localFilePath: String = ""
        var totalBytes: Long = 0L
    }

    private const val DEFAULT_UA =
        "Mozilla/5.0 (Linux; Android 11) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"

    @JvmStatic
    fun download(
        tag: Any?,
        url: String,
        headers: Map<String, String>?,
        target: File,
        abort: AbortChecker,
        listener: ProgressListener?,
    ): Result {
        var downloaded = if (target.exists() && target.length() > 0) target.length() else 0L
        for (attempt in 0 until 2) {
            val result = downloadOnce(tag, url, headers, target, abort, listener, downloaded)
            if (result.restart) {
                downloaded = 0L
                continue
            }
            return result
        }
        return Result().apply { errMsg = "下载请求失败: HTTP 416" }
    }

    private fun downloadOnce(
        tag: Any?,
        url: String,
        headers: Map<String, String>?,
        target: File,
        abort: AbortChecker,
        listener: ProgressListener?,
        initialDownloaded: Long,
    ): Result {
        val result = Result()
        var downloaded = initialDownloaded
        val client = DownloadHttp.client()
        try {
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
            if (downloaded > 0) {
                builder.header("Range", "bytes=$downloaded-")
            }
            client.newCall(builder.build()).execute().use { response ->
                if (response.code == 416) {
                    val total = totalFromContentRange(response.header("Content-Range"))
                    if (total >= 0 && downloaded >= total) {
                        result.success = true
                        result.totalBytes = max(total, target.length())
                        result.localFilePath = target.absolutePath
                    } else {
                        result.restart = true
                    }
                    return result
                }
                if (!response.isSuccessful || response.body == null) {
                    result.errMsg = "下载请求失败: HTTP ${response.code}"
                    return result
                }
                val range = response.header("Content-Range")
                val contentLength = response.body!!.contentLength()
                var totalBytes = when {
                    response.code == 206 && range != null && range.contains("/") -> {
                        range.substringAfterLast('/').toLongOrNull() ?: (downloaded + contentLength)
                    }
                    response.code == 200 -> {
                        downloaded = 0L
                        target.delete()
                        contentLength
                    }
                    else -> downloaded + contentLength
                }
                if (totalBytes <= 0 && downloaded > 0) totalBytes = downloaded

                val resume = response.code == 206 && downloaded > 0
                val input = response.body!!.byteStream()
                var sniff: ByteArray? = null
                if (!resume) {
                    sniff = readUpTo(input, 16)
                    if (sniff == null || sniff.isEmpty()) {
                        result.errMsg = "下载内容为空(0字节)"
                        return result
                    }
                    if (ContentSniff.isM3u8(sniff) || contentTypeMpegurl(response)) {
                        result.playlistContent = true
                        return result
                    }
                    if (ContentSniff.isHtml(sniff)) {
                        result.errMsg = "源返回的是网页,不是视频文件"
                        return result
                    }
                }
                FileOutputStream(target, resume).use { fos ->
                    if (sniff != null) {
                        fos.write(sniff)
                        downloaded += sniff.size
                    }
                    val buf = ByteArray(64 * 1024)
                    var lastNotify = 0L
                    while (true) {
                        val len = input.read(buf)
                        if (len == -1) break
                        if (abort.shouldAbort()) {
                            result.paused = true
                            result.totalBytes = max(totalBytes, target.length())
                            result.localFilePath = target.absolutePath
                            return result
                        }
                        fos.write(buf, 0, len)
                        downloaded += len
                        val now = System.currentTimeMillis()
                        if (listener != null && now - lastNotify > 500L) {
                            lastNotify = now
                            listener.onProgress(downloaded, totalBytes)
                        }
                    }
                }
                result.success = true
                result.totalBytes = max(totalBytes, target.length())
                result.localFilePath = target.absolutePath
                return result
            }
        } catch (ioe: IOException) {
            if (abort.shouldAbort()) {
                result.paused = true
                result.totalBytes = max(result.totalBytes, target.length())
                result.localFilePath = target.absolutePath
                return result
            }
            result.errMsg = "下载异常: ${ioe.message}"
            return result
        } catch (th: Throwable) {
            result.errMsg = "下载异常: ${th.message}"
            return result
        }
    }

    private fun readUpTo(input: InputStream, maxBytes: Int): ByteArray? {
        val buf = ByteArray(maxBytes)
        var off = 0
        while (off < maxBytes) {
            val n = input.read(buf, off, maxBytes - off)
            if (n < 0) break
            off += n
        }
        return if (off == 0) null else buf.copyOf(off)
    }

    private fun contentTypeMpegurl(response: Response): Boolean {
        val ct = response.header("Content-Type")
        return ct != null && ct.lowercase().contains("mpegurl")
    }

    private fun totalFromContentRange(range: String?): Long {
        if (range == null) return -1L
        val slash = range.lastIndexOf('/')
        if (slash < 0) return -1L
        return range.substring(slash + 1).trim().toLongOrNull() ?: -1L
    }

    @JvmStatic
    fun guessExt(url: String): String {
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
        return "mp4"
    }
}
