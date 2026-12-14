@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.github.tvbox.osc.ui

import android.content.res.Configuration
import androidx.activity.OnBackPressedCallback
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.github.tvbox.osc.R
import com.github.tvbox.osc.ui.base.BaseActivity
import com.github.tvbox.osc.ui.components.SheetHostScaffold
import com.github.tvbox.osc.ui.theme.AVBoxTheme
import com.github.tvbox.osc.ui.theme.enableTransparentEdgeToEdge

class LivePlayActivity : BaseActivity() {

    private val vm: LivePlayViewModel by viewModels()

    private lateinit var session: LiveSession

    override fun shouldRefreshAutoSize(): Boolean = true

    override fun hideSysBar() {
        if (::session.isInitialized && session.fullScreen) super.hideSysBar()
    }

    override fun keepStatusBarHidden(): Boolean = ::session.isInitialized && session.fullScreen

    override fun init() {
        enableTransparentEdgeToEdge()
        session = LiveSession(
            activity = this,
            vm = vm,
            scope = lifecycleScope,
            onExit = { finish() },
        )
        session.applyStatusBarAppearance()
        session.startIfNeeded()
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (!session.handleBack()) {
                    session.markExiting()
                    finish()
                }
            }
        })
        findViewById<ComposeView>(R.id.compose_view).setContent {
            AVBoxTheme(manageStatusBarIcons = false) {
                SheetHostScaffold {
                    val state by session.uiState.collectAsStateWithLifecycle()
                    LiveScreen(state = state, actions = remember { session.liveActions() })
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        session.onResume()
    }

    override fun onPause() {
        super.onPause()
        session.onPause()
    }

    override fun onStop() {
        super.onStop()
        session.onStop()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        session.onConfigurationChanged(newConfig)
    }

    override fun onDestroy() {
        super.onDestroy()
        if (::session.isInitialized) {
            session.dispose()
        }
    }
}
