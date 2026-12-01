package com.github.tvbox.osc.download

import android.util.Log
import com.github.tvbox.osc.api.ApiConfig
import com.github.tvbox.osc.util.DefaultConfig
import com.github.catvod.net.OkHttp
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

/**
 * 后台解析某一集的真实播放地址。
 * 直连地址直接返回；需要在线解析 (parse=1/jx=1) 的集数走 HeadlessParser 解析出直链后返回。
 */
object PlayUrlResolver {
    private val PARSE_POOL = Executors.newCachedThreadPool { r ->
        Thread(r, "spider-parse").apply { isDaemon = true }
    }
    private const val PARSE_TIMEOUT_MS = 30_000L
    private val gson = Gson()

    class Result {
        var ok: Boolean = false
        var url: String = ""
        var headers: HashMap<String, String>? = null
        var errMsg: String = ""

        companion object {
            fun fail(msg: String): Result = Result().apply {
                ok = false
                errMsg = msg
            }

            fun success(url: String, headers: HashMap<String, String>?): Result = Result().apply {
                ok = true
                this.url = url
                this.headers = headers
            }
        }
    }

    @JvmStatic
    fun resolve(sourceKey: String, flag: String, rawUrl: String): Result {
        if (rawUrl.isEmpty()) return Result.fail("集数地址为空")
        val sourceBean = ApiConfig.get().getSource(sourceKey) ?: return Result.fail("数据源不存在或未启用")
        return try {
            val type = sourceBean.type
            val result: JSONObject = when (type) {
                3 -> {
                    val sp = ApiConfig.get().getCSP(sourceBean)
                    val future = PARSE_POOL.submit<String> {
                        sp.playerContent(flag, rawUrl, ApiConfig.get().vipParseFlags)
                    }
                    val json = try {
                        future.get(PARSE_TIMEOUT_MS, TimeUnit.MILLISECONDS)
                    } catch (_: TimeoutException) {
                        future.cancel(true)
                        return Result.fail("解析超时(${PARSE_TIMEOUT_MS / 1000}秒),数据源无响应")
                    } catch (ee: ExecutionException) {
                        val cause = ee.cause ?: ee
                        return Result.fail("解析失败:${cause.message}")
                    } catch (_: InterruptedException) {
                        future.cancel(true)
                        Thread.currentThread().interrupt()
                        return Result.fail("解析被取消")
                    }
                    if (json.isNullOrEmpty()) return Result.fail("数据源未返回播放信息")
                    JSONObject(json)
                }
                0, 1 -> {
                    JSONObject().apply {
                        val playUrl = sourceBean.playerUrl?.trim().orEmpty()
                        if (DefaultConfig.isVideoFormat(rawUrl) && playUrl.isEmpty()) {
                            put("parse", 0)
                        } else {
                            put("parse", 1)
                        }
                        put("url", rawUrl)
                        put("playUrl", playUrl)
                    }
                }
                4 -> {
                    val parsed = sourceBean.api?.toHttpUrlOrNull() ?: return Result.fail("扩展数据源地址无效")
                    val url4 = parsed.newBuilder()
                        .addQueryParameter("play", rawUrl)
                        .addQueryParameter("flag", flag)
                        .build()
                    val body = fetchText(url4.toString())
                    if (body.isNullOrEmpty()) return Result.fail("扩展数据源返回为空")
                    JSONObject(body)
                }
                else -> return Result.fail("不支持缓存该类型数据源")
            }

            val parse = result.optString("parse", "1") == "1"
            val jx = result.optString("jx", "0") == "1"
            if (parse || jx) {
                val parseUrl = result.optString("url", "")
                if (parseUrl.isEmpty()) return Result.fail("未获取到播放地址")
                val hr = HeadlessParser.resolve(sourceBean, flag, result.optString("playUrl", ""), parseUrl, jx)
                if (!hr.ok) return Result.fail(hr.errMsg)
                return Result.success(hr.url, hr.headers)
            }
            val playUrl = result.optString("playUrl", "").trim()
            val rawPlayUrl = result.optString("url", "")
            if (rawPlayUrl.isEmpty()) return Result.fail("未获取到播放地址")
            val finalUrl = playUrl + rawPlayUrl
            if (!finalUrl.startsWith("http://") && !finalUrl.startsWith("https://")) {
                return Result.fail("播放地址类型不支持缓存:$finalUrl")
            }
            Result.success(finalUrl, parseHeaders(result))
        } catch (th: Throwable) {
            th.printStackTrace()
            Result.fail("解析失败:${th.message}")
        }
    }

    private fun parseHeaders(result: JSONObject): HashMap<String, String>? {
        var headers: HashMap<String, String>? = null
        try {
            if (result.has("header")) {
                val hds = JSONObject(result.getString("header"))
                val keys = hds.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    if (headers == null) headers = HashMap()
                    headers[key] = hds.getString(key).trim()
                }
            }
        } catch (th: Throwable) {
            th.printStackTrace()
        }
        return headers
    }

    @JvmStatic
    fun fetchText(url: String): String? {
        return try {
            val client = OkHttp.client().newBuilder()
                .callTimeout(30, TimeUnit.SECONDS)
                .build()
            val request = Request.Builder().url(url).build()
            client.newCall(request).execute().use { response ->
                Log.d("DownloadTask", "resolve fetchText $url -> HTTP ${response.code}")
                response.body?.string()
            }
        } catch (th: Throwable) {
            Log.w("DownloadTask", "resolve fetchText $url failed: $th", th)
            null
        }
    }

    @JvmStatic
    fun headersToJson(headers: Map<String, String>?): String {
        if (headers.isNullOrEmpty()) return ""
        return gson.toJson(headers)
    }

    @JvmStatic
    fun headersFromJson(json: String?): HashMap<String, String>? {
        if (json.isNullOrEmpty()) return null
        return try {
            gson.fromJson(json, object : TypeToken<HashMap<String, String>>() {}.type)
        } catch (_: Throwable) {
            null
        }
    }
}
