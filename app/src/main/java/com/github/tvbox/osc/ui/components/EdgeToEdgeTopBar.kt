package com.github.tvbox.osc.ui.components

import com.github.tvbox.osc.ui.theme.GLASS_BACKDROP_BAND_MARGIN_DP

import android.os.Build
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.github.tvbox.osc.ui.theme.LiquidGlassState
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop

@Composable
fun appTopBarInsets(): WindowInsets =
    WindowInsets.statusBars.union(WindowInsets(top = 12.dp))

@Stable
class ChromeVisibilityController(
    private val hideThresholdPx: Float,
    private val showThresholdPx: Float,
) {
    var visible by mutableStateOf(true)
        private set

    private var accumulatedDelta = 0f

    fun show() {
        accumulatedDelta = 0f
        if (!visible) visible = true
    }

    val nestedScrollConnection = object : NestedScrollConnection {
        override fun onPostScroll(
            consumed: Offset,
            available: Offset,
            source: NestedScrollSource,
        ): Offset {
            if (source != NestedScrollSource.UserInput) return Offset.Zero
            val dy = consumed.y
            if (dy == 0f) {
                if (available.y > 0f) show()
                return Offset.Zero
            }
            if ((dy < 0f && accumulatedDelta > 0f) || (dy > 0f && accumulatedDelta < 0f)) {
                accumulatedDelta = 0f
            }
            accumulatedDelta += dy
            if (accumulatedDelta <= -hideThresholdPx) {
                if (visible) visible = false
                accumulatedDelta = 0f
            } else if (accumulatedDelta >= showThresholdPx) {
                if (!visible) visible = true
                accumulatedDelta = 0f
            }
            return Offset.Zero
        }
    }
}

@Composable
fun rememberChromeVisibilityController(): ChromeVisibilityController {
    val density = LocalDensity.current
    val hidePx = with(density) { 24.dp.toPx() }
    val showPx = with(density) { 12.dp.toPx() }
    return remember(hidePx, showPx) { ChromeVisibilityController(hidePx, showPx) }
}

internal val LocalChromeVisibilityController = compositionLocalOf<ChromeVisibilityController?> { null }

internal fun chromeTopBarEnter() =
    slideInVertically(
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 420f),
        initialOffsetY = { -it },
    ) + fadeIn(tween(180)) + scaleIn(
        initialScale = 0.94f,
        transformOrigin = TransformOrigin(0.5f, 0f),
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 420f),
    )

internal fun chromeTopBarExit() =
    slideOutVertically(
        animationSpec = spring(dampingRatio = 0.92f, stiffness = 480f),
        targetOffsetY = { -it },
    ) + fadeOut(tween(140)) + scaleOut(
        targetScale = 0.94f,
        transformOrigin = TransformOrigin(0.5f, 0f),
        animationSpec = spring(dampingRatio = 0.92f, stiffness = 480f),
    )

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppTopBarScaffold(
    titleContent: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainer,
    navigationIcon: (@Composable () -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    collapseEnabled: Boolean = true,
    enterAlways: Boolean = false,
    topBarStartInset: Dp = 0.dp,
    topScrimEnabled: Boolean = true,
    expandedHeight: Dp = 52.dp,
    content: @Composable androidx.compose.foundation.layout.BoxScope.(topPadding: androidx.compose.ui.unit.Dp, bottomPadding: androidx.compose.ui.unit.Dp) -> Unit,
) {
    val parentController = LocalChromeVisibilityController.current
    val localController = if (parentController == null) rememberChromeVisibilityController() else null
    val activeController = parentController ?: localController
    val topBarVisible = !collapseEnabled || (activeController?.visible != false)
    val glassConfig = LiquidGlassState.config
    val glassEnabled = glassConfig.controlsEnabled &&
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val glassColor by rememberUpdatedState(containerColor)
    val glassOnDraw: ContentDrawScope.() -> Unit = remember {
        { drawRect(glassColor); drawContent() }
    }
    val glassBackdrop = rememberLayerBackdrop(onDraw = glassOnDraw)
    val pauseGlassRecording = LocalTopBarGlassPauseRecording.current
    val topInset = appTopBarInsets().asPaddingValues().calculateTopPadding()
    val topPadding = topInset + expandedHeight
    val density = LocalDensity.current
    val glassBandHeight = topPadding + GLASS_BACKDROP_BAND_MARGIN_DP.dp
    val glassBounds: (Size) -> Rect? = remember(density, glassBandHeight, containerColor) {
        { size -> Rect(0f, 0f, size.width, with(density) { glassBandHeight.toPx() }) }
    }
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(containerColor)
            .then(
                if (collapseEnabled && localController != null) {
                    Modifier.nestedScroll(localController.nestedScrollConnection)
                } else {
                    Modifier
                }
            ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (glassEnabled) {
                        Modifier.layerBackdrop(glassBackdrop, glassBounds, pauseGlassRecording)
                    } else {
                        Modifier
                    }
                ),
        ) {
            content(topPadding, 0.dp)
        }
        if (topScrimEnabled) {
            TopScrim(height = topPadding)
        }
        AnimatedVisibility(
            visible = topBarVisible,
            enter = chromeTopBarEnter(),
            exit = chromeTopBarExit(),
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            CompositionLocalProvider(
                LocalTopBarGlassBackdrop provides glassBackdrop.takeIf { glassEnabled }
            ) {
                TopAppBar(
                    modifier = Modifier
                        .windowInsetsPadding(appTopBarInsets())
                        .padding(start = topBarStartInset),
                    expandedHeight = expandedHeight,
                    windowInsets = WindowInsets(0, 0, 0, 0),
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = Color.Transparent,
                        scrolledContainerColor = Color.Transparent,
                    ),
                    title = titleContent,
                    navigationIcon = {
                        if (navigationIcon != null) {
                            Box(modifier = Modifier.padding(start = 12.dp)) { navigationIcon() }
                        }
                    },
                    actions = {
                        Row(modifier = Modifier.padding(end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            actions()
                        }
                    },
                )
            }
        }
    }
}

@Composable
fun TopScrim(
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.surfaceContainer,
    height: Dp = (appTopBarInsets().asPaddingValues().calculateTopPadding() * 1.2f),
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .background(
                Brush.verticalGradient(
                    0f to color.copy(alpha = 0.95f),
                    0.5f to color.copy(alpha = 0.7f),
                    1f to Color.Transparent,
                )
            ),
    )
}

@Composable
fun TopBarActionBox(
    @DrawableRes iconRes: Int,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = MaterialTheme.colorScheme.onSurface,
    fallbackColor: Color = MaterialTheme.colorScheme.surfaceBright,
) {
    val glassEnabled = LiquidGlassState.config.navbarEnabled &&
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    if (!glassEnabled && fallbackColor == MaterialTheme.colorScheme.surfaceBright) {
        val interactionSource = remember { MutableInteractionSource() }
        IconButton(
            onClick = onClick,
            interactionSource = interactionSource,
            modifier = modifier
                .size(40.dp)
                .pressScale(interactionSource, pressedScale = 0.88f),
        ) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = contentDescription,
                tint = tint,
                modifier = Modifier.size(22.dp),
            )
        }
    } else {
        Box(
            modifier = modifier
                .size(40.dp)
                .glassTopBarSurface(CircleShape, fallbackColor)
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = contentDescription,
                tint = tint,
                modifier = Modifier.size(22.dp),
            )
        }
    }
}
