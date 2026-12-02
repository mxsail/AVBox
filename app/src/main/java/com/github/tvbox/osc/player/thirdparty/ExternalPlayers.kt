package com.github.tvbox.osc.player.thirdparty

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Parcelable
import com.github.tvbox.osc.util.AppContextHolder
import com.github.tvbox.osc.util.AppLog
import org.json.JSONObject
import java.net.URLEncoder

private data class ExternalPkg(val packageName: String, val activityName: String)

private fun findInstalledPkg(candidates: List<ExternalPkg>): ExternalPkg? {
    val ctx = AppContextHolder.context() ?: return null
    val pm = ctx.packageManager
    for (pkg in candidates) {
        try {
            val info = pm.getApplicationInfo(pkg.packageName, 0)
            if (info.enabled) return pkg
        } catch (_: PackageManager.NameNotFoundException) {
        }
    }
    return null
}

private fun appendPipeHeaders(url: String, headers: Map<String, String>?): String {
    if (headers.isNullOrEmpty()) return url
    val sb = StringBuilder(url).append('|')
    headers.entries.forEachIndexed { idx, (k, v) ->
        if (idx > 0) sb.append('&')
        sb.append(k).append('=').append(URLEncoder.encode(v, "UTF-8"))
    }
    return sb.toString()
}

internal object MXPlayer {
    private val packages = listOf(
        ExternalPkg("com.mxtech.videoplayer.pro", "com.mxtech.videoplayer.ActivityScreen"),
        ExternalPkg("com.mxtech.videoplayer.ad", "com.mxtech.videoplayer.ad.ActivityScreen"),
    )

    fun isAvailable(): Boolean = findInstalledPkg(packages) != null

    fun run(activity: Activity, url: String, title: String, subtitle: String, headers: HashMap<String, String>?): Boolean {
        val pkg = findInstalledPkg(packages) ?: return false
        return try {
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setPackage(pkg.packageName)
                setClassName(pkg.packageName, pkg.activityName)
                data = Uri.parse(appendPipeHeaders(url, headers))
                putExtra("title", title)
                if (subtitle.isNotEmpty()) {
                    val parcels = arrayOf<Parcelable>(Uri.parse(subtitle))
                    putExtra("subs", parcels)
                    putExtra("subs.enable", parcels)
                }
            }
            activity.startActivity(intent)
            true
        } catch (th: Throwable) {
            AppLog.e("ThirdParty.MXPlayer", th)
            false
        }
    }
}

internal object ReexPlayer {
    private val packages = listOf(
        ExternalPkg("xyz.re.player.ex", "xyz.re.player.ex.MainActivity"),
    )

    fun isAvailable(): Boolean = findInstalledPkg(packages) != null

    fun run(activity: Activity, url: String, title: String, subtitle: String, headers: HashMap<String, String>?): Boolean {
        val pkg = findInstalledPkg(packages) ?: return false
        return try {
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setPackage(pkg.packageName)
                component = ComponentName(pkg.packageName, pkg.activityName)
                data = Uri.parse(url)
                putExtra("title", title)
                putExtra("name", title)
                putExtra("reex.extra.title", title)
                if (!headers.isNullOrEmpty()) {
                    val json = JSONObject()
                    headers.forEach { (k, v) -> json.put(k, v.trim()) }
                    putExtra("reex.extra.http_header", json.toString())
                }
                if (subtitle.isNotEmpty()) {
                    putExtra("reex.extra.subtitle", subtitle)
                }
            }
            activity.startActivity(intent)
            true
        } catch (th: Throwable) {
            AppLog.e("ThirdParty.Reex", th)
            false
        }
    }
}

internal object KodiPlayer {
    private val packages = listOf(
        ExternalPkg("org.xbmc.kodi", "org.xbmc.kodi.Splash"),
    )

    fun isAvailable(): Boolean = findInstalledPkg(packages) != null

    fun run(activity: Activity, url: String, title: String, subtitle: String, headers: HashMap<String, String>?): Boolean {
        val pkg = findInstalledPkg(packages) ?: return false
        return try {
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setPackage(pkg.packageName)
                setClassName(pkg.packageName, pkg.activityName)
                data = Uri.parse(appendPipeHeaders(url, headers))
                putExtra("title", title)
                putExtra("name", title)
                if (subtitle.isNotEmpty()) putExtra("subs", subtitle)
            }
            activity.startActivity(intent)
            true
        } catch (th: Throwable) {
            AppLog.e("ThirdParty.Kodi", th)
            false
        }
    }
}

internal object VlcPlayer {
    private val packages = listOf(
        ExternalPkg("org.videolan.vlc", "org.videolan.vlc.gui.video.VideoPlayerActivity"),
    )

    fun isAvailable(): Boolean = findInstalledPkg(packages) != null

    fun run(activity: Activity, url: String, title: String, subtitle: String, progress: Long): Boolean {
        val pkg = findInstalledPkg(packages) ?: return false
        return try {
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setPackage(pkg.packageName)
                setDataAndTypeAndNormalize(Uri.parse(url), "video/*")
                putExtra("title", title)
                if (subtitle.isNotEmpty()) putExtra("subtitles_location", subtitle)
                if (progress > 0) {
                    putExtra("from_start", false)
                    putExtra("position", progress)
                }
            }
            activity.startActivity(intent)
            true
        } catch (th: Throwable) {
            AppLog.e("ThirdParty.VLC", th)
            false
        }
    }
}
