package com.github.tvbox.osc.data

import android.content.Context
import com.github.tvbox.osc.io.FileUtils
import com.github.tvbox.osc.util.KV
import com.github.tvbox.osc.util.KVKeys
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class BackupSnapshot(
    val id: String,
    val displayTime: String,
    val sizeText: String,
    val path: String,
)

data class WebDavConfig(
    val url: String = "",
    val dir: String = "tvbox",
    val spaceId: String = "default",
    val user: String = "",
    val pass: String = "",
    val wifiOnly: Boolean = false,
    val scopeConfig: Boolean = true,
    val scopeCollect: Boolean = true,
    val scopeProgress: Boolean = true,
    val scopeHistory: Boolean = true,
    val scopePlayer: Boolean = false,
)

object BackupManager {

    private const val SNAPSHOT_DATE_PATTERN = "yyyy-MM-dd-HHmmss"
    private const val DISPLAY_DATE_PATTERN = "yyyy-MM-dd HH:mm:ss"

    fun isCloudBackupEnabled(): Boolean = KV.get(KVKeys.WEBDAV_ENABLED, false)

    fun setCloudBackupEnabled(enabled: Boolean) {
        KV.put(KVKeys.WEBDAV_ENABLED, enabled)
    }

    fun loadWebDavConfig(): WebDavConfig = WebDavConfig(
        url = KV.get(KVKeys.WEBDAV_URL, ""),
        dir = KV.get(KVKeys.WEBDAV_DIR, "tvbox").ifBlank { "tvbox" },
        spaceId = KV.get(KVKeys.WEBDAV_SPACE_ID, "default").ifBlank { "default" },
        user = KV.get(KVKeys.WEBDAV_USER, ""),
        pass = KV.get(KVKeys.WEBDAV_PASS, ""),
        wifiOnly = KV.get(KVKeys.WEBDAV_WIFI_ONLY, false),
        scopeConfig = KV.get(KVKeys.WEBDAV_SCOPE_CONFIG, true),
        scopeCollect = KV.get(KVKeys.WEBDAV_SCOPE_COLLECT, true),
        scopeProgress = KV.get(KVKeys.WEBDAV_SCOPE_PROGRESS, true),
        scopeHistory = KV.get(KVKeys.WEBDAV_SCOPE_HISTORY, true),
        scopePlayer = KV.get(KVKeys.WEBDAV_SCOPE_PLAYER_SETTINGS, false),
    )

    fun saveWebDavConfig(cfg: WebDavConfig) {
        KV.put(KVKeys.WEBDAV_URL, cfg.url.trim())
        KV.put(KVKeys.WEBDAV_DIR, cfg.dir.trim().ifBlank { "tvbox" })
        KV.put(KVKeys.WEBDAV_SPACE_ID, cfg.spaceId.trim().ifBlank { "default" })
        KV.put(KVKeys.WEBDAV_USER, cfg.user.trim())
        KV.put(KVKeys.WEBDAV_PASS, cfg.pass.trim())
        KV.put(KVKeys.WEBDAV_WIFI_ONLY, cfg.wifiOnly)
        KV.put(KVKeys.WEBDAV_SCOPE_CONFIG, cfg.scopeConfig)
        KV.put(KVKeys.WEBDAV_SCOPE_COLLECT, cfg.scopeCollect)
        KV.put(KVKeys.WEBDAV_SCOPE_PROGRESS, cfg.scopeProgress)
        KV.put(KVKeys.WEBDAV_SCOPE_HISTORY, cfg.scopeHistory)
        KV.put(KVKeys.WEBDAV_SCOPE_PLAYER_SETTINGS, cfg.scopePlayer)
    }

    fun lastSyncTimeText(): String {
        val ts = KV.get(KVKeys.WEBDAV_LAST_SYNC, 0L)
        if (ts <= 0L) return ""
        return SimpleDateFormat(DISPLAY_DATE_PATTERN, Locale.getDefault()).format(Date(ts))
    }

    private fun backupRoot(context: Context): File {
        val base = context.getExternalFilesDir("backup") ?: File(context.filesDir, "backup")
        if (!base.exists()) base.mkdirs()
        return base
    }

    fun listLocalBackups(context: Context): List<BackupSnapshot> {
        val root = backupRoot(context)
        val dirs = root.listFiles()?.filter { it.isDirectory }?.sortedByDescending { it.name }.orEmpty()
        val parser = SimpleDateFormat(SNAPSHOT_DATE_PATTERN, Locale.getDefault())
        val formatter = SimpleDateFormat(DISPLAY_DATE_PATTERN, Locale.getDefault())
        return dirs.map { dir ->
            val display = try {
                parser.parse(dir.name)?.let { formatter.format(it) } ?: dir.name
            } catch (_: Throwable) {
                dir.name
            }
            val sizeBytes = dirSize(dir)
            BackupSnapshot(
                id = dir.name,
                displayTime = display,
                sizeText = FileUtils.formatCacheSize(sizeBytes),
                path = dir.absolutePath,
            )
        }
    }

    fun createLocalBackup(context: Context): Result<BackupSnapshot> = runCatching {
        val stamp = SimpleDateFormat(SNAPSHOT_DATE_PATTERN, Locale.getDefault()).format(Date())
        val dir = File(backupRoot(context), stamp)
        if (!dir.exists()) dir.mkdirs()
        writeSnapshotToDir(dir)
        val display = SimpleDateFormat(DISPLAY_DATE_PATTERN, Locale.getDefault()).format(Date())
        BackupSnapshot(
            id = stamp,
            displayTime = display,
            sizeText = FileUtils.formatCacheSize(dirSize(dir)),
            path = dir.absolutePath,
        )
    }

    fun restoreLocalBackup(context: Context, dirName: String): Result<Unit> = runCatching {
        val dir = File(backupRoot(context), dirName)
        restoreSnapshotFromDir(dir)
    }

    fun deleteLocalBackup(path: String): Boolean = try {
        File(path).deleteRecursively()
    } catch (_: Throwable) {
        false
    }

    private fun writeSnapshotToDir(dir: File) {
        val dbFile = File(dir, "sqlite")
        val dbOk = AppDataManager.backup(dbFile)
        if (!dbOk) {
            AppDataManager.get()
            AppDataManager.backup(dbFile)
        }
        val mmkvDir = File(dir, "mmkv")
        check(KV.backupToDir(mmkvDir)) { "MMKV 备份失败" }
    }

    private fun restoreSnapshotFromDir(dir: File) {
        require(dir.exists()) { "备份目录不存在" }
        val dbFile = File(dir, "sqlite")
        if (dbFile.exists()) {
            check(AppDataManager.restore(dbFile)) { "数据库恢复失败" }
        }
        val mmkvDir = File(dir, "mmkv")
        if (mmkvDir.exists()) {
            check(KV.restoreFromDir(mmkvDir)) { "配置恢复失败" }
        }
    }

    private fun dirSize(dir: File): Long {
        var total = 0L
        dir.walkTopDown().filter { it.isFile }.forEach { total += it.length() }
        return total
    }
}
