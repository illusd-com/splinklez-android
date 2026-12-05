package cc.huhm.splinklez.assistant

import android.Manifest
import android.app.Activity
import android.app.role.RoleManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import cc.huhm.splinklez.polish.Motion
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Tiny see-through activity that only asks for the microphone, then brings the orb back. */
class MicPermissionActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val extras = mutableListOf(Manifest.permission.RECORD_AUDIO)
        if (Build.VERSION.SDK_INT >= 33) extras += Manifest.permission.POST_NOTIFICATIONS
        if (extras.all { checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }) {
            done(true)
        } else if (savedInstanceState == null) {
            requestPermissions(extras.toTypedArray(), 7)
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        done(grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED)
    }

    private fun done(granted: Boolean) {
        finish()
        if (granted) SplinklezVoiceService.reopen()
    }
}

/** 「設定語音助理」: default assistant, opt-in wake word, and screen-reading consent. */
class AssistantSetupActivity : Activity() {
    private lateinit var status: TextView
    private lateinit var wakeStatus: TextView
    private lateinit var wakeBtn: TextView
    private lateinit var screenStatus: TextView
    private lateinit var screenBtn: TextView
    private lateinit var palette: Palette
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var job: Job? = null

    private fun dp(v: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, resources.displayMetrics)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        palette = Palette.load(this)
        val bg = if (palette.dark) getColor(cc.huhm.splinklez.R.color.ink) else getColor(cc.huhm.splinklez.R.color.paper)
        window.statusBarColor = bg
        window.navigationBarColor = bg
        if (!palette.dark) {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = android.view.View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or
                (if (Build.VERSION.SDK_INT >= 26) android.view.View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR else 0)
        }
        val pad = dp(24f).toInt()
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, dp(48f).toInt(), pad, pad)
        }
        fun text(s: String, size: Float, color: Int, top: Float = 0f, bold: Boolean = false) = TextView(this).apply {
            text = s
            setTextSize(TypedValue.COMPLEX_UNIT_SP, size)
            setTextColor(color)
            setLineSpacing(dp(4f), 1f)
            if (bold) typeface = Typeface.DEFAULT_BOLD
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(top).toInt() }
        }
        fun pill(label: String, onClick: () -> Unit) = TextView(this).apply {
            text = label
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setTextColor(if (palette.dark) getColor(cc.huhm.splinklez.R.color.ink) else 0xffffffff.toInt())
            gravity = Gravity.CENTER
            val p = dp(12f).toInt()
            setPadding(p * 2, p, p * 2, p)
            minHeight = Motion.minTouchPx(this@AssistantSetupActivity)
            background = GradientDrawable().apply { setColor(palette.accent); cornerRadius = dp(22f) }
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(12f).toInt() }
            setOnClickListener { onClick() }
        }
        col.addView(OrbView(this, palette).apply {
            layoutParams = LinearLayout.LayoutParams(dp(88f).toInt(), dp(88f).toInt()).apply { gravity = Gravity.CENTER_HORIZONTAL }
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        })
        col.addView(text("語音助理", 24f, palette.text, 16f, bold = true))
        col.addView(
            text(
                "可以設成預設數位助理，長按電源鍵或手勢叫我；也可以在設定裡開啟喚醒詞，說「Hey Splinklez」或「Hey Spinklez」。預設都是關掉的。",
                15f, palette.text, 10f,
            ),
        )

        col.addView(text("預設數位助理", 16f, palette.text, 28f, bold = true))
        col.addView(text("在系統設定裡找「數位助理應用程式」或「預設語音助理」，選 Splinklez。部分手機要先把電源鍵長按改成「數位助理」。設成預設後，長按就可以叫我，也能（在你允許看螢幕時）用系統助理介面看到目前畫面。", 13f, palette.dim, 8f))
        status = text("", 14f, palette.text, 14f)
        col.addView(status)
        col.addView(pill("開啟系統設定") { openAssistantSettings() })

        col.addView(text("喚醒詞", 16f, palette.text, 28f, bold = true))
        col.addView(text("開啟後會有一則常駐通知，並在手機上離線聽「Hey Splinklez」。第一次開啟會下載約 40 MB 的語音模型（只需一次），不必付費、也不會把你的聲音送到外面只為了聽喚醒詞。可從通知上的「關閉」隨時關掉。", 13f, palette.dim, 8f))
        wakeStatus = text("", 14f, palette.text, 14f)
        col.addView(wakeStatus)
        wakeBtn = pill("開啟喚醒詞") { toggleWake() }
        col.addView(wakeBtn)

        col.addView(text("看目前畫面", 16f, palette.text, 28f, bold = true))
        col.addView(text("叫我時，如果你允許，我會看一眼目前畫面來回答（例如「螢幕上這是什麼」）。畫面只為這一題送到伺服器，不會另外存下來。設成預設助理時走系統助理介面；否則會出現系統的「錄製或投放」確認。", 13f, palette.dim, 8f))
        screenStatus = text("", 14f, palette.text, 14f)
        col.addView(screenStatus)
        screenBtn = pill("允許看螢幕") { toggleScreen() }
        col.addView(screenBtn)

        col.addView(text("你還可以請我查天氣、警報、地震、颱風、油價、匯率、水庫、股市、新聞，設計時器或鬧鐘，寫進行事曆，或打開 App 裡的畫面。", 13f, palette.dim, 24f))

        setContentView(ScrollView(this).apply {
            setBackgroundColor(bg)
            addView(col)
        })
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    override fun onDestroy() {
        job?.cancel()
        scope.cancel()
        super.onDestroy()
    }

    private fun refresh() {
        status.text = if (isDefaultAssistant()) "目前狀態：已設為預設助理，長按電源鍵試試看" else "目前狀態：尚未設為預設助理"
        status.setTextColor(if (isDefaultAssistant()) palette.accent else palette.dim)
        val wake = WakePrefs.wakeEnabled(this)
        val model = WakeModel.ready(this)
        wakeStatus.text = when {
            wake && model -> "喚醒詞已開啟。通知列可一鍵關閉。"
            wake && !model -> "喚醒詞已開啟，正在準備語音模型…"
            model -> "喚醒詞已關閉。模型已下載，隨時可以再開。"
            else -> "喚醒詞已關閉（預設）。"
        }
        wakeBtn.text = if (wake) "關閉喚醒詞" else "開啟喚醒詞"
        val screen = WakePrefs.screenRead(this)
        screenStatus.text = when {
            screen && isDefaultAssistant() -> "已允許看螢幕。設成預設助理時，會用系統助理介面讀取畫面。"
            screen && ScreenSee.hasProjection() -> "已允許看螢幕。未設成預設助理時，會用你同意的畫面擷取。"
            screen -> "已允許看螢幕。若還沒設成預設助理，叫我看螢幕時會再請你確認一次系統授權。"
            else -> "尚未允許看螢幕（預設）。"
        }
        screenBtn.text = if (screen) "關閉看螢幕" else "允許看螢幕"
    }

    private fun toggleWake() {
        if (WakePrefs.wakeEnabled(this)) {
            WakePrefs.setWakeEnabled(this, false)
            WakeWordService.apply(this)
            refresh()
            return
        }
        val need = mutableListOf<String>()
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) need += Manifest.permission.RECORD_AUDIO
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            need += Manifest.permission.POST_NOTIFICATIONS
        }
        if (need.isNotEmpty()) {
            requestPermissions(need.toTypedArray(), 11)
            return
        }
        enableWake()
    }

    private fun enableWake() {
        job?.cancel()
        wakeStatus.text = "正在下載離線語音模型…"
        job = scope.launch {
            try {
                withContext(Dispatchers.IO) { WakeModel.ensure(this@AssistantSetupActivity) { p ->
                    runOnUiThread { wakeStatus.text = "正在下載離線語音模型… $p%" }
                } }
                WakePrefs.setWakeEnabled(this@AssistantSetupActivity, true)
                WakeWordService.apply(this@AssistantSetupActivity)
                refresh()
            } catch (e: Exception) {
                WakePrefs.setWakeEnabled(this@AssistantSetupActivity, false)
                wakeStatus.text = "模型下載失敗：${e.message ?: "請稍後再試"}"
                wakeBtn.text = "開啟喚醒詞"
            }
        }
    }

    private fun toggleScreen() {
        if (WakePrefs.screenRead(this)) {
            WakePrefs.setScreenRead(this, false)
            ScreenGrabService.stop(this)
            refresh()
            return
        }
        WakePrefs.setScreenRead(this, true)
        if (!isDefaultAssistant()) {
            startActivity(Intent(this, ScreenConsentActivity::class.java))
        }
        refresh()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != 11) return
        val mic = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (mic) enableWake()
        else {
            wakeStatus.text = "沒有麥克風權限，沒辦法開喚醒詞。"
        }
    }

    private fun isDefaultAssistant(): Boolean {
        if (Build.VERSION.SDK_INT >= 29) {
            val rm = getSystemService(RoleManager::class.java)
            if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_ASSISTANT)) return rm.isRoleHeld(RoleManager.ROLE_ASSISTANT)
        }
        val cur = Settings.Secure.getString(contentResolver, "voice_interaction_service") ?: return false
        return ComponentName.unflattenFromString(cur)?.packageName == packageName
    }

    private fun openAssistantSettings() {
        if (Build.VERSION.SDK_INT >= 29) {
            val rm = getSystemService(RoleManager::class.java)
            if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_ASSISTANT) && !rm.isRoleHeld(RoleManager.ROLE_ASSISTANT)) {
                try {
                    startActivity(rm.createRequestRoleIntent(RoleManager.ROLE_ASSISTANT))
                    return
                } catch (_: Exception) {
                }
            }
        }
        val tries = listOf(
            Intent(Settings.ACTION_VOICE_INPUT_SETTINGS),
            Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS),
            Intent(Settings.ACTION_SETTINGS),
        )
        for (i in tries) {
            try {
                startActivity(i)
                return
            } catch (_: Exception) {
            }
        }
    }
}
