@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.github.tvbox.osc.ui.page

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.github.tvbox.osc.R
import com.github.tvbox.osc.data.DownloadEpisode
import com.github.tvbox.osc.download.DownloadStorage
import com.github.tvbox.osc.download.DownloadTaskManager
import com.github.tvbox.osc.ui.DownloadSettingActivity
import com.github.tvbox.osc.ui.components.AVBoxAlertDialog
import com.github.tvbox.osc.ui.components.AppTopBarScaffold
import com.github.tvbox.osc.ui.components.TopBarActionBox

private data class DownloadGroup(
    val groupKey: String,
    val sourceKey: String,
    val vodId: String,
    val vodName: String,
    val vodPic: String,
    val flag: String,
    val episodes: List<DownloadEpisode>,
)

@Composable
fun DownloadManagePage(onBack: () -> Unit) {
    val context = LocalContext.current
    val tasks by DownloadTaskManager.tasks.collectAsState()
    val progressMap by DownloadTaskManager.progress.collectAsState()
    val pausedAll by DownloadTaskManager.pausedAll.collectAsState()
    var showClearDialog by remember { mutableStateOf(false) }
    val expandedGroups = remember { mutableStateMapOf<String, Boolean>() }

    LaunchedEffect(Unit) {
        DownloadTaskManager.refreshTasksSnapshot()
    }

    val groups = remember(tasks) {
        tasks.groupBy { it.groupKey() }.map { (key, list) ->
            val sorted = list.sortedBy { it.episodeIndex }
            val first = sorted.first()
            DownloadGroup(
                groupKey = key,
                sourceKey = first.sourceKey,
                vodId = first.vodId,
                vodName = first.vodName.ifEmpty { "未知影片" },
                vodPic = first.vodPic,
                flag = first.flag,
                episodes = sorted,
            )
        }
    }

    val hasFailed = remember(tasks) { tasks.any { it.status == DownloadEpisode.STATUS_FAILED } }
    val hasActiveOrPaused = remember(tasks) {
        tasks.any { it.status != DownloadEpisode.STATUS_DONE }
    }
    val usedText = remember(tasks) { DownloadStorage.formatSize(DownloadStorage.totalUsedBytes()) }
    val availText = remember(tasks) { DownloadStorage.formatSize(DownloadStorage.getAvailableBytes()) }

    AppTopBarScaffold(
        titleContent = {
            Text(
                text = stringResource(R.string.download_manage_title),
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
        },
        navigationIcon = { TopBarActionBox(R.drawable.ic_arrow_left, stringResource(R.string.common_back), onClick = onBack) },
        actions = {
            IconButton(onClick = { DownloadSettingActivity.start(context) }) {
                Icon(
                    painter = painterResource(R.drawable.ic_lucide_settings),
                    contentDescription = stringResource(R.string.download_settings_title),
                    modifier = Modifier.size(20.dp),
                )
            }
        },
    ) { topPad, _ ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = topPad),
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = stringResource(R.string.download_storage_summary, usedText, availText),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (tasks.isNotEmpty()) {
                        Spacer(Modifier.height(12.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            if (hasActiveOrPaused) {
                                FilledTonalButton(
                                    onClick = {
                                        if (pausedAll) DownloadTaskManager.resumeAll()
                                        else DownloadTaskManager.pauseAll()
                                    },
                                ) {
                                    Text(
                                        stringResource(
                                            if (pausedAll) R.string.download_resume_all
                                            else R.string.download_pause_all,
                                        )
                                    )
                                }
                            }
                            if (hasFailed) {
                                OutlinedButton(onClick = { DownloadTaskManager.retryAllFailed() }) {
                                    Text(stringResource(R.string.download_retry_failed))
                                }
                            }
                            Spacer(Modifier.weight(1f))
                            TextButton(onClick = { showClearDialog = true }) {
                                Text(
                                    stringResource(R.string.download_clear_all),
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                    }
                }
            }

            if (groups.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.download_empty),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(groups, key = { it.groupKey }) { group ->
                        val expanded = expandedGroups[group.groupKey] ?: true
                        DownloadGroupCard(
                            group = group,
                            expanded = expanded,
                            progressMap = progressMap,
                            onToggleExpand = { expandedGroups[group.groupKey] = !expanded },
                            onOpenDetail = {
                                context.jumpToDetail(group.vodId, group.sourceKey, group.vodName, group.vodPic, directInline = true)
                            },
                            onDeleteGroup = {
                                DownloadTaskManager.deleteVod(group.sourceKey, group.vodId, group.flag)
                            },
                        )
                    }
                }
            }
        }
    }

    if (showClearDialog) {
        AVBoxAlertDialog(
            onDismissRequest = { showClearDialog = false },
            title = { Text(stringResource(R.string.download_clear_all)) },
            text = { Text(stringResource(R.string.download_clear_confirm)) },
            dismissButton = {
                TextButton(onClick = { showClearDialog = false }) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    showClearDialog = false
                    DownloadTaskManager.clearAll()
                }) {
                    Text(stringResource(R.string.common_confirm))
                }
            },
        )
    }
}

@Composable
private fun DownloadGroupCard(
    group: DownloadGroup,
    expanded: Boolean,
    progressMap: Map<Int, DownloadTaskManager.DownloadProgress>,
    onToggleExpand: () -> Unit,
    onOpenDetail: () -> Unit,
    onDeleteGroup: () -> Unit,
) {
    val doneCount = group.episodes.count { it.status == DownloadEpisode.STATUS_DONE }
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggleExpand),
            ) {
                AsyncImage(
                    model = group.vodPic,
                    contentDescription = group.vodName,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(width = 48.dp, height = 64.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = group.vodName,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${group.flag} · $doneCount/${group.episodes.size} 集",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(onClick = onOpenDetail) {
                    Text(stringResource(R.string.download_open_detail))
                }
                IconButton(onClick = onDeleteGroup) {
                    Icon(
                        painter = painterResource(R.drawable.ic_delete),
                        contentDescription = stringResource(R.string.common_delete),
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier.padding(top = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    group.episodes.forEach { ep ->
                        DownloadEpisodeRow(
                            episode = ep,
                            progress = progressMap[ep.id],
                            onPlay = onOpenDetail,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DownloadEpisodeRow(
    episode: DownloadEpisode,
    progress: DownloadTaskManager.DownloadProgress?,
    onPlay: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = episode.status == DownloadEpisode.STATUS_DONE, onClick = onPlay),
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = episode.episodeName.ifEmpty { "第${episode.episodeIndex + 1}集" },
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val statusLine = buildEpisodeStatusText(episode, progress)
                    Text(
                        text = statusLine,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (episode.status == DownloadEpisode.STATUS_FAILED) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                when (episode.status) {
                    DownloadEpisode.STATUS_WAITING,
                    DownloadEpisode.STATUS_RESOLVING,
                    DownloadEpisode.STATUS_DOWNLOADING,
                    -> {
                        IconButton(onClick = { DownloadTaskManager.pause(episode.id) }) {
                            Icon(
                                painter = painterResource(R.drawable.ic_lucide_pause),
                                contentDescription = "暂停",
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                    DownloadEpisode.STATUS_PAUSED,
                    DownloadEpisode.STATUS_FAILED,
                    -> {
                        IconButton(onClick = { DownloadTaskManager.resume(episode.id) }) {
                            Icon(
                                painter = painterResource(R.drawable.ic_lucide_play),
                                contentDescription = "继续",
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                    DownloadEpisode.STATUS_DONE -> {
                        IconButton(onClick = onPlay) {
                            Icon(
                                painter = painterResource(R.drawable.ic_lucide_play),
                                contentDescription = "播放",
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
                IconButton(onClick = { DownloadTaskManager.cancel(episode.id) }) {
                    Icon(
                        painter = painterResource(R.drawable.ic_delete),
                        contentDescription = stringResource(R.string.common_delete),
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            if (episode.status == DownloadEpisode.STATUS_DOWNLOADING) {
                val frac = computeProgressFraction(episode, progress)
                Spacer(Modifier.height(6.dp))
                if (progress?.merging == true || frac <= 0f) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                } else {
                    LinearProgressIndicator(
                        progress = { frac },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

private fun computeProgressFraction(
    episode: DownloadEpisode,
    progress: DownloadTaskManager.DownloadProgress?,
): Float {
    if (progress != null) {
        if (progress.segmentsDone >= 0 && progress.segmentsTotal > 0) {
            return (progress.segmentsDone.toFloat() / progress.segmentsTotal.toFloat()).coerceIn(0f, 1f)
        }
        if (progress.totalBytes > 0) {
            return (progress.downloadedBytes.toFloat() / progress.totalBytes.toFloat()).coerceIn(0f, 1f)
        }
    }
    if (episode.totalBytes > 0 && episode.downloadedBytes > 0) {
        return (episode.downloadedBytes.toFloat() / episode.totalBytes.toFloat()).coerceIn(0f, 1f)
    }
    return 0f
}

private fun buildEpisodeStatusText(
    episode: DownloadEpisode,
    progress: DownloadTaskManager.DownloadProgress?,
): String {
    return when (episode.status) {
        DownloadEpisode.STATUS_WAITING ->
            episode.errMsg.ifEmpty { "等待中" }
        DownloadEpisode.STATUS_RESOLVING -> "正在解析播放地址…"
        DownloadEpisode.STATUS_DOWNLOADING -> {
            if (progress?.merging == true) return "正在合成 MP4…"
            val p = progress
            val seg = if (p != null && p.segmentsDone >= 0 && p.segmentsTotal > 0) {
                "分片 ${p.segmentsDone}/${p.segmentsTotal}"
            } else if (p != null && p.totalBytes > 0) {
                "${DownloadStorage.formatSize(p.downloadedBytes)} / ${DownloadStorage.formatSize(p.totalBytes)}"
            } else if (p != null && p.downloadedBytes > 0) {
                "已下载 ${DownloadStorage.formatSize(p.downloadedBytes)}"
            } else {
                "正在下载…"
            }
            val speed = if (p != null && p.speedBytes > 0) " · ${DownloadStorage.formatSize(p.speedBytes)}/s" else ""
            seg + speed
        }
        DownloadEpisode.STATUS_PAUSED -> {
            if (episode.downloadedBytes > 0) {
                "已暂停 · ${DownloadStorage.formatSize(episode.downloadedBytes)}"
            } else {
                "已暂停"
            }
        }
        DownloadEpisode.STATUS_DONE -> {
            val size = if (episode.totalBytes > 0) DownloadStorage.formatSize(episode.totalBytes) else ""
            if (size.isNotEmpty()) "已缓存 · $size" else "已缓存"
        }
        DownloadEpisode.STATUS_FAILED -> episode.errMsg.ifEmpty { "下载失败" }
        else -> ""
    }
}
