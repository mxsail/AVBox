package com.github.tvbox.osc.ui.page

import android.content.Context
import android.content.Intent
import android.os.Bundle
import com.github.tvbox.osc.local.LOCAL_SOURCE_KEY
import com.github.tvbox.osc.ui.DetailActivity
import com.github.tvbox.osc.ui.SearchActivity

fun Context.jumpToDetail(
    id: String?,
    sourceKey: String?,
    title: String?,
    picture: String?,
    collect: Boolean = false,
    directInline: Boolean = false,
) {
    val bundle = Bundle()
    bundle.putString("id", id.orEmpty())
    bundle.putString("sourceKey", sourceKey.orEmpty())
    bundle.putString("title", title)
    bundle.putString("picture", picture)
    bundle.putBoolean("collect", collect)
    bundle.putBoolean("directInline", directInline)
    startActivity(Intent(this, DetailActivity::class.java).putExtras(bundle))
}

fun Context.jumpToLocalDetail(
    videoUri: String,
    title: String,
    episodeNames: ArrayList<String>,
    episodeUris: ArrayList<String>,
    playIndex: Int,
    folderName: String = "",
    persistHistory: Boolean = true,
) {
    val bundle = Bundle()
    bundle.putString("id", videoUri)
    bundle.putString("sourceKey", LOCAL_SOURCE_KEY)
    bundle.putString("title", title)
    bundle.putString("picture", "")
    bundle.putBoolean("localMode", true)
    bundle.putBoolean("localPersistHistory", persistHistory)
    bundle.putString("localFolderName", folderName)
    bundle.putStringArrayList("localEpisodeNames", episodeNames)
    bundle.putStringArrayList("localEpisodeUris", episodeUris)
    bundle.putInt("localPlayIndex", playIndex)
    bundle.putBoolean("directFullScreen", true)
    startActivity(Intent(this, DetailActivity::class.java).putExtras(bundle))
}

fun Context.jumpToSearch(title: String) {
    val bundle = Bundle()
    bundle.putString("title", title)
    startActivity(Intent(this, SearchActivity::class.java).putExtras(bundle))
}
