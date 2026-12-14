@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.github.tvbox.osc.ui.page

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.github.tvbox.osc.R
import com.github.tvbox.osc.data.BackupSnapshot
import com.github.tvbox.osc.ui.BackupRestoreUiState
import com.github.tvbox.osc.ui.BackupRestoreViewModel
import com.github.tvbox.osc.ui.components.AVBoxAlertDialog
import com.github.tvbox.osc.ui.components.AppTopBarScaffold
import com.github.tvbox.osc.ui.components.LocalSheetDismissThen
import com.github.tvbox.osc.ui.components.SettingsCard
import com.github.tvbox.osc.ui.components.SettingsCardPosition
import com.github.tvbox.osc.ui.components.SettingsGroup
import com.github.tvbox.osc.ui.components.SettingsSwitch
import com.github.tvbox.osc.ui.components.TopBarActionBox

@Composable
fun BackupRestoreScreen(
    onNavigateBack: () -> Unit,
    vm: BackupRestoreViewModel = viewModel(),
) {
    val context = LocalContext.current
    val uiState by vm.state.collectAsState()
    var showWebDavConfig by remember { mutableStateOf(false) }
    var confirmRestore by remember { mutableStateOf<BackupSnapshot?>(null) }
    var confirmDelete by remember { mutableStateOf<BackupSnapshot?>(null) }

    LaunchedEffect(Unit) {
        vm.loadInitial(context)
    }

    BackHandler(enabled = showWebDavConfig) {
        showWebDavConfig = false
    }

    AnimatedContent(
        targetState = showWebDavConfig,
        transitionSpec = {
            if (targetState) {
                (slideInHorizontally { it / 3 } + fadeIn()) togetherWith (slideOutHorizontally { -it / 4 } + fadeOut())
            } else {
                (slideInHorizontally { -it / 3 } + fadeIn()) togetherWith (slideOutHorizontally { it / 4 } + fadeOut())
            }
        },
        label = "backup_restore_nav",
    ) { inConfigPage ->
        if (inConfigPage) {
            WebDavConfigScreen(
                uiState = uiState,
                onBack = { showWebDavConfig = false },
                onConfigChange = vm::updateWebDavConfig,
                onTestConnection = vm::testConnection,
            )
        } else {
            BackupRestoreMainContent(
                uiState = uiState,
                onNavigateBack = onNavigateBack,
                onOpenWebDavConfig = { showWebDavConfig = true },
                onToggleCloudBackup = { enabled ->
                    vm.setCloudBackupEnabled(enabled)
                    if (enabled && uiState.webDavConfig.url.isBlank()) {
                        showWebDavConfig = true
                    }
                },
                onSyncNow = vm::syncNow,
                onCreateLocalBackup = { vm.createLocalBackup(context) },
                onRequestRestore = { confirmRestore = it },
                onRequestDelete = { confirmDelete = it },
            )
        }
    }

    confirmRestore?.let { target ->
        val dismissThen = LocalSheetDismissThen.current
        AVBoxAlertDialog(
            onDismissRequest = { confirmRestore = null },
            title = { Text("确认恢复备份") },
            text = { Text("将使用「${target.displayTime}」覆盖当前配置与观看记录，恢复完成后应用将自动重启。") },
            dismissButton = {
                TextButton(onClick = { confirmRestore = null }) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmRestore = null
                    dismissThen {
                        vm.restoreLocal(context, target)
                    }
                }) {
                    Text(stringResource(R.string.common_confirm))
                }
            },
        )
    }

    confirmDelete?.let { target ->
        val dismissThen = LocalSheetDismissThen.current
        AVBoxAlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text("删除备份") },
            text = { Text("确定删除备份「${target.displayTime}」吗？") },
            dismissButton = {
                TextButton(onClick = { confirmDelete = null }) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = null
                    dismissThen {
                        vm.deleteLocal(context, target)
                    }
                }) {
                    Text(stringResource(R.string.common_confirm))
                }
            },
        )
    }
}

@Composable
private fun BackupRestoreMainContent(
    uiState: BackupRestoreUiState,
    onNavigateBack: () -> Unit,
    onOpenWebDavConfig: () -> Unit,
    onToggleCloudBackup: (Boolean) -> Unit,
    onSyncNow: () -> Unit,
    onCreateLocalBackup: () -> Unit,
    onRequestRestore: (BackupSnapshot) -> Unit,
    onRequestDelete: (BackupSnapshot) -> Unit,
) {
    val cloudActionEnabled = uiState.cloudBackupEnabled && !uiState.isTesting && !uiState.isSyncing

    AppTopBarScaffold(
        titleContent = { Text(stringResource(R.string.settings_backup_restore)) },
        navigationIcon = {
            TopBarActionBox(
                iconRes = R.drawable.ic_arrow_left,
                contentDescription = stringResource(R.string.common_back),
                onClick = onNavigateBack,
            )
        },
    ) { topPad, _ ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(top = topPad + 8.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            StatusBanner(uiState.statusMessage)

            SettingsGroup(title = "云端同步") {
                SettingsCard(SettingsCardPosition.FIRST) {
                    CloudBackupTwoTargetRow(
                        title = "云端同步",
                        subtitle = if (uiState.webDavConfig.url.isBlank()) {
                            "未配置，点击设置"
                        } else {
                            "已配置 · 空间 ${uiState.webDavConfig.spaceId}"
                        },
                        checked = uiState.cloudBackupEnabled,
                        onOpenConfig = onOpenWebDavConfig,
                        onCheckedChange = onToggleCloudBackup,
                    )
                }

                SettingsCard(SettingsCardPosition.LAST) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Button(
                            onClick = onSyncNow,
                            enabled = cloudActionEnabled,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(Icons.Filled.CloudSync, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (uiState.isSyncing) "同步中..." else "立即同步", maxLines = 1)
                        }

                        if (uiState.cloudBackupEnabled && uiState.lastSyncText.isNotEmpty()) {
                            Text(
                                text = "上次同步: ${uiState.lastSyncText}",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            SettingsGroup(title = "本地备份与恢复") {
                SettingsCard(SettingsCardPosition.SINGLE) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Button(
                            onClick = onCreateLocalBackup,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(Icons.Filled.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("立即创建本地备份")
                        }

                        if (uiState.localBackups.isEmpty()) {
                            Text(
                                text = "暂无本地备份快照（包含配置、订阅源、观看记录、追剧收藏与播放设置）",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            uiState.localBackups.forEach { item ->
                                SnapshotRow(
                                    snapshot = item,
                                    onRestore = { onRequestRestore(item) },
                                    onDelete = { onRequestDelete(item) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CloudBackupTwoTargetRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onOpenConfig: () -> Unit,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .heightIn(min = 64.dp)
                .clickable(onClick = onOpenConfig)
                .padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(4.dp))
            Icon(
                imageVector = Icons.Filled.ChevronRight,
                contentDescription = "配置 WebDAV",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        VerticalDivider(
            modifier = Modifier.height(28.dp),
            color = MaterialTheme.colorScheme.outlineVariant,
        )

        Box(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            contentAlignment = Alignment.Center,
        ) {
            SettingsSwitch(
                checked = checked,
                onCheckedChange = onCheckedChange,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WebDavConfigScreen(
    uiState: BackupRestoreUiState,
    onBack: () -> Unit,
    onConfigChange: (com.github.tvbox.osc.data.WebDavConfig) -> Unit,
    onTestConnection: () -> Unit,
) {
    var passwordVisible by remember { mutableStateOf(false) }
    val cfg = uiState.webDavConfig

    AppTopBarScaffold(
        titleContent = { Text("WebDAV 服务器配置") },
        navigationIcon = {
            TopBarActionBox(
                iconRes = R.drawable.ic_arrow_left,
                contentDescription = stringResource(R.string.common_back),
                onClick = onBack,
            )
        },
    ) { topPad, _ ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(top = topPad + 8.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            StatusBanner(uiState.statusMessage)

            SettingsGroup(title = "服务器参数") {
                SettingsCard(SettingsCardPosition.SINGLE) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        OutlinedTextField(
                            value = cfg.url,
                            onValueChange = { onConfigChange(cfg.copy(url = it)) },
                            label = { Text("WebDAV 服务器地址") },
                            placeholder = { Text("https://dav.jianguoyun.com/dav") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            OutlinedTextField(
                                value = cfg.dir,
                                onValueChange = { onConfigChange(cfg.copy(dir = it)) },
                                label = { Text("备份目录") },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                            OutlinedTextField(
                                value = cfg.spaceId,
                                onValueChange = { onConfigChange(cfg.copy(spaceId = it)) },
                                label = { Text("空间标识 (Space ID)") },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        OutlinedTextField(
                            value = cfg.user,
                            onValueChange = { onConfigChange(cfg.copy(user = it)) },
                            label = { Text("账号") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = cfg.pass,
                            onValueChange = { onConfigChange(cfg.copy(pass = it)) },
                            label = { Text("密码") },
                            singleLine = true,
                            visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                            trailingIcon = {
                                IconButton(onClick = { passwordVisible = !passwordVisible }) {
                                    Icon(
                                        imageVector = if (passwordVisible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                        contentDescription = null,
                                    )
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text("仅在 Wi-Fi 网络下同步", fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurface)
                                Text("避免移动蜂窝网络下产生意外数据流量", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Switch(
                                checked = cfg.wifiOnly,
                                onCheckedChange = { onConfigChange(cfg.copy(wifiOnly = it)) },
                            )
                        }

                        Text(
                            text = "同步内容范围",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            FilterChip(
                                selected = cfg.scopeConfig,
                                onClick = { onConfigChange(cfg.copy(scopeConfig = !cfg.scopeConfig)) },
                                label = { Text("订阅配置", fontSize = 12.sp) },
                                shape = RoundedCornerShape(10.dp),
                            )
                            FilterChip(
                                selected = cfg.scopeCollect,
                                onClick = { onConfigChange(cfg.copy(scopeCollect = !cfg.scopeCollect)) },
                                label = { Text("影视收藏", fontSize = 12.sp) },
                                shape = RoundedCornerShape(10.dp),
                            )
                            FilterChip(
                                selected = cfg.scopeProgress,
                                onClick = { onConfigChange(cfg.copy(scopeProgress = !cfg.scopeProgress)) },
                                label = { Text("播放进度", fontSize = 12.sp) },
                                shape = RoundedCornerShape(10.dp),
                            )
                            FilterChip(
                                selected = cfg.scopeHistory,
                                onClick = { onConfigChange(cfg.copy(scopeHistory = !cfg.scopeHistory)) },
                                label = { Text("历史记录", fontSize = 12.sp) },
                                shape = RoundedCornerShape(10.dp),
                            )
                            FilterChip(
                                selected = cfg.scopePlayer,
                                onClick = { onConfigChange(cfg.copy(scopePlayer = !cfg.scopePlayer)) },
                                label = { Text("播放器设置", fontSize = 12.sp) },
                                shape = RoundedCornerShape(10.dp),
                            )
                        }

                        OutlinedButton(
                            onClick = onTestConnection,
                            enabled = !uiState.isTesting && !uiState.isSyncing,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(if (uiState.isTesting) "测试中..." else "测试连接", maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusBanner(statusMessage: String) {
    if (statusMessage.isNotEmpty()) {
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.secondaryContainer,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = statusMessage,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                fontSize = 13.sp,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            )
        }
    }
}

@Composable
private fun SnapshotRow(
    snapshot: BackupSnapshot,
    onRestore: () -> Unit,
    onDelete: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = snapshot.displayTime,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (snapshot.sizeText.isNotEmpty()) {
                    Text(
                        text = snapshot.sizeText,
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            IconButton(onClick = onRestore) {
                Icon(
                    imageVector = Icons.Filled.Restore,
                    contentDescription = "恢复",
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
            IconButton(onClick = onDelete) {
                Icon(
                    imageVector = Icons.Filled.DeleteOutline,
                    contentDescription = "删除",
                    tint = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}
