package com.github.avbox.osc.ui.navbar

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.capsule.ContinuousCapsule
import kotlin.math.abs

private object ExpressiveNavSpec {
    val HeightDp = 56.dp
    val InsetDp = 4.dp
    val ContentHeightDp = 48.dp
    val FloatingBottomMarginDp = 16.dp
    val FloatingMaxWidthDp = 280.dp
}

@Composable
fun MaterialExpressiveNavBar(
    tabs: List<GlassTabItem>,
    selectedIndex: Int,
    onTabSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
    floating: Boolean = true,
    navInsetBottom: Dp = 0.dp,
    pageScrollFraction: Float? = null,
    showLabels: Boolean = true,
) {
    if (tabs.isEmpty()) return
    val colorScheme = MaterialTheme.colorScheme
    val solidBarColor = if (floating) colorScheme.surfaceContainerHigh else colorScheme.surfaceContainer
    val barShape: Shape = if (floating) ContinuousCapsule else RoundedCornerShape(0.dp)
    val barHeight = if (floating) ExpressiveNavSpec.HeightDp else (ExpressiveNavSpec.HeightDp + navInsetBottom)
    // 悬浮状态下依据 M3 Expressive 规范强制纯图标
    val effectiveShowLabels = if (floating) false else showLabels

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

    Box(
        modifier = modifier
            .then(
                if (floating) {
                    Modifier
                        .padding(horizontal = 24.dp)
                        .widthIn(max = ExpressiveNavSpec.FloatingMaxWidthDp)
                        .padding(bottom = navInsetBottom + ExpressiveNavSpec.FloatingBottomMarginDp)
                } else {
                    Modifier.fillMaxWidth()
                }
            ),
        contentAlignment = Alignment.Center,
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .height(barHeight),
            contentAlignment = Alignment.TopStart,
        ) {
            val density = LocalDensity.current
            val isLtr = LocalLayoutDirection.current == LayoutDirection.Ltr
            val insetPx = with(density) { ExpressiveNavSpec.InsetDp.toPx() }

            if (floating) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(ExpressiveNavSpec.HeightDp)
                        .shadow(
                            elevation = 3.dp,
                            shape = barShape,
                            spotColor = colorScheme.outline.copy(alpha = 0.2f),
                            ambientColor = colorScheme.outline.copy(alpha = 0.1f),
                        )
                        .background(solidBarColor, barShape),
                )
            } else {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(solidBarColor, barShape),
                )
            }

            val tabWidthPx = if (floating) {
                (constraints.maxWidth.toFloat() - insetPx * 2) / tabs.size
            } else {
                constraints.maxWidth.toFloat() / tabs.size
            }
            val tabWidthDp = with(density) { tabWidthPx.toDp() }

            val pillWidthPx = if (floating) tabWidthPx else with(density) { 56.dp.toPx() }
            val pillWidthDp = if (floating) tabWidthDp else 56.dp
            val pillHeightDp = if (floating) ExpressiveNavSpec.ContentHeightDp else 32.dp

            val distToTarget = abs(animatedPosition.targetValue - animatedPosition.value)
            val stretchScaleX = 1f + distToTarget.coerceIn(0f, 1f) * 0.18f

            val centerXPx = if (isLtr) {
                if (floating) insetPx + (animatedPosition.value + 0.5f) * tabWidthPx
                else (animatedPosition.value + 0.5f) * tabWidthPx
            } else {
                if (floating) constraints.maxWidth.toFloat() - insetPx - (animatedPosition.value + 0.5f) * tabWidthPx
                else constraints.maxWidth.toFloat() - (animatedPosition.value + 0.5f) * tabWidthPx
            }
            val pillTopDp = if (floating) {
                ExpressiveNavSpec.InsetDp
            } else {
                if (effectiveShowLabels) 4.dp else 12.dp
            }

            Box(
                Modifier
                    .graphicsLayer {
                        translationX = centerXPx - (pillWidthPx / 2f)
                        translationY = with(density) { pillTopDp.toPx() }
                        scaleX = stretchScaleX
                    }
                    .size(pillWidthDp, pillHeightDp)
                    .clip(ContinuousCapsule)
                    .background(colorScheme.secondaryContainer),
            )

            Row(
                Modifier
                    .fillMaxWidth()
                    .then(
                        if (floating) Modifier.padding(horizontal = ExpressiveNavSpec.InsetDp)
                        else Modifier
                    )
                    .height(ExpressiveNavSpec.HeightDp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                tabs.forEachIndexed { index, item ->
                    val selected = index == selectedIndex
                    val iconTint = if (selected) colorScheme.onSecondaryContainer else colorScheme.onSurfaceVariant
                    val labelColor = if (selected) colorScheme.onSurface else colorScheme.onSurfaceVariant
                    val iconScale by animateFloatAsState(
                        targetValue = if (selected) 1.08f else 1.0f,
                        animationSpec = spring(dampingRatio = 0.6f, stiffness = 400f),
                        label = "iconScale_$index",
                    )
                    val interactionSource = remember { MutableInteractionSource() }

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clickable(
                                interactionSource = interactionSource,
                                indication = null,
                                role = Role.Tab,
                                onClick = { onTabSelected(index) },
                            ),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = if (effectiveShowLabels) Arrangement.Top else Arrangement.Center,
                    ) {
                        if (effectiveShowLabels) {
                            Spacer(Modifier.height(4.dp))
                        }
                        Box(
                            modifier = Modifier
                                .size(
                                    width = if (floating) tabWidthDp else 56.dp,
                                    height = if (floating) ExpressiveNavSpec.ContentHeightDp else 32.dp,
                                )
                                .clip(ContinuousCapsule)
                                .then(
                                    if (floating) Modifier
                                    else Modifier.indication(
                                        interactionSource = interactionSource,
                                        indication = ripple(bounded = true),
                                    )
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                painter = painterResource(item.iconRes),
                                contentDescription = item.label,
                                tint = iconTint,
                                modifier = Modifier
                                    .size(if (effectiveShowLabels) 20.dp else 24.dp)
                                    .graphicsLayer {
                                        scaleX = iconScale
                                        scaleY = iconScale
                                    },
                            )
                        }
                        if (effectiveShowLabels) {
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = item.label,
                                fontSize = 11.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = labelColor,
                                maxLines = 1,
                                style = TextStyle(
                                    platformStyle = PlatformTextStyle(includeFontPadding = false),
                                    lineHeight = 13.sp,
                                    lineHeightStyle = LineHeightStyle(
                                        alignment = LineHeightStyle.Alignment.Center,
                                        trim = LineHeightStyle.Trim.Both,
                                    ),
                                ),
                            )
                        }
                    }
                }
            }
        }
    }
}
