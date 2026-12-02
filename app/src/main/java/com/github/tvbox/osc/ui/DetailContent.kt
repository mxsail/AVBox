package com.github.tvbox.osc.ui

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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.tvbox.osc.R
import com.github.tvbox.osc.api.ApiConfig
import com.github.tvbox.osc.data.FollowDays
import com.github.tvbox.osc.ui.components.AVBoxAlertDialog
import com.github.tvbox.osc.ui.components.AVBoxOptionSheet
import com.github.tvbox.osc.ui.components.FollowReminderSheet
import com.github.tvbox.osc.ui.components.PosterSize
import com.github.tvbox.osc.ui.components.VodPoster

internal val HeroScrollFadeDistance = 300.dp

internal fun heroScrollProgress(firstVisibleIndex: Int, firstVisibleOffset: Int, referencePx: Int): Float = when {
    firstVisibleIndex > 0 -> 1f
    firstVisibleIndex < 0 -> 0f
    referencePx <= 0 -> 0f
    else -> (firstVisibleOffset.toFloat() / referencePx).coerceIn(0f, 1f)
}

@Composable
internal fun DetailContent(
    activity: DetailActivity,
    vm: DetailViewModel,
    listState: LazyListState,
    inlinePlaying: Boolean = false,
    onPosterPic: (String) -> Unit,
    onSeed: (Int?) -> Unit,
) {
    val vodUi by vm.vodUi.collectAsState()
    val info = vodUi?.info ?: return

    val flags = info.seriesFlags.orEmpty()
    val currentFlag = info.playFlag
    val episodes = info.seriesMap?.get(currentFlag).orEmpty()
    val playIndex = info.playIndex
    val collected by vm.collected.collectAsState()
    val followRecord by vm.follow.collectAsState()
    val description = remember(info.des) { removeHtmlTag(info.des) }
    var followScheduleOpen by rememberSaveable { mutableStateOf(false) }
    var sourceSheetOpen by rememberSaveable { mutableStateOf(false) }
    var lineSheetOpen by rememberSaveable { mutableStateOf(false) }
    var downloadSheetOpen by rememberSaveable { mutableStateOf(false) }
    var detailSheetOpen by rememberSaveable { mutableStateOf(false) }

    val currentSource = ApiConfig.get().getSource(vm.firstsourceKey)
    val displaySourceName = currentSource?.name ?: vm.firstsourceKey
    val heroRollPaused by vm.fullScreen.collectAsState()

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 32.dp),
    ) {
        item(key = "hero") {
            if (inlinePlaying) {
                DetailInlineHeader(
                    title = info.name ?: "TVBox",
                    altTitle = info.en,
                    picture = info.pic,
                    year = info.year,
                    area = info.area,
                    type = info.type,
                    note = info.note,
                    description = description,
                    sourceKey = vm.firstsourceKey,
                    collected = collected,
                    followed = followRecord != null,
                    onOpenDetail = { detailSheetOpen = true },
                    onSwitchSource = { sourceSheetOpen = true },
                    onDownload = { downloadSheetOpen = true },
                    onCollect = { vm.toggleCollect() },
                    onCast = { activity.openCast() },
                    onFollow = { followScheduleOpen = true },
                )
            } else {
                DetailHero(
                    title = info.name ?: "TVBox",
                    altTitle = info.en,
                    picture = info.pic,
                    year = info.year,
                    area = info.area,
                    type = info.type,
                    note = info.note,
                    description = description,
                    collected = collected,
                    followed = followRecord != null,
                    currentSourceName = displaySourceName,
                    onPosterPic = onPosterPic,
                    onSeed = onSeed,
                    onBack = { activity.onBackPressedDispatcher.onBackPressed() },
                    onSwitchSource = { sourceSheetOpen = true },
                    onSwitchLine = { lineSheetOpen = true },
                    onPlay = { vm.onPlayRequested(DetailPlaybackEntry.PlayCapsule) },
                    onMusic = { activity.openMusicPlayer() },
                    onCast = { activity.openCast() },
                    onCollect = { vm.toggleCollect() },
                    onFollow = { followScheduleOpen = true },
                    onDownload = { downloadSheetOpen = true },
                    vm = vm,
                    rollPaused = heroRollPaused,
                )
            }
        }

        if (inlinePlaying && flags.isNotEmpty()) {
            item(key = "flags") {
                LineSection(
                    flags = flags,
                    currentFlag = currentFlag,
                    displaySourceName = displaySourceName,
                    compactChips = true,
                    info = info,
                    vm = vm,
                )
            }
        }

        if (episodes.isNotEmpty()) {
            item(key = "episodes") {
                EpisodeRow(vm, info, episodes, playIndex, currentFlag)
            }
        }

        if (!inlinePlaying && flags.isNotEmpty()) {
            item(key = "flags") {
                LineSection(
                    flags = flags,
                    currentFlag = currentFlag,
                    displaySourceName = displaySourceName,
                    compactChips = false,
                    info = info,
                    vm = vm,
                )
            }
        }

        if (!inlinePlaying) {
            item(key = "tmdb_info") {
                TmdbCastSection(vm, info.name, info.en, info.year)
            }

            item(key = "tmdb_genres") {
                TmdbGenreSection(vm, info.name, info.en, info.year)
            }
        }
    }

    if (followScheduleOpen) {
        FollowReminderSheet(
            initialDays = followRecord?.let { FollowDays.decode(it.updateDays) }?.takeIf { it.isNotEmpty() }
                ?: setOf(0),
            initialHour = followRecord?.updateHour ?: 21,
            onDismissRequest = { followScheduleOpen = false },
            onSave = { days, hour -> vm.saveFollow(days, hour) },
        )
    }

    if (sourceSheetOpen) {
        val sourceChips by vm.sourceChips.collectAsState()
        val options = remember(displaySourceName, sourceChips) {
            listOf(displaySourceName) + sourceChips.map { it.name }.filter { it != displaySourceName }
        }
        AVBoxOptionSheet(
            onDismissRequest = { sourceSheetOpen = false },
            title = stringResource(R.string.detail_switch_source),
            options = options,
            selected = displaySourceName,
            onSelect = { chosen ->
                if (chosen != displaySourceName) {
                    sourceChips.firstOrNull { it.name == chosen }?.let { chip ->
                        vm.candidateForKey(chip.key)?.let { vm.switchSource(it) }
                    }
                }
            },
        )
    }

    if (lineSheetOpen && flags.isNotEmpty()) {
        val flagNames = remember(flags) { flags.mapNotNull { it.name?.takeIf(String::isNotBlank) } }
        AVBoxOptionSheet(
            onDismissRequest = { lineSheetOpen = false },
            title = stringResource(R.string.detail_line),
            options = flagNames,
            selected = currentFlag,
            onSelect = { chosen -> vm.onFlagClick(chosen) },
        )
    }

    if (downloadSheetOpen && episodes.isNotEmpty()) {
        DownloadEpisodePickerSheet(
            info = info,
            episodes = episodes,
            currentFlag = currentFlag.orEmpty(),
            onDismiss = { downloadSheetOpen = false },
        )
    }

    if (detailSheetOpen) {
        AVBoxAlertDialog(
            onDismissRequest = { detailSheetOpen = false },
            title = { Text(info.name ?: "TVBox") },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    val meta = listOfNotNull(
                        info.note?.takeIf { it.isNotBlank() },
                        info.year.takeIf { it > 0 }?.toString(),
                        info.area?.takeIf { it.isNotBlank() },
                        info.type?.takeIf { it.isNotBlank() },
                    ).joinToString(" · ")
                    if (meta.isNotEmpty()) {
                        Text(meta, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (!info.director.isNullOrBlank()) {
                        Text("导演: ${info.director}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (!info.actor.isNullOrBlank()) {
                        Text("主演: ${info.actor}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (description.isNotBlank()) {
                        Text(description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { detailSheetOpen = false }) {
                    Text(stringResource(R.string.common_confirm))
                }
            },
        )
    }
}

@Composable
private fun DetailInlineHeader(
    title: String,
    altTitle: String?,
    picture: String?,
    year: Int,
    area: String?,
    type: String?,
    note: String?,
    description: String,
    sourceKey: String?,
    collected: Boolean,
    followed: Boolean,
    onOpenDetail: () -> Unit,
    onSwitchSource: () -> Unit,
    onDownload: () -> Unit,
    onCollect: () -> Unit,
    onCast: () -> Unit,
    onFollow: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 14.dp, bottom = 6.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .clip(RoundedCornerShape(16.dp))
                .clickable(onClick = onOpenDetail),
            verticalAlignment = Alignment.Top,
        ) {
            VodPoster(
                name = title,
                pic = picture,
                size = PosterSize.THUMB,
                year = year,
                sourceKey = sourceKey,
                altName = altTitle,
                modifier = Modifier
                    .width(88.dp)
                    .height(124.dp)
                    .clip(RoundedCornerShape(12.dp)),
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 14.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                val meta = listOfNotNull(
                    note?.takeIf { it.isNotBlank() },
                    year.takeIf { it > 0 }?.toString(),
                    area?.takeIf { it.isNotBlank() },
                    type?.takeIf { it.isNotBlank() },
                ).joinToString(" · ")
                if (meta.isNotEmpty()) {
                    Text(
                        text = meta,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (description.isNotBlank()) {
                    Text(
                        text = description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                        lineHeight = 18.sp,
                    )
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            InlineActionPill(
                iconRes = R.drawable.ic_detail_line,
                label = "换源",
                highlighted = false,
                onClick = onSwitchSource,
                modifier = Modifier.weight(1f),
            )
            InlineActionPill(
                iconRes = R.drawable.ic_lucide_download,
                label = "下载",
                highlighted = false,
                onClick = onDownload,
                modifier = Modifier.weight(1f),
            )
            InlineActionPill(
                iconRes = if (collected) R.drawable.ic_tab_collect_filled else R.drawable.ic_tab_collect,
                label = if (collected) "已收藏" else "收藏",
                highlighted = collected,
                onClick = onCollect,
                modifier = Modifier.weight(1f),
            )
            InlineActionPill(
                iconRes = R.drawable.ic_tab_following,
                label = if (followed) "已追剧" else "追剧",
                highlighted = followed,
                onClick = onFollow,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun InlineActionPill(
    iconRes: Int,
    label: String,
    highlighted: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val bg = if (highlighted) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh
    val fg = if (highlighted) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = bg,
        modifier = modifier
            .height(54.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = label,
                tint = fg,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = label,
                fontSize = 11.sp,
                color = fg,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun LineSection(
    flags: List<com.github.tvbox.osc.bean.VodInfo.VodSeriesFlag>,
    currentFlag: String?,
    displaySourceName: String,
    compactChips: Boolean,
    info: com.github.tvbox.osc.bean.VodInfo,
    vm: DetailViewModel,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = if (compactChips) 12.dp else 16.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, bottom = if (compactChips) 6.dp else 10.dp),
        ) {
            SectionTitleIcon(painterResource(R.drawable.ic_detail_line))
            Text(
                text = stringResource(R.string.detail_line),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(start = 8.dp),
            )
            Spacer(Modifier.weight(1f))
            Text(
                text = stringResource(R.string.detail_source, displaySourceName),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .padding(start = 12.dp)
                    .widthIn(max = 180.dp),
            )
        }
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(if (compactChips) 8.dp else 10.dp),
        ) {
            itemsIndexed(flags, key = { i, f -> "${i}_${f.name}" }) { _, flag ->
                if (compactChips) {
                    LineCapsuleTab(
                        name = flag.name ?: "",
                        isSelected = flag.name == currentFlag,
                        onClick = { vm.onFlagClick(flag.name ?: "") },
                    )
                } else {
                    LineCard(
                        name = flag.name ?: "",
                        count = info.seriesMap?.get(flag.name)?.size ?: 0,
                        selected = flag.name == currentFlag,
                        onClick = { vm.onFlagClick(flag.name ?: "") },
                    )
                }
            }
        }
    }
}

@Composable
private fun LineCapsuleTab(
    name: String,
    isSelected: Boolean,
    onClick: () -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    FilterChip(
        selected = isSelected,
        onClick = onClick,
        label = {
            Text(
                text = name,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                    fontSize = 13.sp,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        shape = RoundedCornerShape(12.dp),
        colors = FilterChipDefaults.filterChipColors(
            containerColor = colorScheme.surfaceContainerLow,
            labelColor = colorScheme.onSurfaceVariant,
            selectedContainerColor = colorScheme.primaryContainer,
            selectedLabelColor = colorScheme.onPrimaryContainer,
        ),
        border = FilterChipDefaults.filterChipBorder(
            enabled = true,
            selected = isSelected,
            borderColor = colorScheme.outlineVariant.copy(alpha = 0.35f),
            selectedBorderColor = colorScheme.primary.copy(alpha = 0.5f),
            borderWidth = 1.dp,
        ),
        modifier = Modifier.height(34.dp),
    )
}

@Composable
private fun LineCard(
    name: String,
    count: Int,
    selected: Boolean,
    onClick: () -> Unit,
) {
    DetailItemCard(
        selected = selected,
        onClick = onClick,
        modifier = Modifier.width(DetailItemWidth),
    ) {
        Text(
            text = name,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = stringResource(R.string.detail_line_video_count, count),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            modifier = Modifier.padding(top = 6.dp),
        )
    }
}
