package com.github.tvbox.osc.local

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.github.tvbox.osc.bean.VodInfo
import com.github.tvbox.osc.testing.TestApplication
import com.github.tvbox.osc.ui.page.HistoryViewModel
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = TestApplication::class, sdk = [33])
class LocalVideoHistoryTest {

    @Test
    fun resolveSourceItemsMarksLocalAvailableEvenWhenBootNotReady() {
        val localItem = VodInfo(
            id = "content://media/external/video/media/99",
            name = "trip.mp4",
            sourceKey = LOCAL_SOURCE_KEY,
        )
        val vodItem = VodInfo(
            id = "123",
            name = "Show",
            sourceKey = "missing_source",
        )
        val cache = HashMap<String, String>()
        val offlineResult = HistoryViewModel.resolveSourceItems(
            list = listOf(localItem, vodItem),
            bootReady = false,
            localLabel = "本地视频",
            sourceLookup = { null },
            cache = cache,
        )
        assertTrue(offlineResult.listChanged)
        assertEquals("本地视频", offlineResult.items[0].sourceName)
        assertFalse(offlineResult.items[0].sourceUnavailable)

        val onlineResult = HistoryViewModel.resolveSourceItems(
            list = offlineResult.items,
            bootReady = true,
            localLabel = "本地视频",
            sourceLookup = { null },
            cache = cache,
        )
        assertFalse(onlineResult.items[0].sourceUnavailable)
        assertTrue(onlineResult.items[1].sourceUnavailable)
    }

    @Test
    fun isUriReadableDetectsExistingAndMissingFiles() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val tempFile = File(context.cacheDir, "local_test_video.mp4").apply {
            writeText("dummy")
        }
        try {
            val fileUri = tempFile.toURI().toString()
            assertTrue(LocalVideoRepository.isUriReadable(context, fileUri))
            tempFile.delete()
            assertFalse(LocalVideoRepository.isUriReadable(context, fileUri))
            assertFalse(LocalVideoRepository.isUriReadable(context, ""))
        } finally {
            tempFile.delete()
        }
    }
}
