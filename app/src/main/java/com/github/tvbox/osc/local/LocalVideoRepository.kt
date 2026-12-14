package com.github.tvbox.osc.local

import android.Manifest
import android.app.RecoverableSecurityException
import android.content.ContentUris
import android.content.Context
import android.content.IntentSender
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.util.LruCache
import android.util.Size
import androidx.core.content.ContextCompat
import com.github.tvbox.osc.util.AppLog
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

sealed interface DeleteVideoResult {
    data object Deleted : DeleteVideoResult
    data class NeedsUserConfirmation(val intentSender: IntentSender) : DeleteVideoResult
    data object NeedsWritePermission : DeleteVideoResult
    data class Failed(val message: String? = null) : DeleteVideoResult
}

object LocalVideoRepository {

    private const val THUMB_CACHE_MAX_KB = 8 * 1024

    private val thumbnailCache = object : LruCache<Long, Bitmap>(THUMB_CACHE_MAX_KB) {
        override fun sizeOf(key: Long, value: Bitmap): Int =
            (value.byteCount / 1024).coerceAtLeast(1)
    }

    suspend fun scanVideos(context: Context): List<LocalVideoItem> = withContext(Dispatchers.IO) {
        val resolver = context.applicationContext.contentResolver
        val projection = arrayOf(
            MediaStore.Video.Media._ID,
            MediaStore.Video.Media.DISPLAY_NAME,
            MediaStore.Video.Media.DURATION,
            MediaStore.Video.Media.SIZE,
            MediaStore.Video.Media.DATE_MODIFIED,
            MediaStore.Video.Media.WIDTH,
            MediaStore.Video.Media.HEIGHT,
            MediaStore.Video.Media.MIME_TYPE,
            MediaStore.Video.Media.BUCKET_ID,
            MediaStore.Video.Media.BUCKET_DISPLAY_NAME,
        )
        val result = ArrayList<LocalVideoItem>()
        try {
            resolver.query(
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                projection,
                null,
                null,
                "${MediaStore.Video.Media.DATE_MODIFIED} DESC",
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
                val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME)
                val durationCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DURATION)
                val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.SIZE)
                val modifiedCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DATE_MODIFIED)
                val widthCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.WIDTH)
                val heightCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.HEIGHT)
                val mimeCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.MIME_TYPE)
                val bucketIdCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.BUCKET_ID)
                val bucketNameCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.BUCKET_DISPLAY_NAME)

                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idCol)
                    val size = cursor.getLong(sizeCol)
                    if (size <= 0L) continue
                    val contentUri = ContentUris.withAppendedId(
                        MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                        id,
                    ).toString()
                    result.add(
                        LocalVideoItem(
                            id = id,
                            contentUri = contentUri,
                            displayName = cursor.getString(nameCol).orEmpty(),
                            durationMs = cursor.getLong(durationCol),
                            sizeBytes = size,
                            dateModifiedSec = cursor.getLong(modifiedCol),
                            width = cursor.getInt(widthCol),
                            height = cursor.getInt(heightCol),
                            mimeType = cursor.getString(mimeCol).orEmpty(),
                            bucketId = cursor.getLong(bucketIdCol),
                            bucketName = cursor.getString(bucketNameCol).orEmpty(),
                        ),
                    )
                }
            }
        } catch (th: Throwable) {
            AppLog.e("LocalVideoRepository", "scanVideos failed: $th", th)
        }
        result
    }

    fun cachedThumbnail(videoId: Long): Bitmap? = thumbnailCache.get(videoId)

    suspend fun loadThumbnail(
        context: Context,
        videoId: Long,
        widthPx: Int = 320,
        heightPx: Int = 180,
    ): Bitmap? {
        thumbnailCache.get(videoId)?.let { return it }
        return withContext(Dispatchers.IO) {
            thumbnailCache.get(videoId)?.let { return@withContext it }
            val resolver = context.applicationContext.contentResolver
            val bitmap = try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val uri = ContentUris.withAppendedId(
                        MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                        videoId,
                    )
                    resolver.loadThumbnail(uri, Size(widthPx, heightPx), null)
                } else {
                    @Suppress("DEPRECATION")
                    MediaStore.Video.Thumbnails.getThumbnail(
                        resolver,
                        videoId,
                        MediaStore.Video.Thumbnails.MINI_KIND,
                        null,
                    )
                }
            } catch (_: Throwable) {
                null
            }
            if (bitmap != null) {
                thumbnailCache.put(videoId, bitmap)
            }
            bitmap
        }
    }

    fun evictThumbnail(videoId: Long) {
        thumbnailCache.remove(videoId)
    }

    suspend fun loadThumbnailForUri(
        context: Context,
        uriString: String?,
        widthPx: Int = 320,
        heightPx: Int = 180,
    ): Bitmap? {
        if (uriString.isNullOrBlank()) return null
        val uri = try {
            Uri.parse(uriString)
        } catch (_: Throwable) {
            return null
        }
        val mediaId = try {
            ContentUris.parseId(uri)
        } catch (_: Throwable) {
            -1L
        }
        if (mediaId >= 0L) {
            return loadThumbnail(context, mediaId, widthPx, heightPx)
        }
        val cacheKey = uriString.hashCode().toLong()
        thumbnailCache.get(cacheKey)?.let { return it }
        return withContext(Dispatchers.IO) {
            thumbnailCache.get(cacheKey)?.let { return@withContext it }
            val retriever = MediaMetadataRetriever()
            val bitmap = try {
                retriever.setDataSource(context.applicationContext, uri)
                retriever.frameAtTime
            } catch (_: Throwable) {
                null
            } finally {
                try {
                    retriever.release()
                } catch (_: Throwable) {
                }
            }
            if (bitmap != null) {
                thumbnailCache.put(cacheKey, bitmap)
            }
            bitmap
        }
    }

    suspend fun isUriReadable(context: Context, uriString: String?): Boolean = withContext(Dispatchers.IO) {
        if (uriString.isNullOrBlank()) return@withContext false
        val uri = try {
            Uri.parse(uriString)
        } catch (_: Throwable) {
            return@withContext false
        }
        if (uri.scheme.equals("file", ignoreCase = true)) {
            val path = uri.path ?: return@withContext false
            return@withContext File(path).canRead()
        }
        try {
            context.applicationContext.contentResolver.openAssetFileDescriptor(uri, "r")?.use {
                return@withContext true
            }
        } catch (_: Throwable) {
        }
        false
    }

    fun resolveDisplayName(context: Context, uri: Uri): String {
        if (uri.scheme.equals("content", ignoreCase = true)) {
            try {
                context.contentResolver.query(
                    uri,
                    arrayOf(OpenableColumns.DISPLAY_NAME),
                    null,
                    null,
                    null,
                )?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (idx >= 0) {
                            val name = cursor.getString(idx)
                            if (!name.isNullOrBlank()) return name
                        }
                    }
                }
            } catch (_: Throwable) {
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() } ?: ""
    }

    suspend fun deleteVideo(context: Context, uri: Uri): DeleteVideoResult =
        deleteVideos(context, listOf(uri))

    suspend fun deleteVideos(context: Context, uris: List<Uri>): DeleteVideoResult = withContext(Dispatchers.IO) {
        if (uris.isEmpty()) return@withContext DeleteVideoResult.Deleted
        val resolver = context.applicationContext.contentResolver
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            return@withContext try {
                val pendingIntent = MediaStore.createDeleteRequest(resolver, uris)
                DeleteVideoResult.NeedsUserConfirmation(pendingIntent.intentSender)
            } catch (th: Throwable) {
                DeleteVideoResult.Failed(th.message)
            }
        }
        if (Build.VERSION.SDK_INT == Build.VERSION_CODES.Q) {
            var deletedCount = 0
            for (uri in uris) {
                try {
                    if (resolver.delete(uri, null, null) > 0) deletedCount++
                } catch (sec: RecoverableSecurityException) {
                    return@withContext DeleteVideoResult.NeedsUserConfirmation(sec.userAction.actionIntent.intentSender)
                } catch (th: Throwable) {
                    return@withContext DeleteVideoResult.Failed(th.message)
                }
            }
            return@withContext if (deletedCount > 0) DeleteVideoResult.Deleted else DeleteVideoResult.Failed()
        }
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.WRITE_EXTERNAL_STORAGE,
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) {
            return@withContext DeleteVideoResult.NeedsWritePermission
        }
        try {
            var deletedCount = 0
            for (uri in uris) {
                if (resolver.delete(uri, null, null) > 0) deletedCount++
            }
            if (deletedCount > 0) DeleteVideoResult.Deleted else DeleteVideoResult.Failed()
        } catch (th: Throwable) {
            DeleteVideoResult.Failed(th.message)
        }
    }
}
