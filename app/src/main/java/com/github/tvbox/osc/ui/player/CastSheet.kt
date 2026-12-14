@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.github.tvbox.osc.ui.player

import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.github.tvbox.osc.R
import com.github.tvbox.osc.dlna.CastDevice
import com.github.tvbox.osc.dlna.DLNACastManager
import com.github.tvbox.osc.player.state.CastSheetState
import com.github.tvbox.osc.player.thirdparty.PlayerCatalog
import com.github.tvbox.osc.player.thirdparty.RemoteTVBox
import com.github.tvbox.osc.ui.theme.AVBoxTheme
import com.github.tvbox.osc.util.PermissionHelper
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun CastSheet(sheet: CastSheetState, onDismiss: () -> Unit) {
    AVBoxTheme(manageStatusBarIcons = false) {
        CastSheetContent(sheet, onDismiss)
    }
}

@Composable
private fun CastSheetContent(sheet: CastSheetState, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivityOrNull() }
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    var searchFinished by remember { mutableStateOf(false) }
    var scanToken by remember { mutableIntStateOf(1) }
    var canScan by remember { mutableStateOf(PermissionHelper.isLocalNetworkGranted(context)) }
    val dlnaDevices by DLNACastManager.get().devices.collectAsState()
    var tvboxDevices by remember { mutableStateOf(emptyList<CastDevice>()) }
    val deviceList = remember(dlnaDevices, tvboxDevices) { (dlnaDevices + tvboxDevices).distinct() }

    val applyGranted: (Boolean) -> Unit = { granted ->
        canScan = granted
        if (granted) scanToken++
    }

    LaunchedEffect(Unit) {
        val act = activity
        if (!canScan && act != null) {
            PermissionHelper.requestLocalNetworkAuto(act) { granted, _ ->
                applyGranted(!granted.isNullOrEmpty())
            }
        }
    }

    DisposableEffect(scanToken, canScan) {
        searchFinished = false
        val scanning = canScan
        if (!scanning) return@DisposableEffect onDispose { }
        DLNACastManager.get().init(context)
        onDispose {
            mainHandler.removeCallbacksAndMessages(null)
            DLNACastManager.get().release(context)
        }
    }

    LaunchedEffect(scanToken, canScan) {
        if (!canScan) return@LaunchedEffect
        launch {
            delay(1000)
            DLNACastManager.get().search()
        }
        launch {
            RemoteTVBox.searchAvailable().collect { host ->
                if (RemoteTVBox.avalible == null) {
                    RemoteTVBox.avalible = host
                    PlayerCatalog.invalidateCache()
                }
                tvboxDevices = tvboxDevices + CastDevice.tvbox(host)
            }
        }
        delay(15000)
        searchFinished = true
    }

    val castToDevice: (CastDevice, () -> Unit) -> Unit = { device, dismiss ->
        if (device.type == CastDevice.TYPE_TVBOX) {
            try {
                val headers = sheet.video.headers
                val url = if (headers.isEmpty()) sheet.video.url
                else sheet.video.url + "@Headers=" +
                        java.net.URLEncoder.encode(org.json.JSONObject(headers).toString(), "UTF-8") + "@"
                val params = HashMap<String, String>()
                params["do"] = "push"
                params["url"] = url
                RemoteTVBox.post("http://" + device.id + "/action", params, object : okhttp3.Callback {
                    override fun onFailure(call: okhttp3.Call, e: java.io.IOException) {
                        mainHandler.post {
                            Toast.makeText(context, context.getString(R.string.toast_cast_tvbox_failed), Toast.LENGTH_SHORT).show()
                        }
                    }

                    override fun onResponse(call: okhttp3.Call, response: okhttp3.Response) {
                        val ok = try {
                            response.body.string() == "ok"
                        } finally {
                            response.close()
                        }
                        mainHandler.post {
                            if (ok) {
                                RemoteTVBox.avalible = requireNotNull(device.id)
                                PlayerCatalog.invalidateCache()
                                Toast.makeText(context, context.getString(R.string.toast_cast_success), Toast.LENGTH_SHORT).show()
                                sheet.onCastSuccess()
                                dismiss()
                            } else {
                                Toast.makeText(context, context.getString(R.string.toast_cast_tvbox_failed), Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                })
            } catch (e: Exception) {
                Toast.makeText(context, context.getString(R.string.toast_cast_tvbox_failed), Toast.LENGTH_SHORT).show()
            }
        } else {
            DLNACastManager.get().cast(device, sheet.video, object : DLNACastManager.CastCallback {
                override fun onResult(success: Boolean, msg: String?) {
                    mainHandler.post {
                        if (success) {
                            Toast.makeText(context, context.getString(R.string.toast_cast_success), Toast.LENGTH_SHORT).show()
                            sheet.onCastSuccess()
                            dismiss()
                        } else {
                            Toast.makeText(context, if (msg.isNullOrEmpty()) context.getString(R.string.toast_cast_failed) else msg, Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            })
        }
    }

    PlayerDialog(onDismiss = onDismiss) {
        val dismiss = LocalPlayerSheetDismiss.current
        val colorScheme = MaterialTheme.colorScheme
        Surface(
            modifier = Modifier
                .padding(horizontal = 24.dp)
                .widthIn(min = 300.dp, max = 400.dp)
                .fillMaxWidth(),
            shape = RoundedCornerShape(28.dp),
            color = colorScheme.surfaceContainerHigh,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 20.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_lucide_cast),
                            contentDescription = null,
                            tint = colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.cast_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = colorScheme.onSurface,
                        )
                        Text(
                            text = stringResource(R.string.cast_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                }

                Spacer(Modifier.height(16.dp))

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 156.dp, max = 260.dp),
                ) {
                    if (deviceList.isNotEmpty()) {
                        LazyColumn(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            items(deviceList, key = { it.type.toString() + ":" + it.id }) { device ->
                                CastDeviceRow(
                                    device = device,
                                    onClick = { castToDevice(device, dismiss) },
                                )
                            }
                        }
                    } else if (!canScan) {
                        Text(
                            text = stringResource(R.string.cast_permission_hint),
                            style = MaterialTheme.typography.bodyMedium,
                            color = colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .align(Alignment.Center)
                                .padding(horizontal = 12.dp),
                        )
                    } else if (!searchFinished) {
                        Column(
                            modifier = Modifier.align(Alignment.Center),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            LoadingIndicator(Modifier.size(48.dp))
                            Spacer(Modifier.height(10.dp))
                            Text(
                                text = stringResource(R.string.cast_searching),
                                style = MaterialTheme.typography.bodyMedium,
                                color = colorScheme.onSurfaceVariant,
                            )
                        }
                    } else {
                        Text(
                            text = stringResource(R.string.cast_no_device),
                            style = MaterialTheme.typography.bodyMedium,
                            color = colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.align(Alignment.Center),
                        )
                    }
                }

                Spacer(Modifier.height(18.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedButton(
                        onClick = dismiss,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(stringResource(R.string.common_cancel))
                    }
                    FilledTonalButton(
                        onClick = {
                            tvboxDevices = emptyList()
                            if (PermissionHelper.isLocalNetworkGranted(context)) {
                                applyGranted(true)
                            } else {
                                val act = activity
                                if (act != null) {
                                    PermissionHelper.requestLocalNetwork(act) { granted, _ ->
                                        applyGranted(!granted.isNullOrEmpty())
                                    }
                                }
                            }
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(stringResource(R.string.common_refresh))
                    }
                }
            }
        }
    }
}

@Composable
private fun CastDeviceRow(
    device: CastDevice,
    onClick: () -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    val isDlna = device.type == CastDevice.TYPE_DLNA
    val displayName = device.name?.takeIf { it.isNotBlank() } ?: if (isDlna) "DLNA" else "TVBox"
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = colorScheme.surfaceContainer,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(colorScheme.primary.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_lucide_cast),
                    contentDescription = null,
                    tint = colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                )
            }
            Spacer(Modifier.width(12.dp))
            Text(
                text = displayName,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = colorScheme.secondaryContainer,
            ) {
                Text(
                    text = if (isDlna) "DLNA" else "TVBox",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Medium,
                    color = colorScheme.onSecondaryContainer,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                )
            }
        }
    }
}
