package com.github.tvbox.osc.player

import com.github.tvbox.osc.player.host.EngineSurfaceRenderViewFactory
import com.github.tvbox.osc.player.host.EngineTextureRenderViewFactory
import com.github.tvbox.osc.player.host.PlayerRenderViewFactory
import com.github.tvbox.osc.player.thirdparty.PlayerCatalog
import com.github.tvbox.osc.util.AppLog
import com.github.tvbox.osc.util.KV
import com.github.tvbox.osc.util.KVKeys

import org.json.JSONObject

object KernelConfigApplier {

    @JvmStatic
    fun applyConfig(videoView: PlayerKernelView?, playerCfg: JSONObject) {
        var renderType = KV.get(KVKeys.PLAY_RENDER, 1)
        var exoDecode = KV.get(KVKeys.EXO_DECODE, "硬解码") // i18n: keep
        var scale = KV.get(KVKeys.PLAY_SCALE, 0)
        var playType = KV.get(KVKeys.PLAY_TYPE, PlayerCatalog.PLAY_TYPE_EXO)
        renderType = playerCfg.optInt("pr", renderType)
        scale = playerCfg.optInt("sc", scale)
        exoDecode = playerCfg.optString("exo", exoDecode)
        playType = playerCfg.optInt("pl", playType)
        val exoDecodeChanged = applyExoDecode(exoDecode)
        val renderViewFactory: PlayerRenderViewFactory = when (renderType) {
            1 -> EngineSurfaceRenderViewFactory.create()
            else -> EngineTextureRenderViewFactory.create()
        }
        if (videoView != null) {
            val playTypeChanged = videoView.setPlayType(playType)
            if (playTypeChanged && videoView.mediaPlayer != null) {
                videoView.requireKernelRebuild()
                AppLog.i("echo-play-type-changed: rebuild kernel on next start pl=$playType")
            }
            if (exoDecodeChanged && (videoView.mediaPlayer is ExoPlayer || videoView.mediaPlayer is MpvKernelPlayer)) {
                videoView.requireKernelRebuild()
                AppLog.i("echo-exo-decode-changed: rebuild kernel on next start")
            }
            videoView.setRenderViewFactory(renderViewFactory)
            videoView.setScreenScaleType(scale)
        }
    }

    private fun applyExoDecode(exoDecode: String): Boolean {
        val prefer = "软解码" == exoDecode // i18n: keep
        if (ExoPlayer.isPreferSoftwareDecode() == prefer) return false
        ExoPlayer.setPreferSoftwareDecode(prefer)
        return true
    }
}
