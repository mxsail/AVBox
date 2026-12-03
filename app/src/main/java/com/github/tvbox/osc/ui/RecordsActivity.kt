package com.github.tvbox.osc.ui

import android.content.Context
import android.content.Intent
import androidx.compose.ui.platform.ComposeView
import com.github.tvbox.osc.R
import com.github.tvbox.osc.ui.base.BaseActivity
import com.github.tvbox.osc.ui.components.SheetHostScaffold
import com.github.tvbox.osc.ui.page.RecordsMode
import com.github.tvbox.osc.ui.page.RecordsPage
import com.github.tvbox.osc.ui.theme.AVBoxTheme
import com.github.tvbox.osc.ui.theme.enableTransparentEdgeToEdge

class RecordsActivity : BaseActivity() {

    companion object {
        private const val EXTRA_MODE = "mode"
        private const val MODE_HISTORY = "history"
        private const val MODE_COLLECT = "collect"

        fun start(context: Context) = startHistory(context)

        fun startHistory(context: Context) {
            context.startActivity(
                Intent(context, RecordsActivity::class.java).putExtra(EXTRA_MODE, MODE_HISTORY),
            )
        }

        fun startCollect(context: Context) {
            context.startActivity(
                Intent(context, RecordsActivity::class.java).putExtra(EXTRA_MODE, MODE_COLLECT),
            )
        }
    }

    override fun shouldRefreshAutoSize(): Boolean = true

    override fun hideSysBar() {
    }

    override fun init() {
        enableTransparentEdgeToEdge()
        val fixedMode = if (intent?.getStringExtra(EXTRA_MODE) == MODE_COLLECT) {
            RecordsMode.Collect
        } else {
            RecordsMode.History
        }
        findViewById<ComposeView>(R.id.compose_view).setContent {
            AVBoxTheme {
                SheetHostScaffold {
                    RecordsPage(fixedMode = fixedMode, onBack = { finish() })
                }
            }
        }
    }
}
