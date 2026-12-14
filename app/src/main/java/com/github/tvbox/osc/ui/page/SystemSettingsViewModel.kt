package com.github.tvbox.osc.ui.page

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.github.tvbox.osc.api.TmdbPoster
import com.github.tvbox.osc.io.FileUtils
import com.github.tvbox.osc.net.HttpClients
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class SystemSettingsViewModel : ViewModel() {

    private val _cacheSizeText = MutableStateFlow("")
    val cacheSizeText: StateFlow<String> = _cacheSizeText.asStateFlow()

    val dohOptions: List<String>
        get() = HttpClients.dnsHttpsList

    init {
        refreshCacheSize()
    }

    private fun refreshCacheSize() {
        viewModelScope.launch {
            _cacheSizeText.value = withContext(Dispatchers.IO) {
                FileUtils.formatCacheSize(FileUtils.cacheSize())
            }
        }
    }

    fun clearCache(onCleared: () -> Unit) {
        viewModelScope.launch {
            _cacheSizeText.value = withContext(Dispatchers.IO) {
                FileUtils.clearCache()
                TmdbPoster.clearCachedPosters()
                FileUtils.formatCacheSize(FileUtils.cacheSize())
            }
            onCleared()
        }
    }
}
