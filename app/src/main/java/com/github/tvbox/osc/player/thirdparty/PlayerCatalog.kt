package com.github.tvbox.osc.player.thirdparty

import android.app.Activity
import android.content.Context

import com.github.tvbox.osc.R
import com.github.tvbox.osc.player.MpvKernelPlayer
import com.github.tvbox.osc.util.AppContextHolder
import com.github.tvbox.osc.util.LanguageManager

object PlayerCatalog {

    const val PLAY_TYPE_EXO = 2
    const val PLAY_TYPE_MPV = 3
    const val PLAY_TYPE_MX = 10
    const val PLAY_TYPE_REEX = 11
    const val PLAY_TYPE_KODI = 12
    const val PLAY_TYPE_NEARBY = 13
    const val PLAY_TYPE_VLC = 14

    private var playersExistInfo: HashMap<Int, Boolean>? = null

    @JvmStatic
    fun name(playType: Int): String {
        return when (playType) {
            PLAY_TYPE_MPV -> str(R.string.player_mpv)
            PLAY_TYPE_MX -> str(R.string.player_mx)
            PLAY_TYPE_REEX -> str(R.string.player_reex)
            PLAY_TYPE_KODI -> str(R.string.player_kodi)
            PLAY_TYPE_NEARBY -> str(R.string.player_nearby_tvbox)
            PLAY_TYPE_VLC -> str(R.string.player_vlc)
            else -> str(R.string.player_exo)
        }
    }

    @JvmStatic
    fun invalidateCache() {
        playersExistInfo = null
    }

    private fun existsMap(): HashMap<Int, Boolean> {
        val cached = playersExistInfo
        if (cached != null) return cached
        val playersExist = HashMap<Int, Boolean>()
        playersExist[PLAY_TYPE_EXO] = true
        playersExist[PLAY_TYPE_MPV] = MpvKernelPlayer.isAvailable()
        playersExist[PLAY_TYPE_MX] = MXPlayer.isAvailable()
        playersExist[PLAY_TYPE_REEX] = ReexPlayer.isAvailable()
        playersExist[PLAY_TYPE_KODI] = KodiPlayer.isAvailable()
        playersExist[PLAY_TYPE_NEARBY] = RemoteTVBox.avalible != null
        playersExist[PLAY_TYPE_VLC] = VlcPlayer.isAvailable()
        playersExistInfo = playersExist
        return playersExist
    }

    @JvmStatic
    fun exists(playType: Int): Boolean {
        val playersExistInfo = existsMap()
        if (playersExistInfo.containsKey(playType)) {
            return playersExistInfo.getValue(playType)
        } else {
            return false
        }
    }

    @JvmStatic
    fun all(): ArrayList<Int> {
        val playersExistInfo = existsMap()
        val existPlayers = ArrayList<Int>()
        for (playerType in playersExistInfo.keys) {
            if (playersExistInfo.getValue(playerType)) {
                existPlayers.add(playerType)
            }
        }
        return existPlayers
    }

    private fun str(resId: Int): String {
        val app: Context? = AppContextHolder.context()
        return if (app == null) "" else LanguageManager.localized(app).getString(resId)
    }
}

object ExternalPlayerLauncher {

    @JvmStatic
    fun launch(
        playerType: Int,
        activity: Activity,
        url: String,
        title: String,
        subtitle: String,
        headers: HashMap<String, String>?,
        progress: Long = 0L,
    ): Boolean {
        return when (playerType) {
            PlayerCatalog.PLAY_TYPE_MX -> MXPlayer.run(activity, url, title, subtitle, headers)
            PlayerCatalog.PLAY_TYPE_REEX -> ReexPlayer.run(activity, url, title, subtitle, headers)
            PlayerCatalog.PLAY_TYPE_KODI -> KodiPlayer.run(activity, url, title, subtitle, headers)
            PlayerCatalog.PLAY_TYPE_NEARBY -> RemoteTVBox.run(activity, url, title, subtitle, headers)
            PlayerCatalog.PLAY_TYPE_VLC -> VlcPlayer.run(activity, url, title, subtitle, progress)
            else -> false
        }
    }
}
