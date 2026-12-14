package com.github.tvbox.osc.ui.page

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.github.tvbox.osc.R
import com.github.tvbox.osc.player.state.PlaybackSettingsState
import com.github.tvbox.osc.player.thirdparty.PlayerCatalog
import com.github.tvbox.osc.ui.BackupRestoreActivity
import com.github.tvbox.osc.ui.ConfigManageActivity
import com.github.tvbox.osc.ui.PlaySettingsActivity
import com.github.tvbox.osc.ui.PreferenceSettingsActivity
import com.github.tvbox.osc.ui.ThemeSettingsActivity
import com.github.tvbox.osc.ui.components.AboutSheet
import com.github.tvbox.osc.ui.components.AVBoxAlertDialog
import com.github.tvbox.osc.ui.components.AppTopBarScaffold
import com.github.tvbox.osc.ui.components.LocalSheetDismissThen
import com.github.tvbox.osc.ui.components.SettingsCard
import com.github.tvbox.osc.ui.components.SettingsCardPosition
import com.github.tvbox.osc.ui.components.SettingsGroup
import com.github.tvbox.osc.ui.components.SettingsOptionMenuRow
import com.github.tvbox.osc.ui.components.SettingsRow
import com.github.tvbox.osc.ui.components.TopBarActionBox
import com.github.tvbox.osc.ui.settings.UiSettingsState
import com.github.tvbox.osc.ui.theme.LiquidGlassState
import com.github.tvbox.osc.util.DefaultConfig
import com.github.tvbox.osc.util.SpiderStorageNotice

@Composable
fun SystemSettingsScreen(onNavigateBack: () -> Unit) {
    val context = LocalContext.current
    val vm: SystemSettingsViewModel = viewModel()
    val scrollState = rememberScrollState()
    val uiConfig = UiSettingsState.config
    val playbackConfig = PlaybackSettingsState.config
    val glassConfig = LiquidGlassState.config
    val cacheSizeText by vm.cacheSizeText.collectAsState()
    var showClearCacheDialog by rememberSaveable { mutableStateOf(false) }
    var aboutSheet by remember { mutableStateOf(false) }
    val versionName = remember { DefaultConfig.appVersionName(context) ?: "" }

    AppTopBarScaffold(
        titleContent = {
            Text(
                text = stringResource(R.string.settings_system_title),
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
        },
        navigationIcon = {
            TopBarActionBox(
                iconRes = R.drawable.ic_arrow_left,
                contentDescription = stringResource(R.string.common_back),
                onClick = onNavigateBack,
            )
        },
    ) { topPad, bottomPad ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(28.dp),
        ) {
            Spacer(Modifier.height(topPad + 8.dp))

            SettingsGroup(title = stringResource(R.string.settings_group_personalize)) {
                SettingsCard(SettingsCardPosition.SINGLE) {
                    SettingsRow(
                        title = stringResource(R.string.settings_theme),
                        subtitle = stringResource(R.string.settings_theme_subtitle),
                        leadingIconRes = R.drawable.ic_settings_theme,
                        valueText = stringResource(
                            if (glassConfig.navbarEnabled) {
                                R.string.theme_nav_material_liquid
                            } else {
                                R.string.theme_nav_material_you
                            },
                        ),
                        onClick = { ThemeSettingsActivity.start(context) },
                    )
                }
            }

            SettingsGroup(title = stringResource(R.string.settings_group_playback)) {
                SettingsCard(SettingsCardPosition.SINGLE) {
                    SettingsRow(
                        title = stringResource(R.string.settings_play),
                        subtitle = stringResource(R.string.settings_play_subtitle),
                        leadingIconRes = R.drawable.ic_settings_play,
                        valueText = PlayerCatalog.name(playbackConfig.playType),
                        onClick = { PlaySettingsActivity.start(context) },
                    )
                }
            }

            SettingsGroup(title = stringResource(R.string.settings_group_general)) {
                SettingsCard(SettingsCardPosition.SINGLE) {
                    SettingsRow(
                        title = stringResource(R.string.settings_preference_title),
                        subtitle = stringResource(R.string.settings_preference_subtitle),
                        leadingIconRes = R.drawable.ic_settings_preference,
                        onClick = { PreferenceSettingsActivity.start(context) },
                    )
                }
            }

            SettingsGroup(title = stringResource(R.string.settings_group_app)) {
                SettingsCard(SettingsCardPosition.FIRST) {
                    SettingsRow(
                        title = stringResource(R.string.settings_config_manage),
                        subtitle = stringResource(R.string.settings_config_manage_subtitle),
                        leadingIconRes = R.drawable.ic_settings_api,
                        onClick = { ConfigManageActivity.start(context) },
                    )
                }
                SettingsCard(SettingsCardPosition.MIDDLE) {
                    SettingsRow(
                        title = stringResource(R.string.settings_backup_restore),
                        subtitle = stringResource(R.string.settings_backup_restore_subtitle),
                        leadingIconRes = R.drawable.ic_lucide_server_nas,
                        onClick = { BackupRestoreActivity.start(context) },
                    )
                }
                SettingsCard(SettingsCardPosition.LAST) {
                    SettingsRow(
                        title = stringResource(R.string.settings_clear_cache),
                        subtitle = stringResource(R.string.settings_clear_cache_subtitle),
                        leadingIconRes = R.drawable.ic_delete,
                        valueText = cacheSizeText,
                        onClick = { showClearCacheDialog = true },
                    )
                }
            }

            SettingsGroup(title = stringResource(R.string.settings_group_network)) {
                SettingsCard(SettingsCardPosition.SINGLE) {
                    SettingsOptionMenuRow(
                        title = "DOH",
                        subtitle = stringResource(R.string.settings_doh_subtitle),
                        leadingIconRes = R.drawable.ic_settings_doh,
                        valueText = if (uiConfig.dohIndex == 0) {
                            stringResource(R.string.common_off)
                        } else {
                            vm.dohOptions.getOrNull(uiConfig.dohIndex)
                                ?: stringResource(R.string.common_off)
                        },
                        options = vm.dohOptions.mapIndexed { index, name ->
                            if (index == 0) context.getString(R.string.common_off) else name
                        },
                        selectedIndex = uiConfig.dohIndex,
                        onSelect = { idx -> UiSettingsState.dohIndex = idx },
                    )
                }
            }

            SettingsGroup(title = stringResource(R.string.settings_group_about)) {
                SettingsCard(SettingsCardPosition.FIRST) {
                    SettingsRow(
                        title = stringResource(R.string.settings_about),
                        subtitle = stringResource(R.string.settings_about_subtitle),
                        leadingIconRes = R.drawable.ic_lucide_info,
                        valueText = if (versionName.isNotEmpty()) "v$versionName" else null,
                        onClick = { aboutSheet = true },
                    )
                }
                SettingsCard(SettingsCardPosition.LAST) {
                    SettingsRow(
                        title = stringResource(R.string.settings_github),
                        subtitle = stringResource(R.string.settings_github_subtitle),
                        leadingIconRes = R.drawable.ic_settings_github,
                        onClick = {
                            try {
                                SpiderStorageNotice.suppress()
                                context.startActivity(
                                    Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/mxsail/AVBox")),
                                )
                            } catch (e: Exception) {
                                Toast.makeText(
                                    context,
                                    context.getString(R.string.toast_no_app_for_link),
                                    Toast.LENGTH_SHORT,
                                ).show()
                            }
                        },
                    )
                }
            }

            Spacer(Modifier.height(bottomPad + 48.dp))
        }
    }

    if (aboutSheet) {
        AboutSheet(versionName = versionName, onDismiss = { aboutSheet = false })
    }

    if (showClearCacheDialog) {
        val dismissThen = LocalSheetDismissThen.current
        AVBoxAlertDialog(
            onDismissRequest = { showClearCacheDialog = false },
            title = { Text(stringResource(R.string.settings_clear_cache)) },
            text = { Text(stringResource(R.string.settings_clear_cache_confirm_text)) },
            dismissButton = {
                TextButton(onClick = { showClearCacheDialog = false }) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        dismissThen {
                            showClearCacheDialog = false
                            vm.clearCache {
                                Toast.makeText(
                                    context,
                                    context.getString(R.string.toast_cache_cleared),
                                    Toast.LENGTH_LONG,
                                ).show()
                            }
                        }
                    },
                ) {
                    Text(stringResource(R.string.common_confirm))
                }
            },
        )
    }
}
