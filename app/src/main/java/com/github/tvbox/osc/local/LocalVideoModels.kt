package com.github.tvbox.osc.local

import java.util.Locale

const val LOCAL_SOURCE_KEY = "__local__"

data class LocalVideoItem(
    val id: Long,
    val contentUri: String,
    val displayName: String,
    val durationMs: Long,
    val sizeBytes: Long,
    val dateModifiedSec: Long,
    val width: Int,
    val height: Int,
    val mimeType: String,
    val bucketId: Long,
    val bucketName: String,
)

data class LocalVideoFolder(
    val bucketId: Long,
    val name: String,
    val videos: List<LocalVideoItem>,
    val latestModifiedSec: Long,
    val totalSizeBytes: Long,
    val coverVideoId: Long?,
)

enum class LocalVideoSortField {
    NAME,
    DATE_MODIFIED,
    SIZE,
}

enum class LocalVideoSortOrder {
    ASC,
    DESC,
}

data class LocalVideoSort(
    val field: LocalVideoSortField = LocalVideoSortField.DATE_MODIFIED,
    val order: LocalVideoSortOrder = LocalVideoSortOrder.DESC,
)

object LocalVideoSorter {

    fun sortVideos(videos: List<LocalVideoItem>, sort: LocalVideoSort): List<LocalVideoItem> {
        val comparator = when (sort.field) {
            LocalVideoSortField.NAME -> compareBy<LocalVideoItem> { it.displayName.lowercase(Locale.ROOT) }
            LocalVideoSortField.DATE_MODIFIED -> compareBy<LocalVideoItem> { it.dateModifiedSec }
            LocalVideoSortField.SIZE -> compareBy<LocalVideoItem> { it.sizeBytes }
        }.thenBy { it.id }
        return if (sort.order == LocalVideoSortOrder.DESC) {
            videos.sortedWith(comparator.reversed())
        } else {
            videos.sortedWith(comparator)
        }
    }

    fun groupAndSortFolders(
        videos: List<LocalVideoItem>,
        sort: LocalVideoSort,
        fallbackFolderName: String = "",
    ): List<LocalVideoFolder> {
        if (videos.isEmpty()) return emptyList()
        val folders = videos.groupBy { it.bucketId }.map { (bucketId, items) ->
            val sortedItems = sortVideos(items, sort)
            val name = items.firstNotNullOfOrNull { it.bucketName.takeIf(String::isNotBlank) }
                ?: fallbackFolderName
            LocalVideoFolder(
                bucketId = bucketId,
                name = name,
                videos = sortedItems,
                latestModifiedSec = items.maxOf { it.dateModifiedSec },
                totalSizeBytes = items.sumOf { it.sizeBytes },
                coverVideoId = sortedItems.firstOrNull()?.id,
            )
        }
        val folderComparator = when (sort.field) {
            LocalVideoSortField.NAME -> compareBy<LocalVideoFolder> { it.name.lowercase(Locale.ROOT) }
            LocalVideoSortField.DATE_MODIFIED -> compareBy<LocalVideoFolder> { it.latestModifiedSec }
            LocalVideoSortField.SIZE -> compareBy<LocalVideoFolder> { it.totalSizeBytes }
        }.thenBy { it.bucketId }
        return if (sort.order == LocalVideoSortOrder.DESC) {
            folders.sortedWith(folderComparator.reversed())
        } else {
            folders.sortedWith(folderComparator)
        }
    }

    fun filterVideos(videos: List<LocalVideoItem>, query: String): List<LocalVideoItem> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return videos
        val needle = trimmed.lowercase(Locale.ROOT)
        return videos.filter {
            it.displayName.lowercase(Locale.ROOT).contains(needle) ||
                it.bucketName.lowercase(Locale.ROOT).contains(needle)
        }
    }

    fun formatDuration(durationMs: Long): String {
        if (durationMs <= 0L) return "00:00"
        val totalSeconds = durationMs / 1000L
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return if (hours > 0L) {
            String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%02d:%02d", minutes, seconds)
        }
    }

    fun formatFileSize(sizeBytes: Long): String {
        if (sizeBytes <= 0L) return "0 B"
        val kb = 1024.0
        val mb = kb * 1024.0
        val gb = mb * 1024.0
        return when {
            sizeBytes >= gb -> String.format(Locale.US, "%.2f GB", sizeBytes / gb)
            sizeBytes >= mb -> String.format(Locale.US, "%.1f MB", sizeBytes / mb)
            sizeBytes >= kb -> String.format(Locale.US, "%.0f KB", sizeBytes / kb)
            else -> "$sizeBytes B"
        }
    }

    fun formatResolution(width: Int, height: Int): String =
        if (width > 0 && height > 0) "${width}x${height}" else ""
}
