@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.github.tvbox.osc.ui

import android.content.res.Configuration
import android.widget.Toast
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import coil3.compose.AsyncImage
import com.github.tvbox.osc.R
import com.github.tvbox.osc.player.core.PlayState
import com.github.tvbox.osc.player.state.PlayerUiState
import com.github.tvbox.osc.ui.player.CastSheet
import com.github.tvbox.osc.ui.components.LoadState
import com.github.tvbox.osc.ui.components.LoadStateBox
import com.github.tvbox.osc.ui.components.VodCardMenu
import com.github.tvbox.osc.ui.components.rememberVodCardMenuState
import com.github.tvbox.osc.ui.page.jumpToSearch
import com.github.tvbox.osc.ui.settings.UiSettingsState
import com.github.tvbox.osc.ui.theme.AppThemeState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first

private const val EntrySlideDurationMs = 300
private const val ContentSlideRatio = 0.2f
private const val InlinePlayerMaxHeightRatio = 0.5f

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DetailScreen(activity: DetailActivity, vm: DetailViewModel) {
    val menuContext = LocalContext.current
    val pageState by vm.pageState.collectAsState()
    val vodUi by vm.vodUi.collectAsState()
    val full by vm.fullScreen.collectAsState()
    val inPip by activity.inPipMode.collectAsState()
    val rotating by vm.rotating.collectAsState()
    val playSignal by vm.playSignal.collectAsState()
    val enteringFullscreen by vm.enteringFullscreen.collectAsState()
    val exitingFullscreen by vm.exitingFullscreen.collectAsState()
    val vodMenu = rememberVodCardMenuState(
        lookupCollected = vm::isVideoCollected,
        onCollectToggle = vm::toggleVideoCollect,
    )

    val listState = rememberLazyListState()
    val configuration = LocalConfiguration.current
    val isLandscapeNow = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    val fullBox = DetailFullScreenFrame.fullBox(rotating, full, isLandscapeNow)
    val inTransition = enteringFullscreen || exitingFullscreen
    val isLocalMode = vm.isLocalMode()
    val showInlineArea = !isLocalMode && pageState !is DetailViewModel.PageState.Empty

    val pendingPic = vm.pendingPicture
    val darkTheme = AppThemeState.isDark(isSystemInDarkTheme())

    LaunchedEffect(showInlineArea, darkTheme) {
        activity.setStatusBarIconsLight(!showInlineArea && !darkTheme)
    }

    var slideWidthPx by remember { mutableFloatStateOf(0f) }
    var belowPlayerHeightPx by remember { mutableIntStateOf(0) }
    val container = activity.playContainer
    val scope = rememberCoroutineScope()
    val inlineMaxHeight = (configuration.screenHeightDp * InlinePlayerMaxHeightRatio).dp

    LaunchedEffect(pageState) {
        if (pageState is DetailViewModel.PageState.Ready) {
            withFrameNanos { }
            withFrameNanos { }
            activity.preheatWebView()
            if (vm.consumeDirectFullScreenIfPending()) return@LaunchedEffect
            if (vm.consumeDirectInlineIfPending()) return@LaunchedEffect
            if (UiSettingsState.config.detailAutoPlay && !vm.fullScreen.value && vm.playSignal.value == 0) {
                vm.onPlayRequested(DetailPlaybackEntry.PlayCapsule)
            }
        }
    }

    LaunchedEffect(full, playSignal) {
        if (activity.playContainer == null && (full || playSignal > 0)) activity.ensurePlayContainer()
    }

    LaunchedEffect(vm) {
        vm.playbackCommands.collect { command ->
            val c = activity.playContainer ?: return@collect
            when (command) {
                is PlaybackCommand.StopForContentSwitch -> c.stopForContentSwitch()
                is PlaybackCommand.StopForSourceSwitch -> c.stopForSourceSwitch(command.tip)
                is PlaybackCommand.ClearSourceSwitchTip -> c.clearSourceSwitchTip()
                is PlaybackCommand.SetEpisodeSheetOpen -> c.setEpisodeSheetOpen(command.open)
                is PlaybackCommand.SelectQuality -> c.selectQuality(command.position)
            }
        }
    }

    LaunchedEffect(playSignal) {
        if (playSignal > 0) {
            activity.playCurrent()
        }
    }

    var musicWatch by remember { mutableStateOf(false) }
    var musicArmed by remember { mutableStateOf(false) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { musicWatch = true }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { musicWatch = false }
    LaunchedEffect(playSignal) {
        if (playSignal > 0) musicArmed = true
    }
    LaunchedEffect(musicWatch, musicArmed) {
        if (!musicWatch || !musicArmed) return@LaunchedEffect
        while (musicArmed) {
            snapshotFlow {
                activity.playContainer?.uiState()?.playState to UiSettingsState.config.musicAutoOpenPage
            }
                .filter { (_, enabled) -> enabled }
                .first { activity.musicPlaybackDetected() }
            if (activity.handOffToMusicPlayer()) {
                musicArmed = false
            } else {
                delay(300)
            }
        }
    }

    val slideAnim = remember { Animatable(0f) }

    fun slideProgress(): Float = if (inTransition) slideAnim.value else if (full) 1f else 0f

    LaunchedEffect(enteringFullscreen, exitingFullscreen) {
        when {
            exitingFullscreen -> {
                slideAnim.animateTo(0f, tween(EntrySlideDurationMs, easing = FastOutSlowInEasing))
                try {
                    vm.onExitSlideFinished()
                } finally {
                    activity.settleRotationAfterExit()
                }
            }

            enteringFullscreen -> {
                activity.settleRotationAfterExit()
                slideAnim.animateTo(1f, tween(EntrySlideDurationMs, easing = FastOutSlowInEasing))
                vm.onEntrySlideFinished()
            }
        }
    }

    LaunchedEffect(inTransition, container) {
        activity.setPlayerTouchBlocked(inTransition)
    }

    LaunchedEffect(full) {
        activity.applyFullscreen(full)
    }

    LaunchedEffect(Unit) {
        vm.toastEvent.collect { message ->
            Toast.makeText(activity, message, Toast.LENGTH_SHORT).show()
        }
    }

    LaunchedEffect(Unit) {
        vm.finishEvent.collect {
            if (vm.isLocalMode()) activity.playContainer?.stopForExitFullscreen()
            activity.finish()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { slideWidthPx = it.width.toFloat() }
            .background(if (isLocalMode) Color.Black else MaterialTheme.colorScheme.surfaceContainer),
    ) {
            if (isLocalMode) {
                if (pageState is DetailViewModel.PageState.Loading && !fullBox && !inPip) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        LoadingIndicator(Modifier.size(64.dp))
                    }
                }
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .offset {
                            IntOffset((-slideProgress() * slideWidthPx * ContentSlideRatio).toInt(), 0)
                        },
                ) {
                    if ((!fullBox && !inPip) || (exitingFullscreen && !inPip)) {
                        when (val state = pageState) {
                            is DetailViewModel.PageState.Loading -> {
                                Column(modifier = Modifier.fillMaxSize()) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .background(Color.Black)
                                            .statusBarsPadding()
                                            .aspectRatio(16f / 9f)
                                            .heightIn(max = inlineMaxHeight),
                                    )
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxWidth(),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        LoadingIndicator(Modifier.size(64.dp))
                                    }
                                }
                            }

                            is DetailViewModel.PageState.Empty -> {
                                Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .statusBarsPadding(),
                                ) {
                                    LoadStateBox(
                                        state = LoadState.Empty,
                                        emptyText = state.msg ?: stringResource(R.string.detail_empty_source),
                                        errorText = "",
                                        retryText = "",
                                        modifier = Modifier.weight(1f),
                                    )
                                    SourceSection(vm, currentSourceName = null)
                                }
                            }

                            is DetailViewModel.PageState.Ready -> {
                                Column(modifier = Modifier.fillMaxSize()) {
                                    InlinePlayerPlaceholder(
                                        picture = vodUi?.info?.pic?.takeIf { it.isNotBlank() } ?: pendingPic,
                                        showPlayButton = container == null && playSignal == 0,
                                        onPlay = { vm.onPlayRequested(DetailPlaybackEntry.PlayCapsule) },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .background(Color.Black)
                                            .statusBarsPadding()
                                            .aspectRatio(16f / 9f)
                                            .heightIn(max = inlineMaxHeight),
                                    )
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .onSizeChanged { belowPlayerHeightPx = it.height },
                                    ) {
                                        DetailContent(
                                            activity = activity,
                                            vm = vm,
                                            listState = listState,
                                            inPip = inPip,
                                            belowPlayerHeightPx = belowPlayerHeightPx,
                                            isPlaying = container?.uiState()?.playState == PlayState.PLAYING,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            val playerContainer = container
            if (playerContainer != null && (showInlineArea || fullBox || inTransition || inPip)) {
                val playerBoxModifier = when {
                    fullBox || inTransition || inPip -> Modifier
                        .fillMaxSize()
                        .offset {
                            if (inPip) IntOffset.Zero
                            else IntOffset(((1f - slideProgress()) * slideWidthPx).toInt(), 0)
                        }
                    else -> Modifier
                        .fillMaxWidth()
                        .background(Color.Black)
                        .statusBarsPadding()
                        .aspectRatio(16f / 9f)
                        .heightIn(max = inlineMaxHeight)
                        .align(Alignment.TopCenter)
                }
                Box(modifier = playerBoxModifier) {
                    AndroidView(
                        factory = { playerContainer },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }

            container?.uiState()?.let { PlayerCastOverlay(it) }

            if (inTransition) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(Unit) {
                            awaitPointerEventScope {
                                while (true) {
                                    awaitPointerEvent().changes.forEach { it.consume() }
                                }
                            }
                        },
                )
            }
        }

        EpisodeSheet(vm, slideFromEnd = fullBox && isLandscapeNow, showQuality = full)
        VodCardMenu(vodMenu) { menuContext.jumpToSearch(it) }
}

@Composable
private fun InlinePlayerPlaceholder(
    picture: String,
    showPlayButton: Boolean,
    onPlay: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center,
    ) {
        if (picture.isNotBlank()) {
            AsyncImage(
                model = picture,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            if (showPlayButton) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.42f)),
                )
            }
        }
        if (showPlayButton) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.88f),
                modifier = Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onPlay),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Filled.PlayArrow,
                        contentDescription = stringResource(R.string.player_play_pause),
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(30.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun PlayerCastOverlay(state: PlayerUiState) {
    state.castSheet?.let { sheet ->
        CastSheet(sheet) { state.dismissCastSheet() }
    }
}
