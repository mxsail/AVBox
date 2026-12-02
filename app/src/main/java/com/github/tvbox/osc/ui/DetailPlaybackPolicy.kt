package com.github.tvbox.osc.ui

internal enum class DetailPlaybackEntry {
    PlayCapsule,
    Episode,
    Line,
    Cast,
    ExitFullscreen,
    SwitchRollback,
    MusicReturn,
}

internal data class DetailPlaybackPlan(
    val startPlayback: Boolean,
    val enterFullScreen: Boolean,
    val stopPlayback: Boolean,
    val enterInline: Boolean = false,
)

internal object DetailPlaybackPolicy {

    fun plan(
        entry: DetailPlaybackEntry,
        resumable: Boolean = false,
        inlineMode: Boolean = false,
    ): DetailPlaybackPlan = when (entry) {
        DetailPlaybackEntry.PlayCapsule,
        DetailPlaybackEntry.Episode -> DetailPlaybackPlan(
            startPlayback = true,
            enterFullScreen = !inlineMode,
            stopPlayback = false,
            enterInline = inlineMode,
        )

        DetailPlaybackEntry.SwitchRollback,
        DetailPlaybackEntry.MusicReturn -> DetailPlaybackPlan(startPlayback = resumable, enterFullScreen = false, stopPlayback = false)

        DetailPlaybackEntry.Line,
        DetailPlaybackEntry.Cast -> DetailPlaybackPlan(startPlayback = false, enterFullScreen = false, stopPlayback = false)

        DetailPlaybackEntry.ExitFullscreen -> DetailPlaybackPlan(
            startPlayback = false,
            enterFullScreen = false,
            stopPlayback = !inlineMode,
            enterInline = inlineMode,
        )
    }
}
