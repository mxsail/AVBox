package com.github.avbox.osc.download

import android.content.Context
import android.net.Uri
import android.os.StatFs
import android.provider.DocumentsContract
import com.github.avbox.osc.util.AppContextHolder
import com.github.avbox.osc.util.KV
import com.github.avbox.osc.util.KVKeys
import java.io.File
import java.io.FileInputStream

/**
 * 应用内缓存(离线缓存)的目录规划与文件清理。
 * 支持默认内部目录、外置存储专属目录与 SAF 授权目录（基于原生 DocumentsContract）。
 */
object DownloadStorage {
    data class StorageLocation(
        val title: String,
        val path: String,
        val desc: String,
        val isCustom: Boolean,
        val isRemovable: Boolean,
    )

    private fun appContext(): Context =
        requireNotNull(AppContextHolder.context()) { "app context not initialized" }

    @JvmStatic
    fun isSafUri(path: String?): Boolean = path != null && path.startsWith("content://")

    @JvmStatic
    fun isSafWritable(context: Context?, uriStr: String?): Boolean {
        if (!isSafUri(uriStr) || context == null) return false
        return try {
            val treeUri = Uri.parse(uriStr)
            val docId = DocumentsContract.getTreeDocumentId(treeUri)
            val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
            val cols = arrayOf(DocumentsContract.Document.COLUMN_FLAGS)
            context.contentResolver.query(docUri, cols, null, null, null)?.use { cursor ->
                if (!cursor.moveToFirst()) return false
                val flags = cursor.getInt(0)
                (flags and DocumentsContract.Document.FLAG_DIR_SUPPORTS_CREATE) != 0 ||
                    (flags and DocumentsContract.Document.FLAG_SUPPORTS_WRITE) != 0
            } ?: false
        } catch (_: Throwable) {
            false
        }
    }

    @JvmStatic
    fun isSafFileExist(context: Context?, uriStr: String?): Boolean {
        if (!isSafUri(uriStr) || context == null) return false
        return try {
            val uri = Uri.parse(uriStr)
            val cols = arrayOf(DocumentsContract.Document.COLUMN_SIZE)
            context.contentResolver.query(uri, cols, null, null, null)?.use { cursor ->
                cursor.moveToFirst() && cursor.getLong(0) > 0L
            } ?: false
        } catch (_: Throwable) {
            false
        }
    }

    @JvmStatic
    fun deleteSafFile(context: Context?, uriStr: String?) {
        if (!isSafUri(uriStr) || context == null) return
        try {
            DocumentsContract.deleteDocument(context.contentResolver, Uri.parse(uriStr))
        } catch (_: Throwable) {
        }
    }

    @JvmStatic
    fun getStorageDisplayName(context: Context?): String {
        val custom = KV.get(KVKeys.DOWNLOAD_CUSTOM_PATH, "")
        if (custom.isEmpty()) return "内部存储"
        if (isSafUri(custom)) {
            if (isSafWritable(context, custom)) {
                try {
                    val treeUri = Uri.parse(custom)
                    val docId = DocumentsContract.getTreeDocumentId(treeUri)
                    val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                    val cols = arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                    context?.contentResolver?.query(docUri, cols, null, null, null)?.use { c ->
                        if (c.moveToFirst()) {
                            val name = c.getString(0)
                            if (!name.isNullOrEmpty()) return name
                        }
                    }
                } catch (_: Throwable) {
                }
                return "自定义"
            }
            KV.put(KVKeys.DOWNLOAD_CUSTOM_PATH, "")
            return "内部存储"
        }
        val f = File(custom)
        return if (f.exists() && f.canWrite() && testWritePermission(f)) {
            f.name
        } else {
            KV.put(KVKeys.DOWNLOAD_CUSTOM_PATH, "")
            "内部存储"
        }
    }

    @JvmStatic
    fun exportFileToSaf(
        context: Context?,
        sourceFile: File?,
        treeUriStr: String?,
        subDirName: String?,
        fileName: String,
    ): Uri? {
        if (context == null || sourceFile == null || !sourceFile.exists() || !isSafWritable(context, treeUriStr)) {
            return null
        }
        return try {
            val resolver = context.contentResolver
            val treeUri = Uri.parse(treeUriStr)
            val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
            var targetFolderUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, rootDocId)
            var targetFolderDocId = rootDocId

            if (!subDirName.isNullOrEmpty()) {
                val safeSub = sanitize(subDirName)
                val existingSub = findChildDocument(context, treeUri, targetFolderDocId, safeSub)
                val subUri = if (existingSub != null && existingSub.second == DocumentsContract.Document.MIME_TYPE_DIR) {
                    existingSub.first
                } else {
                    DocumentsContract.createDocument(
                        resolver,
                        targetFolderUri,
                        DocumentsContract.Document.MIME_TYPE_DIR,
                        safeSub,
                    )
                }
                if (subUri != null) {
                    targetFolderUri = subUri
                    targetFolderDocId = DocumentsContract.getDocumentId(subUri)
                }
            }

            findChildDocument(context, treeUri, targetFolderDocId, fileName)?.let { (existingUri, _) ->
                try {
                    DocumentsContract.deleteDocument(resolver, existingUri)
                } catch (_: Throwable) {
                }
            }

            val mime = if (fileName.endsWith(".mp4")) "video/mp4" else "application/octet-stream"
            val docUri = DocumentsContract.createDocument(resolver, targetFolderUri, mime, fileName) ?: return null
            FileInputStream(sourceFile).use { input ->
                resolver.openOutputStream(docUri)?.use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val len = input.read(buffer)
                        if (len == -1) break
                        output.write(buffer, 0, len)
                    }
                    output.flush()
                    docUri
                }
            }
        } catch (th: Throwable) {
            th.printStackTrace()
            null
        }
    }

    private fun findChildDocument(
        context: Context,
        treeUri: Uri,
        parentDocId: String,
        displayName: String,
    ): Pair<Uri, String>? {
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
        val cols = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
        )
        context.contentResolver.query(childrenUri, cols, null, null, null)?.use { cursor ->
            while (cursor.moveToNext()) {
                val name = cursor.getString(1)
                if (name == displayName) {
                    val childId = cursor.getString(0)
                    val mime = cursor.getString(2).orEmpty()
                    return DocumentsContract.buildDocumentUriUsingTree(treeUri, childId) to mime
                }
            }
        }
        return null
    }

    @JvmStatic
    fun defaultBaseDir(): File {
        val ctx = appContext()
        val external = ctx.getExternalFilesDir(null)
        val base = File(external ?: ctx.filesDir, "offline")
        if (!base.exists()) base.mkdirs()
        ensureNoMedia(base)
        return base
    }

    @JvmStatic
    fun baseDir(): File {
        try {
            val custom = KV.get(KVKeys.DOWNLOAD_CUSTOM_PATH, "")
            if (custom.isNotEmpty() && !isSafUri(custom)) {
                val dir = File(custom)
                if (!dir.exists()) dir.mkdirs()
                if (dir.exists() && dir.canWrite() && testWritePermission(dir)) {
                    ensureNoMedia(dir)
                    return dir
                }
            }
        } catch (th: Throwable) {
            th.printStackTrace()
        }
        return defaultBaseDir()
    }

    @JvmStatic
    fun testWritePermission(dir: File?): Boolean {
        if (dir == null) return false
        if (!dir.exists() && !dir.mkdirs()) return false
        val testFile = File(dir, ".write_test_${System.currentTimeMillis()}")
        return try {
            if (testFile.createNewFile()) {
                testFile.delete()
                true
            } else {
                false
            }
        } catch (_: Throwable) {
            false
        }
    }

    @JvmStatic
    fun getAvailableBytes(dir: File? = null): Long {
        return try {
            val target = if (dir != null && dir.exists()) dir else defaultBaseDir()
            StatFs(target.absolutePath).availableBytes
        } catch (_: Throwable) {
            Long.MAX_VALUE
        }
    }

    @JvmStatic
    fun getAvailableStorageLocations(context: Context): List<StorageLocation> {
        val list = ArrayList<StorageLocation>()
        val defaultDir = defaultBaseDir()
        list.add(
            StorageLocation(
                title = "内部存储",
                path = defaultDir.absolutePath,
                desc = "余 ${formatSize(getAvailableBytes(defaultDir))}",
                isCustom = false,
                isRemovable = false,
            )
        )
        try {
            val externals = context.getExternalFilesDirs(null)
            if (externals != null && externals.size > 1) {
                for (i in 1 until externals.size) {
                    val ext = externals[i] ?: continue
                    val extOffline = File(ext, "offline")
                    list.add(
                        StorageLocation(
                            title = if (externals.size > 2) "外置存储卡 $i" else "外置存储卡",
                            path = extOffline.absolutePath,
                            desc = "余 ${formatSize(getAvailableBytes(extOffline))}",
                            isCustom = false,
                            isRemovable = true,
                        )
                    )
                }
            }
        } catch (_: Throwable) {
        }
        val custom = KV.get(KVKeys.DOWNLOAD_CUSTOM_PATH, "")
        if (isSafUri(custom) && isSafWritable(context, custom)) {
            list.add(
                StorageLocation(
                    title = "已授权: ${getStorageDisplayName(context)}",
                    path = custom,
                    desc = "SAF 外部存储",
                    isCustom = true,
                    isRemovable = false,
                )
            )
        }
        return list
    }

    private fun ensureNoMedia(dir: File) {
        val nomedia = File(dir, ".nomedia")
        if (!nomedia.exists()) {
            try {
                nomedia.createNewFile()
            } catch (_: Throwable) {
            }
        }
    }

    @JvmStatic
    fun episodeDir(vodId: String?, vodName: String?, flag: String?, episodeIndex: Int, episodeName: String?): File {
        val safeVodId = vodId?.trim()?.takeIf { it.isNotEmpty() } ?: "unknown"
        val safeVodName = vodName?.trim()?.takeIf { it.isNotEmpty() } ?: "unknown"
        val seriesDir = File(baseDir(), sanitize("${safeVodId}_$safeVodName"))
        val flagDir = File(seriesDir, sanitize(flag ?: "线路"))
        val dir = File(flagDir, String.format("%03d_%s", episodeIndex + 1, sanitize(episodeName)))
        if (!dir.exists()) dir.mkdirs()
        ensureNoMedia(dir)
        return dir
    }

    @JvmStatic
    fun partsDir(episodeDir: File): File {
        val dir = File(episodeDir, "parts")
        if (!dir.exists()) dir.mkdirs()
        ensureNoMedia(dir)
        return dir
    }

    @JvmStatic
    fun sanitize(name: String?): String {
        if (name == null) return "unknown"
        var cleaned = name.replace(Regex("[\\\\/:*?\"<>|\\r\\n\\t]"), "_").trim()
        if (cleaned.length > 50) cleaned = cleaned.substring(0, 50)
        return cleaned.ifEmpty { "unknown" }
    }

    @JvmStatic
    fun dirSize(dir: File?): Long {
        if (dir == null || !dir.exists()) return 0L
        var size = 0L
        dir.listFiles()?.forEach { f ->
            size += if (f.isDirectory) dirSize(f) else f.length()
        }
        return size
    }

    @JvmStatic
    fun totalUsedBytes(): Long = dirSize(baseDir())

    @JvmStatic
    fun deleteRecursive(file: File?) {
        if (file == null || !file.exists()) return
        file.listFiles()?.forEach { deleteRecursive(it) }
        file.delete()
    }

    @JvmStatic
    fun cleanEmptyParents(dir: File?) {
        val base = baseDir().absolutePath
        var cur = dir
        while (cur != null && cur.absolutePath != base) {
            val files = cur.listFiles()
            if (files != null && files.isNotEmpty()) break
            cur.delete()
            cur = cur.parentFile
        }
    }

    @JvmStatic
    fun formatSize(bytes: Long): String {
        if (bytes < 1024) return "${bytes}B"
        if (bytes < 1024 * 1024) return String.format("%.1fKB", bytes / 1024.0)
        if (bytes < 1024L * 1024 * 1024) return String.format("%.1fMB", bytes / 1024.0 / 1024.0)
        return String.format("%.2fGB", bytes / 1024.0 / 1024.0 / 1024.0)
    }
}
