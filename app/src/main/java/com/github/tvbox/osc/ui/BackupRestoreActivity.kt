package com.github.tvbox.osc.ui

import android.content.Context
import android.content.Intent
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.github.tvbox.osc.R
import com.github.tvbox.osc.data.BackupManager
import com.github.tvbox.osc.data.BackupSnapshot
import com.github.tvbox.osc.data.WebDavConfig
import com.github.tvbox.osc.ui.base.BaseActivity
import com.github.tvbox.osc.ui.components.SheetHostScaffold
import com.github.tvbox.osc.ui.page.BackupRestoreScreen
import com.github.tvbox.osc.ui.theme.AVBoxTheme
import com.github.tvbox.osc.ui.theme.enableTransparentEdgeToEdge
import com.github.tvbox.osc.util.restartApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class BackupRestoreUiState(
    val cloudBackupEnabled: Boolean = false,
    val webDavConfig: WebDavConfig = WebDavConfig(),
    val lastSyncText: String = "",
    val statusMessage: String = "",
    val isTesting: Boolean = false,
    val isSyncing: Boolean = false,
    val localBackups: List<BackupSnapshot> = emptyList(),
    val remoteBackups: List<BackupSnapshot> = emptyList(),
)

class BackupRestoreViewModel : ViewModel() {

    private val _state = MutableStateFlow(BackupRestoreUiState())
    val state: StateFlow<BackupRestoreUiState> = _state.asStateFlow()

    fun loadInitial(context: Context) {
        val appCtx = context.applicationContext
        viewModelScope.launch {
            val enabled = withContext(Dispatchers.IO) { BackupManager.isCloudBackupEnabled() }
            val cfg = withContext(Dispatchers.IO) { BackupManager.loadWebDavConfig() }
            val lastSync = withContext(Dispatchers.IO) { BackupManager.lastSyncTimeText() }
            val local = withContext(Dispatchers.IO) { BackupManager.listLocalBackups(appCtx) }
            _state.update {
                it.copy(
                    cloudBackupEnabled = enabled,
                    webDavConfig = cfg,
                    lastSyncText = lastSync,
                    localBackups = local,
                )
            }
        }
    }

    fun setCloudBackupEnabled(enabled: Boolean) {
        _state.update { it.copy(cloudBackupEnabled = enabled) }
        BackupManager.setCloudBackupEnabled(enabled)
    }

    fun updateWebDavConfig(cfg: WebDavConfig) {
        _state.update { it.copy(webDavConfig = cfg) }
        BackupManager.saveWebDavConfig(cfg)
    }

    fun testConnection() {
        val cfg = _state.value.webDavConfig
        BackupManager.saveWebDavConfig(cfg)
        _state.update { it.copy(isTesting = true, statusMessage = "正在连接 WebDAV...") }
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) { BackupManager.testWebDav(cfg) }
            val remote = if (res.isSuccess) {
                withContext(Dispatchers.IO) { BackupManager.listWebDavBackups(cfg).getOrDefault(emptyList()) }
            } else {
                _state.value.remoteBackups
            }
            _state.update {
                it.copy(
                    isTesting = false,
                    statusMessage = res.fold(
                        onSuccess = { msg -> msg },
                        onFailure = { err -> "连接失败: ${err.message}" },
                    ),
                    remoteBackups = remote,
                )
            }
        }
    }

    fun uploadToWebDav(context: Context) {
        val appCtx = context.applicationContext
        val cfg = _state.value.webDavConfig
        _state.update { it.copy(isSyncing = true, statusMessage = "正在打包并上传备份...") }
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) { BackupManager.uploadBackupToWebDav(appCtx, cfg) }
            val remote = if (res.isSuccess) {
                withContext(Dispatchers.IO) { BackupManager.listWebDavBackups(cfg).getOrDefault(emptyList()) }
            } else {
                _state.value.remoteBackups
            }
            val lastSync = withContext(Dispatchers.IO) { BackupManager.lastSyncTimeText() }
            _state.update {
                it.copy(
                    isSyncing = false,
                    lastSyncText = lastSync,
                    remoteBackups = remote,
                    statusMessage = res.fold(
                        onSuccess = { name -> "云端备份成功: $name" },
                        onFailure = { err -> "上传失败: ${err.message}" },
                    ),
                )
            }
        }
    }

    fun refreshWebDavList() {
        val cfg = _state.value.webDavConfig
        BackupManager.saveWebDavConfig(cfg)
        _state.update { it.copy(isSyncing = true, statusMessage = "正在获取云端备份列表...") }
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) { BackupManager.listWebDavBackups(cfg) }
            _state.update {
                it.copy(
                    isSyncing = false,
                    remoteBackups = res.getOrDefault(_state.value.remoteBackups),
                    statusMessage = res.fold(
                        onSuccess = { list -> "已获取 ${list.size} 个云端备份" },
                        onFailure = { err -> "获取列表失败: ${err.message}" },
                    ),
                )
            }
        }
    }

    fun restoreRemote(context: Context, snapshot: BackupSnapshot) {
        val appCtx = context.applicationContext
        val cfg = _state.value.webDavConfig
        _state.update { it.copy(isSyncing = true, statusMessage = "正在下载并恢复 ${snapshot.id}...") }
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) { BackupManager.restoreFromWebDav(appCtx, cfg, snapshot.id) }
            if (res.isSuccess) {
                _state.update { it.copy(isSyncing = false, statusMessage = "恢复成功，即将重启应用...") }
                restartApp(appCtx)
            } else {
                _state.update {
                    it.copy(
                        isSyncing = false,
                        statusMessage = "恢复失败: ${res.exceptionOrNull()?.message}",
                    )
                }
            }
        }
    }

    fun deleteRemote(snapshot: BackupSnapshot) {
        val cfg = _state.value.webDavConfig
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) { BackupManager.deleteWebDavBackup(cfg, snapshot.id) }
            val remote = if (res.isSuccess) {
                withContext(Dispatchers.IO) { BackupManager.listWebDavBackups(cfg).getOrDefault(emptyList()) }
            } else {
                _state.value.remoteBackups
            }
            _state.update {
                it.copy(
                    remoteBackups = remote,
                    statusMessage = res.fold(
                        onSuccess = { "已删除云端备份 ${snapshot.id}" },
                        onFailure = { err -> "删除失败: ${err.message}" },
                    ),
                )
            }
        }
    }

    fun createLocalBackup(context: Context) {
        val appCtx = context.applicationContext
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) { BackupManager.createLocalBackup(appCtx) }
            val local = withContext(Dispatchers.IO) { BackupManager.listLocalBackups(appCtx) }
            _state.update {
                it.copy(
                    localBackups = local,
                    statusMessage = res.fold(
                        onSuccess = { snap -> "本地备份已创建: ${snap.displayTime}" },
                        onFailure = { err -> "本地备份失败: ${err.message}" },
                    ),
                )
            }
        }
    }

    fun restoreLocal(context: Context, snapshot: BackupSnapshot) {
        val appCtx = context.applicationContext
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) { BackupManager.restoreLocalBackup(appCtx, snapshot.id) }
            if (res.isSuccess) {
                _state.update { it.copy(statusMessage = "恢复成功，即将重启应用...") }
                restartApp(appCtx)
            } else {
                _state.update { it.copy(statusMessage = "恢复失败: ${res.exceptionOrNull()?.message}") }
            }
        }
    }

    fun deleteLocal(context: Context, snapshot: BackupSnapshot) {
        val appCtx = context.applicationContext
        viewModelScope.launch {
            withContext(Dispatchers.IO) { BackupManager.deleteLocalBackup(snapshot.path) }
            val local = withContext(Dispatchers.IO) { BackupManager.listLocalBackups(appCtx) }
            _state.update { it.copy(localBackups = local, statusMessage = "已删除本地快照") }
        }
    }
}

class BackupRestoreActivity : BaseActivity() {

    companion object {
        fun start(context: Context) {
            context.startActivity(Intent(context, BackupRestoreActivity::class.java))
        }
    }

    override fun shouldRefreshAutoSize(): Boolean = true

    override fun hideSysBar() {
    }

    override fun init() {
        enableTransparentEdgeToEdge()
        findViewById<ComposeView>(R.id.compose_view).setContent {
            AVBoxTheme {
                SheetHostScaffold {
                    BackupRestoreScreen(onNavigateBack = { finish() })
                }
            }
        }
    }
}
