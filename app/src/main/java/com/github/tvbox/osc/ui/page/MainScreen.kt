@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.github.tvbox.osc.ui.page

import com.github.tvbox.osc.api.AppBootstrap
import android.app.Activity
import android.content.Intent
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.runtime.saveable.rememberSaveable
import com.github.tvbox.osc.ui.SearchScreen
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ShortNavigationBar
import androidx.compose.material3.ShortNavigationBarItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.rememberLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.github.tvbox.osc.R
import com.github.tvbox.osc.server.ControlManager
import com.github.tvbox.osc.ui.LivePlayActivity
import com.github.tvbox.osc.ui.LiveTabPage
import com.github.tvbox.osc.ui.components.AVBoxAlertDialog
import com.github.tvbox.osc.ui.components.LastViewedTip
import com.github.tvbox.osc.ui.components.LocalChromeVisibilityController
import com.github.tvbox.osc.ui.components.LocalTopBarGlassPauseRecording
import com.github.tvbox.osc.ui.components.rememberChromeVisibilityController
import com.github.tvbox.osc.ui.components.LocalSheetDismissThen
import com.github.tvbox.osc.ui.components.LocalSheetHost
import com.github.tvbox.osc.ui.components.SheetHost
import com.github.tvbox.osc.ui.components.SheetHostState
import com.github.tvbox.osc.ui.currentWindowWidthClass
import com.github.tvbox.osc.ui.navbar.BottomBarTabItem
import com.github.tvbox.osc.ui.navbar.FloatingNavBar
import com.github.tvbox.osc.ui.navbar.FloatingSearchActionButton
import com.github.tvbox.osc.ui.navbar.GlassTabItem
import com.github.tvbox.osc.ui.navbar.LiquidBarSpec
import com.github.tvbox.osc.ui.navbar.LiquidBottomBar
import com.github.tvbox.osc.ui.navbar.MaterialExpressiveVerticalRail
import com.github.tvbox.osc.ui.navbar.NavAxis
import com.github.tvbox.osc.ui.navbar.NavMetrics
import com.github.tvbox.osc.ui.navbar.m3eFrostedSurface
import com.github.tvbox.osc.ui.settings.UiSettingsState
import com.github.tvbox.osc.ui.theme.LiquidGlassState
import com.github.tvbox.osc.util.ActivityStack
import com.github.tvbox.osc.boot.BootGuard
import com.github.tvbox.osc.util.HomeSettings
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import kotlinx.coroutines.launch

private enum class AppTab(@StringRes val labelRes: Int, @DrawableRes val icon: Int) {
    HOME(R.string.tab_home, R.drawable.ic_lucide_house),
    LIVE(R.string.common_live, R.drawable.ic_lucide_tv),
    SETTINGS(R.string.tab_mine, R.drawable.ic_lucide_circle_user),
}

@Composable
fun MainScreen() {
    LaunchedEffect(Unit) { AppBootstrap.start() }
    val boot by AppBootstrap.state.collectAsState()
    Box(modifier = Modifier.fillMaxSize()) {
        MainContent()
        if (boot is AppBootstrap.Boot.Error) {
            BootErrorDialog((boot as AppBootstrap.Boot.Error).msg)
        }
    }
}

@Composable
private fun BootErrorDialog(msg: String) {
    AVBoxAlertDialog(
        onDismissRequest = {},
        dismissible = false,
        title = { Text(stringResource(R.string.config_load_failed)) },
        text = { Text(msg) },
        confirmButton = {
            val dismissThen = LocalSheetDismissThen.current
            TextButton(onClick = { dismissThen { AppBootstrap.retry() } }) {
                Text(stringResource(R.string.common_retry))
            }
        },
        dismissButton = {
            val dismissThen = LocalSheetDismissThen.current
            TextButton(onClick = { dismissThen { AppBootstrap.continueOffline() } }) {
                Text(stringResource(R.string.common_cancel))
            }
        },
    )
}

@Composable
private fun MainContent() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val pagerState = rememberPagerState(pageCount = { AppTab.entries.size })
    val homeViewModel: HomeViewModel = viewModel()

    LaunchedEffect(Unit) {
        if (homeViewModel.defaultLiveLaunched) return@LaunchedEffect
        AppBootstrap.state.collect { boot ->
            if (boot is AppBootstrap.Boot.Ready && !homeViewModel.defaultLiveLaunched) {
                homeViewModel.markDefaultLiveLaunched()
                val disabled = BootGuard.takeSafeDisabledNotice()
                if (disabled.isNotEmpty()) {
                    Toast.makeText(context, context.getString(R.string.toast_source_auto_disabled), Toast.LENGTH_LONG).show()
                }
                if (UiSettingsState.config.defaultLoadLive) {
                    context.startActivity(Intent(context, LivePlayActivity::class.java))
                }
            }
        }
    }

    LaunchedEffect(pagerState) {
        withFrameNanos { }
        withFrameNanos { }
        pagerState.scrollBy(1f)
        pagerState.scrollBy(-1f)
    }

    BackHandler {
        if (homeViewModel.onBackPressedOnce()) {
            ActivityStack.getInstance().finishAllActivity()
            ControlManager.get().stopServer()
            (context as? Activity)?.finishAffinity()
        } else {
            Toast.makeText(context, context.getString(R.string.toast_press_again_to_exit), Toast.LENGTH_SHORT).show()
        }
    }

    val sheetHost = remember { SheetHostState() }
    val navConfig = UiSettingsState.config
    val navAnimationEnabled = !navConfig.navAnimationDisabled
    var liveFullScreen by remember { mutableStateOf(false) }
    var homeSearchOpen by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(pagerState.targetPage) {
        if (pagerState.targetPage != 0) homeSearchOpen = false
    }

    val selectTab: (Int) -> Unit = { index ->
        if (pagerState.targetPage != index) {
            scope.launch {
                if (navAnimationEnabled) {
                    pagerState.animateScrollToPage(index)
                } else {
                    pagerState.scrollToPage(index)
                }
            }
        }
    }
    val liquidGlassConfig = LiquidGlassState.config
    val liquidGlassEnabled = liquidGlassConfig.navbarEnabled &&
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val liquidBackdropBgColor = MaterialTheme.colorScheme.surfaceContainer
    val liquidBackdropOnDraw: ContentDrawScope.() -> Unit =
        remember(liquidBackdropBgColor) {
            { drawRect(liquidBackdropBgColor); drawContent() }
        }
    val liquidBackdrop = rememberLayerBackdrop(onDraw = liquidBackdropOnDraw)
    val pauseGlassRecording: () -> Boolean = remember(pagerState, sheetHost) {
        { pagerState.isScrollInProgress || sheetHost.request != null }
    }
    val pauseTopBarRecording: () -> Boolean = remember(pagerState) {
        { pagerState.isScrollInProgress }
    }
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current

    val navAxis = NavMetrics.axisFor(currentWindowWidthClass())
    val railMode = navAxis == NavAxis.Vertical
    val surfaceNavVisible = !liquidGlassEnabled
    val materialFloating = surfaceNavVisible && navConfig.navFloating
    val navBarsPadding = WindowInsets.navigationBars.asPaddingValues()
    val safeDrawingPadding = WindowInsets.safeDrawing.asPaddingValues()
    val railStartInset = safeDrawingPadding.calculateStartPadding(layoutDirection)
    val navInsetBottom = navBarsPadding.calculateBottomPadding()
    val navBandExtent = NavMetrics.BAND_EXTENT_DP.dp
    val navReserve = NavMetrics.reserveDp(liquidGlassEnabled || materialFloating, navAxis).dp
    val pageContentPadding: PaddingValues = when {
        railMode -> PaddingValues(
            start = navReserve + railStartInset,
            bottom = navInsetBottom,
        )

        liquidGlassEnabled -> PaddingValues(
            bottom = navInsetBottom + navReserve,
        )

        materialFloating -> PaddingValues(
            bottom = navInsetBottom + LiquidBarSpec.FloatingTotalHeightDp.dp,
        )

        else -> PaddingValues(bottom = navInsetBottom + LiquidBarSpec.HeightDp.dp)
    }
    val scrollFraction = pagerState.currentPage + pagerState.currentPageOffsetFraction
    val tabLabels = AppTab.entries.map { stringResource(it.labelRes) }
    val glassTabs = remember(tabLabels) {
        AppTab.entries.mapIndexed { index, tab -> GlassTabItem(tab.icon, tabLabels[index]) }
    }
    val bottomBarTabs = remember(tabLabels) {
        AppTab.entries.mapIndexed { index, tab -> BottomBarTabItem(tab.icon, tabLabels[index]) }
    }
    val lastViewedTip by homeViewModel.lastViewedTip.collectAsStateWithLifecycle()
    var lastViewedTipBounds by remember { mutableStateOf<Rect?>(null) }
    val chromeVisibility = rememberChromeVisibilityController()
    val tipVisible = lastViewedTip != null && pagerState.targetPage == 0 && !liveFullScreen && !homeSearchOpen && sheetHost.request == null
    val tipBottomPadTarget = when {
        railMode -> navInsetBottom + 16.dp
        !chromeVisibility.visible -> navInsetBottom + 12.dp
        materialFloating || liquidGlassEnabled -> navInsetBottom + LiquidBarSpec.FloatingTotalHeightDp.dp
        else -> navInsetBottom + LiquidBarSpec.HeightDp.dp + 12.dp
    }
    val liquidBackdropBounds: (Size) -> Rect? = remember(
        density,
        navBandExtent,
        navAxis,
        tipVisible,
        tipBottomPadTarget,
        railStartInset,
    ) {
        { size ->
            val extentPx = with(density) { navBandExtent.toPx() }
            val tipExtentPx = with(density) { (tipBottomPadTarget + 64.dp).toPx() }
            if (navAxis == NavAxis.Horizontal) {
                val h = if (tipVisible) maxOf(extentPx, tipExtentPx) else extentPx
                Rect(0f, (size.height - h).coerceAtLeast(0f), size.width, size.height)
            } else if (tipVisible) {
                Rect(0f, 0f, size.width, size.height)
            } else {
                val railExtentPx = with(density) {
                    maxOf(
                        navBandExtent + railStartInset,
                        NavMetrics.SURFACE_RAIL_WIDTH_DP.dp + railStartInset + 16.dp,
                    ).toPx()
                }
                Rect(0f, 0f, railExtentPx, size.height)
            }
        }
    }
    val bottomBarEnter = remember {
        slideInVertically(
            animationSpec = spring(dampingRatio = 0.78f, stiffness = 420f),
            initialOffsetY = { it },
        ) + fadeIn(tween(180)) + scaleIn(
            initialScale = 0.94f,
            transformOrigin = TransformOrigin(0.5f, 1f),
            animationSpec = spring(dampingRatio = 0.78f, stiffness = 420f),
        )
    }
    val bottomBarExit = remember {
        slideOutVertically(
            animationSpec = spring(dampingRatio = 0.92f, stiffness = 480f),
            targetOffsetY = { it },
        ) + fadeOut(tween(140)) + scaleOut(
            targetScale = 0.94f,
            transformOrigin = TransformOrigin(0.5f, 1f),
            animationSpec = spring(dampingRatio = 0.92f, stiffness = 480f),
        )
    }

    LaunchedEffect(pagerState.currentPage) {
        chromeVisibility.show()
        if (pagerState.currentPage != 0 && lastViewedTip != null) {
            homeViewModel.dismissLastViewedTip()
        }
    }

    CompositionLocalProvider(
        LocalSheetHost provides sheetHost,
        LocalTopBarGlassPauseRecording provides pauseTopBarRecording,
        LocalChromeVisibilityController provides chromeVisibility,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (lastViewedTip != null && pagerState.targetPage == 0) {
                        Modifier.pointerInput(Unit) {
                            awaitPointerEventScope {
                                while (true) {
                                    val event = awaitPointerEvent(PointerEventPass.Initial)
                                    if (event.type == PointerEventType.Press) {
                                        val pos = event.changes.firstOrNull()?.position
                                        if (pos != null && lastViewedTipBounds?.contains(pos) != true) {
                                            homeViewModel.dismissLastViewedTip()
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        Modifier
                    }
                ),
        ) {
            Scaffold(
                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                bottomBar = {
                    AnimatedVisibility(
                        visible = chromeVisibility.visible && surfaceNavVisible && !railMode && !materialFloating && !liveFullScreen,
                        enter = bottomBarEnter,
                        exit = bottomBarExit,
                    ) {
                        LiquidBottomBar(
                            tabs = bottomBarTabs,
                            selectedIndex = pagerState.targetPage,
                            onTabSelected = selectTab,
                            floating = false,
                            showLabels = navConfig.navShowLabels,
                            isLiquid = false,
                            navInsetBottom = navInsetBottom,
                            backdrop = liquidBackdrop,
                            pageScrollFraction = scrollFraction,
                        )
                    }
                },
            ) { innerPadding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .nestedScroll(chromeVisibility.nestedScrollConnection)
                        .then(
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                                (liquidGlassEnabled || liquidGlassConfig.controlsEnabled)
                            ) {
                                Modifier.layerBackdrop(liquidBackdrop, liquidBackdropBounds, pauseGlassRecording)
                            } else {
                                Modifier
                            }
                        ),
                ) {
                    HorizontalPager(
                        state = pagerState,
                        userScrollEnabled = navAnimationEnabled && !liveFullScreen,
                        beyondViewportPageCount = 2,
                        modifier = Modifier.fillMaxSize(),
                    ) { page ->
                        val pageLifecycleOwner = rememberLifecycleOwner(
                            maxLifecycle = if (page == pagerState.targetPage) {
                                Lifecycle.State.RESUMED
                            } else {
                                Lifecycle.State.STARTED
                            }
                        )
                        CompositionLocalProvider(LocalLifecycleOwner provides pageLifecycleOwner) {
                            when (AppTab.entries[page]) {
                                AppTab.HOME -> HomePage(
                                    vm = homeViewModel,
                                    contentPadding = pageContentPadding,
                                    showTopSearch = !materialFloating && !liquidGlassEnabled,
                                    onOpenSearch = { homeSearchOpen = true },
                                )
                                AppTab.LIVE -> LiveTabPage(
                                    isActive = pagerState.currentPage == AppTab.LIVE.ordinal &&
                                        pagerState.targetPage == AppTab.LIVE.ordinal &&
                                        !pagerState.isScrollInProgress &&
                                        !homeSearchOpen,
                                    contentPadding = pageContentPadding,
                                    onFullScreenChanged = { liveFullScreen = it },
                                    onNavigateHome = { selectTab(0) },
                                )
                                AppTab.SETTINGS -> SettingsPage(
                                    contentPadding = pageContentPadding,
                                    onNavigateHome = { selectTab(0) },
                                )
                            }
                        }
                    }
                }
            }
            AnimatedVisibility(
                visible = chromeVisibility.visible && !railMode && (materialFloating || liquidGlassEnabled) && !liveFullScreen,
                enter = bottomBarEnter,
                exit = bottomBarExit,
                modifier = Modifier.align(Alignment.BottomCenter),
            ) {
                LiquidBottomBar(
                    tabs = bottomBarTabs,
                    selectedIndex = pagerState.targetPage,
                    onTabSelected = selectTab,
                    floating = true,
                    showLabels = navConfig.navShowLabels,
                    isLiquid = liquidGlassEnabled,
                    navInsetBottom = navInsetBottom,
                    backdrop = liquidBackdrop,
                    pageScrollFraction = scrollFraction,
                    showActionButton = true,
                    onActionClick = { homeSearchOpen = true },
                    actionContentDescription = stringResource(R.string.common_search),
                )
            }
            if (railMode && liquidGlassEnabled && !liveFullScreen) {
                Column(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .windowInsetsPadding(WindowInsets.safeDrawing)
                        .padding(vertical = 8.dp)
                        .padding(start = NavMetrics.MARGIN_DP.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    FloatingNavBar(
                        backdrop = liquidBackdrop,
                        axis = navAxis,
                        selectedTabIndex = { pagerState.targetPage },
                        onTabSelected = selectTab,
                        tabs = glassTabs,
                        config = liquidGlassConfig,
                        interactive = { true },
                        actionItem = null,
                        onActionClick = {},
                    )
                    Spacer(Modifier.height(10.dp))
                    FloatingSearchActionButton(
                        isLiquid = true,
                        backdrop = liquidBackdrop,
                        contentDescription = stringResource(R.string.common_search),
                        onClick = { homeSearchOpen = true },
                    )
                }
            }
            if (railMode && materialFloating && !liveFullScreen) {
                MaterialExpressiveVerticalRail(
                    tabs = bottomBarTabs,
                    selectedIndex = pagerState.targetPage,
                    onTabSelected = selectTab,
                    backdrop = liquidBackdrop,
                    pageScrollFraction = scrollFraction,
                    onActionClick = { homeSearchOpen = true },
                    actionContentDescription = stringResource(R.string.common_search),
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .windowInsetsPadding(WindowInsets.safeDrawing)
                        .padding(vertical = 8.dp)
                        .padding(start = NavMetrics.MARGIN_DP.dp),
                )
            }
            if (surfaceNavVisible && !materialFloating && railMode && !liveFullScreen) {
                val railFrosted = liquidGlassConfig.controlsEnabled &&
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                NavigationRail(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .fillMaxHeight()
                        .then(
                            if (railFrosted) {
                                Modifier.m3eFrostedSurface(
                                    backdrop = liquidBackdrop,
                                    shape = RectangleShape,
                                    baseColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    floating = false,
                                )
                            } else {
                                Modifier
                            }
                        ),
                    containerColor = if (railFrosted) Color.Transparent else MaterialTheme.colorScheme.surfaceContainerHigh,
                    windowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical + WindowInsetsSides.Start),
                ) {
                    AppTab.entries.forEachIndexed { index, tab ->
                        NavigationRailItem(
                            selected = pagerState.targetPage == index,
                            onClick = { selectTab(index) },
                            icon = {
                                Icon(
                                    painterResource(tab.icon),
                                    contentDescription = stringResource(tab.labelRes),
                                )
                            },
                            label = if (navConfig.navShowLabels) {
                                { Text(stringResource(tab.labelRes)) }
                            } else {
                                null
                            },
                        )
                    }
                }
            }
            val tipBottomPad by animateDpAsState(
                targetValue = tipBottomPadTarget,
                animationSpec = spring(dampingRatio = 0.85f, stiffness = 420f),
                label = "tipBottomPad",
            )
            LastViewedTip(
                tip = lastViewedTip.takeIf { tipVisible },
                backdrop = if (liquidGlassEnabled || liquidGlassConfig.controlsEnabled) liquidBackdrop else null,
                onOpen = { vod ->
                    homeViewModel.dismissLastViewedTip()
                    context.jumpToDetail(vod.id, vod.sourceKey, vod.name, vod.pic, directInline = true)
                },
                onBounds = { lastViewedTipBounds = it },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = tipBottomPad),
            )
            val searchTransformOrigin = if (railMode) {
                TransformOrigin(0.08f, 0.72f)
            } else {
                TransformOrigin(0.88f, 0.94f)
            }
            AnimatedVisibility(
                visible = homeSearchOpen,
                enter = fadeIn(tween(220)) + scaleIn(
                    initialScale = 0.92f,
                    transformOrigin = searchTransformOrigin,
                    animationSpec = tween(240),
                ),
                exit = fadeOut(tween(180)) + scaleOut(
                    targetScale = 0.92f,
                    transformOrigin = searchTransformOrigin,
                    animationSpec = tween(180),
                ),
            ) {
                SearchScreen(
                    onClose = { homeSearchOpen = false },
                    autoFocus = true,
                )
            }
            SheetHost(sheetHost)
        }
    }
}
