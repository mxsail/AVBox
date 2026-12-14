package com.github.tvbox.osc.ui

import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.github.tvbox.osc.R
import com.github.tvbox.osc.api.ApiConfig
import com.github.tvbox.osc.bean.CastVideo
import com.github.tvbox.osc.bean.EpgInfo
import com.github.tvbox.osc.bean.LiveChannelItem
import com.github.tvbox.osc.bean.LiveSettingGroup
import com.github.tvbox.osc.player.KernelDecision
import com.github.tvbox.osc.player.KernelReusePolicy
import com.github.tvbox.osc.player.LivePlayerManager
import com.github.tvbox.osc.player.PlaybackHostApi
import com.github.tvbox.osc.player.PlaybackService
import com.github.tvbox.osc.player.PlaybackSession
import com.github.tvbox.osc.player.PlayerKernelView
import com.github.tvbox.osc.player.controller.ComposeLiveController
import com.github.tvbox.osc.player.core.PlayState
import com.github.tvbox.osc.player.state.CastSheetState
import com.github.tvbox.osc.player.state.PlaybackSettingsState
import com.github.tvbox.osc.player.engine.MediaSources
import com.github.tvbox.osc.ui.base.BaseActivity
import com.github.tvbox.osc.ui.settings.LiveSettingsState
import com.github.tvbox.osc.ui.theme.AppThemeState
import com.github.tvbox.osc.util.ActivityStack
import com.github.tvbox.osc.util.AppLog
import com.github.tvbox.osc.util.KV
import com.github.tvbox.osc.util.KVKeys
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.ArrayList
import java.util.Date
import java.util.Locale

internal class LiveSession(
    private val activity: BaseActivity,
    private val vm: LivePlayViewModel,
    private val scope: CoroutineScope,
    private val onExit: () -> Unit,
    private val onFullscreenChanged: (Boolean) -> Unit = {},
) {

    companion object {
        private const val SYSBAR_APPEARANCE_REASSERT_DELAY_MS = 400L
        private const val CONNECT_TIMEOUT_SWITCH_DELAY = 3500L
        private val FORMAT_DATE1 = SimpleDateFormat("MM-dd", Locale.getDefault())
    }

    val uiState: StateFlow<LivePlayUiState> get() = vm.state

    val fullScreen: Boolean get() = vm.state.value.frame.fullScreen

    private val currentChannelGroupIndex: Int get() = vm.state.value.channelList.playingGroupIndex
    private val currentLiveChannelIndex: Int get() = vm.state.value.channelList.playingChannelIndex
    private val currentLiveChannelItem: LiveChannelItem? get() = vm.state.value.channelList.playingChannel
    private val selectedChannelGroupIndex: Int get() = vm.state.value.channelList.tappedGroupIndex

    private var kernelView: PlayerKernelView? = null
    private var liveController: ComposeLiveController? = null
    private val handler = Handler(Looper.getMainLooper())

    @Volatile
    private var sourceSwitchJob: Job? = null
    private val livePlayerManager = LivePlayerManager()
    private var exitingLivePlay = false
    private var started = false
    @Volatile
    var active: Boolean = true
    private var nowday = Date()

    private val epgController: LiveEpgController = LiveEpgController(object : LiveEpgController.Host {
        override fun currentChannel(): LiveChannelItem? = currentLiveChannelItem

        override fun currentChannelHasLogo(): Boolean = !vm.state.value.epg.logoUrl.isNullOrEmpty()

        override fun onEpgListChanged(list: ArrayList<EpgInfo>) {
            vm.setEpgList(list)
        }

        override fun onEpgSettled() {
            overlay.updateChannelInfoUi()
        }
    })

    private val liveHost = object :
        LiveOverlayController.Host,
        LiveCatchupController.Host,
        LiveChannelSourceLoader.Host {

        override fun text(resId: Int, vararg args: Any): String = activity.getString(resId, *args)

        override fun videoView(): PlayerKernelView? = kernelView

        override fun cachedEpg(channelName: String): List<EpgInfo>? = epgController.cachedEpg(channelName)

        override fun releasePlayerKernel() {
            this@LiveSession.releasePlayerKernel()
        }

        override fun liveChannelHeader(): HashMap<String, String>? = this@LiveSession.liveChannelHeader()

        override fun updateLogoUrl(url: String?) {
            vm.updateLogoUrl(url)
        }

        override fun loadEpgAfterChannelStarted() {
            epgController.loadAfterChannelStarted()
        }

        override fun initPlayer(view: PlayerKernelView) {
            livePlayerManager.init(view)
        }

        override fun initCatchup() {
            catchupController.initLiveObj()
        }

        override fun cancelEpgPending() {
            epgController.cancelPending()
        }

        override fun cancelSourceSwitch() = cancelSourceSwitchCountdown()

        override fun isNeedInputPassword(groupIndex: Int): Boolean = this@LiveSession.isNeedInputPassword(groupIndex)

        override fun selectChannelGroup(groupIndex: Int, liveChannelIndex: Int) {
            this@LiveSession.selectChannelGroup(groupIndex, liveChannelIndex)
        }

        override fun initLiveSettingGroupList() {
            this@LiveSession.initLiveSettingGroupList()
        }

        override fun onSettingsInputsChanged() {
            this@LiveSession.onSettingsInputsChanged()
        }

        override fun toast(msg: String) {
            Toast.makeText(activity, msg, Toast.LENGTH_SHORT).show()
        }
    }

    private val overlay: LiveOverlayController = LiveOverlayController(vm, liveHost, handler, scope)
    private val catchupController: LiveCatchupController = LiveCatchupController(vm, liveHost, overlay)
    private val channelSourceLoader: LiveChannelSourceLoader = LiveChannelSourceLoader(vm, liveHost, overlay)

    private val settingSource = object : LiveSettingsSource {
        override fun settingGroups(): List<LiveSettingGroup> = vm.settingGroups()

        override fun playerScale(): Int = livePlayerManager.livePlayerScale

        override fun playerType(): Int = livePlayerManager.livePlayerType

        override fun connectTimeoutIndex(): Int = LiveSettingsState.config.connectTimeoutIndex

        override fun switchChecked(position: Int): Boolean = when (position) {
            0 -> LiveSettingsState.config.showTime
            1 -> LiveSettingsState.config.showNetSpeed
            2 -> LiveSettingsState.config.channelReverse
            3 -> LiveSettingsState.config.crossGroup
            else -> false
        }

        override fun liveGroupIndex(): Int = ApiConfig.liveGroupIndex

        override fun configIndex(): Int = LiveSettingsRules.currentConfigIndex(
            ApiConfig.isLiveFollowVod(),
            ApiConfig.get().liveConfigUrls(),
            KV.get(KVKeys.LIVE_API_URL, ""),
        )

        override fun isLiveApiLineMode(): Boolean = ApiConfig.get().isLiveApiLineMode()
    }

    private val settingHost = object : LivePlayViewModel.Host {
        override fun currentChannelItem(): LiveChannelItem? = currentLiveChannelItem

        override fun currentPlayerScale(): Int = livePlayerManager.livePlayerScale

        override fun currentPlayerType(): Int = livePlayerManager.livePlayerType

        override fun replayCurrentChannel() {
            playChannel(currentChannelGroupIndex, currentLiveChannelIndex, true)
        }

        override fun applyPlayerScale(position: Int) {
            kernelView?.let { livePlayerManager.changeLivePlayerScale(it, position) }
        }

        override fun applyPlayerType(position: Int) {
            val videoView = kernelView ?: return
            releasePlayerKernel()
            livePlayerManager.changeLivePlayerType(videoView, position)
            currentLiveChannelItem?.let { videoView.setUrl(it.urlAt(vm.currentSourceIndex()), liveChannelHeader()) }
            videoView.start()
        }

        override fun releasePlayerKernel() {
            this@LiveSession.releasePlayerKernel()
        }

        override fun refreshChannelListAndPlay(channelName: String?, sourceIndex: Int) {
            channelSourceLoader.refreshLiveChannelListAndPlay(channelName, sourceIndex)
        }

        override fun setEmptyChannelList(releasePlayer: Boolean) {
            channelSourceLoader.setEmptyLiveChannelList(releasePlayer)
        }

        override fun removeConfigHistory(itemIndex: Int) {
            if (ApiConfig.get().isLiveApiLineMode()) {
                Toast.makeText(
                    activity,
                    activity.getString(R.string.live_repo_entry_not_deletable),
                    Toast.LENGTH_SHORT,
                ).show()
                return
            }
            val history = KV.get(KVKeys.LIVE_API_HISTORY, ArrayList<String>())
            if (itemIndex < 0 || itemIndex >= history.size) return
            if (history[itemIndex] == KV.get(KVKeys.LIVE_API_URL, "")) {
                Toast.makeText(
                    activity,
                    activity.getString(R.string.live_active_config_not_deletable),
                    Toast.LENGTH_SHORT,
                ).show()
                return
            }
            history.removeAt(itemIndex)
            KV.put(KVKeys.LIVE_API_HISTORY, history)
            ApiConfig.get().refreshLiveApiHistoryItems()
            initLiveSettingGroupList()
            loadCurrentSourceList()
            onSettingsInputsChanged()
            Toast.makeText(
                activity,
                activity.getString(R.string.toast_removed_from_history),
                Toast.LENGTH_SHORT,
            ).show()
        }

        override fun toast(msg: String) {
            Toast.makeText(activity, msg, Toast.LENGTH_SHORT).show()
        }

        override fun isFinishing(): Boolean = activity.isFinishing
    }

    private val liveControlListener = object : ComposeLiveController.LiveControlListener {
        override fun onSingleTap(): Boolean {
            if (fullScreen) {
                if (vm.toggleOverlay()) overlay.scheduleOverlayHide()
            }
            return true
        }

        override fun onLongPress() {
            if (vm.state.value.timeshift.isBackState) {
                vm.setOverlayVisible(true)
                overlay.scheduleOverlayHide()
            } else {
                openSettingsSheet()
            }
        }

        override fun onPlayStateChanged(playState: PlayState) {
            vm.onPlayStateChanged(playState)
            handleAutoSourceSwitch(playState)
        }

        override fun onHorizontalFling(direction: Int) {
            if (direction > 0) playNext() else playPrevious()
        }

        override fun onGesturePercent(isBrightness: Boolean, percent: Int) {
            overlay.showGestureHint(isBrightness, percent)
        }
    }

    fun startIfNeeded() {
        if (started) return
        started = true
        vm.attachSettingsSource(settingSource)
        syncLandscapeNow()
        epgController.reloadAddress()
        nowday = Date()
        epgController.epgDayPresented = FORMAT_DATE1.format(nowday)
        initVideoView()
        channelSourceLoader.initLiveChannelList()
        initLiveSettingGroupList()
    }

    private val livePlaybackHost = object : PlaybackHostApi {
        override fun setData(session: PlaybackSession) = Unit
        override fun play(reset: Boolean) = Unit
        override fun playNext(rmProgress: Boolean) {
            playNext()
            updateLiveMediaSession(true)
        }
        override fun playPrevious() {
            playPrevious()
            updateLiveMediaSession(true)
        }
        override fun selectQuality(position: Int): Boolean = false
        override fun setPreviewMode(previewMode: Boolean) = Unit
        override fun toggleControllerControls() = Unit
        override fun onBackPressed(): Boolean = false
        override fun setExitingPreview(exitingPreview: Boolean) = Unit
        override fun setPlayTitle(show: Boolean) = Unit
        override fun stopForSourceSwitch(tip: String) = Unit
        override fun clearSourceSwitchTip() = Unit
        override fun showCast() = Unit
        override fun onLocalSubtitlePicked(uri: Uri) = Unit
        override fun hostResume() = Unit
        override fun hostPause() = Unit
        override fun hostDestroy() = Unit
        override fun resumeFromMediaSession() {
            kernelView?.resume()
            updateLiveMediaSession(true)
        }
        override fun pauseFromMediaSession() {
            kernelView?.pause()
            updateLiveMediaSession(false)
        }
        override fun stopFromMediaSession() {
            kernelView?.pause()
            PlaybackService.stopSession(activity, this)
        }
        override fun seekFromMediaSession(position: Long) = Unit
    }

    private fun updateLiveMediaSession(playing: Boolean) {
        if (!PlaybackService.isSupported(activity)) return
        val item = currentLiveChannelItem ?: return
        val info = vm.state.value.channelInfo
        val title = item.channelName?.takeIf { it.isNotBlank() } ?: "TVBox"
        val subtitle = info.sourceText
        PlaybackService.updateSession(
            activity,
            livePlaybackHost,
            title,
            subtitle,
            null,
            0L,
            0L,
            playing,
        )
    }

    fun onResume() {
        if (!started || !active) return
        PlaybackService.stopSession(activity, livePlaybackHost)
        applyStatusBarAppearance()
        exitingLivePlay = false
        val takenOverByVod = PlaybackService.peek()?.enterLiveState() ?: false
        rebindLiveControllerIfNeeded()
        if (currentLiveChannelItem == null && vm.channelGroups().isNotEmpty()) {
            channelSourceLoader.initLiveChannelList()
            return
        }
        val playState = kernelView?.playState
        val isPreparingOrPrepared = playState == PlayState.PREPARING || playState == PlayState.PREPARED
        if (takenOverByVod || (kernelView?.mediaPlayer == null && !isPreparingOrPrepared)) {
            replayCurrentChannelAfterTakeover()
        } else {
            kernelView?.resume()
        }
    }

    fun onPause() {
        if (!started || activity.isChangingConfigurations) return
        cancelSourceSwitchCountdown()
        epgController.cancelPending()
        if (!active || exitingLivePlay || activity.isFinishing) {
            stopAndReleasePlayback()
            return
        }
        val allowBgAudio = PlaybackSettingsState.config.backgroundPlayMode == 1 &&
            kernelView?.isPlaying == true
        if (!allowBgAudio) {
            stopAndReleasePlayback()
        }
    }

    fun onStop() {
        if (!started || activity.isChangingConfigurations) return
        if (!active || exitingLivePlay || activity.isFinishing) {
            stopAndReleasePlayback()
            return
        }
        val keepInBg = PlaybackSettingsState.config.backgroundPlayMode == 1 &&
            !ActivityStack.getInstance().isAppInForeground() &&
            kernelView?.isPlaying == true
        if (keepInBg) {
            updateLiveMediaSession(true)
        } else {
            stopAndReleasePlayback()
        }
    }

    private fun stopAndReleasePlayback() {
        PlaybackService.stopSession(activity, livePlaybackHost)
        channelSourceLoader.cancelAll()
        overlay.hideSwitchChannelSnapshot()
        releasePlayerKernel()
    }

    fun onConfigurationChanged(newConfig: Configuration) {
        if (!started) return
        vm.setRotating(false)
        syncLandscapeNow()
        applyStatusBarAppearance()
    }

    fun dispose() {
        if (!started) return
        PlaybackService.stopSession(activity, livePlaybackHost)
        overlay.hideSwitchChannelSnapshot()
        PlaybackService.peek()?.exitLive()
        kernelView = null
        handler.removeCallbacksAndMessages(null)
        epgController.cancelAll()
        channelSourceLoader.cancelAll()
        started = false
    }

    fun handleBack(): Boolean {
        return when {
            vm.state.value.epg.sheetVisible -> {
                vm.hideEpgSheet()
                true
            }
            vm.state.value.settings.sheetVisible -> {
                vm.hideSettingsSheet()
                true
            }
            fullScreen -> {
                applyFullscreen(false)
                true
            }
            vm.state.value.timeshift.isBackState -> {
                catchupController.backToLiveFromEpg()
                true
            }
            else -> false
        }
    }

    fun markExiting() {
        exitingLivePlay = true
    }

    private fun initVideoView() {
        val controller = ComposeLiveController(activity)
        controller.listener = liveControlListener
        liveController = controller
        val view = PlaybackService.engine(activity).also { it.enterLive() }.player()
        view.setVideoController(controller)
        view.setProgressSink(null)
        kernelView = view
    }

    private fun rebindLiveControllerIfNeeded() {
        val view = kernelView ?: return
        val controller = liveController ?: return
        if (view.videoController !== controller) {
            view.setVideoController(controller)
            AppLog.i("echo-p4 re-bind live controller")
        }
    }

    private fun replayCurrentChannelAfterTakeover() {
        if (!active) return
        val item = currentLiveChannelItem ?: return
        val videoView = kernelView ?: return
        vm.setLookBackIndex(-1)
        vm.setShiyi(false)
        vm.setTimeshiftBack(false)
        vm.setOverlayVisible(false)
        overlay.stopTimeshiftTicker()
        overlay.hideSwitchChannelSnapshot()
        videoView.setUrl(item.urlAt(vm.currentSourceIndex()), liveChannelHeader())
        videoView.start()
        overlay.showResolutionAfterChannelSwitch()
        catchupController.loadEpgAfterChannelStarted()
    }

    internal fun releasePlayerKernel() {
        val eng = PlaybackService.peek()
        if (eng != null && !eng.isReleased()) eng.releasePlayer()
        else kernelView?.release()
    }

    private fun handleAutoSourceSwitch(state: PlayState) {
        cancelSourceSwitchCountdown()
        if (!active) return
        when (state) {
            PlayState.IDLE, PlayState.PAUSED -> {}
            PlayState.PREPARED, PlayState.BUFFERED, PlayState.PLAYING -> {
                overlay.onPlaybackStarted()
                vm.resetSourceSwitchAttempts()
            }
            PlayState.ERROR, PlayState.COMPLETED -> {
                overlay.hideSwitchChannelSnapshot()
                startSourceSwitchCountdown(CONNECT_TIMEOUT_SWITCH_DELAY)
            }
            PlayState.PREPARING, PlayState.BUFFERING -> {
                startSourceSwitchCountdown((KV.get(KVKeys.LIVE_CONNECT_TIMEOUT, 1) + 1) * 5000L)
            }
            else -> AppLog.i("echo-Unexpected live_play state: $state")
        }
    }

    fun applyFullscreen(full: Boolean) {
        if (fullScreen == full) return
        vm.setRotating(full != (activity.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE))
        vm.setFullscreen(full)
        onFullscreenChanged(full)
        activity.requestedOrientation = if (full) {
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        } else {
            activity.orientationPolicyValue()
        }
        val insetsController = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
        if (full) {
            vm.setOverlayVisible(true)
            overlay.scheduleOverlayHide()
            insetsController.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            insetsController.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            vm.setOverlayVisible(false)
            insetsController.show(WindowInsetsCompat.Type.systemBars())
            activity.applyHideStatusBarPref()
            applyStatusBarAppearance()
            activity.window.decorView.postDelayed({
                if (!activity.isFinishing && !activity.isDestroyed) applyStatusBarAppearance()
            }, SYSBAR_APPEARANCE_REASSERT_DELAY_MS)
        }
    }

    fun applyStatusBarAppearance() {
        val systemDark = (activity.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        WindowCompat.getInsetsController(activity.window, activity.window.decorView).apply {
            isAppearanceLightStatusBars = !fullScreen && !AppThemeState.isDark(systemDark)
            isAppearanceLightNavigationBars = !AppThemeState.isDark(systemDark)
        }
    }

    private fun syncLandscapeNow() {
        val landNow = activity.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        vm.setLandscapeNow(landNow)
    }

    private fun playChannel(channelGroupIndex: Int, liveChannelIndex: Int, changeSource: Boolean): Boolean {
        if (!active) return false
        if ((channelGroupIndex == currentChannelGroupIndex && liveChannelIndex == currentLiveChannelIndex && !changeSource)
            || (changeSource && currentLiveChannelItem?.sourceNum == 1)
        ) {
            return true
        }
        val groupChannels = channelSourceLoader.getLiveChannels(channelGroupIndex)
        if (groupChannels == null || groupChannels.isEmpty() || liveChannelIndex < 0 || liveChannelIndex >= groupChannels.size) {
            return false
        }
        val showPreviousFrame = currentLiveChannelItem != null && kernelView?.isPlaying == true
        val previousLivePlayerType = livePlayerManager.livePlayerType
        if (!changeSource) {
            vm.setPlayingGroupIndex(channelGroupIndex)
            vm.setPlayingChannelIndex(liveChannelIndex)
            vm.setPlayingChannel(channelSourceLoader.getLiveChannels(currentChannelGroupIndex)?.get(currentLiveChannelIndex))
            vm.updateSourceIndex(vm.consumePendingSourceIndex())
            KV.put(KVKeys.LIVE_CHANNEL, currentLiveChannelItem?.channelName ?: "")
            vm.requestChannelScroll()
        }
        vm.setEpgChannelName(currentLiveChannelItem?.channelName.orEmpty())
        onSettingsInputsChanged()
        vm.setLookBackIndex(-1)
        vm.setShiyi(false)
        vm.setTimeshiftBack(false)
        vm.setOverlayVisible(false)
        overlay.stopTimeshiftTicker()
        val item = currentLiveChannelItem ?: return false
        item.include_back = catchupController.canCurrentChannelCatchup()
        vm.setCanCatchup(item.include_back)
        overlay.updateChannelInfoUi()
        val videoView = kernelView
        if (videoView != null) {
            val rebuildKernel = videoView.consumeKernelRebuildRequired()
            val reusePlayer = KernelReusePolicy.decide(
                videoView.mediaPlayer != null,
                rebuildKernel,
                false,
                canReusePlayer(previousLivePlayerType),
            ) == KernelDecision.REUSE
            if (showPreviousFrame && !reusePlayer) {
                overlay.showSwitchChannelSnapshot()
            } else {
                overlay.hideSwitchChannelSnapshot()
            }
            val liveUrl = item.urlAt(vm.currentSourceIndex())
            if (reusePlayer) {
                videoView.setUrl(liveUrl, liveChannelHeader())
                videoView.replay(true)
            } else {
                releasePlayerKernel()
                videoView.setUrl(liveUrl, liveChannelHeader())
                videoView.start()
            }
            overlay.showResolutionAfterChannelSwitch()
        }
        catchupController.loadEpgAfterChannelStarted()
        return true
    }

    private fun canReusePlayer(previousLivePlayerType: Int): Boolean {
        val videoView = kernelView ?: return false
        return videoView.playState != PlayState.IDLE &&
            previousLivePlayerType == livePlayerManager.livePlayerType
    }

    private fun playNext() {
        if (!isCurrentLiveChannelValid()) return
        val next = nextChannel(1)
        playChannel(next[0], next[1], false)
    }

    private fun playPrevious() {
        if (!isCurrentLiveChannelValid()) return
        val next = nextChannel(-1)
        playChannel(next[0], next[1], false)
    }

    private fun playNextSource() {
        if (!isCurrentLiveChannelValid()) return
        val item = currentLiveChannelItem ?: return
        val num = item.sourceNum
        val next = if (num > 0) (vm.currentSourceIndex() + 1) % num else vm.currentSourceIndex() + 1
        vm.updateSourceIndex(next)
        playChannel(currentChannelGroupIndex, currentLiveChannelIndex, true)
    }

    private fun startSourceSwitchCountdown(delayMs: Long) {
        sourceSwitchJob?.cancel()
        sourceSwitchJob = scope.launch {
            delay(delayMs)
            val attempts = vm.bumpSourceSwitchAttempts()
            if (currentLiveChannelItem?.sourceNum == attempts) {
                vm.resetSourceSwitchAttempts()
                val next = nextChannel(if (LiveSettingsState.config.channelReverse) -1 else 1)
                playChannel(next[0], next[1], false)
            } else {
                playNextSource()
            }
        }
    }

    private fun cancelSourceSwitchCountdown() {
        sourceSwitchJob?.cancel()
        sourceSwitchJob = null
    }

    private fun nextChannel(direction: Int): IntArray {
        return LiveChannelNavigator.nextPosition(
            groups = vm.channelGroups(),
            currentGroupIndex = currentChannelGroupIndex,
            currentChannelIndex = currentLiveChannelIndex,
            direction = direction,
            crossGroup = LiveSettingsState.config.crossGroup,
            channelsOf = { groupIndex -> channelSourceLoader.getLiveChannels(groupIndex) },
        )
    }

    private fun isCurrentLiveChannelValid(): Boolean {
        if (currentLiveChannelItem == null) {
            Toast.makeText(activity, activity.getString(R.string.live_please_select_channel), Toast.LENGTH_SHORT).show()
            return false
        }
        return true
    }

    internal fun selectChannelGroup(groupIndex: Int, liveChannelIndex: Int) {
        vm.setTappedGroupIndex(groupIndex)
        if (isNeedInputPassword(groupIndex)) {
            vm.updatePasswordDialogTarget(groupIndex to liveChannelIndex)
            return
        }
        if (liveChannelIndex > -1) {
            loadChannelGroupDataAndPlay(groupIndex, liveChannelIndex)
        } else {
            expandChannelGroup(groupIndex)
        }
    }

    private fun selectChannelGroup(groupIndex: Int) {
        if (isNeedInputPassword(groupIndex)) {
            vm.updatePasswordDialogTarget(groupIndex to -1)
            return
        }
        vm.setTappedGroupIndex(groupIndex)
        expandChannelGroup(groupIndex)
    }

    private fun toggleChannelGroup(groupIndex: Int) {
        if (isChannelGroupExpanded(groupIndex)) {
            vm.collapseChannelGroup(groupIndex)
            return
        }
        if (isNeedInputPassword(groupIndex)) {
            vm.updatePasswordDialogTarget(groupIndex to -1)
            return
        }
        expandChannelGroup(groupIndex)
    }

    private fun isChannelGroupExpanded(groupIndex: Int): Boolean =
        vm.state.value.channelList.expandedGroups.contains(groupIndex)

    private fun expandChannelGroup(groupIndex: Int) {
        if (isChannelGroupExpanded(groupIndex)) return
        vm.expandChannelGroup(groupIndex)
    }

    private fun selectChannel(groupIndex: Int, position: Int) {
        vm.setTappedGroupIndex(groupIndex)
        playChannel(selectedChannelGroupIndex, position, false)
    }

    private fun loadChannelGroupDataAndPlay(groupIndex: Int, liveChannelIndex: Int) {
        vm.setTappedGroupIndex(groupIndex)
        expandChannelGroup(groupIndex)
        vm.requestChannelScroll()
        if (liveChannelIndex > -1) {
            playChannel(selectedChannelGroupIndex, liveChannelIndex, false)
        }
    }

    private fun onPasswordConfirmed(password: String) {
        val target = vm.state.value.passwordDialogTarget ?: return
        vm.updatePasswordDialogTarget(null)
        val groupIndex = target.first
        if (password == vm.channelGroups().getOrNull(groupIndex)?.groupPassword) {
            vm.confirmPasswordGroup(groupIndex)
            loadChannelGroupDataAndPlay(groupIndex, target.second)
        } else {
            Toast.makeText(activity, activity.getString(R.string.live_wrong_password), Toast.LENGTH_SHORT).show()
        }
    }

    internal fun isNeedInputPassword(groupIndex: Int): Boolean {
        val group = vm.channelGroups().getOrNull(groupIndex) ?: return false
        return group.groupPassword.orEmpty().isNotEmpty() &&
            !vm.state.value.channelList.confirmedPasswordGroups.contains(groupIndex)
    }

    private fun initLiveSettingGroupList() {
        vm.updateSettingGroups(ApiConfig.get().liveSettingGroupList)
    }

    private fun loadCurrentSourceList() {
        vm.updateCurrentSourceItems(
            LiveSettingsRules.sourceItems(currentLiveChannelItem?.channelSourceNames),
        )
    }

    private fun togglePlayPause() {
        val view = kernelView ?: return
        if (view.isPlaying) {
            view.pause()
        } else if (view.playState == PlayState.PAUSED) {
            view.resume()
        } else {
            view.start()
        }
        if (fullScreen) overlay.scheduleOverlayHide()
    }

    private fun refreshCurrentChannel() {
        playChannel(currentChannelGroupIndex, currentLiveChannelIndex, true)
        if (fullScreen) overlay.scheduleOverlayHide()
    }

    private fun openCastSheet() {
        val item = currentLiveChannelItem ?: return
        val liveUrl = item.urlAt(vm.currentSourceIndex())
        if (liveUrl.isNullOrBlank()) return
        vm.openCastSheet(
            CastSheetState(
                CastVideo(
                    liveUrl,
                    item.channelName ?: "TVBox",
                    liveChannelHeader(),
                    0L,
                ),
                onCastSuccess = { kernelView?.pause() },
            ),
        )
    }

    private fun openSettingsSheet() {
        LiveSettingsState.reload()
        ApiConfig.get().refreshLiveApiHistoryItems()
        initLiveSettingGroupList()
        loadCurrentSourceList()
        vm.onSettingsOpened()
    }

    private fun onSettingsInputsChanged() {
        LiveSettingsState.reload()
        vm.onSettingsInputsChanged()
    }

    private fun liveWebHeader(): HashMap<String, String>? = KV.get(KVKeys.LIVE_WEB_HEADER)

    internal fun liveChannelHeader(): HashMap<String, String>? {
        val item = currentLiveChannelItem ?: return liveWebHeader()
        val header = HashMap<String, String>()
        liveWebHeader()?.let { header.putAll(it) }
        item.headers?.let { header.putAll(it) }
        if (item.channelFormat.orEmpty().isNotEmpty()) {
            header[MediaSources.HEADER_FORMAT] = item.channelFormat.orEmpty()
        }
        return if (header.isEmpty()) null else header
    }

    fun liveActions(): LivePlayActions = LivePlayActions(
        page = LivePageActions(
            onRetryLoad = { channelSourceLoader.loadLiveConfigOnEnter() },
            onPasswordConfirm = { onPasswordConfirmed(it) },
            onPasswordDismiss = {
                vm.updatePasswordDialogTarget(null)
                vm.pendingSourceIndex = 0
            },
        ),
        player = LivePlayerActions(
            videoView = { kernelView },
            onCastClick = { openCastSheet() },
            onCastDismiss = { vm.dismissCastSheet() },
            onEnterFullscreen = { applyFullscreen(true) },
            onExitFullscreen = { applyFullscreen(false) },
            onTogglePlayPause = { togglePlayPause() },
            onRefresh = { refreshCurrentChannel() },
            onEpgSheetOpen = { vm.showEpgSheet() },
            onSettingsSheetOpen = { openSettingsSheet() },
            onTimeshiftSeek = { overlay.onTimeshiftSeek(it) },
            onTimeshiftTogglePlay = { overlay.onTimeshiftTogglePlay() },
        ),
        epg = LiveEpgActions(
            onDismiss = { vm.hideEpgSheet() },
            onRowClicked = { catchupController.onEpgRowClicked(it) },
        ),
        list = LiveChannelListActions(
            onToggleGroup = { toggleChannelGroup(it) },
            onSelectGroup = { selectChannelGroup(it) },
            onSelectChannel = { groupIndex, position -> selectChannel(groupIndex, position) },
        ),
        settings = LiveSettingsActions(
            onDismiss = { vm.hideSettingsSheet() },
            onItemClick = { groupIndex, itemIndex -> vm.onSettingClicked(groupIndex, itemIndex, settingHost) },
            onItemLongClick = { vm.onSettingRemoved(it, settingHost) },
        ),
    )
}
