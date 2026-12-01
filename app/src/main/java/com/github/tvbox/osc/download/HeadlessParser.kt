package com.github.tvbox.osc.download

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.webkit.ConsoleMessage
import android.webkit.CookieManager
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import com.github.tvbox.osc.api.ApiConfig
import com.github.tvbox.osc.bean.ParseBean
import com.github.tvbox.osc.bean.SourceBean
import com.github.tvbox.osc.util.AdBlocker
import com.github.tvbox.osc.util.AppContextHolder
import com.github.tvbox.osc.util.DefaultConfig
import com.github.tvbox.osc.util.VideoParseRuler
import org.json.JSONObject
import java.net.URI
import java.net.URLEncoder
import java.util.LinkedList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * 无界面解析器：把需要在线解析 (parse=1/jx=1) 的集数解析成真实直链。
 * 支持 json 解析 (type 1/2/3) 与后台 WebView 网页嗅探 (type 0/兜底)。
 * 发起任何请求前都经 isSafeHttpUrl 校验：仅 http/https，拒绝 localhost/环回/私有/保留地址。
 */
class HeadlessParser private constructor(private val sourceBean: SourceBean?) {
    class Result {
        var ok: Boolean = false
        var url: String = ""
        var headers: HashMap<String, String>? = null
        var errMsg: String = ""
    }

    private var parseFlag: String = ""
    private var webUrl: String = ""
    private var webUserAgent: String? = null
    private var webHeaderMap: Map<String, String>? = null

    private var webView: WebView? = null
    private val loadedUrls = HashMap<String, Boolean>()
    private val foundUrls = LinkedList<String>()
    private val foundHeaders = HashMap<String, HashMap<String, String>>()
    private val foundCount = AtomicInteger(0)

    private val latch = CountDownLatch(1)
    private val result = Result()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val sniffTimeout = Runnable {
        completeFail(sniffTimeoutMsg())
        destroyWebView()
    }

    @Volatile
    private var done = false

    private fun run(flag: String, playUrl: String, url: String, jx: Boolean): Result {
        parseFlag = flag
        webUrl = url
        try {
            val pb = chooseParseBean(playUrl, jx)
            if (pb == null) {
                completeFail("未配置可用解析接口")
            } else {
                dispatchParse(pb)
            }
        } catch (th: Throwable) {
            th.printStackTrace()
            completeFail("解析失败:${th.message}")
        }
        try {
            latch.await(TOTAL_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
            completeFail("解析被取消")
        }
        destroyWebView()
        return result
    }

    private fun chooseParseBean(playUrl: String, jx: Boolean): ParseBean? {
        val vipFlags = ApiConfig.get().vipParseFlags
        val useParse = (playUrl.isEmpty() && vipFlags != null && vipFlags.contains(parseFlag)) || jx
        if (useParse) {
            return ApiConfig.get().defaultParseBean
        }
        if (playUrl.startsWith("json:")) {
            return ParseBean().apply {
                type = 1
                url = playUrl.substring(5)
            }
        }
        if (playUrl.startsWith("parse:")) {
            val parseRedirect = playUrl.substring(6)
            for (p in ApiConfig.get().parseBeanList) {
                if (p.name == parseRedirect) return p
            }
        }
        return ParseBean().apply {
            type = 0
            url = playUrl
        }
    }

    private fun dispatchParse(pb: ParseBean) {
        when (pb.type) {
            0 -> {
                parseExtHeaders(pb)
                loadWebView(appendParam(pb.url.orEmpty(), webUrl))
            }
            1 -> {
                val target = appendParam(pb.url.orEmpty(), encodeUrl(webUrl))
                if (!isSafeHttpUrl(target)) {
                    completeFail("解析接口地址不安全,已拒绝请求")
                    return
                }
                POOL.execute {
                    val body = PlayUrlResolver.fetchText(target)
                    if (body.isNullOrEmpty()) {
                        completeFail("解析接口请求失败")
                        return@execute
                    }
                    try {
                        val play = jsonParse(body)
                        complete(play.getString("url"), toHeaderMap(play.optJSONObject("header")))
                    } catch (_: Throwable) {
                        completeFail("解析接口返回无效")
                    }
                }
            }
            2 -> {
                POOL.execute {
                    try {
                        val jxs = LinkedHashMap<String, String>()
                        for (p in ApiConfig.get().parseBeanList) {
                            if (p.type == 1) {
                                jxs[p.name.orEmpty()] = p.mixUrl().orEmpty()
                            }
                        }
                        handleJsonExtResult(ApiConfig.get().jsonExt(pb.url.orEmpty(), jxs, webUrl))
                    } catch (th: Throwable) {
                        completeFail("解析失败:${th.message}")
                    }
                }
            }
            3 -> {
                POOL.execute {
                    try {
                        val jxs = LinkedHashMap<String, HashMap<String, String>>()
                        var extendName = ""
                        for (p in ApiConfig.get().parseBeanList) {
                            val data = HashMap<String, String>()
                            data["url"] = p.url.orEmpty()
                            if (p.url == pb.url) extendName = p.name.orEmpty()
                            data["type"] = p.type.toString()
                            data["ext"] = p.ext.orEmpty()
                            jxs[p.name.orEmpty()] = data
                        }
                        val mixFlag = "${parseFlag}111"
                        val rs = ApiConfig.get().jsonExtMix(mixFlag, pb.url.orEmpty(), extendName, jxs, webUrl)
                        if (rs != null && rs.has("ua")) {
                            webUserAgent = rs.optString("ua").trim()
                        }
                        handleJsonExtResult(rs)
                    } catch (th: Throwable) {
                        completeFail("解析失败:${th.message}")
                    }
                }
            }
            else -> completeFail("不支持的解析类型")
        }
    }

    private fun handleJsonExtResult(rs: JSONObject?) {
        if (rs == null || !rs.has("url") || rs.optString("url").isEmpty()) {
            completeFail("解析接口未返回地址")
            return
        }
        if (rs.optInt("parse", 0) == 1) {
            loadWebView(DefaultConfig.checkReplaceProxy(rs.optString("url", "")))
            return
        }
        complete(rs.optString("url", ""), toHeaderMap(rs.optJSONObject("header")))
    }

    private fun jsonParse(json: String): JSONObject {
        val jsonPlayData = JSONObject(json)
        var url = if (jsonPlayData.has("data")) {
            jsonPlayData.getJSONObject("data").getString("url")
        } else {
            jsonPlayData.getString("url")
        }
        if (url.startsWith("//")) url = "http:$url"
        if (!url.startsWith("http")) throw IllegalStateException("非http地址")
        val headers = JSONObject()
        val ua = jsonPlayData.optString("user-agent", "")
        if (ua.trim().isNotEmpty()) headers.put("User-Agent", " $ua")
        val referer = jsonPlayData.optString("referer", "")
        if (referer.trim().isNotEmpty()) headers.put("Referer", " $referer")
        return JSONObject().apply {
            put("header", headers)
            put("url", url)
        }
    }

    private fun parseExtHeaders(pb: ParseBean) {
        val ext = pb.ext ?: return
        try {
            val jsonObject = JSONObject(ext)
            if (jsonObject.has("header")) {
                val headerJson = jsonObject.optJSONObject("header") ?: return
                val reqHeaders = HashMap<String, String>()
                val keys = headerJson.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    if (key.equals("user-agent", ignoreCase = true)) {
                        webUserAgent = headerJson.getString(key).trim()
                    } else {
                        reqHeaders[key] = headerJson.optString(key, "")
                    }
                }
                if (reqHeaders.isNotEmpty()) webHeaderMap = reqHeaders
            }
        } catch (_: Throwable) {
        }
    }

    private fun toHeaderMap(hds: JSONObject?): HashMap<String, String>? {
        if (hds == null) return null
        return try {
            val headers = HashMap<String, String>()
            val keys = hds.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                headers[key] = hds.getString(key)
            }
            if (headers.isEmpty()) null else headers
        } catch (_: Throwable) {
            null
        }
    }

    private fun encodeUrl(url: String): String = try {
        URLEncoder.encode(url, "UTF-8")
    } catch (_: Exception) {
        url
    }

    private fun loadWebView(url: String) {
        if (!isSafeHttpUrl(url)) {
            completeFail("解析页地址不安全,已拒绝加载")
            return
        }
        mainHandler.post {
            if (isDone()) return@post
            try {
                if (webView == null) {
                    val ctx = requireNotNull(AppContextHolder.context()) { "app context not initialized" }
                    webView = WebView(ctx).also { configWebView(it) }
                }
                val wv = webView ?: return@post
                wv.stopLoading()
                webUserAgent?.let { wv.settings.userAgentString = it }
                val headers = webHeaderMap
                if (headers != null) {
                    wv.loadUrl(url, headers)
                } else {
                    wv.loadUrl(url)
                }
                mainHandler.removeCallbacks(sniffTimeout)
                mainHandler.postDelayed(sniffTimeout, SNIFF_TIMEOUT_MS)
            } catch (th: Throwable) {
                completeFail("WebView初始化失败:${th.message}")
            }
        }
    }

    private fun destroyWebView() {
        mainHandler.post {
            val wv = webView
            webView = null
            if (wv != null) {
                try {
                    wv.stopLoading()
                    wv.loadUrl("about:blank")
                    wv.removeAllViews()
                    wv.destroy()
                } catch (_: Throwable) {
                }
            }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun configWebView(wv: WebView) {
        wv.isFocusable = false
        wv.isFocusableInTouchMode = false
        wv.clearFocus()
        wv.settings.apply {
            setNeedInitialFocus(false)
            allowContentAccess = true
            allowFileAccess = true
            allowUniversalAccessFromFileURLs = true
            allowFileAccessFromFileURLs = true
            databaseEnabled = true
            domStorageEnabled = true
            javaScriptEnabled = true
            mediaPlaybackRequiresUserGesture = false
            blockNetworkImage = true
            useWideViewPort = true
            javaScriptCanOpenWindowsAutomatically = true
            setSupportMultipleWindows(false)
            loadWithOverviewMode = true
            builtInZoomControls = true
            setSupportZoom(false)
            mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
            cacheMode = WebSettings.LOAD_DEFAULT
            defaultTextEncodingName = "utf-8"
        }
        wv.webChromeClient = object : WebChromeClient() {
            override fun onConsoleMessage(consoleMessage: ConsoleMessage?): Boolean = false
            override fun onJsAlert(view: WebView?, url: String?, message: String?, result: JsResult?): Boolean = true
            override fun onJsConfirm(view: WebView?, url: String?, message: String?, result: JsResult?): Boolean = true
            override fun onJsPrompt(
                view: WebView?,
                url: String?,
                message: String?,
                defaultValue: String?,
                result: JsPromptResult?,
            ): Boolean = true
        }
        wv.webViewClient = HeadlessWebClient()
        wv.setBackgroundColor(Color.BLACK)
    }

    private inner class HeadlessWebClient : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean = false

        override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
            super.onPageStarted(view, url, favicon)
            view?.evaluateJavascript(SNIFFER_MUTE_JS, null)
        }

        override fun onPageFinished(view: WebView?, url: String?) {
            super.onPageFinished(view, url)
            view?.evaluateJavascript(SNIFFER_MUTE_JS, null)
            try {
                val click = sourceBean?.clickSelector
                if (click.isNullOrEmpty() || url == null) return
                val selector = if (click.contains(";")) {
                    val parts = click.split(";", limit = 2)
                    if (!url.contains(parts[0])) return
                    parts[1]
                } else {
                    click.trim()
                }.replace("'", "")
                view?.evaluateJavascript("\$('$selector').click();", null)
            } catch (_: Throwable) {
            }
        }

        override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
            val req = request ?: return null
            val url = req.url.toString()
            val webHeaders = HashMap<String, String>()
            req.requestHeaders?.forEach { (k, v) ->
                if (k.equals("user-agent", ignoreCase = true) ||
                    k.equals("referer", ignoreCase = true) ||
                    k.equals("origin", ignoreCase = true)
                ) {
                    webHeaders[k] = " $v"
                }
            }
            return checkIsVideo(url, webHeaders)
        }
    }

    private fun checkIsVideo(url: String, headers: HashMap<String, String>): WebResourceResponse? {
        if (url.endsWith("/favicon.ico")) {
            return if (url.startsWith("http://127.0.0.1")) WebResourceResponse("image/x-icon", "UTF-8", null) else null
        }
        if (VideoParseRuler.isFilter(webUrl, url)) return null
        val ad = loadedUrls.getOrPut(url) { AdBlocker.isAd(url) }
        if (!ad && isVideoUrl(url)) {
            foundUrls.add(url)
            foundHeaders[url] = headers
            if (foundCount.incrementAndGet() == 1) {
                val videoUrl = foundUrls.poll()
                val head = foundHeaders[videoUrl] ?: HashMap()
                destroyWebView()
                if (!isSafeHttpUrl(videoUrl)) {
                    completeFail("嗅探到的视频地址不安全,已拒绝")
                    return AdBlocker.createEmptyResource()
                }
                val cookie = CookieManager.getInstance().getCookie(videoUrl)
                if (!cookie.isNullOrEmpty()) head["Cookie"] = " $cookie"
                complete(videoUrl.orEmpty(), head)
            }
        }
        return if (ad || foundCount.get() > 0) AdBlocker.createEmptyResource() else null
    }

    private fun isVideoUrl(url: String): Boolean {
        return try {
            if (url.isEmpty()) return false
            if (url.contains(".html") || (url.contains("url=http") && !url.contains(".m3u8") && !url.contains(".mp4"))) {
                return false
            }
            if (sourceBean != null && sourceBean.type == 3) {
                val sp = ApiConfig.get().getCSP(sourceBean)
                if (sp.manualVideoCheck()) return sp.isVideoFormat(url)
            }
            VideoParseRuler.checkIsVideoForParse(webUrl, url)
        } catch (_: Exception) {
            false
        }
    }

    @Synchronized
    private fun isDone(): Boolean = done

    @Synchronized
    private fun complete(url: String, headers: HashMap<String, String>?) {
        if (done) return
        done = true
        mainHandler.removeCallbacks(sniffTimeout)
        if (url.isEmpty() || !isSafeHttpUrl(url)) {
            result.ok = false
            result.errMsg = "播放地址类型不支持缓存:$url"
        } else {
            result.ok = true
            result.url = url
            result.headers = headers
        }
        latch.countDown()
    }

    @Synchronized
    private fun completeFail(msg: String) {
        if (done) return
        done = true
        mainHandler.removeCallbacks(sniffTimeout)
        result.ok = false
        result.errMsg = msg
        latch.countDown()
    }

    companion object {
        private const val SNIFF_TIMEOUT_MS = 30_000L
        private const val TOTAL_TIMEOUT_MS = 60_000L
        private val POOL = Executors.newCachedThreadPool { r ->
            Thread(r, "headless-parse").apply { isDaemon = true }
        }

        private const val SNIFFER_MUTE_JS =
            "(function() {" +
                "  try {" +
                "    var muteMedia = function(el) { if (el) { el.muted = true; el.volume = 0; } };" +
                "    HTMLMediaElement.prototype.play = function() {" +
                "      this.muted = true; this.volume = 0;" +
                "      return HTMLMediaElement.prototype.play.apply(this, arguments);" +
                "    };" +
                "    document.querySelectorAll('video, audio').forEach(muteMedia);" +
                "    if (document.documentElement || document.body) {" +
                "      new MutationObserver(function() {" +
                "        document.querySelectorAll('video, audio').forEach(muteMedia);" +
                "      }).observe(document.documentElement || document.body, { childList: true, subtree: true });" +
                "    }" +
                "  } catch(e) {}" +
                "})();"

        @JvmStatic
        fun resolve(sourceBean: SourceBean?, flag: String, playUrl: String?, url: String, jx: Boolean): Result =
            HeadlessParser(sourceBean).run(flag, playUrl.orEmpty(), url, jx)

        private fun sniffTimeoutMsg(): String = "网页嗅探超时(${SNIFF_TIMEOUT_MS / 1000}秒)"

        private fun appendParam(prefix: String, param: String): String = "$prefix$param"

        private fun isSafeHttpUrl(url: String?): Boolean {
            if (url.isNullOrEmpty()) return false
            if (!url.startsWith("http://") && !url.startsWith("https://")) return false
            val host = try {
                URI.create(url).host
            } catch (_: Throwable) {
                null
            }
            if (host.isNullOrEmpty()) return false
            return !isRestrictedHost(host)
        }

        private fun isRestrictedHost(host: String): Boolean {
            val h = host.lowercase()
            if (h == "localhost" || h.endsWith(".localhost") || h.endsWith(".local") || h.endsWith(".internal")) {
                return true
            }
            if (h.contains(":")) {
                val v6 = h.replace("[", "").replace("]", "")
                return v6 == "::1" || v6 == "::" || v6.startsWith("fe80") || v6.startsWith("fc") || v6.startsWith("fd")
            }
            val parts = h.split(".")
            if (parts.size == 4 && parts.all { it.isNotEmpty() && it.length <= 3 && it.all(Char::isDigit) }) {
                val a = parts[0].toInt()
                val b = parts[1].toInt()
                if (a == 0 || a == 10 || a == 127) return true
                if (a == 192 && b == 168) return true
                if (a == 172 && b in 16..31) return true
                if (a == 169 && b == 254) return true
                if (a == 100 && b in 64..127) return true
            }
            return false
        }
    }
}
