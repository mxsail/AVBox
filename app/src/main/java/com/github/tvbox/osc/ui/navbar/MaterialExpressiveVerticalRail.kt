package com.github.tvbox.osc.ui.navbar

import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.github.tvbox.osc.ui.theme.LiquidGlassState
import com.github.tvbox.osc.ui.theme.cardContainer
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.emptyBackdrop
import kotlin.math.abs

private val VerticalCapsule: Shape = RoundedCornerShape(percent = 50)

/**
 * 宽屏 M3e 悬浮竖向导航栏：竖向悬浮胶囊 + 下方独立圆形搜索按钮。
 *
 * 与水平态 [MaterialExpressiveBottomTabs] 共享 [m3eFrostedSurface] 与 [FloatingSearchActionButton]，
 * 保持纯图标、毛玻璃与指示器动效语义一致。
 */
@Composable
fun MaterialExpressiveVerticalRail(
    tabs: List<BottomBarTabItem>,
    selectedIndex: Int,
    onTabSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
    backdrop: Backdrop = emptyBackdrop(),
    pageScrollFraction: Float? = null,
    onActionClick: (() -> Unit)? = null,
    actionContentDescription: String? = null,
) {
    if (tabs.isEmpty()) return
    val colorScheme = MaterialTheme.colorScheme
    val glassConfig = LiquidGlassState.config
    val frostedActive = glassConfig.controlsEnabled &&
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
        backdrop !== emptyBackdrop()

    val animatedPosition = remember { Animatable(selectedIndex.toFloat()) }
    var isProgrammaticClick by remember { mutableStateOf(false) }

    LaunchedEffect(selectedIndex) {
        if (abs(animatedPosition.value - selectedIndex.toFloat()) > 0.001f) {
            isProgrammaticClick = true
            animatedPosition.animateTo(
                targetValue = selectedIndex.toFloat(),
                animationSpec = spring(dampingRatio = 0.8f, stiffness = 380f),
            )
            isProgrammaticClick = false
        }
    }

    LaunchedEffect(pageScrollFraction) {
        if (!isProgrammaticClick && pageScrollFraction != null && pageScrollFraction >= 0f) {
            animatedPosition.snapTo(pageScrollFraction)
        }
    }

    val railWidthDp = LiquidBarSpec.HeightDp.dp
    val insetDp = LiquidBarSpec.InsetDp.dp
    val slotHeightDp = NavMetrics.SLOT_MAIN_DP.dp
    val pillWidthDp = LiquidBarSpec.ContentHeightDp.dp
    val totalHeightDp = slotHeightDp * tabs.size + insetDp * 2

    val density = LocalDensity.current
    val insetPx = with(density) { insetDp.toPx() }
    val slotHeightPx = with(density) { slotHeightDp.toPx() }
    val distToTarget = abs(animatedPosition.targetValue - animatedPosition.value)
    val stretchScaleY = 1f + distToTarget.coerceIn(0f, 1f) * 0.18f

    val unselectedColor = if (frostedActive) {
        val boost = (0.35f + glassConfig.translucency * 0.5f).coerceIn(0.35f, 0.85f)
        lerp(colorScheme.onSurfaceVariant, colorScheme.onSurface, boost)
    } else {
        colorScheme.onSurfaceVariant
    }

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .width(railWidthDp)
                .height(totalHeightDp)
                .shadow(
                    elevation = 3.dp,
                    shape = VerticalCapsule,
                    spotColor = colorScheme.outline.copy(alpha = 0.2f),
                    ambientColor = colorScheme.outline.copy(alpha = 0.1f),
                )
                .m3eFrostedSurface(
                    backdrop = backdrop,
                    shape = VerticalCapsule,
                    baseColor = colorScheme.cardContainer,
                    floating = true,
                ),
            contentAlignment = Alignment.TopCenter,
        ) {
            Box(
                modifier = Modifier
                    .graphicsLayer {
                        val centerYPx = insetPx + (animatedPosition.value + 0.5f) * slotHeightPx
                        translationY = centerYPx - (slotHeightPx / 2f)
                        scaleY = stretchScaleY
                    }
                    .size(pillWidthDp, slotHeightDp)
                    .m3eFrostedSurface(
                        backdrop = backdrop,
                        shape = VerticalCapsule,
                        baseColor = colorScheme.primary,
                        floating = true,
                        baseAlpha = 0.75f,
                        minAlpha = 0.48f,
                    ),
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = insetDp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                tabs.forEachIndexed { index, item ->
                    val selected = index == selectedIndex
                    val iconTint = if (selected) colorScheme.onPrimary else unselectedColor
                    val iconScale by animateFloatAsState(
                        targetValue = if (selected) 1.08f else 1.0f,
                        animationSpec = spring(dampingRatio = 0.6f, stiffness = 400f),
                        label = "railIconScale_$index",
                    )
                    val interactionSource = remember { MutableInteractionSource() }
                    Box(
                        modifier = Modifier
                            .size(pillWidthDp, slotHeightDp)
                            .clip(VerticalCapsule)
                            .clickable(
                                interactionSource = interactionSource,
                                indication = ripple(bounded = true),
                                role = Role.Tab,
                                onClick = { onTabSelected(index) },
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painter = painterResource(item.iconRes),
                            contentDescription = item.title,
                            tint = iconTint,
                            modifier = Modifier
                                .size(LiquidBarSpec.IconOnlySizeDp.dp)
                                .graphicsLayer {
                                    scaleX = iconScale
                                    scaleY = iconScale
                                },
                        )
                    }
                }
            }
        }

        if (onActionClick != null) {
            Spacer(Modifier.height(10.dp))
            FloatingSearchActionButton(
                isLiquid = false,
                backdrop = backdrop,
                contentDescription = actionContentDescription,
                onClick = onActionClick,
            )
        }
    }
}
