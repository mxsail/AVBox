package com.github.tvbox.osc.local

import org.junit.Assert.assertEquals
import org.junit.Test

class LocalVideoSorterTest {

    private val sampleVideos = listOf(
        LocalVideoItem(
            id = 1L,
            contentUri = "content://media/external/video/media/1",
            displayName = "alpha.mp4",
            durationMs = 65_000L,
            sizeBytes = 200L,
            dateModifiedSec = 1000L,
            width = 1920,
            height = 1080,
            mimeType = "video/mp4",
            bucketId = 10L,
            bucketName = "Movies",
        ),
        LocalVideoItem(
            id = 2L,
            contentUri = "content://media/external/video/media/2",
            displayName = "beta.mkv",
            durationMs = 3_661_000L,
            sizeBytes = 500L,
            dateModifiedSec = 3000L,
            width = 3840,
            height = 2160,
            mimeType = "video/x-matroska",
            bucketId = 10L,
            bucketName = "Movies",
        ),
        LocalVideoItem(
            id = 3L,
            contentUri = "content://media/external/video/media/3",
            displayName = "gamma.mp4",
            durationMs = 10_000L,
            sizeBytes = 100L,
            dateModifiedSec = 2000L,
            width = 1280,
            height = 720,
            mimeType = "video/mp4",
            bucketId = 20L,
            bucketName = "",
        ),
    )

    @Test
    fun sortVideosByNameAsc() {
        val sorted = LocalVideoSorter.sortVideos(
            sampleVideos.reversed(),
            LocalVideoSort(LocalVideoSortField.NAME, LocalVideoSortOrder.ASC),
        )
        assertEquals(listOf(1L, 2L, 3L), sorted.map { it.id })
    }

    @Test
    fun sortVideosBySizeDesc() {
        val sorted = LocalVideoSorter.sortVideos(
            sampleVideos,
            LocalVideoSort(LocalVideoSortField.SIZE, LocalVideoSortOrder.DESC),
        )
        assertEquals(listOf(2L, 1L, 3L), sorted.map { it.id })
    }

    @Test
    fun groupAndSortFoldersUsesFallbackNameAndAggregates() {
        val folders = LocalVideoSorter.groupAndSortFolders(
            videos = sampleVideos,
            sort = LocalVideoSort(LocalVideoSortField.DATE_MODIFIED, LocalVideoSortOrder.DESC),
            fallbackFolderName = "Internal Storage",
        )
        assertEquals(2, folders.size)
        assertEquals(10L, folders[0].bucketId)
        assertEquals("Movies", folders[0].name)
        assertEquals(700L, folders[0].totalSizeBytes)
        assertEquals(listOf(2L, 1L), folders[0].videos.map { it.id })

        assertEquals(20L, folders[1].bucketId)
        assertEquals("Internal Storage", folders[1].name)
    }

    @Test
    fun filterVideosMatchesNameOrFolder() {
        val byName = LocalVideoSorter.filterVideos(sampleVideos, "BETA")
        assertEquals(listOf(2L), byName.map { it.id })

        val byFolder = LocalVideoSorter.filterVideos(sampleVideos, "mov")
        assertEquals(listOf(1L, 2L), byFolder.map { it.id })
    }

    @Test
    fun formattingHelpers() {
        assertEquals("01:05", LocalVideoSorter.formatDuration(65_000L))
        assertEquals("1:01:01", LocalVideoSorter.formatDuration(3_661_000L))
        assertEquals("1920x1080", LocalVideoSorter.formatResolution(1920, 1080))
        assertEquals("", LocalVideoSorter.formatResolution(0, 0))
        assertEquals("2.0 MB", LocalVideoSorter.formatFileSize(2L * 1024L * 1024L))
    }
}
