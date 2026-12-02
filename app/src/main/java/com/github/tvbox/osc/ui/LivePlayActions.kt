package com.github.tvbox.osc.ui

import com.github.tvbox.osc.player.PlayerKernelView

internal class LivePageActions(
    val onRetryLoad: () -> Unit,
    val onPasswordConfirm: (String) -> Unit,
    val onPasswordDismiss: () -> Unit,
)

internal class LivePlayerActions(
    val videoView: () -> PlayerKernelView?,
    val onCastClick: () -> Unit,
    val onCastDismiss: () -> Unit,
    val onEnterFullscreen: () -> Unit,
    val onExitFullscreen: () -> Unit,
    val onTogglePlayPause: () -> Unit,
    val onRefresh: () -> Unit,
    val onEpgSheetOpen: () -> Unit,
    val onSettingsSheetOpen: () -> Unit,
    val onTimeshiftSeek: (Float) -> Unit,
    val onTimeshiftTogglePlay: () -> Unit,
)

internal class LiveEpgActions(
    val onDismiss: () -> Unit,
    val onRowClicked: (Int) -> Boolean,
)

internal class LiveChannelListActions(
    val onToggleGroup: (Int) -> Unit,
    val onSelectGroup: (Int) -> Unit,
    val onSelectChannel: (Int, Int) -> Unit,
)

internal class LiveSettingsActions(
    val onDismiss: () -> Unit,
    val onItemClick: (Int, Int) -> Unit,
    val onItemLongClick: (Int) -> Unit,
)

internal class LivePlayActions(
    val page: LivePageActions,
    val player: LivePlayerActions,
    val epg: LiveEpgActions,
    val list: LiveChannelListActions,
    val settings: LiveSettingsActions,
)
