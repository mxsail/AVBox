package com.github.tvbox.osc.ui.page

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.github.tvbox.osc.R
import com.github.tvbox.osc.player.BasePlayerView
import com.github.tvbox.osc.player.PlaybackService
import com.github.tvbox.osc.player.controller.PlayerTextFormat
import com.github.tvbox.osc.player.effect.anime4k.Anime4kTier
import com.github.tvbox.osc.player.state.PlaybackSettingsState
import com.github.tvbox.osc.player.thirdparty.PlayerCatalog
import com.github.tvbox.osc.ui.components.AVBoxAlertDialog
import com.github.tvbox.osc.ui.components.AppTopBarScaffold
import com.github.tvbox.osc.ui.components.LocalSheetDismiss
import com.github.tvbox.osc.ui.components.LocalSheetDismissThen
import com.github.tvbox.osc.ui.components.SettingsCard
import com.github.tvbox.osc.ui.components.SettingsCardPosition
import com.github.tvbox.osc.ui.components.SettingsGroup
import com.github.tvbox.osc.ui.components.SettingsOptionMenuRow
import com.github.tvbox.osc.ui.components.SettingsRow
import com.github.tvbox.osc.ui.components.SettingsSliderRow
import com.github.tvbox.osc.ui.components.SettingsSwitchRow
import com.github.tvbox.osc.ui.components.TextEditDialog
import com.github.tvbox.osc.ui.components.TopBarActionBox
import com.github.tvbox.osc.ui.settings.UiSettingsState
import com.github.tvbox.osc.util.DanmuSettingsState
import com.github.tvbox.osc.util.KVKeys
import kotlin.math.roundToInt

private const val DecodeHard = "硬解码" // i18n: keep
private const val DecodeSoft = "软解码" // i18n: keep

@Composable
fun PlaySettingsScreen(onNavigateBack: () -> Unit) {
    val listState = rememberScrollState()
    AppTopBarScaffold(
        titleContent = {
            Text(
                text = stringResource(R.string.settings_play),
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
        },
        navigationIcon = {
            TopBarActionBox(R.drawable.ic_arrow_left, stringResource(R.string.common_back), onClick = onNavigateBack)
        },
    ) { topPad, _ ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(listState)
                .padding(horizontal = 16.dp)
                .padding(bottom = 8.dp),
        ) {
            Spacer(Modifier.height(topPad + 8.dp))
            PlaySettingsSections()
            Spacer(Modifier.height(64.dp))
        }
    }
}

@Composable
internal fun PlaySettingsSections() {
    val config = PlaybackSettingsState.config
    val uiConfig = UiSettingsState.config
    val danmuConfig = DanmuSettingsState.config
    val context = LocalContext.current
    var showPrewarmWarning by remember { mutableStateOf(false) }
    var danmuApiDialog by remember { mutableStateOf(false) }
    var sliderPreloadDuration by remember(config.preloadDuration) { mutableStateOf(config.preloadDuration) }
    var sliderCacheSize by remember(config.exoCacheSizeMb) { mutableStateOf(config.exoCacheSizeMb) }
    var sliderSpeed by remember(uiConfig.longPressSpeed) { mutableStateOf(uiConfig.longPressSpeed) }
    var sliderBuffer by remember(config.bufferTimes) { mutableStateOf(config.bufferTimes) }

    Column(modifier = Modifier.fillMaxWidth()) {

        val playerTypes = PlayerCatalog.all().sorted()
        val currentPlayType = if (playerTypes.contains(config.playType)) config.playType else 2
        SettingsGroup(title = stringResource(R.string.settings_group_play_picture)) {
            SettingsCard(SettingsCardPosition.FIRST) {
                SettingsOptionMenuRow(
                    title = stringResource(R.string.settings_play_kernel),
                    leadingIconRes = R.drawable.ic_play_kernel,
                    valueText = PlayerCatalog.name(currentPlayType),
                    options = playerTypes.map { PlayerCatalog.name(it) },
                    selectedIndex = playerTypes.indexOf(currentPlayType).coerceAtLeast(0),
                    onSelect = { idx -> PlaybackSettingsState.playType = playerTypes[idx] },
                )
            }
            SettingsCard(SettingsCardPosition.MIDDLE) {
                SettingsOptionMenuRow(
                    title = stringResource(R.string.settings_play_render),
                    leadingIconRes = R.drawable.ic_play_render,
                    valueText = PlayerTextFormat.renderName(config.playRender),
                    options = listOf("SurfaceView", "TextureView"),
                    selectedIndex = 1 - config.playRender,
                    onSelect = { idx ->
                        val render = 1 - idx
                        if (render == 0 && config.playTunnel) PlaybackSettingsState.playTunnel = false
                        PlaybackSettingsState.playRender = render
                    },
                )
            }
            SettingsCard(SettingsCardPosition.MIDDLE) {
                val scales = listOf(
                    BasePlayerView.SCREEN_SCALE_DEFAULT to stringResource(R.string.common_default),
                    BasePlayerView.SCREEN_SCALE_16_9 to "16:9",
                    BasePlayerView.SCREEN_SCALE_4_3 to "4:3",
                    BasePlayerView.SCREEN_SCALE_MATCH_PARENT to stringResource(R.string.player_scale_fill),
                    BasePlayerView.SCREEN_SCALE_ORIGINAL to stringResource(R.string.player_scale_origin),
                    BasePlayerView.SCREEN_SCALE_CENTER_CROP to stringResource(R.string.player_scale_crop),
                )
                SettingsOptionMenuRow(
                    title = stringResource(R.string.settings_play_scale),
                    leadingIconRes = R.drawable.ic_play_scale,
                    valueText = PlayerTextFormat.scaleName(config.playScale),
                    options = scales.map { it.second },
                    selectedIndex = scales.indexOfFirst { it.first == config.playScale },
                    onSelect = { idx -> PlaybackSettingsState.playScale = scales[idx].first },
                )
            }
            SettingsCard(SettingsCardPosition.MIDDLE) {
                val codec = config.exoDecode
                val decodeLabels = listOf(
                    stringResource(R.string.player_decode_hard),
                    stringResource(R.string.player_decode_soft),
                )
                SettingsOptionMenuRow(
                    title = stringResource(R.string.settings_play_decode),
                    leadingIconRes = R.drawable.ic_play_decode,
                    valueText = when (codec) {
                        DecodeSoft -> decodeLabels[1]
                        DecodeHard -> decodeLabels[0]
                        else -> codec
                    },
                    enabled = currentPlayType == 2,
                    options = decodeLabels,
                    selectedIndex = if (codec == DecodeSoft) 1 else 0,
                    onSelect = { idx -> PlaybackSettingsState.exoDecode = if (idx == 1) DecodeSoft else DecodeHard },
                )
            }
            SettingsCard(SettingsCardPosition.LAST) {
                val tiers = Anime4kTier.entries
                val labels = tiers.map { stringResource(it.labelRes) }
                val selected = tiers.indexOfFirst { it.name == config.anime4kTier }.coerceAtLeast(0)
                SettingsOptionMenuRow(
                    title = stringResource(R.string.settings_play_anime4k),
                    leadingIconRes = R.drawable.ic_play_anime4k,
                    valueText = labels[selected],
                    enabled = currentPlayType == 2,
                    options = labels,
                    selectedIndex = selected,
                    onSelect = { idx -> PlaybackSettingsState.anime4kTier = tiers[idx].name },
                )
            }
        }

        Spacer(Modifier.height(28.dp))

        SettingsGroup(title = stringResource(R.string.settings_group_play_behavior)) {
            SettingsCard(SettingsCardPosition.FIRST) {
                SettingsSwitchRow(
                    title = stringResource(R.string.settings_detail_autoplay),
                    subtitle = stringResource(R.string.settings_detail_autoplay_subtitle),
                    leadingIconRes = R.drawable.ic_settings_play,
                    checked = uiConfig.detailAutoPlay,
                    onCheckedChange = { UiSettingsState.detailAutoPlay = it },
                )
            }
            SettingsCard(SettingsCardPosition.MIDDLE) {
                SettingsSwitchRow(
                    title = stringResource(R.string.settings_auto_switch_line),
                    leadingIconRes = R.drawable.ic_pref_auto_switch_line,
                    checked = config.autoSwitchLine,
                    onCheckedChange = { PlaybackSettingsState.autoSwitchLine = it },
                )
            }
            SettingsCard(SettingsCardPosition.MIDDLE) {
                SettingsSwitchRow(
                    title = stringResource(R.string.settings_m3u8_purify),
                    leadingIconRes = R.drawable.ic_pref_m3u8_purify,
                    checked = config.m3u8Purify,
                    onCheckedChange = { PlaybackSettingsState.m3u8Purify = it },
                )
            }
            SettingsCard(SettingsCardPosition.MIDDLE) {
                SettingsSliderRow(
                    title = stringResource(R.string.settings_buffer_time),
                    leadingIconRes = R.drawable.ic_pref_buffer_time,
                    value = sliderBuffer.toFloat(),
                    valueText = "${sliderBuffer}x",
                    valueRange = 1f..10f,
                    steps = 8,
                    onValueChange = { sliderBuffer = (it - 1).roundToInt() + 1 },
                    onValueChangeFinished = {
                        if (sliderBuffer != config.bufferTimes) {
                            PlaybackSettingsState.bufferTimes = sliderBuffer
                        }
                    },
                )
            }
            SettingsCard(SettingsCardPosition.MIDDLE) {
                SettingsSliderRow(
                    title = stringResource(R.string.settings_long_press_speed),
                    leadingIconRes = R.drawable.ic_pref_long_press_speed,
                    value = sliderSpeed.toFloat(),
                    valueText = "${sliderSpeed}x",
                    valueRange = 2f..10f,
                    steps = 7,
                    onValueChange = { sliderSpeed = (it - 2).roundToInt() + 2 },
                    onValueChangeFinished = {
                        if (sliderSpeed != uiConfig.longPressSpeed) {
                            UiSettingsState.longPressSpeed = sliderSpeed
                        }
                    },
                )
            }
            SettingsCard(SettingsCardPosition.LAST) {
                val bgOptions = listOf(
                    stringResource(R.string.settings_play_background_off),
                    stringResource(R.string.settings_play_background_audio),
                    stringResource(R.string.settings_play_background_pip),
                )
                SettingsOptionMenuRow(
                    title = stringResource(R.string.settings_play_background_mode),
                    leadingIconRes = R.drawable.ic_lucide_pip,
                    valueText = bgOptions[config.backgroundPlayMode.coerceIn(0, 2)],
                    options = bgOptions,
                    selectedIndex = config.backgroundPlayMode.coerceIn(0, 2),
                    onSelect = { idx -> PlaybackSettingsState.backgroundPlayMode = idx },
                )
            }
        }

        Spacer(Modifier.height(28.dp))

        SettingsGroup(title = stringResource(R.string.settings_group_advanced)) {
            SettingsCard(SettingsCardPosition.FIRST) {
                SettingsSwitchRow(
                    title = stringResource(R.string.settings_play_kernel_prewarm),
                    leadingIconRes = R.drawable.ic_play_prewarm,
                    subtitle = stringResource(R.string.settings_play_kernel_prewarm_subtitle),
                    checked = config.kernelPrewarm,
                    onCheckedChange = { checked ->
                        if (checked) {
                            showPrewarmWarning = true
                        } else {
                            PlaybackSettingsState.kernelPrewarm = false
                            PlaybackService.onPrewarmPreferenceChanged(context, false)
                        }
                    },
                )
            }
            SettingsCard(SettingsCardPosition.MIDDLE) {
                SettingsSwitchRow(
                    title = stringResource(R.string.settings_play_tunnel),
                    leadingIconRes = R.drawable.ic_play_tunnel,
                    checked = config.playTunnel,
                    onCheckedChange = { checked ->
                        if (checked && config.playRender != 1) PlaybackSettingsState.playRender = 1
                        PlaybackSettingsState.playTunnel = checked
                    },
                )
            }
            SettingsCard(SettingsCardPosition.MIDDLE) {
                SettingsSwitchRow(
                    title = stringResource(R.string.settings_play_prefer_aac),
                    leadingIconRes = R.drawable.ic_play_aac,
                    checked = config.preferAac,
                    onCheckedChange = { PlaybackSettingsState.preferAac = it },
                )
            }
            SettingsCard(SettingsCardPosition.LAST) {
                SettingsSwitchRow(
                    title = stringResource(R.string.settings_music_page),
                    leadingIconRes = R.drawable.ic_music_page,
                    subtitle = stringResource(R.string.settings_music_page_subtitle),
                    checked = uiConfig.musicAutoOpenPage,
                    onCheckedChange = { UiSettingsState.musicAutoOpenPage = it },
                )
            }
        }

        Spacer(Modifier.height(28.dp))

        SettingsGroup(title = stringResource(R.string.settings_group_danmu)) {
            SettingsCard(SettingsCardPosition.FIRST) {
                SettingsSwitchRow(
                    title = stringResource(R.string.settings_danmu_switch),
                    leadingIconRes = R.drawable.ic_pref_danmu,
                    checked = danmuConfig.open,
                    onCheckedChange = { DanmuSettingsState.open = it },
                )
            }
            SettingsCard(SettingsCardPosition.LAST) {
                SettingsRow(
                    title = stringResource(R.string.settings_danmu_api),
                    leadingIconRes = R.drawable.ic_pref_danmu_api,
                    valueText = stringResource(if (danmuConfig.api.isEmpty()) R.string.common_not_set else R.string.common_set),
                    onClick = { danmuApiDialog = true },
                )
            }
        }

        Spacer(Modifier.height(28.dp))

        SettingsGroup(title = stringResource(R.string.settings_group_preload_cache)) {
            SettingsCard(SettingsCardPosition.FIRST) {
                SettingsSwitchRow(
                    title = stringResource(R.string.preload_next_episode),
                    leadingIconRes = R.drawable.ic_preload_next,
                    subtitle = stringResource(R.string.preload_next_episode_subtitle),
                    checked = config.preloadNextEpisode,
                    onCheckedChange = { PlaybackSettingsState.preloadNextEpisode = it },
                )
            }
            SettingsCard(SettingsCardPosition.MIDDLE) {
                SettingsSliderRow(
                    title = stringResource(R.string.preload_duration),
                    leadingIconRes = R.drawable.ic_preload_duration,
                    value = sliderPreloadDuration.toFloat(),
                    valueText = "${sliderPreloadDuration}s",
                    valueRange = 20f..120f,
                    steps = 9,
                    onValueChange = { sliderPreloadDuration = ((it - 20) / 10).roundToInt() * 10 + 20 },
                    onValueChangeFinished = {
                        if (sliderPreloadDuration != config.preloadDuration) {
                            PlaybackSettingsState.preloadDuration = sliderPreloadDuration
                        }
                    },
                )
            }
            SettingsCard(SettingsCardPosition.MIDDLE) {
                SettingsSwitchRow(
                    title = stringResource(R.string.preload_play_cache),
                    leadingIconRes = R.drawable.ic_play_cache,
                    subtitle = stringResource(R.string.preload_play_cache_subtitle),
                    checked = config.playCache,
                    onCheckedChange = { PlaybackSettingsState.playCache = it },
                )
            }
            SettingsCard(SettingsCardPosition.LAST) {
                SettingsSliderRow(
                    title = stringResource(R.string.preload_cache_size),
                    leadingIconRes = R.drawable.ic_cache_size,
                    value = sliderCacheSize.toFloat(),
                    valueText = if (sliderCacheSize >= 1024) "%.1fGB".format(sliderCacheSize / 1024f) else "${sliderCacheSize}MB",
                    valueRange = 128f..4096f,
                    steps = 30,
                    onValueChange = { sliderCacheSize = ((it - 128) / 128).roundToInt() * 128 + 128 },
                    onValueChangeFinished = {
                        if (sliderCacheSize != config.exoCacheSizeMb) {
                            PlaybackSettingsState.exoCacheSizeMb = sliderCacheSize
                        }
                    },
                )
            }
        }
    }

    if (showPrewarmWarning) {
        AVBoxAlertDialog(
            onDismissRequest = { showPrewarmWarning = false },
            title = { Text(stringResource(R.string.dialog_kernel_prewarm_title)) },
            text = { Text(stringResource(R.string.dialog_kernel_prewarm_message)) },
            dismissButton = {
                val dismiss = LocalSheetDismiss.current
                TextButton(onClick = { dismiss() }) {
                    Text(stringResource(R.string.dialog_kernel_prewarm_cancel))
                }
            },
            confirmButton = {
                val dismissThen = LocalSheetDismissThen.current
                TextButton(onClick = {
                    dismissThen {
                        PlaybackSettingsState.kernelPrewarm = true
                        PlaybackService.onPrewarmPreferenceChanged(context, true)
                        showPrewarmWarning = false
                    }
                }) {
                    Text(stringResource(R.string.dialog_kernel_prewarm_confirm))
                }
            },
        )
    }

    if (danmuApiDialog) {
        TextEditDialog(
            title = stringResource(R.string.settings_danmu_api),
            initialText = danmuConfig.api,
            onDismiss = { danmuApiDialog = false },
            onConfirm = { text ->
                DanmuSettingsState.api = text
                danmuApiDialog = false
            },
        )
    }
}
