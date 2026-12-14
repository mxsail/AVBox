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
import com.tvbox.sync.SyncEngine
import com.tvbox.sync.SyncProtocol
import com.tvbox.sync.SyncTrigger
import com.tvbox.sync.model.SyncSnapshot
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
        val url = cfg.url.trim()
        if (!url.startsWith("http://") && !url.startsWith("https://")) {
            _state.update { it.copy(statusMessage = "WebDAV 地址无效，须以 http:// 或 https:// 开头") }
            return
        }
        val spaceId = cfg.spaceId.trim().ifEmpty { SyncProtocol.DEFAULT_SPACE_ID }
        if (!SyncProtocol.validateSpaceId(spaceId)) {
            _state.update { it.copy(statusMessage = "空间标识仅支持 1-32 位字母、数字、下划线或短横线") }
            return
        }
        _state.update { it.copy(isTesting = true, statusMessage = "正在连接 WebDAV...") }
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    val storage = SyncTrigger.get().createStorage(
                        rawUrl = url,
                        dir = cfg.dir,
                        spaceId = spaceId,
                        user = cfg.user.trim(),
                        pass = cfg.pass.trim(),
                    )
                    if (!storage.probe()) {
                        val detail = storage.lastError.ifBlank { "目录创建或读写探测失败" }
                        error(detail)
                    }
                    "连接成功"
                }
            }
            _state.update {
                it.copy(
                    isTesting = false,
                    statusMessage = res.fold(
                        onSuccess = { msg -> msg },
                        onFailure = { err -> "连接失败: ${err.message}" },
                    ),
                )
            }
        }
    }

    fun syncNow() {
        val cfg = _state.value.webDavConfig
        if (cfg.url.isBlank()) {
            _state.update { it.copy(statusMessage = "请先配置并保存 WebDAV 服务器地址") }
            return
        }
        _state.update { it.copy(isSyncing = true, statusMessage = "正在双向同步云端数据...") }
        SyncTrigger.get().performSync(
            SyncEngine.SyncMode.BIDIRECTIONAL,
            object : SyncEngine.SyncCallback {
                override fun onApplied(snapshot: SyncSnapshot) {
                    val lastSync = BackupManager.lastSyncTimeText()
                    viewModelScope.launch {
                        _state.update {
                            it.copy(
                                isSyncing = false,
                                lastSyncText = lastSync,
                                statusMessage = "同步成功（版本 r${snapshot.revision}）",
                            )
                        }
                    }
                }

                override fun onError(message: String, error: Throwable?) {
                    viewModelScope.launch {
                        _state.update {
                            it.copy(
                                isSyncing = false,
                                statusMessage = "同步失败: $message",
                            )
                        }
                    }
                }
            },
        )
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
