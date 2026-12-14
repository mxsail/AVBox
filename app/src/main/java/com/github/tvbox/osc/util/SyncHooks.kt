package com.github.tvbox.osc.util

object SyncHooks {
    @Volatile var onHistoryUpsert: ((sourceKey: String, vodId: String, updateTime: Long, dataJson: String?) -> Unit)? = null
    @Volatile var onHistoryDelete: ((sourceKey: String, vodId: String) -> Unit)? = null
    @Volatile var onHistoryClear: (() -> Unit)? = null

    @Volatile var onCollectUpsert: ((sourceKey: String, vodId: String, name: String?, pic: String?, updateTime: Long) -> Unit)? = null
    @Volatile var onCollectDelete: ((sourceKey: String, vodId: String) -> Unit)? = null
    @Volatile var onCollectClear: (() -> Unit)? = null

    @Volatile var onProgressUpsert: ((progressKey: String, positionMs: Long, durationMs: Long) -> Unit)? = null
    @Volatile var onProgressDelete: ((progressKey: String) -> Unit)? = null

    @Volatile var onContentConfigChanged: (() -> Unit)? = null
    @Volatile var onPlayerSettingsChanged: (() -> Unit)? = null
}
