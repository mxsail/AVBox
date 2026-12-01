@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.github.avbox.osc.ui.page

import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.github.avbox.osc.R
import com.github.avbox.osc.download.DownloadStorage
import com.github.avbox.osc.download.DownloadTaskManager
import com.github.avbox.osc.ui.components.AppTopBarScaffold
import com.github.avbox.osc.ui.components.TopBarActionBox
import com.github.avbox.osc.ui.components.SettingsCard
import com.github.avbox.osc.ui.components.SettingsCardPosition
import com.github.avbox.osc.ui.components.SettingsGroup
import com.github.avbox.osc.ui.components.SettingsOptionMenuRow
import com.github.avbox.osc.ui.components.SettingsOptionRow
import com.github.avbox.osc.ui.components.SettingsRow
import com.github.avbox.osc.ui.components.SettingsSwitchRow
import com.github.avbox.osc.util.KV
import com.github.avbox.osc.util.KVKeys

@Composable
fun DownloadSettingPage(onBack: () -> Unit) {
    val context = LocalContext.current
    var concurrent by remember { mutableIntStateOf(KV.get(KVKeys.DOWNLOAD_CONCURRENT, 2).coerceIn(1, 5)) }
    var hlsThreads by remember { mutableIntStateOf(KV.get(KVKeys.DOWNLOAD_HLS_THREADS, 3).coerceIn(2, 8)) }
    var allowCellular by remember { mutableStateOf(KV.get(KVKeys.DOWNLOAD_ALLOW_CELLULAR, false)) }
    var mergeMp4 by remember { mutableStateOf(KV.get(KVKeys.DOWNLOAD_MERGE_MP4, true)) }
    var customPath by remember { mutableStateOf(KV.get(KVKeys.DOWNLOAD_CUSTOM_PATH, "")) }
    var locations by remember { mutableStateOf(DownloadStorage.getAvailableStorageLocations(context)) }

    val safLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        if (uri != null) {
            try {
                val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                context.contentResolver.takePersistableUriPermission(uri, flags)
            } catch (_: Throwable) {
            }
            val uriStr = uri.toString()
            if (DownloadStorage.isSafWritable(context, uriStr)) {
                KV.put(KVKeys.DOWNLOAD_CUSTOM_PATH, uriStr)
                customPath = uriStr
                locations = DownloadStorage.getAvailableStorageLocations(context)
            } else {
                Toast.makeText(context, "所选目录不可写", Toast.LENGTH_SHORT).show()
            }
        }
    }

    val concurrentOptions = listOf("1 集", "2 集", "3 集", "4 集", "5 集")
    val hlsThreadOptions = listOf("2 线程", "3 线程", "4 线程", "6 线程", "8 线程")
    val hlsThreadValues = listOf(2, 3, 4, 6, 8)
    val selectedHlsIndex = hlsThreadValues.indexOf(hlsThreads).let { if (it >= 0) it else 1 }

    AppTopBarScaffold(
        titleContent = {
            Text(
                text = stringResource(R.string.download_settings_title),
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
        },
        navigationIcon = { TopBarActionBox(R.drawable.ic_arrow_left, stringResource(R.string.common_back), onClick = onBack) },
    ) { topPad, _ ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Spacer(Modifier.height(topPad - 12.dp))

            SettingsGroup(title = stringResource(R.string.download_settings_group_engine)) {
                SettingsCard(SettingsCardPosition.FIRST) {
                    SettingsOptionMenuRow(
                        title = stringResource(R.string.download_concurrent_title),
                        subtitle = stringResource(R.string.download_concurrent_subtitle),
                        valueText = concurrentOptions[concurrent - 1],
                        options = concurrentOptions,
                        selectedIndex = concurrent - 1,
                        onSelect = { idx ->
                            concurrent = idx + 1
                            KV.put(KVKeys.DOWNLOAD_CONCURRENT, concurrent)
                            DownloadTaskManager.onConfigChanged()
                        },
                    )
                }
                SettingsCard(SettingsCardPosition.MIDDLE) {
                    SettingsOptionMenuRow(
                        title = stringResource(R.string.download_hls_threads_title),
                        subtitle = stringResource(R.string.download_hls_threads_subtitle),
                        valueText = hlsThreadOptions[selectedHlsIndex],
                        options = hlsThreadOptions,
                        selectedIndex = selectedHlsIndex,
                        onSelect = { idx ->
                            hlsThreads = hlsThreadValues[idx]
                            KV.put(KVKeys.DOWNLOAD_HLS_THREADS, hlsThreads)
                        },
                    )
                }
                SettingsCard(SettingsCardPosition.MIDDLE) {
                    SettingsSwitchRow(
                        title = stringResource(R.string.download_allow_cellular_title),
                        subtitle = stringResource(R.string.download_allow_cellular_subtitle),
                        checked = allowCellular,
                        onCheckedChange = { checked ->
                            allowCellular = checked
                            KV.put(KVKeys.DOWNLOAD_ALLOW_CELLULAR, checked)
                            DownloadTaskManager.onConfigChanged()
                        },
                    )
                }
                SettingsCard(SettingsCardPosition.LAST) {
                    SettingsSwitchRow(
                        title = stringResource(R.string.download_merge_mp4_title),
                        subtitle = stringResource(R.string.download_merge_mp4_subtitle),
                        checked = mergeMp4,
                        onCheckedChange = { checked ->
                            mergeMp4 = checked
                            KV.put(KVKeys.DOWNLOAD_MERGE_MP4, checked)
                        },
                    )
                }
            }

            SettingsGroup(title = stringResource(R.string.download_settings_group_storage)) {
                val defaultPath = DownloadStorage.defaultBaseDir().absolutePath
                val activePath = customPath.ifEmpty { defaultPath }
                locations.forEachIndexed { index, loc ->
                    val pos = when {
                        index == 0 -> SettingsCardPosition.FIRST
                        else -> SettingsCardPosition.MIDDLE
                    }
                    val selected = activePath == loc.path
                    SettingsCard(pos) {
                        SettingsOptionRow(
                            title = "${loc.title} (${loc.desc})",
                            selected = selected,
                            onClick = {
                                val next = if (loc.path == defaultPath) "" else loc.path
                                KV.put(KVKeys.DOWNLOAD_CUSTOM_PATH, next)
                                customPath = next
                            },
                        )
                    }
                }
                SettingsCard(SettingsCardPosition.LAST) {
                    SettingsRow(
                        title = stringResource(R.string.download_pick_saf_dir),
                        subtitle = DownloadStorage.getStorageDisplayName(context),
                        onClick = { safLauncher.launch(null) },
                    )
                }
            }
        }
    }
}
