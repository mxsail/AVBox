package com.github.tvbox.osc.ui

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import com.github.tvbox.osc.R
import com.github.tvbox.osc.api.ApiConfig
import com.github.tvbox.osc.data.FollowDays
import com.github.tvbox.osc.ui.components.AVBoxBottomSheet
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
    inPip: Boolean = false,
    belowPlayerHeightPx: Int = 0,
    isPlaying: Boolean = false,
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
    var downloadSheetOpen by rememberSaveable { mutableStateOf(false) }
    var detailSheetOpen by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(inPip) {
        if (inPip) detailSheetOpen = false
    }

    val currentSource = ApiConfig.get().getSource(vm.firstsourceKey)
    val displaySourceName = currentSource?.name ?: vm.firstsourceKey

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 32.dp),
    ) {
        item(key = "hero") {
            DetailInlineHeader(
                title = info.name ?: "TVBox",
                year = info.year,
                area = info.area,
                type = info.type,
                note = info.note,
                director = info.director,
                displaySourceName = displaySourceName,
                description = description,
                collected = collected,
                followed = followRecord != null,
                onOpenDetail = { detailSheetOpen = true },
                onSwitchSource = { sourceSheetOpen = true },
                onDownload = { downloadSheetOpen = true },
                onCollect = { vm.toggleCollect() },
                onFollow = { followScheduleOpen = true },
            )
        }

        if (flags.isNotEmpty() || episodes.isNotEmpty()) {
            item(key = "header_divider") {
                HorizontalDivider(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
                    thickness = 0.8.dp,
                )
            }
        }

        if (flags.isNotEmpty()) {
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
                EpisodeRow(vm, info, episodes, playIndex, currentFlag, isPlaying = isPlaying)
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

    if (downloadSheetOpen && episodes.isNotEmpty()) {
        DownloadEpisodePickerSheet(
            info = info,
            episodes = episodes,
            currentFlag = currentFlag.orEmpty(),
            onDismiss = { downloadSheetOpen = false },
        )
    }

    if (detailSheetOpen) {
        VodDetailSheet(
            info = info,
            description = description,
            displaySourceName = displaySourceName,
            sourceKey = vm.firstsourceKey,
            belowPlayerHeightPx = belowPlayerHeightPx,
            vm = vm,
            onCopyPlayUrl = { activity.copyCurrentPlayUrl() },
            onDismissRequest = { detailSheetOpen = false },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun VodDetailSheet(
    info: com.github.tvbox.osc.bean.VodInfo,
    description: String,
    displaySourceName: String,
    sourceKey: String?,
    belowPlayerHeightPx: Int,
    vm: DetailViewModel,
    onCopyPlayUrl: () -> Unit,
    onDismissRequest: () -> Unit,
) {
    val title = info.name ?: "TVBox"
    val density = LocalDensity.current
    val sheetModifier = if (belowPlayerHeightPx > 0) {
        Modifier.height(with(density) { belowPlayerHeightPx.toDp() })
    } else {
        Modifier
    }
    val tmdbDetail = rememberTmdbDetail(vm, info.name, info.en, info.year)
    val ratingText = tmdbDetail?.rating
        ?.takeIf { it > 0.0 }
        ?.let { String.format(Locale.US, "%.1f", it) }
    val displayDescription = description.ifBlank { tmdbDetail?.overview.orEmpty() }
    val tags = remember(info, displaySourceName, tmdbDetail) {
        buildList {
            if (displaySourceName.isNotBlank()) add(displaySourceName)
            if (info.year > 0) add(info.year.toString())
            info.area?.trim()?.takeIf { it.isNotEmpty() }?.let { add(it) }
            info.lang?.trim()?.takeIf { it.isNotEmpty() }?.let { add(it) }
            info.note?.trim()?.takeIf { it.isNotEmpty() }?.let { add(it) }
            info.type.orEmpty()
                .split(Regex("[,，、/|;；]+"))
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .forEach { add(it) }
            tmdbDetail?.genres.orEmpty()
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .forEach { add(it) }
        }.distinct()
    }
    AVBoxBottomSheet(
        onDismissRequest = onDismissRequest,
        title = null,
        modifier = sheetModifier,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp, bottom = 24.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                verticalAlignment = Alignment.Top,
            ) {
                VodPoster(
                    name = title,
                    pic = info.pic,
                    size = PosterSize.THUMB,
                    year = info.year,
                    sourceKey = sourceKey,
                    altName = info.en,
                    modifier = Modifier
                        .width(96.dp)
                        .height(136.dp)
                        .clip(RoundedCornerShape(12.dp)),
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (ratingText != null) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Star,
                                contentDescription = null,
                                tint = androidx.compose.ui.graphics.Color(0xFFFFC107),
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = ratingText,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                    if (!info.director.isNullOrBlank()) {
                        Text(
                            text = stringResource(R.string.detail_director_format, info.director.orEmpty()),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (tags.isNotEmpty()) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            tags.forEachIndexed { index, tag ->
                                DetailMetaTag(
                                    label = tag,
                                    highlighted = index == 0 && displaySourceName.isNotBlank(),
                                )
                            }
                        }
                    }
                }
            }
            if (displayDescription.isNotBlank()) {
                ExpandableDescription(
                    description = displayDescription,
                    titleKey = title,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 20.dp, top = 16.dp),
                )
            }
            TmdbCastSection(vm, info.name, info.en, info.year)
            if (tmdbDetail?.cast.isNullOrEmpty() && !info.actor.isNullOrBlank()) {
                Text(
                    text = stringResource(R.string.detail_actor_format, info.actor.orEmpty()),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    lineHeight = 18.sp,
                    modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp),
                )
            }
            Spacer(Modifier.height(20.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .clickable(onClick = onCopyPlayUrl)
                    .padding(vertical = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(R.string.detail_copy_play_url),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

@Composable
private fun ExpandableDescription(
    description: String,
    titleKey: String,
    modifier: Modifier = Modifier,
) {
    var expanded by rememberSaveable(titleKey) { mutableStateOf(false) }
    val expandLabel = stringResource(R.string.detail_expand)
    val collapseLabel = stringResource(R.string.detail_collapse)
    val textStyle = MaterialTheme.typography.bodyMedium.copy(
        color = MaterialTheme.colorScheme.onSurface,
        lineHeight = 20.sp,
    )
    val toggleColor = MaterialTheme.colorScheme.primary
    val textMeasurer = rememberTextMeasurer()
    val inlineContent = remember(expanded, toggleColor) {
        mapOf(
            "toggleIcon" to InlineTextContent(
                Placeholder(
                    width = 16.sp,
                    height = 16.sp,
                    placeholderVerticalAlign = PlaceholderVerticalAlign.Center,
                ),
            ) {
                Icon(
                    imageVector = if (expanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                    contentDescription = null,
                    tint = toggleColor,
                    modifier = Modifier.fillMaxSize(),
                )
            },
        )
    }

    BoxWithConstraints(modifier = modifier) {
        val maxWidthPx = constraints.maxWidth
        val needsCollapse = remember(description, maxWidthPx, textStyle) {
            if (maxWidthPx <= 0) false
            else textMeasurer.measure(
                text = description,
                style = textStyle,
                maxLines = 4,
                constraints = Constraints(maxWidth = maxWidthPx),
            ).hasVisualOverflow
        }

        val displayText = remember(description, expanded, needsCollapse, maxWidthPx, expandLabel, collapseLabel, textStyle, toggleColor) {
            if (!needsCollapse) {
                buildAnnotatedString { append(description) }
            } else if (expanded) {
                buildAnnotatedString {
                    append(description)
                    append("  ")
                    withStyle(SpanStyle(color = toggleColor, fontWeight = FontWeight.Medium)) {
                        append(collapseLabel)
                    }
                    appendInlineContent("toggleIcon", "[icon]")
                }
            } else {
                val baseLayout = textMeasurer.measure(
                    text = description,
                    style = textStyle,
                    maxLines = 4,
                    constraints = Constraints(maxWidth = maxWidthPx),
                )
                val lineEnd = baseLayout.getLineEnd(3, visibleEnd = true).coerceIn(0, description.length)
                var lo = 0
                var hi = lineEnd
                var best = 0
                val suffixSample = "... $expandLabel　"
                while (lo <= hi) {
                    val mid = (lo + hi) / 2
                    val candidate = description.substring(0, mid).trimEnd() + suffixSample
                    val overflow = textMeasurer.measure(
                        text = candidate,
                        style = textStyle,
                        maxLines = 4,
                        constraints = Constraints(maxWidth = maxWidthPx),
                    ).hasVisualOverflow
                    if (!overflow) {
                        best = mid
                        lo = mid + 1
                    } else {
                        hi = mid - 1
                    }
                }
                buildAnnotatedString {
                    append(description.substring(0, best).trimEnd())
                    append("... ")
                    withStyle(SpanStyle(color = toggleColor, fontWeight = FontWeight.Medium)) {
                        append(expandLabel)
                    }
                    appendInlineContent("toggleIcon", "[icon]")
                }
            }
        }

        Text(
            text = displayText,
            style = textStyle,
            inlineContent = inlineContent,
            modifier = if (needsCollapse) {
                Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded }
            } else {
                Modifier.fillMaxWidth()
            },
        )
    }
}

@Composable
private fun DetailMetaTag(
    label: String,
    highlighted: Boolean = false,
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = if (highlighted) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = if (highlighted) {
                MaterialTheme.colorScheme.onPrimaryContainer
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DetailInlineHeader(
    title: String,
    year: Int,
    area: String?,
    type: String?,
    note: String?,
    director: String?,
    displaySourceName: String,
    description: String,
    collected: Boolean,
    followed: Boolean,
    onOpenDetail: () -> Unit,
    onSwitchSource: () -> Unit,
    onDownload: () -> Unit,
    onCollect: () -> Unit,
    onFollow: () -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    val cardShape = RoundedCornerShape(16.dp)
    val meta = remember(note, year, area, type) {
        listOfNotNull(
            note?.takeIf { it.isNotBlank() },
            year.takeIf { it > 0 }?.toString(),
            area?.takeIf { it.isNotBlank() },
            type?.takeIf { it.isNotBlank() },
        ).joinToString(" · ")
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 12.dp, bottom = 6.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .clip(cardShape)
                .background(colorScheme.surfaceContainerLow, cardShape)
                .border(1.dp, colorScheme.outlineVariant.copy(alpha = 0.35f), cardShape)
                .clickable(onClick = onOpenDetail)
                .padding(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 19.sp,
                    ),
                    color = colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(colorScheme.primaryContainer.copy(alpha = 0.7f))
                        .clickable(onClick = onOpenDetail)
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.download_open_detail),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = colorScheme.onPrimaryContainer,
                    )
                    Icon(
                        imageVector = Icons.Filled.ChevronRight,
                        contentDescription = null,
                        tint = colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }

            if (!director.isNullOrBlank()) {
                Text(
                    text = stringResource(R.string.detail_director_format, director),
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }

            if (displaySourceName.isNotBlank() || meta.isNotEmpty()) {
                FlowRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (displaySourceName.isNotBlank()) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(colorScheme.surfaceContainerHigh)
                                .clickable(onClick = onSwitchSource)
                                .padding(horizontal = 8.dp, vertical = 3.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.detail_source, displaySourceName),
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium,
                                ),
                                color = colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    if (meta.isNotEmpty()) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(colorScheme.surfaceContainerHigh)
                                .padding(horizontal = 8.dp, vertical = 3.dp),
                        ) {
                            Text(
                                text = meta,
                                style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                                color = colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }

            if (description.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                    ),
                    color = colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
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
                label = stringResource(R.string.detail_switch_source),
                highlighted = false,
                onClick = onSwitchSource,
                modifier = Modifier.weight(1f),
            )
            InlineActionPill(
                iconRes = R.drawable.ic_lucide_download,
                label = stringResource(R.string.detail_inline_download),
                highlighted = false,
                onClick = onDownload,
                modifier = Modifier.weight(1f),
            )
            InlineActionPill(
                iconRes = if (collected) R.drawable.ic_tab_collect_filled else R.drawable.ic_tab_collect,
                label = stringResource(if (collected) R.string.detail_inline_collected else R.string.detail_inline_collect),
                highlighted = collected,
                onClick = onCollect,
                modifier = Modifier.weight(1f),
            )
            InlineActionPill(
                iconRes = R.drawable.ic_tab_following,
                label = stringResource(if (followed) R.string.detail_inline_followed else R.string.detail_inline_follow),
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
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.93f else 1f,
        animationSpec = spring(
            stiffness = Spring.StiffnessMediumLow,
            dampingRatio = Spring.DampingRatioMediumBouncy,
        ),
        label = "inlinePillScale",
    )
    val shape = RoundedCornerShape(14.dp)
    val bg = if (highlighted) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh
    val fg = if (highlighted) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
    val borderColor = if (highlighted) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
    } else {
        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
    }
    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .height(40.dp)
            .clip(shape)
            .background(bg)
            .border(1.dp, borderColor, shape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = 6.dp),
        ) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = label,
                tint = fg,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(5.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (highlighted) FontWeight.Bold else FontWeight.Medium,
                fontSize = 12.5.sp,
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
            SectionTitleIcon(painterResource(R.drawable.ic_detail_line), size = 18.dp)
            Text(
                text = stringResource(R.string.detail_line),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(start = 6.dp),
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
