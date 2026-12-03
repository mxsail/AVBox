@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.github.tvbox.osc.ui.page

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.History
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.compose.AsyncImage
import com.github.tvbox.osc.R
import com.github.tvbox.osc.bean.VodInfo
import com.github.tvbox.osc.data.AppGraph
import com.github.tvbox.osc.data.CurrentSubscription
import com.github.tvbox.osc.ui.BackupRestoreActivity
import com.github.tvbox.osc.ui.ConfigManageActivity
import com.github.tvbox.osc.ui.DownloadManageActivity
import com.github.tvbox.osc.ui.FollowingActivity
import com.github.tvbox.osc.ui.PlaySettingsActivity
import com.github.tvbox.osc.ui.PreferenceSettingsActivity
import com.github.tvbox.osc.ui.RecordsActivity
import com.github.tvbox.osc.ui.ThemeSettingsActivity
import com.github.tvbox.osc.ui.components.AVBoxAlertDialog
import com.github.tvbox.osc.ui.components.AVBoxBottomSheet
import com.github.tvbox.osc.ui.components.LocalSheetDismissThen
import com.github.tvbox.osc.ui.theme.AppThemeState
import com.github.tvbox.osc.ui.theme.cardContainer
import com.github.tvbox.osc.util.DefaultConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class SettingsViewModel : ViewModel() {

    private val _historyItems = MutableStateFlow<List<VodInfo>?>(null)
    val historyItems: StateFlow<List<VodInfo>?> = _historyItems.asStateFlow()

    init {
        viewModelScope.launch {
            AppGraph.historyRepository.observeVodRecords(CurrentSubscription.cid(), 12).collect { list ->
                _historyItems.value = list
            }
        }
    }
}

@Composable
fun SettingsPage(
    vm: SettingsViewModel = viewModel(),
    contentPadding: PaddingValues = PaddingValues(0.dp),
    onNavigateHome: () -> Unit = {},
) {
    val navStart = contentPadding.calculateStartPadding(LocalLayoutDirection.current)
    val navBottom = contentPadding.calculateBottomPadding()
    val historyItems by vm.historyItems.collectAsState()
    val context = LocalContext.current
    val versionName = remember { DefaultConfig.appVersionName(context) ?: "" }
    var aboutSheet by remember { mutableStateOf(false) }

    val scrollState = rememberScrollState()
    val colorScheme = MaterialTheme.colorScheme

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colorScheme.surfaceContainer),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 680.dp)
                .verticalScroll(scrollState)
                .statusBarsPadding()
                .padding(start = navStart, bottom = navBottom + 16.dp),
        ) {
            Box(Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
                MineHeroCard(
                    versionName = versionName,
                    onAboutClick = { aboutSheet = true },
                )
            }

            Box(Modifier.padding(horizontal = 14.dp)) {
                MineHistoryCard(
                    items = historyItems,
                    onOpenAll = { RecordsActivity.startHistory(context) },
                    onExplore = onNavigateHome,
                    onOpenVod = { vod ->
                        context.jumpToDetail(vod.id, vod.sourceKey, vod.name, vod.pic)
                    },
                )
            }

            Spacer(Modifier.height(14.dp))

            Box(Modifier.padding(horizontal = 14.dp)) {
                MineFeatureTilesCard(context = context)
            }

            Spacer(Modifier.height(16.dp))
        }
    }

    if (aboutSheet) {
        AboutSheet(versionName = versionName, onDismiss = { aboutSheet = false })
    }
}

@Composable
private fun MineHeroCard(
    versionName: String,
    onAboutClick: () -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = colorScheme.cardContainer),
        shape = RoundedCornerShape(22.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(54.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(colorScheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_launcher_foreground),
                    contentDescription = stringResource(R.string.app_name),
                    tint = colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(46.dp),
                )
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 14.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(R.string.app_name),
                        color = colorScheme.onSurface,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (versionName.isNotEmpty()) {
                        Spacer(Modifier.width(8.dp))
                        Surface(
                            shape = CircleShape,
                            color = colorScheme.primaryContainer.copy(alpha = 0.7f),
                        ) {
                            Text(
                                text = "v$versionName",
                                color = colorScheme.primary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                            )
                        }
                    }
                }
                Text(
                    text = "随时随地畅享影音视界",
                    color = colorScheme.onSurfaceVariant,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(top = 3.dp),
                )
            }

            IconButton(onClick = onAboutClick) {
                Icon(
                    painter = painterResource(R.drawable.ic_lucide_info),
                    contentDescription = stringResource(R.string.settings_about),
                    tint = colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
    }
}

@Composable
private fun MineHistoryCard(
    items: List<VodInfo>?,
    onOpenAll: () -> Unit,
    onExplore: () -> Unit,
    onOpenVod: (VodInfo) -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = colorScheme.cardContainer),
        shape = RoundedCornerShape(22.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 6.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.settings_watch_history),
                    color = colorScheme.onSurface,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.weight(1f))
                IconButton(
                    onClick = onOpenAll,
                    modifier = Modifier.size(28.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.ChevronRight,
                        contentDescription = stringResource(R.string.settings_watch_history),
                        tint = colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            when {
                items == null -> Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    repeat(3) {
                        Box(
                            modifier = Modifier
                                .width(108.dp)
                                .aspectRatio(0.72f)
                                .clip(RoundedCornerShape(14.dp))
                                .background(colorScheme.surfaceContainerHigh),
                        )
                    }
                }

                items.isEmpty() -> Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 24.dp, horizontal = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(colorScheme.surfaceContainerHigh),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.History,
                            contentDescription = null,
                            tint = colorScheme.primary,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                    Text(
                        text = "暂无观看记录",
                        color = colorScheme.onSurface,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                    Text(
                        text = "在首页挑选心仪的影视剧集开启观看吧",
                        color = colorScheme.onSurfaceVariant,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                    Spacer(Modifier.height(10.dp))
                    FilledTonalButton(
                        onClick = onExplore,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.height(34.dp),
                    ) {
                        Text(text = "去发现好片", fontSize = 12.sp)
                    }
                }

                else -> LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(items, key = { "${it.sourceKey}_${it.id}" }) { vod ->
                        MineHistoryPoster(vod = vod, onClick = { onOpenVod(vod) })
                    }
                }
            }
        }
    }
}

@Composable
private fun MineHistoryPoster(
    vod: VodInfo,
    onClick: () -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .width(108.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(0.72f)
                .clip(RoundedCornerShape(14.dp))
                .background(colorScheme.surfaceContainerHigh),
        ) {
            AsyncImage(
                model = vod.pic,
                contentDescription = vod.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            val badge = vod.playNote?.takeIf { it.isNotBlank() }
                ?: vod.note?.takeIf { it.isNotBlank() }
            if (badge != null) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(6.dp)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color(0x99000000), Color(0xCC000000)),
                            ),
                            RoundedCornerShape(6.dp),
                        )
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = badge,
                        color = Color.White,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        Text(
            text = vod.name.orEmpty(),
            color = colorScheme.onSurface,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 6.dp),
        )
        if (!vod.playNote.isNullOrEmpty()) {
            Text(
                text = vod.playNote.orEmpty(),
                color = colorScheme.onSurfaceVariant,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 1.dp),
            )
        }
    }
}

private data class MineFeatureTile(
    val icon: Int,
    val title: String,
    val subtitle: String,
    val accentColor: Color,
    val action: () -> Unit,
)

@Composable
private fun MineFeatureTilesCard(context: Context) {
    val colorScheme = MaterialTheme.colorScheme
    val tiles = listOf(
        MineFeatureTile(
            icon = R.drawable.ic_tab_following,
            title = stringResource(R.string.tab_following),
            subtitle = stringResource(R.string.settings_following_subtitle),
            accentColor = colorScheme.tertiary,
        ) { FollowingActivity.start(context) },
        MineFeatureTile(
            icon = R.drawable.ic_tab_collect,
            title = stringResource(R.string.settings_collect_title),
            subtitle = stringResource(R.string.settings_collect_subtitle),
            accentColor = colorScheme.secondary,
        ) { RecordsActivity.startCollect(context) },
        MineFeatureTile(
            icon = R.drawable.ic_lucide_download,
            title = stringResource(R.string.download_manage_title),
            subtitle = stringResource(R.string.settings_download_subtitle),
            accentColor = colorScheme.primary,
        ) { DownloadManageActivity.start(context) },
        MineFeatureTile(
            icon = R.drawable.ic_settings_api,
            title = stringResource(R.string.settings_config_manage),
            subtitle = stringResource(R.string.settings_config_manage_subtitle),
            accentColor = colorScheme.secondary,
        ) { ConfigManageActivity.start(context) },
        MineFeatureTile(
            icon = R.drawable.ic_settings_theme,
            title = stringResource(R.string.settings_theme),
            subtitle = stringResource(R.string.settings_theme_subtitle),
            accentColor = colorScheme.tertiary,
        ) { ThemeSettingsActivity.start(context) },
        MineFeatureTile(
            icon = R.drawable.ic_settings_play,
            title = stringResource(R.string.settings_play),
            subtitle = stringResource(R.string.settings_play_subtitle),
            accentColor = colorScheme.primary,
        ) { PlaySettingsActivity.start(context) },
        MineFeatureTile(
            icon = R.drawable.ic_settings_preference,
            title = stringResource(R.string.settings_preference_title),
            subtitle = stringResource(R.string.settings_preference_subtitle),
            accentColor = colorScheme.secondary,
        ) { PreferenceSettingsActivity.start(context) },
        MineFeatureTile(
            icon = R.drawable.ic_lucide_server_nas,
            title = stringResource(R.string.settings_backup_restore),
            subtitle = stringResource(R.string.settings_backup_restore_subtitle),
            accentColor = colorScheme.primary,
        ) { BackupRestoreActivity.start(context) },
    )

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = colorScheme.cardContainer),
        shape = RoundedCornerShape(22.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 14.dp),
        ) {
            Text(
                text = "常用功能",
                color = colorScheme.onSurface,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(start = 2.dp, bottom = 12.dp),
            )

            tiles.chunked(2).forEachIndexed { index, rowTiles ->
                if (index > 0) Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    rowTiles.forEach { tile ->
                        MineFeatureTileItem(tile = tile, modifier = Modifier.weight(1f))
                    }
                    if (rowTiles.size == 1) {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun MineFeatureTileItem(tile: MineFeatureTile, modifier: Modifier) {
    val colorScheme = MaterialTheme.colorScheme
    val isDark = AppThemeState.isDark(isSystemInDarkTheme())
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (isDark) colorScheme.surfaceContainerHigh.copy(alpha = 0.6f) else colorScheme.surfaceContainerLow,
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable { tile.action() },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(tile.accentColor.copy(alpha = if (isDark) 0.22f else 0.12f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(tile.icon),
                    contentDescription = tile.title,
                    tint = if (isDark) tile.accentColor.copy(alpha = 0.9f) else tile.accentColor,
                    modifier = Modifier.size(22.dp),
                )
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 10.dp),
            ) {
                Text(
                    text = tile.title,
                    color = colorScheme.onSurface,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = tile.subtitle,
                    color = colorScheme.onSurfaceVariant,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
    }
}

@Composable
private fun AboutSheet(versionName: String, onDismiss: () -> Unit) {
    AVBoxBottomSheet(
        onDismissRequest = onDismiss,
        title = stringResource(R.string.settings_about),
        modifier = Modifier.fillMaxHeight(AboutSheetHeightFraction),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 16.dp),
        ) {
            if (versionName.isNotEmpty()) {
                Text(
                    text = stringResource(R.string.settings_about_version, versionName),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                text = stringResource(R.string.settings_about_disclaimer),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
}

private const val AboutSheetHeightFraction = 0.6f

@Composable
fun TextEditDialog(
    title: String,
    initialText: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var text by rememberSaveable { mutableStateOf(initialText) }
    AVBoxAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                placeholder = { Text(stringResource(R.string.dialog_api_url_hint)) },
            )
        },
        confirmButton = {
            val dismissThen = LocalSheetDismissThen.current
            TextButton(onClick = { dismissThen { onConfirm(text.trim()) } }) {
                Text(stringResource(R.string.common_confirm))
            }
        },
    )
}
