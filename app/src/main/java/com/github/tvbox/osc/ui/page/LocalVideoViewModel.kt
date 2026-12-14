package com.github.tvbox.osc.ui.page

import android.content.IntentSender
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.github.tvbox.osc.R
import com.github.tvbox.osc.local.DeleteVideoResult
import com.github.tvbox.osc.local.LocalMediaAccess
import com.github.tvbox.osc.local.LocalVideoFolder
import com.github.tvbox.osc.local.LocalVideoItem
import com.github.tvbox.osc.local.LocalVideoPermission
import com.github.tvbox.osc.local.LocalVideoRepository
import com.github.tvbox.osc.local.LocalVideoSort
import com.github.tvbox.osc.local.LocalVideoSortField
import com.github.tvbox.osc.local.LocalVideoSortOrder
import com.github.tvbox.osc.local.LocalVideoSorter
import com.github.tvbox.osc.util.AppContextHolder
import com.github.tvbox.osc.util.LanguageManager
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class LocalVideoViewModel : ViewModel() {

    private val _access = MutableStateFlow(LocalMediaAccess.DENIED)
    val access: StateFlow<LocalMediaAccess> = _access.asStateFlow()

    private val _loading = MutableStateFlow(false)
    val loading: StateFlow<Boolean> = _loading.asStateFlow()

    private val _refreshing = MutableStateFlow(false)
    val refreshing: StateFlow<Boolean> = _refreshing.asStateFlow()

    private val _allVideos = MutableStateFlow<List<LocalVideoItem>>(emptyList())

    private val _sort = MutableStateFlow(
        LocalVideoSort(LocalVideoSortField.NAME, LocalVideoSortOrder.ASC),
    )

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _selectedBucketId = MutableStateFlow<Long?>(null)
    val selectedBucketId: StateFlow<Long?> = _selectedBucketId.asStateFlow()

    private val _editMode = MutableStateFlow(false)
    val editMode: StateFlow<Boolean> = _editMode.asStateFlow()

    private val _selectedIds = MutableStateFlow<Set<Long>>(emptySet())
    val selectedIds: StateFlow<Set<Long>> = _selectedIds.asStateFlow()

    private val _pendingDeleteTargets = MutableStateFlow<List<LocalVideoItem>>(emptyList())
    val pendingDeleteTargets: StateFlow<List<LocalVideoItem>> = _pendingDeleteTargets.asStateFlow()

    private val _deleteIntentSender = MutableSharedFlow<IntentSender>(extraBufferCapacity = 4)
    val deleteIntentSender: SharedFlow<IntentSender> = _deleteIntentSender.asSharedFlow()

    private val _writePermissionNeeded = MutableSharedFlow<Unit>(extraBufferCapacity = 2)
    val writePermissionNeeded: SharedFlow<Unit> = _writePermissionNeeded.asSharedFlow()

    private val _toastRes = MutableSharedFlow<Int>(extraBufferCapacity = 4)
    val toastRes: SharedFlow<Int> = _toastRes.asSharedFlow()

    val folders: StateFlow<List<LocalVideoFolder>> = combine(
        _allVideos,
        _sort,
    ) { videos, sortSpec ->
        val fallback = AppContextHolder.context()?.let {
            LanguageManager.localized(it).getString(R.string.local_video_internal_storage)
        }.orEmpty()
        LocalVideoSorter.groupAndSortFolders(videos, sortSpec, fallback)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val visibleVideos: StateFlow<List<LocalVideoItem>> = combine(
        _allVideos,
        _sort,
        _searchQuery,
        _selectedBucketId,
    ) { videos, sortSpec, query, bucketId ->
        val scoped = if (query.isNotBlank()) {
            LocalVideoSorter.filterVideos(videos, query)
        } else if (bucketId != null) {
            videos.filter { it.bucketId == bucketId }
        } else {
            emptyList()
        }
        LocalVideoSorter.sortVideos(scoped, sortSpec)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private var activeDeleteItems: List<LocalVideoItem> = emptyList()

    fun refreshAccessAndScan() {
        val ctx = AppContextHolder.context() ?: return
        val currentAccess = LocalVideoPermission.checkAccess(ctx)
        _access.value = currentAccess
        if (currentAccess == LocalMediaAccess.DENIED) {
            _allVideos.value = emptyList()
            _loading.value = false
            exitEdit()
            return
        }
        viewModelScope.launch {
            _loading.value = true
            val scanned = LocalVideoRepository.scanVideos(ctx)
            _allVideos.value = scanned
            val currentBucket = _selectedBucketId.value
            if (currentBucket != null && scanned.none { it.bucketId == currentBucket }) {
                _selectedBucketId.value = null
            }
            _loading.value = false
        }
    }

    fun pullRefresh() {
        val ctx = AppContextHolder.context() ?: return
        val currentAccess = LocalVideoPermission.checkAccess(ctx)
        _access.value = currentAccess
        if (currentAccess == LocalMediaAccess.DENIED) {
            _allVideos.value = emptyList()
            _refreshing.value = false
            exitEdit()
            return
        }
        viewModelScope.launch {
            _refreshing.value = true
            val scanned = LocalVideoRepository.scanVideos(ctx)
            _allVideos.value = scanned
            val currentBucket = _selectedBucketId.value
            if (currentBucket != null && scanned.none { it.bucketId == currentBucket }) {
                _selectedBucketId.value = null
            }
            _refreshing.value = false
        }
    }

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun openFolder(bucketId: Long) {
        exitEdit()
        _selectedBucketId.value = bucketId
    }

    fun closeFolder() {
        exitEdit()
        _selectedBucketId.value = null
    }

    fun enterEdit() {
        _editMode.value = true
    }

    fun enterEditWithSelection(id: Long) {
        _editMode.value = true
        _selectedIds.value = _selectedIds.value + id
    }

    fun exitEdit() {
        _editMode.value = false
        _selectedIds.value = emptySet()
    }

    fun toggleSelected(id: Long) {
        _selectedIds.value = if (id in _selectedIds.value) _selectedIds.value - id else _selectedIds.value + id
    }

    fun selectAll(ids: Set<Long>) {
        _selectedIds.value = ids
    }

    fun clearSelection() {
        _selectedIds.value = emptySet()
    }

    fun pruneSelection(visibleIds: Set<Long>) {
        val pruned = _selectedIds.value.intersect(visibleIds)
        if (pruned.size != _selectedIds.value.size) _selectedIds.value = pruned
        if (visibleIds.isEmpty()) _editMode.value = false
    }

    suspend fun loadThumbnail(videoId: Long): Bitmap? {
        val ctx = AppContextHolder.context() ?: return null
        return LocalVideoRepository.loadThumbnail(ctx, videoId)
    }

    fun requestDeleteSelected() {
        val ids = _selectedIds.value
        if (ids.isEmpty()) return
        val targets = visibleVideos.value.filter { it.id in ids }
        if (targets.isEmpty()) return
        _pendingDeleteTargets.value = targets
    }

    fun cancelDelete() {
        _pendingDeleteTargets.value = emptyList()
    }

    fun confirmDelete() {
        val items = _pendingDeleteTargets.value
        if (items.isEmpty()) return
        _pendingDeleteTargets.value = emptyList()
        val ctx = AppContextHolder.context() ?: return
        activeDeleteItems = items
        viewModelScope.launch {
            val uris = items.map { Uri.parse(it.contentUri) }
            when (val result = LocalVideoRepository.deleteVideos(ctx, uris)) {
                is DeleteVideoResult.Deleted -> {
                    items.forEach { LocalVideoRepository.evictThumbnail(it.id) }
                    activeDeleteItems = emptyList()
                    exitEdit()
                    _toastRes.tryEmit(R.string.local_video_delete_success)
                    refreshAccessAndScan()
                }
                is DeleteVideoResult.NeedsUserConfirmation -> {
                    _deleteIntentSender.tryEmit(result.intentSender)
                }
                is DeleteVideoResult.NeedsWritePermission -> {
                    _writePermissionNeeded.tryEmit(Unit)
                }
                is DeleteVideoResult.Failed -> {
                    activeDeleteItems = emptyList()
                    _toastRes.tryEmit(R.string.local_video_delete_failed)
                }
            }
        }
    }

    fun onSystemDeleteResult(success: Boolean) {
        val items = activeDeleteItems
        activeDeleteItems = emptyList()
        if (success) {
            items.forEach { LocalVideoRepository.evictThumbnail(it.id) }
            exitEdit()
            _toastRes.tryEmit(R.string.local_video_delete_success)
            refreshAccessAndScan()
        } else {
            _toastRes.tryEmit(R.string.local_video_delete_failed)
        }
    }

    fun onWritePermissionResult(granted: Boolean) {
        val items = activeDeleteItems
        if (items.isEmpty()) return
        if (!granted) {
            activeDeleteItems = emptyList()
            _toastRes.tryEmit(R.string.local_video_delete_failed)
            return
        }
        _pendingDeleteTargets.value = items
        confirmDelete()
    }
}
