package com.github.tvbox.osc.data

import android.content.Context
import com.github.tvbox.osc.io.FileUtils
import com.github.tvbox.osc.util.KV
import com.github.tvbox.osc.util.KVKeys
import com.thegrizzlylabs.sardineandroid.impl.OkHttpSardine
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

data class BackupSnapshot(
    val id: String,
    val displayTime: String,
    val sizeText: String,
    val path: String,
    val isRemote: Boolean = false,
)

data class WebDavConfig(
    val url: String = "",
    val dir: String = "avbox_backup",
    val user: String = "",
    val pass: String = "",
)

object BackupManager {

    private const val SNAPSHOT_DATE_PATTERN = "yyyy-MM-dd-HHmmss"
    private const val DISPLAY_DATE_PATTERN = "yyyy-MM-dd HH:mm:ss"
    private const val REMOTE_PREFIX = "avbox_backup_"
    private const val REMOTE_SUFFIX = ".zip"

    fun isCloudBackupEnabled(): Boolean = KV.get(KVKeys.WEBDAV_ENABLED, false)

    fun setCloudBackupEnabled(enabled: Boolean) {
        KV.put(KVKeys.WEBDAV_ENABLED, enabled)
    }

    fun loadWebDavConfig(): WebDavConfig = WebDavConfig(
        url = KV.get(KVKeys.WEBDAV_URL, ""),
        dir = KV.get(KVKeys.WEBDAV_DIR, "avbox_backup").ifBlank { "avbox_backup" },
        user = KV.get(KVKeys.WEBDAV_USER, ""),
        pass = KV.get(KVKeys.WEBDAV_PASS, ""),
    )

    fun saveWebDavConfig(cfg: WebDavConfig) {
        KV.put(KVKeys.WEBDAV_URL, cfg.url.trim())
        KV.put(KVKeys.WEBDAV_DIR, cfg.dir.trim().ifBlank { "avbox_backup" })
        KV.put(KVKeys.WEBDAV_USER, cfg.user.trim())
        KV.put(KVKeys.WEBDAV_PASS, cfg.pass.trim())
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
                isRemote = false,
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
            isRemote = false,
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

    fun testWebDav(cfg: WebDavConfig): Result<String> = runCatching {
        val (sardine, dirUrl) = openWebDavDir(cfg, createIfMissing = true)
        val items = sardine.list(dirUrl)
        "连接成功，目录就绪（${(items.size - 1).coerceAtLeast(0)} 个远程文件）"
    }

    fun uploadBackupToWebDav(context: Context, cfg: WebDavConfig): Result<String> = runCatching {
        saveWebDavConfig(cfg)
        val (sardine, dirUrl) = openWebDavDir(cfg, createIfMissing = true)
        val tempDir = File(context.cacheDir, "webdav_upload_${System.currentTimeMillis()}").apply { mkdirs() }
        try {
            writeSnapshotToDir(tempDir)
            val stamp = SimpleDateFormat(SNAPSHOT_DATE_PATTERN, Locale.getDefault()).format(Date())
            val fileName = "$REMOTE_PREFIX$stamp$REMOTE_SUFFIX"
            val zipBytes = zipDirToBytes(tempDir)
            sardine.put(dirUrl + fileName, zipBytes)
            KV.put(KVKeys.WEBDAV_LAST_SYNC, System.currentTimeMillis())
            fileName
        } finally {
            tempDir.deleteRecursively()
        }
    }

    fun listWebDavBackups(cfg: WebDavConfig): Result<List<BackupSnapshot>> = runCatching {
        val (sardine, dirUrl) = openWebDavDir(cfg, createIfMissing = false)
        val parser = SimpleDateFormat(SNAPSHOT_DATE_PATTERN, Locale.getDefault())
        val formatter = SimpleDateFormat(DISPLAY_DATE_PATTERN, Locale.getDefault())
        sardine.list(dirUrl)
            .filter { !it.isDirectory && it.name.endsWith(REMOTE_SUFFIX, ignoreCase = true) }
            .sortedByDescending { it.name }
            .map { res ->
                val rawStamp = res.name.removePrefix(REMOTE_PREFIX).removeSuffix(REMOTE_SUFFIX)
                val display = try {
                    parser.parse(rawStamp)?.let { formatter.format(it) } ?: res.name
                } catch (_: Throwable) {
                    res.name
                }
                val size = if (res.contentLength > 0) FileUtils.formatCacheSize(res.contentLength) else ""
                BackupSnapshot(
                    id = res.name,
                    displayTime = display,
                    sizeText = size,
                    path = dirUrl + res.name,
                    isRemote = true,
                )
            }
    }

    fun restoreFromWebDav(context: Context, cfg: WebDavConfig, fileName: String): Result<Unit> = runCatching {
        val (sardine, dirUrl) = openWebDavDir(cfg, createIfMissing = false)
        val tempDir = File(context.cacheDir, "webdav_restore_${System.currentTimeMillis()}").apply { mkdirs() }
        try {
            sardine.get(dirUrl + fileName).use { input ->
                ZipInputStream(input).use { zis ->
                    var entry = zis.nextEntry
                    while (entry != null) {
                        if (!entry.isDirectory) {
                            val outFile = File(tempDir, entry.name)
                            val canonicalTemp = tempDir.canonicalPath
                            val canonicalOut = outFile.canonicalPath
                            if (!canonicalOut.startsWith(canonicalTemp + File.separator)) {
                                throw SecurityException("Invalid zip entry: ${entry.name}")
                            }
                            outFile.parentFile?.mkdirs()
                            FileOutputStream(outFile).use { fos -> zis.copyTo(fos) }
                        }
                        zis.closeEntry()
                        entry = zis.nextEntry
                    }
                }
            }
            restoreSnapshotFromDir(tempDir)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    fun deleteWebDavBackup(cfg: WebDavConfig, fileName: String): Result<Unit> = runCatching {
        val (sardine, dirUrl) = openWebDavDir(cfg, createIfMissing = false)
        sardine.delete(dirUrl + fileName)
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

    private fun openWebDavDir(cfg: WebDavConfig, createIfMissing: Boolean): Pair<OkHttpSardine, String> {
        val base = cfg.url.trim().trimEnd('/')
        require(base.startsWith("http://") || base.startsWith("https://")) {
            "WebDAV 地址无效，须以 http:// 或 https:// 开头"
        }
        val sardine = OkHttpSardine()
        if (cfg.user.isNotBlank() || cfg.pass.isNotBlank()) {
            sardine.setCredentials(cfg.user.trim(), cfg.pass)
        }
        val sub = cfg.dir.trim().trim('/')
        val dirUrl = if (sub.isEmpty()) "$base/" else "$base/$sub/"
        if (createIfMissing && sub.isNotEmpty() && !sardine.exists(dirUrl)) {
            sardine.createDirectory(dirUrl)
        }
        return sardine to dirUrl
    }

    private fun zipDirToBytes(dir: File): ByteArray {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            fun addRec(current: File, rel: String) {
                val children = current.listFiles() ?: return
                for (child in children) {
                    val name = if (rel.isEmpty()) child.name else "$rel/${child.name}"
                    if (child.isDirectory) {
                        addRec(child, name)
                    } else {
                        zos.putNextEntry(ZipEntry(name))
                        FileInputStream(child).use { it.copyTo(zos) }
                        zos.closeEntry()
                    }
                }
            }
            addRec(dir, "")
        }
        return baos.toByteArray()
    }

    private fun dirSize(dir: File): Long {
        var total = 0L
        dir.walkTopDown().filter { it.isFile }.forEach { total += it.length() }
        return total
    }
}
