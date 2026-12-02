package com.github.tvbox.osc.player

import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Surface
import android.view.SurfaceHolder
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.text.Cue
import androidx.media3.common.text.CueGroup
import androidx.media3.mpvplayer.MpvAndroidOptions
import androidx.media3.mpvplayer.MpvPlayer
import androidx.media3.mpvplayer.MpvPlayerConfig
import com.github.tvbox.osc.R
import com.github.tvbox.osc.player.core.CodecPreferences
import com.github.tvbox.osc.player.core.KernelPlayback
import com.github.tvbox.osc.player.core.KernelPlayer
import com.github.tvbox.osc.player.core.PlayState
import com.github.tvbox.osc.player.core.PlaybackStateMachine
import com.github.tvbox.osc.player.core.TrackInfo
import com.github.tvbox.osc.player.core.TrackInfoBean
import com.github.tvbox.osc.player.core.deriveKernelPlayState
import com.github.tvbox.osc.util.AppLog
import com.github.tvbox.osc.util.LanguageManager
import kotlinx.coroutines.flow.StateFlow
import java.io.File
import java.util.Locale

class MpvKernelPlayer(context: Context) : KernelPlayer() {

    private val appContext: Context = context.applicationContext

    private var mpvPlayer: MpvPlayer? = null

    val stateMachine = PlaybackStateMachine()

    private val mainHandler = Handler(Looper.getMainLooper())

    override val playState: PlayState
        get() = stateMachine.currentState

    override val stateFlow: StateFlow<PlayState>
        get() = stateMachine.state

    private var onCuesListener: ExoPlayer.OnCuesListener? = null

    private var awaitingPrepared = false

    private var pendingSpeed: Float = 1f

    private var pendingMediaItem: MediaItem? = null

    private val listener = object : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) {
            dispatchPlaybackState(playbackState)
            dispatchKernelSignal()
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            dispatchKernelSignal()
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            dispatchKernelSignal()
        }

        override fun onVideoSizeChanged(videoSize: VideoSize) {
            playerEventListener?.onVideoSizeChanged(videoSize.width, videoSize.height)
            if (videoSize.unappliedRotationDegrees > 0) {
                playerEventListener?.onInfo(
                    MEDIA_INFO_VIDEO_ROTATION_CHANGED,
                    videoSize.unappliedRotationDegrees,
                )
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            AppLog.e("MpvKernelPlayer", "playback error code=${error.errorCodeName}", error)
            awaitingPrepared = false
            stateMachine.onError()
            playerEventListener?.onError()
        }

        override fun onCues(cueGroup: CueGroup) {
            onCuesListener?.onCues(cueGroup.cues)
        }
    }

    override fun initPlayer() {
        val decode = if (CodecPreferences.preferSoftwareDecode) DECODE_SOFTWARE else DECODE_HARDWARE
        val configDir = File(appContext.filesDir, "mpv").apply { mkdirs() }
        val cacheDir = File(appContext.cacheDir, "mpv").apply { mkdirs() }
        val androidOptions = MpvAndroidOptions.Builder()
            .setShaderCacheDirectory(cacheDir)
            .setAudioPassthroughEnabled(true)
            .build()
        val config = MpvPlayerConfig.Builder()
            .addConfigDirectory(configDir)
            .addAndroidFontConfig(configDir, cacheDir)
            .addAndroidDefaults(androidOptions)
            .build()
        val player = MpvPlayer.Builder(appContext)
            .setDecode(decode)
            .setConfig(config)
            .build()
        player.addListener(listener)
        if (pendingSpeed != 1f) {
            player.playbackParameters = PlaybackParameters(pendingSpeed)
        }
        mpvPlayer = player
        AppLog.i("echo-mpv-kernel-ready decode=$decode")
    }

    override fun setDataSource(path: String, headers: Map<String, String>?) {
        stateMachine.onContentReplaced()
        val uri = Uri.parse(path)
        val extras = Bundle().apply {
            headers?.forEach { (k, v) -> putString(k, v) }
        }
        val requestMetadata = MediaItem.RequestMetadata.Builder()
            .setMediaUri(uri)
            .setExtras(extras)
            .build()
        val item = MediaItem.Builder()
            .setUri(uri)
            .setRequestMetadata(requestMetadata)
            .build()
        pendingMediaItem = item
    }

    override fun prepareAsync() {
        val player = mpvPlayer ?: return
        val item = pendingMediaItem ?: return
        if (startPosition > 0L) {
            player.setMediaItem(item, startPosition)
        } else {
            player.setMediaItem(item)
        }
        player.prepare()
        player.play()
        awaitingPrepared = true
        stateMachine.onPrepareRequested()
        markStartPositionApplied()
    }

    override fun start(): Boolean {
        val player = mpvPlayer ?: return false
        if (!stateMachine.currentState.isInPlaybackState) return false
        player.play()
        stateMachine.onPlayRequested()
        return true
    }

    override fun pause(): Boolean {
        val player = mpvPlayer ?: return false
        if (!stateMachine.currentState.isInPlaybackState) return false
        if (!player.isPlaying) return false
        player.pause()
        stateMachine.onPauseRequested()
        return true
    }

    override fun stop(): Boolean {
        val player = mpvPlayer ?: return false
        if (stateMachine.currentState == PlayState.PAUSED) return false
        player.stop()
        stateMachine.onStopRequested()
        return true
    }

    override fun abortStart() {
        stateMachine.onStartAborted()
    }

    override fun reset() {
        awaitingPrepared = false
        pendingMediaItem = null
        mpvPlayer?.stop()
        mpvPlayer?.clearMediaItems()
        stateMachine.onReset()
    }

    override fun release() {
        awaitingPrepared = false
        pendingMediaItem = null
        mpvPlayer?.let { player ->
            player.removeListener(listener)
            player.release()
        }
        mpvPlayer = null
        stateMachine.onReset()
    }

    override fun keepRenderViewOnReset(): Boolean = true

    override fun resetTrackSelection() {
        val player = mpvPlayer ?: return
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .clearOverrides()
            .build()
    }

    override fun seekTo(time: Long) {
        if (stateMachine.currentState == PlayState.PAUSED) {
            stateMachine.onSeekWhilePaused()
        }
        mpvPlayer?.seekTo(time)
    }

    override val isPlaying: Boolean
        get() = mpvPlayer?.isPlaying ?: false

    override val currentPosition: Long
        get() = mpvPlayer?.currentPosition ?: 0L

    override val duration: Long
        get() = mpvPlayer?.duration?.takeIf { it != C.TIME_UNSET } ?: 0L

    override val bufferedPercentage: Int
        get() = mpvPlayer?.bufferedPercentage ?: 0

    override val tcpSpeed: Long
        get() = 0L

    override val speed: Float
        get() = mpvPlayer?.playbackParameters?.speed ?: pendingSpeed

    override fun setSpeed(speed: Float) {
        pendingSpeed = speed
        mpvPlayer?.let { player ->
            player.playbackParameters = PlaybackParameters(speed)
        }
    }

    fun setDecode(preferSoftware: Boolean) {
        val decode = if (preferSoftware) DECODE_SOFTWARE else DECODE_HARDWARE
        mpvPlayer?.setDecode(decode)
    }

    fun setOnCuesListener(listener: ExoPlayer.OnCuesListener?) {
        onCuesListener = listener
    }

    override fun setSurface(surface: Surface?) {
        mpvPlayer?.setVideoSurface(surface)
    }

    override fun setDisplay(holder: SurfaceHolder?) {
        mpvPlayer?.setVideoSurfaceHolder(holder)
    }

    override fun clearDisplay() {
        mpvPlayer?.clearVideoSurface()
    }

    override fun detachVideoSurface() {
        mpvPlayer?.clearVideoSurface()
    }

    override fun setVolume(leftVolume: Float, rightVolume: Float) {
        mpvPlayer?.volume = ((leftVolume + rightVolume) * 0.5f).coerceIn(0f, 1f)
    }

    override fun setLooping(isLooping: Boolean) {
        mpvPlayer?.repeatMode = if (isLooping) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
    }

    override fun setOptions() = Unit

    override fun getTrackInfo(): TrackInfo {
        val data = TrackInfo()
        val player = mpvPlayer ?: return data
        val tracks = player.currentTracks
        for ((groupIndex, group) in tracks.groups.withIndex()) {
            val type = group.type
            if (type != C.TRACK_TYPE_AUDIO && type != C.TRACK_TYPE_VIDEO && type != C.TRACK_TYPE_TEXT) {
                continue
            }
            for (trackIndex in 0 until group.length) {
                if (!group.isTrackSupported(trackIndex)) continue
                val fmt = group.getTrackFormat(trackIndex)
                val bean = TrackInfoBean().apply {
                    this.type = type
                    this.groupIndex = groupIndex
                    this.index = trackIndex
                    this.trackId = trackIndex
                    this.selected = group.isTrackSelected(trackIndex)
                    this.language = fmt.language ?: ""
                    this.name = buildTrackDisplayName(type, fmt, data)
                }
                when (type) {
                    C.TRACK_TYPE_AUDIO -> data.addAudio(bean)
                    C.TRACK_TYPE_VIDEO -> data.addVideo(bean)
                    C.TRACK_TYPE_TEXT -> data.addSubtitle(bean)
                }
            }
        }
        return data
    }

    override fun setTrack(track: TrackInfoBean?) {
        val bean = track ?: return
        val player = mpvPlayer ?: return
        val groups = player.currentTracks.groups
        val group = groups.getOrNull(bean.groupIndex) ?: return
        val override = TrackSelectionOverride(group.mediaTrackGroup, bean.index)
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .clearOverridesOfType(bean.type)
            .addOverride(override)
            .build()
    }

    private fun buildTrackDisplayName(type: Int, fmt: Format, data: TrackInfo): String {
        val localized = LanguageManager.localized(appContext)
        val prefix = when (type) {
            C.TRACK_TYPE_AUDIO -> localized.getString(R.string.player_menu_audio_track)
            C.TRACK_TYPE_VIDEO -> localized.getString(R.string.player_menu_video_track)
            else -> localized.getString(R.string.player_menu_subtitle)
        }
        val num = when (type) {
            C.TRACK_TYPE_AUDIO -> data.audio.size + 1
            C.TRACK_TYPE_VIDEO -> data.video.size + 1
            else -> data.subtitle.size + 1
        }
        val lang = fmt.language?.takeIf { it.isNotBlank() && it != "und" }
            ?.let { Locale.forLanguageTag(it).displayLanguage.takeIf { name -> name.isNotBlank() } ?: it }
        val detail = fmt.label?.takeIf { it.isNotBlank() } ?: fmt.codecs?.takeIf { it.isNotBlank() }
        return listOfNotNull("$prefix $num", lang, detail).joinToString(" · ")
    }

    private fun dispatchPlaybackState(state: Int) {
        if (awaitingPrepared) {
            if (state == Player.STATE_READY) {
                awaitingPrepared = false
                stateMachine.onPrepared()
                stateMachine.onRenderingStart()
                val target = playerEventListener ?: return
                target.onPrepared()
                target.onInfo(MEDIA_INFO_RENDERING_START, 0)
            }
            return
        }
        when (state) {
            Player.STATE_BUFFERING -> {
                stateMachine.onBufferingStart()
                playerEventListener?.onInfo(MEDIA_INFO_BUFFERING_START, bufferedPercentage)
            }

            Player.STATE_READY -> {
                stateMachine.onBufferingEnd(isPlaying)
                playerEventListener?.onInfo(MEDIA_INFO_BUFFERING_END, bufferedPercentage)
            }

            Player.STATE_ENDED -> {
                stateMachine.onCompletion()
                playerEventListener?.onCompletion()
            }
        }
    }

    private fun dispatchKernelSignal() {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            alignKernelPlayState()
        } else {
            mainHandler.post { alignKernelPlayState() }
        }
    }

    private fun alignKernelPlayState() {
        if (awaitingPrepared) return
        when (stateMachine.currentState) {
            PlayState.IDLE, PlayState.START_ABORT, PlayState.ERROR -> return
            else -> Unit
        }
        val player = mpvPlayer ?: return
        val kernelPlayback = when (player.playbackState) {
            Player.STATE_IDLE -> KernelPlayback.IDLE
            Player.STATE_BUFFERING -> KernelPlayback.BUFFERING
            Player.STATE_READY -> KernelPlayback.READY
            Player.STATE_ENDED -> KernelPlayback.ENDED
            else -> KernelPlayback.IDLE
        }
        val next = deriveKernelPlayState(
            kernelPlayback,
            player.playWhenReady,
            player.isPlaying,
            player.playbackSuppressionReason != Player.PLAYBACK_SUPPRESSION_REASON_NONE,
        ) ?: return
        if (stateMachine.alignWithKernel(next)) {
            playerEventListener?.onKernelPlayStateChanged()
        }
    }

    companion object {
        private const val DECODE_SOFTWARE = 0
        private const val DECODE_HARDWARE = 1

        @JvmStatic
        fun isAvailable(): Boolean = try {
            try {
                System.loadLibrary("c++_shared")
            } catch (_: Throwable) {
            }
            val ok = MpvPlayer.isAvailable()
            if (!ok) AppLog.i("MpvKernelPlayer: MpvPlayer.isAvailable() returned false")
            ok
        } catch (th: Throwable) {
            AppLog.i("MpvKernelPlayer: MpvPlayer.isAvailable() threw: ${th.message}")
            false
        }
    }
}
