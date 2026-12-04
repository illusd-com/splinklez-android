package cc.huhm.splinklez

import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import cc.huhm.splinklez.alerts.Notifier
import cc.huhm.splinklez.data.Graph
import cc.huhm.splinklez.location.AutoLocate
import cc.huhm.splinklez.location.LocateHooks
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
        if (LaunchGuard.isSafe) {
            super.onCreate(savedInstanceState)
            showSafeMode()
            runCatching { CrashCatcher.install(this) }
            runCatching { CrashCatcher.autoPostPending(this) }
            // scheduleHomeSettled no-ops while isSafe; still drop the boot marker
            // after the Views screen has been set, so the next open is not flagged.
            android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                BootProbe.clearBootMarker(this)
            }, 2_000)
            return
        }
        LocateHooks.bind(locateFg, locateBg)
        runCatching {
            enableEdgeToEdge(SystemBarStyle.light(0, 0), SystemBarStyle.light(0, 0))
        }.onFailure { CrashCatcher.record(this, it, "edgeToEdge") }
        super.onCreate(savedInstanceState)
        runCatching { handle(intent) }.onFailure { CrashCatcher.record(this, it, "handleIntent") }
        runCatching { UiPrefs.load(this) }.onFailure { CrashCatcher.record(this, it, "uiPrefs") }
        runCatching { UiTheme.load(this) }.onFailure { CrashCatcher.record(this, it, "uiTheme") }
        runCatching { BaseWidget.refreshAll(this) }.onFailure { CrashCatcher.record(this, it, "widgets") }
        runCatching { CrashCatcher.autoPostPending(this) }
        AppRootHost.setContent(this)
        LaunchGuard.scheduleHomeSettled(this)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (!LaunchGuard.isSafe) runCatching { handle(intent) }
    }

    private fun handle(i: Intent?) {
        val dest = i?.getStringExtra(Notifier.EXTRA_OPEN) ?: return
        Graph.openRequest.value = dest
    }

    /** Minimal plain Views — no Compose, no recovered AppRoot, no 1.5.x hooks. */
    private fun showSafeMode() {
        val dp = resources.displayMetrics.density
        fun px(v: Int) = (v * dp).toInt()
        val paper = Color.parseColor("#EFE7D8")
        val ink = Color.parseColor("#1A1612")
        val lacquer = Color.parseColor("#C42B1C")

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(paper)
            setPadding(px(28), px(72), px(28), px(28))
            gravity = Gravity.CENTER_HORIZONTAL
        }
        val title = TextView(this).apply {
            text = "安全模式"
            setTextColor(ink)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 28f)
            typeface = Typeface.SERIF
            gravity = Gravity.CENTER
        }
        val body = TextView(this).apply {
            text = "上次開啟時程式在進入頭版前就結束了。這個畫面沒有啟動原本的介面，以免再次閃退。你可以先開網站，或按「重試」再試一次。"
            setTextColor(ink)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            setPadding(0, px(16), 0, px(32))
        }
        fun pill(label: String, fill: Int, text: Int): Button {
            val shape = GradientDrawable().apply {
                setColor(fill)
                cornerRadius = px(24).toFloat()
            }
            return Button(this).apply {
                this.text = label
                setTextColor(text)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                background = shape
                isAllCaps = false
                val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, px(52))
                lp.bottomMargin = px(12)
                layoutParams = lp
            }
        }
        val site = pill("開啟網站", lacquer, Color.WHITE)
        site.setOnClickListener {
            runCatching {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://splinklez.huhm.cc")))
            }
        }
        val retry = pill("重試", ink, paper)
        retry.setOnClickListener {
            LaunchGuard.clearSafeMode(this)
            val i = packageManager.getLaunchIntentForPackage(packageName)
            i?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            if (i != null) startActivity(i)
            android.os.Process.killProcess(android.os.Process.myPid())
        }
        root.addView(title)
        root.addView(body)
        root.addView(site)
        root.addView(retry)
        setContentView(root)
    }
}
