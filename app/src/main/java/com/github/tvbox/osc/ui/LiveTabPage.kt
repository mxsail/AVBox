package com.github.tvbox.osc.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.github.tvbox.osc.ui.base.BaseActivity

@Composable
fun LiveTabPage(
    isActive: Boolean,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    onFullScreenChanged: (Boolean) -> Unit = {},
    onNavigateHome: () -> Unit = {},
) {
    val activity = LocalContext.current as? BaseActivity ?: return
    val vm: LivePlayViewModel = viewModel()
    val scope = rememberCoroutineScope()
    val session = remember(activity, vm) {
        LiveSession(
            activity = activity,
            vm = vm,
            scope = scope,
            onExit = onNavigateHome,
            onFullscreenChanged = onFullScreenChanged,
        )
    }

    val configuration = LocalConfiguration.current
    LaunchedEffect(configuration.orientation) {
        session.onConfigurationChanged(configuration)
    }

    LaunchedEffect(isActive) {
        session.active = isActive
        if (isActive) {
            session.startIfNeeded()
            session.onResume()
        } else {
            if (session.fullScreen) {
                session.applyFullscreen(false)
            }
            session.onPause()
        }
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        if (isActive) session.onResume()
    }

    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) {
        if (isActive) session.onPause()
    }

    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        if (isActive) session.onStop()
    }

    DisposableEffect(session) {
        onDispose {
            session.dispose()
        }
    }

    BackHandler(enabled = isActive) {
        if (!session.handleBack()) {
            onNavigateHome()
        }
    }

    val state by session.uiState.collectAsStateWithLifecycle()
    LiveScreen(
        state = state,
        actions = remember(session) { session.liveActions() },
        contentPadding = if (state.frame.isFullBox) PaddingValues(0.dp) else contentPadding,
        videoViewVisible = isActive,
    )
}
