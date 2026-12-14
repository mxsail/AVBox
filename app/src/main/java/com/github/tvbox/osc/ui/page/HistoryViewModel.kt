package com.github.tvbox.osc.ui.page

import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.github.tvbox.osc.R
import com.github.tvbox.osc.api.AppBootstrap
import com.github.tvbox.osc.api.ApiConfig
import com.github.tvbox.osc.api.TmdbPoster
import com.github.tvbox.osc.bean.TmdbPosterCache
import com.github.tvbox.osc.bean.VodInfo
import com.github.tvbox.osc.local.LOCAL_SOURCE_KEY
import com.github.tvbox.osc.local.LocalVideoRepository
import com.github.tvbox.osc.util.AppContextHolder
import com.github.tvbox.osc.util.LanguageManager
import com.github.tvbox.osc.event.UiChange
import com.github.tvbox.osc.event.UiEvents
import com.github.tvbox.osc.data.AppGraph
import com.github.tvbox.osc.data.EpisodeTotals
import com.github.tvbox.osc.data.HistoryRepository
import com.github.tvbox.osc.data.PlaybackProgress
import com.github.tvbox.osc.data.WatchProgressStore
import com.github.tvbox.osc.ui.settings.UiSettingsState
import com.github.tvbox.osc.util.KVKeys
import com.github.tvbox.osc.util.HistoryHelper
import com.github.tvbox.osc.util.KV
import com.github.tvbox.osc.util.SearchSettingsState
import com.github.tvbox.osc.util.TrackMemory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.launch

class HistoryViewModel(
    private val history: HistoryRepository = AppGraph.historyRepository,
) : ViewModel(), TmdbPosterCache {

    override fun tmdbCachedPoster(name: String?, year: Int, altName: String?): String? =
        TmdbPoster.cachedPoster(name, year, altName)

    private val _loading = MutableStateFlow(true)
    val loading = _loading.asStateFlow()
    private val _items = MutableStateFlow<List<VodInfo>>(emptyList())
    val items = _items.asStateFlow()
    private val _episodeTotals = MutableStateFlow<Map<String, Int>>(emptyMap())
    val episodeTotals = _episodeTotals.asStateFlow()
    private val _playedPercents = MutableStateFlow<Map<String, Int>>(emptyMap())
    val playedPercents = _playedPercents.asStateFlow()

    private val _incognito = MutableStateFlow(HistoryHelper.isIncognito())
    val incognito = _incognito.asStateFlow()

    init {
        observeUiEvents()
        viewModelScope.launch(Dispatchers.IO) {
            combine(
                AppBootstrap.subscriptionCid.flatMapLatest { cid ->
                    snapshotFlow { HistoryHelper.getHisNum(SearchSettingsState.config.historyNumIndex) }
                        .distinctUntilChanged()
                        .flatMapLatest { limit -> history.observeVodRecords(cid, limit) }
                },
                snapshotFlow { UiSettingsState.config.incognito }.distinctUntilChanged(),
            ) { list, hidden -> list to hidden }
                .collect { (list, hidden) ->
                    _incognito.value = hidden
                    _items.value = if (hidden) emptyList() else list
                    _episodeTotals.value = if (hidden) emptyMap() else EpisodeTotals.snapshot()
                    resolveSourceNames()
                    _loading.value = false
                }
        }
        viewModelScope.launch {
            PlaybackProgress.percents.collect { map ->
                _playedPercents.value = if (HistoryHelper.isIncognito()) emptyMap() else map
            }
        }
        viewModelScope.launch {
            AppBootstrap.state.collect { boot ->
                if (boot is AppBootstrap.Boot.Ready) {
                    _episodeTotals.value = EpisodeTotals.snapshot()
                    resolveSourceNames()
                }
            }
        }
    }

    private val _scrollSignal = MutableStateFlow(0)
    val scrollSignal = _scrollSignal.asStateFlow()

    private val _placementAnim = MutableStateFlow(false)
    val placementAnim = _placementAnim.asStateFlow()

    private fun observeUiEvents() {
        viewModelScope.launch {
            UiEvents.changes.collect { change ->
                if (change !is UiChange.HistoryChanged) return@collect
                _placementAnim.value = false
                _scrollSignal.value++
                viewModelScope.launch(Dispatchers.IO) {
                    history.sweepDuplicates()
                }
            }
        }
    }

    private var resolveJob: Job? = null

    fun resolveSourceNames() {
        resolveJob?.cancel()
        resolveJob = viewModelScope.launch(Dispatchers.IO) {
            val list = _items.value
            if (list.isEmpty()) return@launch
            val bootReady = AppBootstrap.state.value is AppBootstrap.Boot.Ready
            val cache = KV.get(KVKeys.SOURCE_NAME_CACHE, HashMap<String, String>())
            val localLabel = AppContextHolder.context()?.let {
                LanguageManager.localized(it).getString(R.string.local_video_title)
            }.orEmpty()
            val result = resolveSourceItems(
                list = list,
                bootReady = bootReady,
                localLabel = localLabel,
                sourceLookup = { key -> ApiConfig.get().getSource(key)?.name },
                cache = cache,
            )
            if (result.cacheChanged) KV.put(KVKeys.SOURCE_NAME_CACHE, cache)
            if (result.listChanged) _items.value = result.items
        }
    }

    suspend fun isLocalVideoReadable(uri: String?): Boolean {
        val ctx = AppContextHolder.context() ?: return false
        return LocalVideoRepository.isUriReadable(ctx, uri)
    }

    private val _editMode = MutableStateFlow(false)
    val editMode: StateFlow<Boolean> = _editMode.asStateFlow()
    private val _selected = MutableStateFlow<Set<String>>(emptySet())
    val selected: StateFlow<Set<String>> = _selected.asStateFlow()

    fun enterEdit() {
        _editMode.value = true
    }

    fun enterEditWithSelection(key: String) {
        _editMode.value = true
        _selected.value = _selected.value + key
    }

    fun exitEdit() {
        _editMode.value = false
        _selected.value = emptySet()
    }

    fun toggleSelected(key: String) {
        _selected.value = if (key in _selected.value) _selected.value - key else _selected.value + key
    }

    fun selectAll(keys: Set<String>) {
        _selected.value = keys
    }

    fun clearSelection() {
        _selected.value = emptySet()
    }

    fun pruneSelection(keys: Set<String>) {
        val pruned = _selected.value.intersect(keys)
        if (pruned.size != _selected.value.size) _selected.value = pruned
        if (keys.isEmpty()) _editMode.value = false
    }

    fun deleteSelected(list: List<VodInfo>) {
        if (list.isEmpty()) return
        _placementAnim.value = true
        viewModelScope.launch(Dispatchers.IO) {
            list.forEach { item ->
                history.deleteVodRecord(item.sourceKey, item)
                WatchProgressStore.clearOwner(WatchProgressStore.ownerOf(item))
                TrackMemory.delete(TrackMemory.contentKey(item.sourceKey, item.id))
            }
        }
    }

    fun deleteAll() {
        _placementAnim.value = false
        viewModelScope.launch(Dispatchers.IO) {
            history.deleteVodRecordAll()
            WatchProgressStore.clearAll()
            TrackMemory.deleteAll()
        }
    }

    internal data class ResolveSourceResult(
        val items: List<VodInfo>,
        val listChanged: Boolean,
        val cacheChanged: Boolean,
    )

    companion object {
        fun key(item: VodInfo): String = item.sourceKey + "|" + item.id

        internal fun resolveSourceItems(
            list: List<VodInfo>,
            bootReady: Boolean,
            localLabel: String,
            sourceLookup: (String) -> String?,
            cache: MutableMap<String, String>,
        ): ResolveSourceResult {
            var cacheChanged = false
            var listChanged = false
            val resolvedItems = list.map { info ->
                val key = info.sourceKey
                if (key == LOCAL_SOURCE_KEY) {
                    val resolved = localLabel.ifBlank { info.sourceName }
                    if (info.sourceName == resolved && !info.sourceUnavailable) {
                        info
                    } else {
                        listChanged = true
                        info.copy(sourceName = resolved, sourceUnavailable = false)
                    }
                } else if (!bootReady) {
                    info
                } else {
                    val beanName = if (key.isNullOrEmpty()) null else sourceLookup(key)
                    val resolved = if (key.isNullOrEmpty()) {
                        ""
                    } else if (!beanName.isNullOrEmpty()) {
                        if (cache[key] != beanName) {
                            cache[key] = beanName
                            cacheChanged = true
                        }
                        beanName
                    } else {
                        cache[key] ?: key
                    }
                    val unavailable = !key.isNullOrEmpty() && beanName == null
                    if (info.sourceName == resolved && info.sourceUnavailable == unavailable) {
                        info
                    } else {
                        listChanged = true
                        info.copy(sourceName = resolved, sourceUnavailable = unavailable)
                    }
                }
            }
            return ResolveSourceResult(resolvedItems, listChanged, cacheChanged)
        }
    }
}
