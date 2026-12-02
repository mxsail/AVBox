@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.github.tvbox.osc.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.github.tvbox.osc.R
import com.github.tvbox.osc.bean.LiveChannelGroup
import com.github.tvbox.osc.player.core.PlayState
import com.github.tvbox.osc.ui.components.AVBoxAlertDialog
import com.github.tvbox.osc.ui.components.AVBoxBottomSheet
import com.github.tvbox.osc.ui.components.LoadStateBox
import com.github.tvbox.osc.ui.components.LoadState
import com.github.tvbox.osc.ui.components.LocalSheetDismiss
import com.github.tvbox.osc.ui.components.LocalSheetDismissThen
import com.github.tvbox.osc.ui.components.SettingsCard
import com.github.tvbox.osc.ui.components.SettingsCardPosition
import com.github.tvbox.osc.ui.components.SettingsGroup
import com.github.tvbox.osc.ui.components.SettingsOptionRow
import com.github.tvbox.osc.ui.components.SettingsSwitchRow
import com.github.tvbox.osc.ui.player.CastSheet
import com.github.tvbox.osc.ui.theme.cardContainer
import java.util.ArrayList
import java.util.Date
import kotlin.math.max

@Composable
internal fun LiveScreen(
    state: LivePlayUiState,
    actions: LivePlayActions,
    contentPadding: PaddingValues = PaddingValues(0.dp),
) {
    val background = if (state.frame.isFullBox) Color.Black else MaterialTheme.colorScheme.surfaceContainer
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(background),
    ) {
        when (state.frame.pageState) {
            PageState.LOADING -> LoadStateBox(
                state = LoadState.Loading,
                emptyText = "",
                errorText = "",
                retryText = "",
                modifier = Modifier.fillMaxSize(),
                loadingContent = { ContainedLoadingIndicator(Modifier.size(64.dp)) },
            )

            PageState.EMPTY -> LoadStateBox(
                state = LoadState.Error(stringResource(R.string.live_empty_channels)),
                emptyText = "",
                errorText = stringResource(R.string.live_empty_channels),
                retryText = stringResource(R.string.common_retry),
                modifier = Modifier.fillMaxSize(),
                onRetry = actions.page.onRetryLoad,
            )

            PageState.READY -> LiveReadyContent(state, actions, contentPadding)
        }
        if (state.epg.sheetVisible && !state.frame.isFullBox) {
            EpgSheet(
                epg = state.epg,
                onDismiss = actions.epg.onDismiss,
                onRowClicked = actions.epg.onRowClicked,
            )
        }
        if (state.frame.isFullBox) {
            LiveFullscreenEpgPanel(
                visible = state.epg.sheetVisible,
                epg = state.epg,
                onDismiss = actions.epg.onDismiss,
                onRowClicked = actions.epg.onRowClicked,
            )
        }
        if (state.settings.sheetVisible && !state.frame.isFullBox) {
            SettingsSheet(
                settings = state.settings,
                onItemClick = actions.settings.onItemClick,
                onItemLongClick = actions.settings.onItemLongClick,
                onDismiss = actions.settings.onDismiss,
            )
        }
        if (state.frame.isFullBox) {
            LiveFullscreenSettingsPanel(
                visible = state.settings.sheetVisible,
                settings = state.settings,
                onItemClick = actions.settings.onItemClick,
                onItemLongClick = actions.settings.onItemLongClick,
                onDismiss = actions.settings.onDismiss,
            )
        }
        state.passwordDialogTarget?.let {
            LivePasswordDialog(
                onConfirm = actions.page.onPasswordConfirm,
                onDismiss = actions.page.onPasswordDismiss,
            )
        }
        state.castSheet?.let { castSheet ->
            CastSheet(
                sheet = castSheet,
                onDismiss = actions.player.onCastDismiss,
            )
        }
    }
}

@Composable
private fun LivePasswordDialog(
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var password by remember { mutableStateOf("") }
    AVBoxAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.live_password_title)) },
        text = {
            val dismissThen = LocalSheetDismissThen.current
            OutlinedTextField(
                value = password,
                onValueChange = { password = it },
                placeholder = { Text(stringResource(R.string.live_password_hint)) },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Password,
                    imeAction = ImeAction.Done,
                ),
                keyboardActions = KeyboardActions(
                    onDone = {
                        if (password.isNotBlank()) dismissThen { onConfirm(password.trim()) }
                    },
                ),
            )
        },
        confirmButton = {
            val dismissThen = LocalSheetDismissThen.current
            TextButton(
                enabled = password.isNotBlank(),
                onClick = { dismissThen { onConfirm(password.trim()) } },
            ) { Text(stringResource(R.string.common_confirm)) }
        },
        dismissButton = {
            val dismissAnimated = LocalSheetDismiss.current
            TextButton(onClick = { dismissAnimated() }) { Text(stringResource(R.string.common_cancel)) }
        },
    )
}

@Composable
private fun LiveReadyContent(
    state: LivePlayUiState,
    actions: LivePlayActions,
    contentPadding: PaddingValues = PaddingValues(0.dp),
) {
    val configuration = LocalConfiguration.current
    val shortEdge = minOf(configuration.screenWidthDp, configuration.screenHeightDp).dp
    val longEdge = maxOf(configuration.screenWidthDp, configuration.screenHeightDp).dp
    val previewHeight = (shortEdge * 9f / 16f)
        .coerceAtLeast(150.dp)
        .coerceAtMost(maxOf(150.dp, longEdge / 2))
    Column(modifier = Modifier.fillMaxSize()) {
        PlayerArea(
            state = state,
            actions = actions,
            modifier = if (state.frame.isFullBox) {
                Modifier.fillMaxSize()
            } else {
                Modifier
                    .fillMaxWidth()
                    .background(Color.Black)
                    .statusBarsPadding()
                    .height(previewHeight)
            },
        )
        if (!state.frame.isFullBox) {
            LiveInfoCard(
                info = state.channelInfo,
                timeshift = state.timeshift,
                overlay = state.overlay,
                onEpgClick = actions.player.onEpgSheetOpen,
                onCastClick = actions.player.onCastClick,
                onFullscreenClick = actions.player.onEnterFullscreen,
                onSettingsClick = actions.player.onSettingsSheetOpen,
            )
            LiveChannelBrowser(
                channelList = state.channelList,
                onSelectGroup = actions.list.onSelectGroup,
                onSelectChannel = actions.list.onSelectChannel,
                contentPadding = contentPadding,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun PlayerArea(state: LivePlayUiState, actions: LivePlayActions, modifier: Modifier) {
    val videoView = actions.player.videoView()
    Box(modifier = modifier.background(Color.Black)) {
        if (videoView != null) {
            AndroidView(
                factory = { videoView },
                modifier = Modifier.fillMaxSize(),
            )
        }
        if (state.player.snapshotVisible) {
            Box(modifier = Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
                state.player.snapshotBitmap?.let { bitmap ->
                    Image(
                        bitmap = bitmap.asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                CircularProgressIndicator(modifier = Modifier.size(36.dp), strokeWidth = 3.dp)
            }
        }
        if (!state.player.snapshotVisible &&
            (state.player.playState == PlayState.PREPARING || state.player.playState == PlayState.BUFFERING)
        ) {
            CircularProgressIndicator(modifier = Modifier.align(Alignment.Center).size(40.dp), color = Color.White)
        }
        if (state.player.resolutionVisible && state.player.resolutionText.isNotEmpty()) {
            Surface(
                modifier = Modifier.align(Alignment.TopStart).padding(12.dp),
                shape = RoundedCornerShape(6.dp),
                color = Color.Black.copy(alpha = 0.55f),
            ) {
                Text(
                    text = state.player.resolutionText,
                    color = Color.White,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
        }
        state.player.gestureHintText?.let { hint ->
            Surface(
                modifier = Modifier.align(Alignment.Center),
                shape = RoundedCornerShape(10.dp),
                color = Color.Black.copy(alpha = 0.6f),
            ) {
                Text(
                    text = hint,
                    color = Color.White,
                    fontSize = 14.sp,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                )
            }
        }
        if (state.frame.isFullBox && state.overlay.visible) {
            Box(modifier = Modifier.align(Alignment.TopStart).padding(8.dp)) {
                PlayerCornerButton(
                    icon = {
                        Icon(
                            painter = painterResource(R.drawable.ic_arrow_left),
                            contentDescription = stringResource(R.string.live_exit_fullscreen),
                            tint = Color.White,
                            modifier = Modifier.size(20.dp),
                        )
                    },
                    onClick = actions.player.onExitFullscreen,
                )
            }
            PlayerCornerButtons(actions.player, Modifier.align(Alignment.TopEnd))
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth(),
            ) {
                if (state.timeshift.isBackState) {
                    TimeshiftBar(
                        timeshift = state.timeshift,
                        paused = state.player.playState == PlayState.PAUSED,
                        onSeek = actions.player.onTimeshiftSeek,
                        onTogglePlay = actions.player.onTimeshiftTogglePlay,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                FullscreenBottomControls(
                    isPlaying = state.player.playState == PlayState.PLAYING,
                    onTogglePlayPause = actions.player.onTogglePlayPause,
                    onRefresh = actions.player.onRefresh,
                    onExitFullscreen = actions.player.onExitFullscreen,
                )
            }
        }
    }
}

@Composable
private fun PlayerCornerButtons(actions: LivePlayerActions, modifier: Modifier) {
    Row(modifier = modifier.padding(8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PlayerCornerButton(
            icon = {
                Icon(
                    painter = painterResource(R.drawable.ic_lucide_cast),
                    contentDescription = stringResource(R.string.common_cast),
                    tint = Color.White,
                    modifier = Modifier.size(18.dp),
                )
            },
            onClick = actions.onCastClick,
        )
        PlayerCornerButton(
            icon = {
                Icon(
                    painter = painterResource(R.drawable.ic_lucide_square_list),
                    contentDescription = stringResource(R.string.live_epg),
                    tint = Color.White,
                    modifier = Modifier.size(18.dp),
                )
            },
            onClick = actions.onEpgSheetOpen,
        )
        PlayerCornerButton(
            icon = {
                Icon(
                    painter = painterResource(R.drawable.ic_lucide_settings),
                    contentDescription = stringResource(R.string.live_settings),
                    tint = Color.White,
                    modifier = Modifier.size(18.dp),
                )
            },
            onClick = actions.onSettingsSheetOpen,
        )
    }
}

@Composable
private fun FullscreenBottomControls(
    isPlaying: Boolean,
    onTogglePlayPause: () -> Unit,
    onRefresh: () -> Unit,
    onExitFullscreen: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PlayerCornerButton(
                icon = {
                    Icon(
                        painter = painterResource(
                            if (isPlaying) R.drawable.ic_lucide_pause else R.drawable.ic_lucide_play,
                        ),
                        contentDescription = stringResource(R.string.player_play_pause),
                        tint = Color.White,
                        modifier = Modifier.size(18.dp),
                    )
                },
                onClick = onTogglePlayPause,
            )
            PlayerCornerButton(
                icon = {
                    Icon(
                        painter = painterResource(R.drawable.ic_lucide_rotate_ccw),
                        contentDescription = stringResource(R.string.common_refresh),
                        tint = Color.White,
                        modifier = Modifier.size(18.dp),
                    )
                },
                onClick = onRefresh,
            )
        }
        Spacer(modifier = Modifier.weight(1f))
        PlayerCornerButton(
            icon = {
                Icon(
                    painter = painterResource(R.drawable.ic_lucide_minimize),
                    contentDescription = stringResource(R.string.live_exit_fullscreen),
                    tint = Color.White,
                    modifier = Modifier.size(18.dp),
                )
            },
            onClick = onExitFullscreen,
        )
    }
}

@Composable
private fun PlayerCornerButton(icon: @Composable () -> Unit, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(50),
        color = Color.Black.copy(alpha = 0.4f),
        modifier = Modifier.clip(RoundedCornerShape(50)).clickable(onClick = onClick),
    ) {
        Box(modifier = Modifier.size(34.dp), contentAlignment = Alignment.Center) { icon() }
    }
}

@Composable
private fun TimeshiftBar(
    timeshift: LiveTimeshiftUi,
    paused: Boolean,
    onSeek: (Float) -> Unit,
    onTogglePlay: () -> Unit,
    modifier: Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onTogglePlay) {
            Icon(
                imageVector = if (paused) Icons.Filled.PlayArrow else Icons.Filled.Pause,
                contentDescription = stringResource(R.string.player_play_pause),
                tint = Color.White,
            )
        }
        Slider(
            value = timeshift.position.toFloat().coerceIn(0f, max(timeshift.duration, 1).toFloat()),
            onValueChange = onSeek,
            valueRange = 0f..max(timeshift.duration, 1).toFloat(),
            modifier = Modifier.weight(1f),
        )
        Text(
            text = LiveEpgParser.durationToString(timeshift.position) + " / " + LiveEpgParser.durationToString(timeshift.duration),
            color = Color.White,
            fontSize = 12.sp,
            modifier = Modifier.padding(start = 8.dp),
        )
    }
}

@Composable
private fun LiveInfoCard(
    info: ChannelInfoUi,
    timeshift: LiveTimeshiftUi,
    overlay: LiveOverlayUi,
    onEpgClick: () -> Unit,
    onCastClick: () -> Unit,
    onFullscreenClick: () -> Unit,
    onSettingsClick: () -> Unit,
) {
    if (info.name.isEmpty()) return
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.cardContainer),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = Modifier
            .padding(horizontal = 14.dp, vertical = 8.dp)
            .fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = if (timeshift.isBackState) MaterialTheme.colorScheme.tertiary else Color(0xFFE53935),
                ) {
                    Text(
                        text = if (timeshift.isBackState) stringResource(R.string.live_replaying) else "LIVE",
                        color = Color.White,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = info.name,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    modifier = Modifier
                        .weight(1f)
                        .basicMarquee(),
                )
                IconButton(
                    onClick = onEpgClick,
                    modifier = Modifier.size(34.dp),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_lucide_square_list),
                        contentDescription = stringResource(R.string.live_epg),
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(18.dp),
                    )
                }
                IconButton(
                    onClick = onCastClick,
                    modifier = Modifier.size(34.dp),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_lucide_cast),
                        contentDescription = stringResource(R.string.common_cast),
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(18.dp),
                    )
                }
                IconButton(
                    onClick = onFullscreenClick,
                    modifier = Modifier.size(34.dp),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_lucide_maximize),
                        contentDescription = stringResource(R.string.live_fullscreen),
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(18.dp),
                    )
                }
                IconButton(
                    onClick = onSettingsClick,
                    modifier = Modifier.size(34.dp),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_lucide_settings),
                        contentDescription = stringResource(R.string.live_settings),
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            val hasEpg = info.currentEpgTitle.isNotEmpty() || info.nextEpgTitle.isNotEmpty()
            val hasStatus = info.sourceText.isNotEmpty() ||
                (overlay.showTimeOn && overlay.timeText.isNotEmpty()) ||
                (overlay.showNetSpeedOn && overlay.netSpeedText.isNotEmpty())
            if (hasEpg || hasStatus) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(onClick = onEpgClick)
                        .padding(vertical = 2.dp),
                ) {
                    if (info.currentEpgTitle.isNotEmpty() || info.sourceText.isNotEmpty()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (info.currentEpgTitle.isNotEmpty()) {
                                Text(
                                    text = listOf(info.currentEpgTime, info.currentEpgTitle)
                                        .filter { it.isNotEmpty() }
                                        .joinToString("  "),
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                            } else {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                            if (info.sourceText.isNotEmpty()) {
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = info.sourceText,
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                    if (info.nextEpgTitle.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = listOf(info.nextEpgTime, info.nextEpgTitle)
                                .filter { it.isNotEmpty() }
                                .joinToString("  "),
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (overlay.showTimeOn || overlay.showNetSpeedOn) {
                        val parts = ArrayList<String>()
                        if (overlay.showTimeOn && overlay.timeText.isNotEmpty()) parts.add(overlay.timeText)
                        if (overlay.showNetSpeedOn && overlay.netSpeedText.isNotEmpty()) parts.add(overlay.netSpeedText)
                        if (parts.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = parts.joinToString("  "),
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LiveChannelBrowser(
    channelList: LiveChannelListUi,
    onSelectGroup: (Int) -> Unit,
    onSelectChannel: (Int, Int) -> Unit,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    modifier: Modifier,
) {
    val groups = channelList.groups
    val activeGroupIndex = channelList.tappedGroupIndex
    val activeGroup = groups.firstOrNull { it.groupIndex == activeGroupIndex } ?: groups.firstOrNull()
    val effectiveGroupIndex = activeGroup?.groupIndex ?: activeGroupIndex
    val isLocked = channelList.lockedGroups.contains(effectiveGroupIndex)
    val channels = if (isLocked) emptyList() else activeGroup?.liveChannels.orEmpty()

    val groupListState = rememberLazyListState()
    val channelListState = rememberLazyListState()
    LaunchedEffect(channelList.scrollRequestId, effectiveGroupIndex) {
        val groupPos = groups.indexOfFirst { it.groupIndex == effectiveGroupIndex }
        if (groupPos >= 0) {
            groupListState.animateScrollToItem(max(0, groupPos - 1))
        }
        if (effectiveGroupIndex == channelList.playingGroupIndex) {
            val chPos = channels.indexOfFirst { it.channelIndex == channelList.playingChannelIndex }
            if (chPos >= 0) {
                channelListState.animateScrollToItem(max(0, chPos - 2))
            }
        }
    }

    val navBarInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val bottomPad = maxOf(navBarInset + 14.dp, contentPadding.calculateBottomPadding() + 8.dp)

    Card(
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.cardContainer),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = modifier
            .padding(start = 14.dp, end = 14.dp)
            .fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = 8.dp, start = 8.dp, end = 8.dp),
        ) {
            LazyColumn(
                state = groupListState,
                verticalArrangement = Arrangement.spacedBy(4.dp),
                contentPadding = PaddingValues(bottom = bottomPad),
                modifier = Modifier
                    .weight(0.42f)
                    .fillMaxHeight()
                    .padding(end = 4.dp),
            ) {
                itemsIndexed(groups, key = { _, group -> group.groupIndex }) { _, group ->
                    val selected = group.groupIndex == effectiveGroupIndex
                    val locked = channelList.lockedGroups.contains(group.groupIndex)
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onSelectGroup(group.groupIndex) },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = group.groupName.orEmpty(),
                                color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                fontSize = 13.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            if (locked) {
                                Spacer(modifier = Modifier.width(4.dp))
                                Icon(
                                    imageVector = Icons.Filled.Lock,
                                    contentDescription = stringResource(R.string.live_need_password),
                                    tint = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(14.dp),
                                )
                            }
                        }
                    }
                }
            }

            Box(
                modifier = Modifier
                    .width(1.dp)
                    .fillMaxHeight()
                    .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
            )

            if (isLocked) {
                Box(
                    modifier = Modifier
                        .weight(0.58f)
                        .fillMaxHeight()
                        .clickable { onSelectGroup(effectiveGroupIndex) },
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = Icons.Filled.Lock,
                            contentDescription = stringResource(R.string.live_need_password),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(28.dp),
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = stringResource(R.string.live_need_password),
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            } else {
                LazyColumn(
                    state = channelListState,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    contentPadding = PaddingValues(bottom = bottomPad),
                    modifier = Modifier
                        .weight(0.58f)
                        .fillMaxHeight()
                        .padding(start = 6.dp),
                ) {
                    itemsIndexed(channels, key = { idx, channel -> "${effectiveGroupIndex}_${channel.channelIndex}_$idx" }) { index, channel ->
                        val selected = effectiveGroupIndex == channelList.playingGroupIndex &&
                            channel.channelIndex == channelList.playingChannelIndex
                        val channelNumStr = if (channel.channelNum > 0) String.format("%02d", channel.channelNum) else "${index + 1}"
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f) else Color.Transparent,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onSelectChannel(effectiveGroupIndex, index) },
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
                                ) {
                                    Text(
                                        text = channelNumStr,
                                        color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = channel.channelName.orEmpty(),
                                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                    fontSize = 13.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                if (selected) {
                                    Icon(
                                        imageVector = Icons.Filled.PlayArrow,
                                        contentDescription = stringResource(R.string.live_on_air),
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LiveFullscreenSettingsPanel(
    visible: Boolean,
    settings: LiveSettingsUi,
    onItemClick: (Int, Int) -> Unit,
    onItemLongClick: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val groups = settings.groups
    var selectedGroupIndex by remember(visible, groups) {
        mutableStateOf(
            groups.firstOrNull()?.groupIndex ?: 0,
        )
    }
    val activeGroup = groups.firstOrNull { it.groupIndex == selectedGroupIndex } ?: groups.firstOrNull()
    val effectiveGroupIndex = activeGroup?.groupIndex ?: selectedGroupIndex

    Box(modifier = Modifier.fillMaxSize()) {
        if (visible) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onDismiss,
                    ),
            )
        }
        AnimatedVisibility(
            visible = visible,
            enter = slideInHorizontally(initialOffsetX = { it }) + fadeIn(),
            exit = slideOutHorizontally(targetOffsetX = { it }) + fadeOut(),
            modifier = Modifier.align(Alignment.CenterEnd),
        ) {
            Row(
                modifier = Modifier
                    .width(340.dp)
                    .fillMaxHeight()
                    .background(
                        MaterialTheme.colorScheme.surfaceContainerHigh,
                        RoundedCornerShape(topStart = 20.dp, bottomStart = 20.dp),
                    )
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    )
                    .padding(vertical = 12.dp, horizontal = 8.dp),
            ) {
                val items = activeGroup?.items.orEmpty()
                val isSwitch = activeGroup?.switchRow == true
                LazyColumn(
                    modifier = Modifier.weight(1.15f).fillMaxHeight(),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    itemsIndexed(items, key = { _, item -> "${effectiveGroupIndex}_${item.itemIndex}" }) { _, item ->
                        val selected = !isSwitch && item.selected
                        val canLongDelete = effectiveGroupIndex == LiveSettingsSnapshot.CONFIG_GROUP_INDEX && item.itemIndex > 0
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .combinedClickable(
                                    onClick = { onItemClick(effectiveGroupIndex, item.itemIndex) },
                                    onLongClick = if (canLongDelete) {
                                        { onItemLongClick(item.itemIndex - 1) }
                                    } else {
                                        null
                                    },
                                ),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = item.title,
                                    color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                    fontSize = 13.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                if (isSwitch) {
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Switch(
                                        checked = item.checked,
                                        onCheckedChange = { onItemClick(effectiveGroupIndex, item.itemIndex) },
                                    )
                                }
                            }
                        }
                    }
                }
                Box(
                    modifier = Modifier
                        .padding(horizontal = 4.dp)
                        .width(1.dp)
                        .fillMaxHeight()
                        .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                )
                LazyColumn(
                    modifier = Modifier.weight(0.85f).fillMaxHeight(),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    itemsIndexed(groups, key = { _, group -> group.groupIndex }) { _, group ->
                        val selected = group.groupIndex == effectiveGroupIndex
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { selectedGroupIndex = group.groupIndex },
                        ) {
                            Text(
                                text = group.title,
                                color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                fontSize = 13.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 11.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LiveFullscreenEpgPanel(
    visible: Boolean,
    epg: LiveEpgUi,
    onDismiss: () -> Unit,
    onRowClicked: (Int) -> Boolean,
) {
    Box(modifier = Modifier.fillMaxSize()) {
        if (visible) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onDismiss,
                    ),
            )
        }
        AnimatedVisibility(
            visible = visible,
            enter = slideInHorizontally(initialOffsetX = { it }) + fadeIn(),
            exit = slideOutHorizontally(targetOffsetX = { it }) + fadeOut(),
            modifier = Modifier.align(Alignment.CenterEnd),
        ) {
            Column(
                modifier = Modifier
                    .width(340.dp)
                    .fillMaxHeight()
                    .background(
                        MaterialTheme.colorScheme.surfaceContainerHigh,
                        RoundedCornerShape(topStart = 20.dp, bottomStart = 20.dp),
                    )
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    )
                    .padding(vertical = 14.dp, horizontal = 12.dp),
            ) {
                Text(
                    text = if (epg.channelName.isEmpty()) {
                        stringResource(R.string.live_epg)
                    } else {
                        stringResource(R.string.live_epg_of, epg.channelName)
                    },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
                )
                Spacer(modifier = Modifier.height(6.dp))
                val epgList = epg.epgList
                if (epgList.isEmpty()) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = stringResource(R.string.live_epg_empty),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else {
                    val canCatchup = epg.canCatchup
                    val now = Date()
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        itemsIndexed(epgList) { index, item ->
                            val isNow = item.startdateTime != null && item.enddateTime != null &&
                                !now.before(item.startdateTime) && !now.after(item.enddateTime)
                            val clickable = item.startdateTime != null && !now.before(item.startdateTime) &&
                                (canCatchup || (item.enddateTime != null && !now.after(item.enddateTime)))
                            val selected = index == epg.lookBackIndex
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (selected || isNow) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f) else Color.Transparent,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable(enabled = clickable) {
                                        if (onRowClicked(index)) onDismiss()
                                    },
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = "${item.start}-${item.end}",
                                        fontSize = 12.sp,
                                        color = if (selected || isNow) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Text(
                                        text = item.title.orEmpty(),
                                        fontSize = 13.sp,
                                        fontWeight = if (selected || isNow) FontWeight.Bold else FontWeight.Normal,
                                        color = when {
                                            selected || isNow -> MaterialTheme.colorScheme.primary
                                            clickable -> MaterialTheme.colorScheme.onSurface
                                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    when {
                                        selected -> Text(
                                            text = stringResource(R.string.live_replaying),
                                            fontSize = 11.sp,
                                            color = MaterialTheme.colorScheme.primary,
                                        )
                                        isNow -> Text(
                                            text = stringResource(R.string.live_now_playing),
                                            fontSize = 11.sp,
                                            color = MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun EpgSheet(
    epg: LiveEpgUi,
    onDismiss: () -> Unit,
    onRowClicked: (Int) -> Boolean,
) {
    val channelNameStr = epg.channelName
    AVBoxBottomSheet(
        onDismissRequest = onDismiss,
        title = if (channelNameStr.isEmpty()) {
            stringResource(R.string.live_epg)
        } else {
            stringResource(R.string.live_epg_of, channelNameStr)
        },
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        isScrollable = false,
    ) {
        val dismissAnimated = LocalSheetDismiss.current
        val epgList = epg.epgList
        if (epgList.isEmpty()) {
            Text(
                text = stringResource(R.string.live_epg_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp),
            )
            return@AVBoxBottomSheet
        }
        val canCatchup = epg.canCatchup
        val now = Date()
        LazyColumn(
            modifier = Modifier.fillMaxWidth().heightIn(max = 520.dp),
            contentPadding = PaddingValues(bottom = 16.dp),
        ) {
            itemsIndexed(epgList) { index, item ->
                val isNow = item.startdateTime != null && item.enddateTime != null &&
                        !now.before(item.startdateTime) && !now.after(item.enddateTime)
                val clickable = item.startdateTime != null && !now.before(item.startdateTime) &&
                        (canCatchup || (item.enddateTime != null && !now.after(item.enddateTime)))
                val selected = index == epg.lookBackIndex
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = clickable) {
                            if (onRowClicked(index)) dismissAnimated()
                        }
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = item.start + "-" + item.end,
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = item.title.orEmpty(),
                        fontSize = 14.sp,
                        fontWeight = if (selected || isNow) FontWeight.Bold else FontWeight.Normal,
                        color = when {
                            selected -> MaterialTheme.colorScheme.primary
                            isNow -> MaterialTheme.colorScheme.onSurface
                            clickable -> MaterialTheme.colorScheme.onSurface
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    when {
                        selected -> Text(
                            text = stringResource(R.string.live_replaying),
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        isNow -> Text(
                            text = stringResource(R.string.live_now_playing),
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun SettingsSheet(
    settings: LiveSettingsUi,
    onItemClick: (Int, Int) -> Unit,
    onItemLongClick: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    AVBoxBottomSheet(
        onDismissRequest = onDismiss,
        title = stringResource(R.string.live_settings),
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        isScrollable = false,
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxWidth().heightIn(max = 560.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
        ) {
            settings.groups.forEach { group ->
                item(key = "sg" + group.groupIndex) {
                    SettingsGroup(
                        title = if (group.longPressDelete) {
                            stringResource(R.string.live_group_long_press_delete, group.title)
                        } else {
                            group.title
                        },
                    ) {
                        group.items.forEachIndexed { index, item ->
                            val position = when {
                                group.items.size == 1 -> SettingsCardPosition.SINGLE
                                index == 0 -> SettingsCardPosition.FIRST
                                index == group.items.size - 1 -> SettingsCardPosition.LAST
                                else -> SettingsCardPosition.MIDDLE
                            }
                            SettingsCard(
                                position = position,
                                color = MaterialTheme.colorScheme.surfaceBright,
                            ) {
                                if (group.switchRow) {
                                    SettingsSwitchRow(
                                        title = item.title,
                                        checked = item.checked,
                                        onCheckedChange = { onItemClick(group.groupIndex, item.itemIndex) },
                                    )
                                } else {
                                    SettingsOptionRow(
                                        title = item.title,
                                        selected = item.selected,
                                        onClick = { onItemClick(group.groupIndex, item.itemIndex) },
                                        onLongClick = if (group.groupIndex == LiveSettingsSnapshot.CONFIG_GROUP_INDEX && item.itemIndex > 0) {
                                            { onItemLongClick(item.itemIndex - 1) }
                                        } else {
                                            null
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

