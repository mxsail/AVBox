package com.github.tvbox.osc.ui.components

import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.tvbox.osc.R
import com.github.tvbox.osc.bean.VodInfo
import com.github.tvbox.osc.ui.theme.LiquidGlassState
import com.kyant.backdrop.Backdrop

/**
 * 「上次观看」悬浮提示 (M3E / 液态玻璃自适应)：
 * 悬浮在底栏上方，左侧展示 [ 历史图标 片名与进度 ]，右侧带 [ 继续播放 ] 高亮操作胶囊。
 */
@Composable
fun LastViewedTip(
    tip: VodInfo?,
    backdrop: Backdrop?,
    onOpen: (VodInfo) -> Unit,
    onBounds: (Rect?) -> Unit,
    modifier: Modifier = Modifier,
) {
    var shown by remember { mutableStateOf<VodInfo?>(null) }
    if (tip != null) shown = tip

    LaunchedEffect(tip) {
        if (tip == null) onBounds(null)
    }

    val colorScheme = MaterialTheme.colorScheme

    AnimatedVisibility(
        visible = tip != null && shown != null,
        enter = slideInVertically(
            animationSpec = spring(dampingRatio = 0.85f, stiffness = 380f),
            initialOffsetY = { it / 2 },
        ) + fadeIn(tween(200)),
        exit = slideOutVertically(
            targetOffsetY = { it / 2 },
            animationSpec = tween(180),
        ) + fadeOut(tween(160)),
        modifier = modifier,
    ) {
        val vod = shown ?: return@AnimatedVisibility
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            contentAlignment = Alignment.Center,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .widthIn(max = 440.dp)
                    .height(36.dp)
                    .glassSurface(
                        backdrop = backdrop,
                        shape = RoundedCornerShape(18.dp),
                        fallbackColor = colorScheme.surfaceContainerHigh,
                        pressEffect = false,
                    )
                    .onGloballyPositioned { coords ->
                        onBounds(coords.boundsInRoot())
                    }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) { onOpen(vod) }
                    .padding(start = 12.dp, end = 5.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.History,
                    contentDescription = null,
                    tint = colorScheme.primary,
                    modifier = Modifier.size(15.dp),
                )

                val noteSuffix = vod.playNote?.takeIf { it.isNotBlank() }
                    ?: vod.note?.takeIf { it.isNotBlank() }
                Text(
                    text = vod.name.orEmpty() + (noteSuffix?.let { " $it" } ?: ""),
                    color = colorScheme.onSurface,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .padding(start = 6.dp, end = 8.dp),
                )

                val glassActive = backdrop != null &&
                    (LiquidGlassState.config.navbarEnabled || LiquidGlassState.config.controlsEnabled) &&
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                Surface(
                    shape = RoundedCornerShape(13.dp),
                    color = if (glassActive) colorScheme.primary.copy(alpha = 0.85f) else colorScheme.primary,
                    contentColor = colorScheme.onPrimary,
                    modifier = Modifier
                        .height(26.dp)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) { onOpen(vod) },
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 9.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.PlayArrow,
                            contentDescription = null,
                            tint = colorScheme.onPrimary,
                            modifier = Modifier.size(12.dp),
                        )
                        Spacer(modifier = Modifier.width(3.dp))
                        Text(
                            text = stringResource(R.string.home_resume_play),
                            color = colorScheme.onPrimary,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
        }
    }
}
