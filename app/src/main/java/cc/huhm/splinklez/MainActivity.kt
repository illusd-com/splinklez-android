package cc.huhm.splinklez

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import cc.huhm.splinklez.alerts.Notifier
import cc.huhm.splinklez.data.Graph
import cc.huhm.splinklez.location.AutoLocate
import cc.huhm.splinklez.location.LocateHooks
import cc.huhm.splinklez.ui.AppRoot
import cc.huhm.splinklez.ui.UiPrefs
import cc.huhm.splinklez.ui.UiTheme
import cc.huhm.splinklez.widget.BaseWidget

class MainActivity : ComponentActivity() {
    private val locateFg = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        AutoLocate.onPermissionResult(this)
    }
    private val locateBg = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        AutoLocate.onPermissionResult(this)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        LocateHooks.bind(locateFg, locateBg)
        runCatching {
            enableEdgeToEdge(SystemBarStyle.light(0, 0), SystemBarStyle.light(0, 0))
        }.onFailure { CrashCatcher.record(this, it, "edgeToEdge") }
        super.onCreate(savedInstanceState)
        runCatching { handle(intent) }.onFailure { CrashCatcher.record(this, it, "handleIntent") }
        runCatching { UiPrefs.load(this) }.onFailure { CrashCatcher.record(this, it, "uiPrefs") }
        runCatching { UiTheme.load(this) }.onFailure { CrashCatcher.record(this, it, "uiTheme") }
        runCatching { BaseWidget.refreshAll(this) }.onFailure { CrashCatcher.record(this, it, "widgets") }
        runCatching { CrashCatcher.offerReport(this) }
        setContent { AppRoot() }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        runCatching { handle(intent) }
    }

    private fun handle(i: Intent?) {
        val dest = i?.getStringExtra(Notifier.EXTRA_OPEN) ?: return
        Graph.openRequest.value = dest
    }

}
