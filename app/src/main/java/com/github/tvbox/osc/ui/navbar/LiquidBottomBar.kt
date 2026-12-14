package com.github.tvbox.osc.ui.navbar

import android.content.res.Configuration
import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseOut
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.MutatorMutex
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.fastCoerceIn
import androidx.compose.ui.util.fastFirstOrNull
import androidx.compose.ui.util.fastRoundToInt
import androidx.compose.ui.util.lerp
import com.github.tvbox.osc.ui.theme.AppThemeState
import com.github.tvbox.osc.ui.theme.LiquidGlassState
import com.github.tvbox.osc.ui.theme.cardContainer
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.RuntimeShader
import com.kyant.backdrop.asComposeShader
import com.kyant.backdrop.backdrops.emptyBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberCombinedBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.colorControls
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.highlight.HighlightStyle
import com.kyant.backdrop.isRuntimeShaderSupported
import com.kyant.backdrop.shadow.InnerShadow
import com.kyant.backdrop.shadow.Shadow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.android.awaitFrame
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.sign

private val Capsule: Shape = RoundedCornerShape(percent = 50)

object LiquidBarSpec {
    const val HeightDp: Int = 52
    const val InsetDp: Int = 3
    const val TopInsetDp: Int = 6
    const val FloatingBottomMarginDp: Int = 16
    const val ContentHeightDp: Int = HeightDp - InsetDp * 2
    const val PressedHeightDp: Int = 57
    const val HorizontalMarginDp: Int = 24
    const val FloatingMaxWidthDp: Int = 224
    const val OccupiedHeightDp: Int = HeightDp + TopInsetDp
    const val FloatingTotalHeightDp: Int = HeightDp + TopInsetDp + FloatingBottomMarginDp
    const val IconTextGapDp: Int = 0
    const val IconSizeDp: Int = 22
    const val IconOnlySizeDp: Int = 24
    const val LabelFontSizeSp: Float = 10.5f
    const val LabelLineHeightSp: Float = 12f
}

data class BottomBarTabItem(
    val iconRes: Int,
    val title: String,
)

private suspend fun PointerInputScope.liquidInspectDragGestures(
    onDragStart: (down: PointerInputChange) -> Unit = {},
    onDragEnd: (change: PointerInputChange) -> Unit = {},
    onDragCancel: () -> Unit = {},
    onDrag: (change: PointerInputChange, dragAmount: Offset) -> Unit,
) {
    awaitEachGesture {
        val initialDown = awaitFirstDown(false, PointerEventPass.Initial)
        val down = awaitFirstDown(false)
        val drag = initialDown

        onDragStart(down)
        onDrag(drag, Offset.Zero)
        val upEvent = drag(
            pointerId = drag.id,
            onDrag = { onDrag(it, it.positionChange()) },
        )
        if (upEvent == null) {
            onDragCancel()
        } else {
            onDragEnd(upEvent)
        }
    }
}

private suspend inline fun AwaitPointerEventScope.drag(
    pointerId: PointerId,
    onDrag: (PointerInputChange) -> Unit,
): PointerInputChange? {
    val isPointerUp = currentEvent.changes.fastFirstOrNull { it.id == pointerId }?.pressed != true
    if (isPointerUp) return null
    var pointer = pointerId
    while (true) {
        val change = awaitDragOrUp(pointer) ?: return null
        if (change.isConsumed) return null
        if (change.changedToUpIgnoreConsumed()) return change
        onDrag(change)
        pointer = change.id
    }
}

private suspend inline fun AwaitPointerEventScope.awaitDragOrUp(
    pointerId: PointerId,
): PointerInputChange? {
    var pointer = pointerId
    while (true) {
        val event = awaitPointerEvent()
        val dragEvent = event.changes.fastFirstOrNull { it.id == pointer } ?: return null
        if (dragEvent.changedToUpIgnoreConsumed()) {
            val otherDown = event.changes.fastFirstOrNull { it.pressed }
            if (otherDown == null) {
                return dragEvent
            } else {
                pointer = otherDown.id
            }
        } else {
            val hasDragged = dragEvent.previousPosition != dragEvent.position
            if (hasDragged) return dragEvent
        }
    }
}

private class LiquidInteractiveHighlight(
    val animationScope: CoroutineScope,
    val position: (size: Size, offset: Offset) -> Offset = { _, offset -> offset },
) {
    private val pressProgressAnimationSpec = spring(0.5f, 300f, 0.001f)
    private val positionAnimationSpec = spring(0.5f, 300f, Offset.VisibilityThreshold)

    private val pressProgressAnimation = Animatable(0f, 0.001f)
    private val positionAnimation = Animatable(Offset.Zero, Offset.VectorConverter, Offset.VisibilityThreshold)

    private var startPosition = Offset.Zero
    val pressProgress: Float get() = pressProgressAnimation.value
    val offset: Offset get() = positionAnimation.value - startPosition

    private val shader = if (isRuntimeShaderSupported()) {
        RuntimeShader(
            """
uniform float2 size;
layout(color) uniform half4 color;
uniform float radius;
uniform float2 position;

half4 main(float2 coord) {
    float dist = distance(coord, position);
    float intensity = smoothstep(radius, radius * 0.5, dist);
    return color * intensity;
}""",
        )
    } else {
        null
    }

    val modifier: Modifier = Modifier.drawWithContent {
        val progress = pressProgressAnimation.value
        if (progress > 0f) {
            if (shader != null) {
                drawRect(
                    Color.White.copy(0.08f * progress),
                    blendMode = BlendMode.Plus,
                )
                shader.apply {
                    val pos = position(size, positionAnimation.value)
                    setFloatUniform("size", size.width, size.height)
                    setColorUniform("color", Color.White.copy(0.15f * progress))
                    setFloatUniform("radius", size.minDimension * 1.5f)
                    setFloatUniform(
                        "position",
                        pos.x.fastCoerceIn(0f, size.width),
                        pos.y.fastCoerceIn(0f, size.height),
                    )
                }
                drawRect(
                    ShaderBrush(shader.asComposeShader()),
                    blendMode = BlendMode.Plus,
                )
            } else {
                drawRect(
                    Color.White.copy(0.20f * progress),
                    blendMode = BlendMode.Plus,
                )
            }
        }
        drawContent()
    }

    val gestureModifier: Modifier = Modifier.pointerInput(animationScope) {
        liquidInspectDragGestures(
            onDragStart = { down ->
                startPosition = down.position
                animationScope.launch {
                    launch { pressProgressAnimation.animateTo(1f, pressProgressAnimationSpec) }
                    launch { positionAnimation.snapTo(startPosition) }
                }
            },
            onDragEnd = {
                animationScope.launch {
                    launch { pressProgressAnimation.animateTo(0f, pressProgressAnimationSpec) }
                    launch { positionAnimation.animateTo(startPosition, positionAnimationSpec) }
                }
            },
            onDragCancel = {
                animationScope.launch {
                    launch { pressProgressAnimation.animateTo(0f, pressProgressAnimationSpec) }
                    launch { positionAnimation.animateTo(startPosition, positionAnimationSpec) }
                }
            },
        ) { change, _ ->
            animationScope.launch { positionAnimation.snapTo(change.position) }
        }
    }
}

private class LiquidDampedDragAnimation(
    private val animationScope: CoroutineScope,
    val initialValue: Float,
    val valueRange: ClosedRange<Float>,
    val visibilityThreshold: Float,
    val initialScale: Float,
    val pressedScale: Float,
    var onDragStarted: (LiquidDampedDragAnimation.(position: Offset) -> Unit)? = null,
    var onDragStopped: (LiquidDampedDragAnimation.() -> Unit)? = null,
    var onDrag: (LiquidDampedDragAnimation.(size: IntSize, dragAmount: Offset) -> Unit)? = null,
) {
    private val valueAnimationSpec = spring(1f, 1000f, visibilityThreshold)
    private val velocityAnimationSpec = spring(0.5f, 300f, visibilityThreshold * 10f)
    private val pressProgressAnimationSpec = spring(1f, 1000f, 0.001f)
    private val scaleXAnimationSpec = spring(0.6f, 250f, 0.001f)
    private val scaleYAnimationSpec = spring(0.7f, 250f, 0.001f)

    private val valueAnimation = Animatable(initialValue, visibilityThreshold)
    private val velocityAnimation = Animatable(0f, 0.001f)
    private val pressProgressAnimation = Animatable(0f, 0.001f)
    private val scaleXAnimation = Animatable(initialScale, 0.001f)
    private val scaleYAnimation = Animatable(initialScale, 0.001f)

    private val mutatorMutex = MutatorMutex()
    private val velocityTracker = VelocityTracker()

    val value: Float get() = valueAnimation.value
    val progress: Float get() = (value - valueRange.start) / (valueRange.endInclusive - valueRange.start)
    val targetValue: Float get() = valueAnimation.targetValue
    val pressProgress: Float get() = pressProgressAnimation.value
    val scaleX: Float get() = scaleXAnimation.value
    val scaleY: Float get() = scaleYAnimation.value
    val velocity: Float get() = velocityAnimation.value

    val modifier: Modifier = Modifier.pointerInput(Unit) {
        liquidInspectDragGestures(
            onDragStart = { down ->
                onDragStarted?.invoke(this@LiquidDampedDragAnimation, down.position)
                press()
            },
            onDragEnd = {
                onDragStopped?.invoke(this@LiquidDampedDragAnimation)
                release()
            },
            onDragCancel = {
                onDragStopped?.invoke(this@LiquidDampedDragAnimation)
                release()
            },
        ) { _, dragAmount ->
            onDrag?.invoke(this@LiquidDampedDragAnimation, size, dragAmount)
        }
    }

    fun press() {
        velocityTracker.resetTracking()
        animationScope.launch {
            launch { pressProgressAnimation.animateTo(1f, pressProgressAnimationSpec) }
            launch { scaleXAnimation.animateTo(pressedScale, scaleXAnimationSpec) }
            launch { scaleYAnimation.animateTo(pressedScale, scaleYAnimationSpec) }
        }
    }

    fun release() {
        animationScope.launch {
            awaitFrame()
            if (value != targetValue) {
                val threshold = (valueRange.endInclusive - valueRange.start) * 0.025f
                snapshotFlow { valueAnimation.value }
                    .filter { abs(it - valueAnimation.targetValue) < threshold }
                    .first()
            }
            launch { pressProgressAnimation.animateTo(0f, pressProgressAnimationSpec) }
            launch { scaleXAnimation.animateTo(initialScale, scaleXAnimationSpec) }
            launch { scaleYAnimation.animateTo(initialScale, scaleYAnimationSpec) }
            if (velocity != 0f) {
                launch { velocityAnimation.animateTo(0f, velocityAnimationSpec) }
            }
        }
    }

    fun updateValue(value: Float) {
        val target = value.coerceIn(valueRange)
        animationScope.launch {
            launch {
                valueAnimation.animateTo(target, valueAnimationSpec) { updateVelocity() }
                if (velocity != 0f) {
                    velocityAnimation.animateTo(0f, velocityAnimationSpec)
                }
            }
        }
    }

    fun animateToValue(value: Float) {
        animationScope.launch {
            mutatorMutex.mutate {
                press()
                val target = value.coerceIn(valueRange)
                launch { valueAnimation.animateTo(target, valueAnimationSpec) }
                if (velocity != 0f) {
                    launch { velocityAnimation.animateTo(0f, velocityAnimationSpec) }
                }
                release()
            }
        }
    }

    private fun updateVelocity() {
        velocityTracker.addPosition(
            System.currentTimeMillis(),
            Offset(value, 0f),
        )
        val targetVelocity = velocityTracker.calculateVelocity().x / (valueRange.endInclusive - valueRange.start)
        animationScope.launch { velocityAnimation.animateTo(targetVelocity, velocityAnimationSpec) }
    }
}

internal val LocalLiquidBottomTabScale = staticCompositionLocalOf { { 1f } }

@Composable
fun RowScope.LiquidBottomTab(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val scale = LocalLiquidBottomTabScale.current
    Column(
        modifier
            .clip(Capsule)
            .clickable(
                interactionSource = null,
                indication = null,
                role = Role.Tab,
                onClick = onClick,
            )
            .fillMaxHeight()
            .weight(1f)
            .graphicsLayer {
                val s = scale()
                scaleX = s
                scaleY = s
            },
        verticalArrangement = Arrangement.spacedBy(LiquidBarSpec.IconTextGapDp.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
        content = content,
    )
}

@Composable
fun LiquidBottomTabs(
    selectedTabIndex: () -> Int,
    onTabSelected: (index: Int) -> Unit,
    backdrop: Backdrop,
    tabsCount: Int,
    modifier: Modifier = Modifier,
    floating: Boolean = true,
    navInsetBottom: Dp = 0.dp,
    pageScrollFraction: Float? = null,
    isLiquid: Boolean = true,
    content: @Composable RowScope.() -> Unit,
) {
    val isLightTheme = !AppThemeState.isDark(isSystemInDarkTheme())
    val accentColor = MaterialTheme.colorScheme.primary
    val effectiveLiquid = isLiquid && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val containerColor = if (isLightTheme) Color(0x66FAFAFA) else Color(0x66121212)
    val barShape: Shape = if (floating) Capsule else RoundedCornerShape(0.dp)
    val barHeight = if (floating) LiquidBarSpec.HeightDp.dp else (LiquidBarSpec.HeightDp.dp + navInsetBottom)

    val glassConfig = LiquidGlassState.config
    val blurRadiusDp = glassConfig.blurDp
    val refractionHeightDp = glassConfig.distortionDp.coerceAtLeast(10f)
    val refractionAmountDp = (glassConfig.distortionDp * 0.7f).coerceAtLeast(8f)
    val dispersion = glassConfig.dispersion

    val tabsBackdrop = rememberLayerBackdrop()

    BoxWithConstraints(
        modifier,
        contentAlignment = Alignment.CenterStart,
    ) {
        val density = LocalDensity.current
        val blurRadiusPx = with(density) { blurRadiusDp.dp.toPx() }
        val refractionHeightPx = with(density) { refractionHeightDp.dp.toPx() }
        val refractionAmountPx = with(density) { refractionAmountDp.dp.toPx() }

        val tabWidth = with(density) {
            (constraints.maxWidth.toFloat() - 8f.dp.toPx()) / tabsCount
        }
        val currentTabWidth by rememberUpdatedState(tabWidth)

        val offsetAnimation = remember { Animatable(0f) }
        val panelOffset by remember(density, constraints.maxWidth) {
            derivedStateOf {
                val fraction = (offsetAnimation.value / constraints.maxWidth).fastCoerceIn(-1f, 1f)
                with(density) {
                    4f.dp.toPx() * fraction.sign * EaseOut.transform(abs(fraction))
                }
            }
        }

        val isLtr = LocalLayoutDirection.current == LayoutDirection.Ltr
        val animationScope = rememberCoroutineScope()
        val currentSelectedTabIndex by rememberUpdatedState(selectedTabIndex)
        val currentOnTabSelected by rememberUpdatedState(onTabSelected)
        var isDraggingSlider by remember { mutableStateOf(false) }
        var pendingDragTargetTab by remember { mutableIntStateOf(-1) }
        val dampedDragAnimation = remember(animationScope) {
            LiquidDampedDragAnimation(
                animationScope = animationScope,
                initialValue = selectedTabIndex().toFloat(),
                valueRange = 0f..(tabsCount - 1).toFloat(),
                visibilityThreshold = 0.001f,
                initialScale = 1f,
                pressedScale = LiquidBarSpec.PressedHeightDp.toFloat() / LiquidBarSpec.ContentHeightDp.toFloat(),
            )
        }

        dampedDragAnimation.onDragStarted = { position ->
            isDraggingSlider = true
            pendingDragTargetTab = -1
            val insetPx = with(density) { 4f.dp.toPx() }
            val touchX = (position.x - insetPx).coerceIn(0f, constraints.maxWidth.toFloat() - insetPx * 2)
            val rawTab = if (tabWidth > 0f) {
                (touchX / tabWidth).toInt().coerceIn(0, tabsCount - 1)
            } else {
                0
            }
            val touchedTab = if (isLtr) rawTab else (tabsCount - 1 - rawTab)
            if (abs(targetValue - touchedTab) > 0.001f) {
                updateValue(touchedTab.toFloat())
            }
        }

        dampedDragAnimation.onDragStopped = {
            val targetIndex = targetValue.fastRoundToInt().coerceIn(0, tabsCount - 1)
            isDraggingSlider = false
            pendingDragTargetTab = targetIndex
            updateValue(targetIndex.toFloat())
            currentOnTabSelected(targetIndex)
            animationScope.launch {
                offsetAnimation.animateTo(
                    0f,
                    spring(1f, 300f, 0.5f),
                )
            }
        }

        dampedDragAnimation.onDrag = { _, dragAmount ->
            if (dragAmount.x != 0f && tabWidth > 0f) {
                updateValue(
                    (targetValue + dragAmount.x / tabWidth * if (isLtr) 1f else -1f)
                        .fastCoerceIn(0f, (tabsCount - 1).toFloat()),
                )
                animationScope.launch {
                    offsetAnimation.snapTo(offsetAnimation.value + dragAmount.x)
                }
            }
        }
        LaunchedEffect(selectedTabIndex) {
            snapshotFlow { currentSelectedTabIndex() }
                .collectLatest { index ->
                    if (pendingDragTargetTab != -1 && index != pendingDragTargetTab) {
                        pendingDragTargetTab = -1
                    }
                }
        }
        LaunchedEffect(pageScrollFraction) {
            if (pageScrollFraction != null && pageScrollFraction >= 0f) {
                if (pendingDragTargetTab != -1 && abs(pageScrollFraction - pendingDragTargetTab) < 0.01f) {
                    pendingDragTargetTab = -1
                }
                if (!isDraggingSlider && pendingDragTargetTab == -1 && dampedDragAnimation.pressProgress == 0f) {
                    dampedDragAnimation.updateValue(pageScrollFraction)
                }
            }
        }

        val interactiveHighlight = remember(animationScope) {
            LiquidInteractiveHighlight(
                animationScope = animationScope,
                position = { size, _ ->
                    Offset(
                        if (isLtr) (dampedDragAnimation.value + 0.5f) * currentTabWidth + panelOffset
                        else size.width - (dampedDragAnimation.value + 0.5f) * currentTabWidth + panelOffset,
                        size.height / 2f,
                    )
                },
            )
        }

        if (effectiveLiquid) {
            CompositionLocalProvider(
                LocalContentColor provides (if (isLightTheme) Color.Black else Color.White),
            ) {
                Row(
                    Modifier
                        .graphicsLayer {
                            translationX = panelOffset
                        }
                        .drawBackdrop(
                            backdrop = backdrop,
                            shape = { barShape },
                            effects = {
                                vibrancy()
                                blur(blurRadiusPx)
                                if (floating) {
                                    lens(
                                        refractionHeight = refractionHeightPx,
                                        refractionAmount = refractionAmountPx,
                                        depthEffect = true,
                                        chromaticAberration = dispersion,
                                    )
                                }
                            },
                            layerBlock = {
                                val progress = dampedDragAnimation.pressProgress
                                val scale = lerp(1f, 1f + 6f.dp.toPx() / size.width, progress)
                                scaleX = scale
                                scaleY = scale
                            },
                            onDrawSurface = { drawRect(containerColor) },
                        )
                        .then(interactiveHighlight.modifier)
                        .height(barHeight)
                        .fillMaxWidth()
                        .padding(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    content = content,
                )
            }

            CompositionLocalProvider(
                LocalLiquidBottomTabScale provides {
                    lerp(1f, 1.08f, dampedDragAnimation.pressProgress)
                },
                LocalContentColor provides accentColor,
            ) {
                Row(
                    Modifier
                        .clearAndSetSemantics {}
                        .alpha(0f)
                        .layerBackdrop(tabsBackdrop)
                        .graphicsLayer {
                            translationX = panelOffset
                        }
                        .drawBackdrop(
                            backdrop = backdrop,
                            shape = { barShape },
                            effects = {
                                val progress = dampedDragAnimation.pressProgress
                                vibrancy()
                                blur(blurRadiusPx)
                                if (floating) {
                                    lens(
                                        refractionHeight = refractionHeightPx * progress,
                                        refractionAmount = refractionAmountPx * progress,
                                        depthEffect = true,
                                        chromaticAberration = dispersion,
                                    )
                                }
                            },
                            highlight = {
                                val progress = dampedDragAnimation.pressProgress
                                Highlight.Default.copy(alpha = progress)
                            },
                            onDrawSurface = { drawRect(containerColor) },
                        )
                        .then(interactiveHighlight.modifier)
                        .graphicsLayer {
                            val progress = dampedDragAnimation.pressProgress
                            val scale = lerp(1f, 1f + 6f.dp.toPx() / size.width, progress)
                            scaleX = scale
                            scaleY = scale
                        }
                        .height(LiquidBarSpec.ContentHeightDp.dp)
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    content = content,
                )
            }

            Box(
                Modifier
                    .padding(horizontal = 4.dp)
                    .graphicsLayer {
                        translationX =
                            if (isLtr) dampedDragAnimation.value * tabWidth + panelOffset
                            else size.width - (dampedDragAnimation.value + 1f) * tabWidth + panelOffset
                    }
                    .drawBackdrop(
                        backdrop = rememberCombinedBackdrop(backdrop, tabsBackdrop),
                        shape = { Capsule },
                        effects = {
                            val progress = dampedDragAnimation.pressProgress
                            lens(
                                refractionHeight = (refractionHeightPx * 10f / 24f) * progress,
                                refractionAmount = (refractionAmountPx * 14f / 24f) * progress,
                                chromaticAberration = dispersion,
                            )
                        },
                        highlight = {
                            val progress = dampedDragAnimation.pressProgress
                            Highlight.Default.copy(alpha = progress)
                        },
                        shadow = {
                            val progress = dampedDragAnimation.pressProgress
                            Shadow(alpha = progress)
                        },
                        innerShadow = {
                            val progress = dampedDragAnimation.pressProgress
                            InnerShadow(
                                radius = 8.dp * progress,
                                alpha = progress,
                            )
                        },
                        layerBlock = {
                            scaleX = dampedDragAnimation.scaleX
                            scaleY = dampedDragAnimation.scaleY
                            val velocity = dampedDragAnimation.velocity / 10f
                            scaleX /= 1f - (velocity * 0.75f).fastCoerceIn(-0.08f, 0.08f)
                            scaleY *= 1f - (velocity * 0.25f).fastCoerceIn(-0.08f, 0.08f)
                        },
                        onDrawBackdrop = { drawBackdrop ->
                            val _pos = dampedDragAnimation.value + panelOffset
                            drawBackdrop()
                        },
                        onDrawSurface = {
                            val progress = dampedDragAnimation.pressProgress
                            drawRect(
                                if (isLightTheme) Color.Black.copy(0.1f)
                                else Color.White.copy(0.1f),
                                alpha = 1f - progress,
                            )
                            drawRect(Color.Black.copy(alpha = 0.03f * progress))
                        },
                    )
                    .height(LiquidBarSpec.ContentHeightDp.dp)
                    .fillMaxWidth(1f / tabsCount),
            )

            Box(
                Modifier
                    .fillMaxWidth()
                    .height(barHeight)
                    .then(interactiveHighlight.gestureModifier)
                    .then(dampedDragAnimation.modifier),
            )
        } else {
            Row(
                Modifier
                    .height(barHeight)
                    .fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                content = content,
            )
        }
    }
}

@Composable
internal fun Modifier.m3eFrostedSurface(
    backdrop: Backdrop,
    shape: Shape,
    baseColor: Color,
    floating: Boolean,
    baseAlpha: Float = if (floating) 0.4f else 0.55f,
    minAlpha: Float = if (floating) 0.12f else 0.28f,
): Modifier {
    val glassConfig = LiquidGlassState.config
    val frostedEnabled = glassConfig.controlsEnabled &&
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
        backdrop !== emptyBackdrop()
    if (!frostedEnabled) {
        return this.background(baseColor, shape)
    }
    val blurPx = with(LocalDensity.current) { glassConfig.activeBlurDp.dp.toPx() }
    val containerAlpha = (baseAlpha * glassConfig.containerAlphaScale).coerceIn(minAlpha, 0.92f)
    val surfaceColor = baseColor.copy(alpha = containerAlpha)
    val isDark = AppThemeState.isDark(isSystemInDarkTheme())
    val borderColor = MaterialTheme.colorScheme.outlineVariant.copy(
        alpha = if (isDark) 0.35f else 0.18f,
    )
    val m3eBorder = Highlight(
        width = 0.5.dp,
        blurRadius = 0.dp,
        style = HighlightStyle.Plain(
            color = borderColor,
            blendMode = DrawScope.DefaultBlendMode,
        ),
    )
    return this.drawBackdrop(
        backdrop = backdrop,
        shape = { shape },
        effects = {
            colorControls(
                brightness = glassConfig.contentBrightness,
                contrast = glassConfig.contentContrast,
                saturation = glassConfig.contentSaturation,
            )
            if (blurPx > 0f) {
                blur(blurPx)
            }
        },
        highlight = if (floating) ({ m3eBorder }) else null,
        shadow = null,
        onDrawSurface = { drawRect(surfaceColor) },
    )
}

@Composable
fun MaterialExpressiveBottomTabs(
    tabs: List<BottomBarTabItem>,
    selectedIndex: Int,
    onTabSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
    floating: Boolean = true,
    navInsetBottom: Dp = 0.dp,
    backdrop: Backdrop = emptyBackdrop(),
    pageScrollFraction: Float? = null,
    showLabels: Boolean = true,
) {
    val colorScheme = MaterialTheme.colorScheme
    val baseBarColor = if (floating) colorScheme.cardContainer else colorScheme.surfaceContainer
    val glassConfig = LiquidGlassState.config
    val frostedActive = glassConfig.controlsEnabled &&
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
        backdrop !== emptyBackdrop()
    val pillBaseColor = colorScheme.primary
    val barShape: Shape = if (floating) Capsule else RoundedCornerShape(0.dp)
    val barHeight = if (floating) LiquidBarSpec.HeightDp.dp else (LiquidBarSpec.HeightDp.dp + navInsetBottom)
    val effectiveShowLabels = if (floating) false else showLabels

    val animatedPosition = remember { Animatable(selectedIndex.toFloat()) }
    var isProgrammaticClick by remember { mutableStateOf(false) }

    LaunchedEffect(selectedIndex) {
        if (abs(animatedPosition.value - selectedIndex.toFloat()) > 0.001f) {
            isProgrammaticClick = true
            animatedPosition.animateTo(
                targetValue = selectedIndex.toFloat(),
                animationSpec = spring(
                    dampingRatio = 0.8f,
                    stiffness = 380f,
                ),
            )
            isProgrammaticClick = false
        }
    }

    LaunchedEffect(pageScrollFraction) {
        if (!isProgrammaticClick && pageScrollFraction != null && pageScrollFraction >= 0f) {
            animatedPosition.snapTo(pageScrollFraction)
        }
    }

    BoxWithConstraints(
        modifier = modifier.height(barHeight),
        contentAlignment = Alignment.TopStart,
    ) {
        val density = LocalDensity.current
        val isLtr = LocalLayoutDirection.current == LayoutDirection.Ltr
        val insetPx = with(density) { LiquidBarSpec.InsetDp.dp.toPx() }
        val frostedModifier = Modifier.m3eFrostedSurface(
            backdrop = backdrop,
            shape = barShape,
            baseColor = baseBarColor,
            floating = floating,
        )

        if (floating) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(LiquidBarSpec.HeightDp.dp)
                    .shadow(
                        elevation = 3.dp,
                        shape = barShape,
                        spotColor = colorScheme.outline.copy(alpha = 0.2f),
                        ambientColor = colorScheme.outline.copy(alpha = 0.1f),
                    )
                    .then(frostedModifier),
            )
        } else {
            Box(
                Modifier
                    .fillMaxSize()
                    .then(frostedModifier),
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
        val pillHeightDp = if (floating) LiquidBarSpec.ContentHeightDp.dp else 32.dp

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
            LiquidBarSpec.InsetDp.dp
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
                .m3eFrostedSurface(
                    backdrop = backdrop,
                    shape = Capsule,
                    baseColor = pillBaseColor,
                    floating = true,
                    baseAlpha = 0.75f,
                    minAlpha = 0.48f,
                ),
        )

        val unselectedColor = if (frostedActive) {
            val boost = (0.35f + glassConfig.translucency * 0.5f).coerceIn(0.35f, 0.85f)
            androidx.compose.ui.graphics.lerp(colorScheme.onSurfaceVariant, colorScheme.onSurface, boost)
        } else {
            colorScheme.onSurfaceVariant
        }

        Row(
            Modifier
                .fillMaxWidth()
                .then(
                    if (floating) Modifier.padding(horizontal = LiquidBarSpec.InsetDp.dp)
                    else Modifier,
                )
                .height(LiquidBarSpec.HeightDp.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            tabs.forEachIndexed { index, item ->
                val selected = index == selectedIndex
                val selectedIconTint = colorScheme.onPrimary
                val iconTint = if (selected) selectedIconTint else unselectedColor
                val selectedLabelColor = if (floating) colorScheme.onPrimary else colorScheme.primary
                val labelColor = if (selected) selectedLabelColor else unselectedColor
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
                        .then(
                            if (floating) Modifier.clip(Capsule)
                            else Modifier,
                        )
                        .clickable(
                            interactionSource = interactionSource,
                            indication = null,
                            role = Role.Tab,
                            onClick = { onTabSelected(index) },
                        ),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = if (floating) {
                        Arrangement.spacedBy(LiquidBarSpec.IconTextGapDp.dp, Alignment.CenterVertically)
                    } else if (effectiveShowLabels) {
                        Arrangement.Top
                    } else {
                        Arrangement.Center
                    },
                ) {
                    val iconSize = (if (effectiveShowLabels) LiquidBarSpec.IconSizeDp else LiquidBarSpec.IconOnlySizeDp).dp
                    if (floating) {
                        Icon(
                            painter = painterResource(item.iconRes),
                            contentDescription = item.title,
                            tint = iconTint,
                            modifier = Modifier
                                .size(iconSize)
                                .graphicsLayer {
                                    scaleX = iconScale
                                    scaleY = iconScale
                                },
                        )
                    } else {
                        if (effectiveShowLabels) {
                            Spacer(Modifier.height(4.dp))
                        }
                        Box(
                            modifier = Modifier
                                .size(width = 56.dp, height = 32.dp)
                                .clip(Capsule)
                                .indication(
                                    interactionSource = interactionSource,
                                    indication = ripple(bounded = true),
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                painter = painterResource(item.iconRes),
                                contentDescription = item.title,
                                tint = iconTint,
                                modifier = Modifier
                                    .size(iconSize)
                                    .graphicsLayer {
                                        scaleX = iconScale
                                        scaleY = iconScale
                                    },
                            )
                        }
                    }
                    if (effectiveShowLabels) {
                        if (!floating) {
                            Spacer(Modifier.height(2.dp))
                        }
                        Text(
                            text = item.title,
                            fontSize = LiquidBarSpec.LabelFontSizeSp.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            color = labelColor,
                            maxLines = 1,
                            style = TextStyle(
                                platformStyle = PlatformTextStyle(
                                    includeFontPadding = false,
                                ),
                                lineHeight = LiquidBarSpec.LabelLineHeightSp.sp,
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

@Composable
fun LiquidBottomBar(
    tabs: List<BottomBarTabItem>,
    selectedIndex: Int,
    onTabSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
    floating: Boolean = true,
    showLabels: Boolean = true,
    isLiquid: Boolean = false,
    navInsetBottom: Dp = 0.dp,
    backdrop: Backdrop = emptyBackdrop(),
    pageScrollFraction: Float? = null,
    showActionButton: Boolean = false,
    onActionClick: (() -> Unit)? = null,
    actionContentDescription: String? = null,
) {
    if (tabs.isEmpty()) return
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    val effectiveFloating = floating || isLandscape
    val effectiveLiquid = isLiquid && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    if (effectiveFloating) {
        Row(
            modifier = modifier
                .padding(horizontal = LiquidBarSpec.HorizontalMarginDp.dp)
                .padding(
                    top = LiquidBarSpec.TopInsetDp.dp,
                    bottom = navInsetBottom + LiquidBarSpec.FloatingBottomMarginDp.dp,
                )
                .graphicsLayer { clip = false },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Box(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .widthIn(max = LiquidBarSpec.FloatingMaxWidthDp.dp)
                    .graphicsLayer { clip = false },
                contentAlignment = Alignment.Center,
            ) {
                LiquidBottomBarContent(
                    tabs = tabs,
                    selectedIndex = selectedIndex,
                    onTabSelected = onTabSelected,
                    floating = true,
                    showLabels = showLabels,
                    effectiveLiquid = effectiveLiquid,
                    navInsetBottom = 0.dp,
                    backdrop = backdrop,
                    pageScrollFraction = pageScrollFraction,
                )
            }
            AnimatedVisibility(
                visible = showActionButton && onActionClick != null,
                enter = fadeIn(tween(180)) +
                    expandHorizontally(
                        expandFrom = Alignment.Start,
                        clip = false,
                        animationSpec = spring(0.85f, 420f),
                    ) +
                    scaleIn(initialScale = 0.72f, animationSpec = spring(0.75f, 450f)),
                exit = fadeOut(tween(140)) +
                    shrinkHorizontally(
                        shrinkTowards = Alignment.Start,
                        clip = false,
                        animationSpec = tween(160),
                    ) +
                    scaleOut(targetScale = 0.72f, animationSpec = tween(140)),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Spacer(Modifier.width(10.dp))
                    FloatingSearchActionButton(
                        isLiquid = effectiveLiquid,
                        backdrop = backdrop,
                        contentDescription = actionContentDescription,
                        onClick = { onActionClick?.invoke() },
                    )
                }
            }
        }
    } else {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .graphicsLayer { clip = false },
            contentAlignment = Alignment.Center,
        ) {
            LiquidBottomBarContent(
                tabs = tabs,
                selectedIndex = selectedIndex,
                onTabSelected = onTabSelected,
                floating = false,
                showLabels = showLabels,
                effectiveLiquid = effectiveLiquid,
                navInsetBottom = navInsetBottom,
                backdrop = backdrop,
                pageScrollFraction = pageScrollFraction,
            )
        }
    }
}

@Composable
private fun LiquidBottomBarContent(
    tabs: List<BottomBarTabItem>,
    selectedIndex: Int,
    onTabSelected: (Int) -> Unit,
    floating: Boolean,
    showLabels: Boolean,
    effectiveLiquid: Boolean,
    navInsetBottom: Dp,
    backdrop: Backdrop,
    pageScrollFraction: Float?,
) {
    if (effectiveLiquid) {
        LiquidBottomTabs(
            selectedTabIndex = { selectedIndex },
            onTabSelected = onTabSelected,
            backdrop = backdrop,
            tabsCount = tabs.size,
            modifier = Modifier.fillMaxWidth(),
            floating = floating,
            navInsetBottom = navInsetBottom,
            pageScrollFraction = pageScrollFraction,
            isLiquid = true,
        ) {
            tabs.forEachIndexed { index, item ->
                LiquidBottomTab(onClick = { onTabSelected(index) }) {
                    Icon(
                        painter = painterResource(item.iconRes),
                        contentDescription = item.title,
                        tint = LocalContentColor.current,
                        modifier = Modifier.size((if (showLabels) LiquidBarSpec.IconSizeDp else LiquidBarSpec.IconOnlySizeDp).dp),
                    )
                    if (showLabels) {
                        Text(
                            text = item.title,
                            fontSize = LiquidBarSpec.LabelFontSizeSp.sp,
                            fontWeight = FontWeight.Medium,
                            color = LocalContentColor.current,
                            maxLines = 1,
                            style = TextStyle(
                                platformStyle = PlatformTextStyle(
                                    includeFontPadding = false,
                                ),
                                lineHeight = LiquidBarSpec.LabelLineHeightSp.sp,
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
    } else {
        MaterialExpressiveBottomTabs(
            tabs = tabs,
            selectedIndex = selectedIndex,
            onTabSelected = onTabSelected,
            modifier = Modifier.fillMaxWidth(),
            floating = floating,
            navInsetBottom = navInsetBottom,
            backdrop = backdrop,
            pageScrollFraction = pageScrollFraction,
            showLabels = showLabels,
        )
    }
}

@Composable
internal fun FloatingSearchActionButton(
    isLiquid: Boolean,
    backdrop: Backdrop,
    contentDescription: String?,
    onClick: () -> Unit,
) {
    val isLightTheme = !AppThemeState.isDark(isSystemInDarkTheme())
    val buttonSize = LiquidBarSpec.HeightDp.dp
    if (isLiquid) {
        val density = LocalDensity.current
        val glassConfig = LiquidGlassState.config
        val blurRadiusPx = with(density) { glassConfig.blurDp.dp.toPx() }
        val refractionHeightPx = with(density) { glassConfig.distortionDp.coerceAtLeast(10f).dp.toPx() }
        val refractionAmountPx = with(density) { (glassConfig.distortionDp * 0.7f).coerceAtLeast(8f).dp.toPx() }
        val containerColor = if (isLightTheme) Color(0x66FAFAFA) else Color(0x66121212)
        val iconTint = if (isLightTheme) Color.Black else Color.White
        Box(
            modifier = Modifier
                .size(buttonSize)
                .drawBackdrop(
                    backdrop = backdrop,
                    shape = { Capsule },
                    effects = {
                        vibrancy()
                        blur(blurRadiusPx)
                        lens(
                            refractionHeight = refractionHeightPx,
                            refractionAmount = refractionAmountPx,
                            depthEffect = true,
                            chromaticAberration = glassConfig.dispersion,
                        )
                    },
                    onDrawSurface = { drawRect(containerColor) },
                )
                .clip(Capsule)
                .clickable(role = Role.Button, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Filled.Search,
                contentDescription = contentDescription,
                tint = iconTint,
                modifier = Modifier.size(22.dp),
            )
        }
    } else {
        val colorScheme = MaterialTheme.colorScheme
        val interactionSource = remember { MutableInteractionSource() }
        Box(
            modifier = Modifier
                .size(buttonSize)
                .shadow(
                    elevation = 3.dp,
                    shape = Capsule,
                    spotColor = colorScheme.outline.copy(alpha = 0.2f),
                    ambientColor = colorScheme.outline.copy(alpha = 0.1f),
                )
                .m3eFrostedSurface(
                    backdrop = backdrop,
                    shape = Capsule,
                    baseColor = colorScheme.cardContainer,
                    floating = true,
                )
                .clip(Capsule)
                .clickable(
                    interactionSource = interactionSource,
                    indication = ripple(bounded = true),
                    role = Role.Button,
                    onClick = onClick,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Filled.Search,
                contentDescription = contentDescription,
                tint = colorScheme.onSurface,
                modifier = Modifier.size(22.dp),
            )
        }
    }
}
