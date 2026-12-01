package com.github.tvbox.osc.download

import com.github.catvod.net.OkHttp
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/**
 * 下载引擎专用 OkHttp 客户端。
 * 使用独立 Dispatcher：暂停/取消时可以通过 cancelTag 单独打断指定集数，或 cancelAll 全部打断，
 * 且不会误伤共用默认客户端的播放、订阅等请求。
 */
object DownloadHttp {
    @Volatile
    private var clientInstance: OkHttpClient? = null

    @JvmStatic
    fun client(): OkHttpClient {
        clientInstance?.let { return it }
        return synchronized(this) {
            clientInstance ?: run {
                val dispatcher = Dispatcher().apply {
                    maxRequests = 64
                    maxRequestsPerHost = 20
                }
                OkHttp.client().newBuilder()
                    .dispatcher(dispatcher)
                    .build()
                    .also { clientInstance = it }
            }
        }
    }

    /** HLS 播放列表/分片/密钥请求用 callTimeout 兜底，防止对端黑洞连接无限阻塞 */
    @JvmStatic
    fun hlsClient(): OkHttpClient =
        client().newBuilder()
            .callTimeout(60, TimeUnit.SECONDS)
            .build()

    /** 打断指定集数的所有在途请求 */
    @JvmStatic
    fun cancelTag(tag: Any?) {
        if (tag == null) return
        try {
            val dispatcher = client().dispatcher
            for (call in dispatcher.queuedCalls()) {
                if (tag == call.request().tag()) {
                    call.cancel()
                }
            }
            for (call in dispatcher.runningCalls()) {
                if (tag == call.request().tag()) {
                    call.cancel()
                }
            }
        } catch (_: Throwable) {
        }
    }

    /** 暂停/取消全部时打断引擎内所有在途请求 */
    @JvmStatic
    fun cancelAll() {
        try {
            client().dispatcher.cancelAll()
        } catch (_: Throwable) {
        }
    }
}
