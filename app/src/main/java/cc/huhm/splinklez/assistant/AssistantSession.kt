package cc.huhm.splinklez.assistant

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.service.voice.VoiceInteractionSession
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextUtils
import android.text.style.ForegroundColorSpan
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import cc.huhm.splinklez.MainActivity
import cc.huhm.splinklez.alerts.Notifier
import cc.huhm.splinklez.data.ApiException
import cc.huhm.splinklez.data.Graph
import cc.huhm.splinklez.data.TtsClip
import cc.huhm.splinklez.data.UnauthorizedException
import android.app.KeyguardManager
import android.app.assist.AssistStructure
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.log10
import cc.huhm.splinklez.polish.Motion

/**
 * What shows when Splinklez is the default assistant and the user long-presses power/home:
 * a translucent strip at the bottom of the current screen with the orb and one or two lines of text.
 */
class AssistantSession(context: Context) : VoiceInteractionSession(context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var job: Job? = null
    private val recorder = LevelRecorder(context)
    private val player = AssistantPlayer(context)
    private var conversationId: String? = null

    private lateinit var palette: Palette
    private lateinit var root: FrameLayout
    private lateinit var panel: LinearLayout
    private lateinit var heard: TextView
    private lateinit var reply: TextView
    private lateinit var replyScroll: ScrollView
    private lateinit var orb: OrbView
    private lateinit var action: TextView
    private lateinit var cont: TextView
    private lateinit var debug: TextView
    private lateinit var seeing: TextView
    private val voice: VoiceSession by lazy { VoiceSession(context, host) }
    @Volatile private var lastShot: Bitmap? = null
    @Volatile private var lastAssist = ""

    private enum class Pending { NONE, LOGIN, MIC, RETRY }
    private var pending = Pending.NONE

    private fun dp(v: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, context.resources.displayMetrics)

    override fun onCreate() {
        super.onCreate()
        window?.window?.let { w ->
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            w.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
            w.statusBarColor = Color.TRANSPARENT
            w.navigationBarColor = Color.TRANSPARENT
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onCreateContentView(): View {
        palette = Palette.load(context)
        root = FrameLayout(context).apply {
            // A faint shade rising from the bottom so the strip reads over any app.
            background = GradientDrawable(
                GradientDrawable.Orientation.BOTTOM_TOP,
                intArrayOf(Color.argb(if (palette.dark) 0x88 else 0x55, 0, 0, 0), Color.TRANSPARENT),
            )
            setOnClickListener { dismiss() }
            contentDescription = "收起語音助理"
        }
        panel = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            val pad = dp(20f).toInt()
            setPadding(pad, dp(18f).toInt(), pad, dp(10f).toInt())
            background = GradientDrawable().apply {
                setColor(palette.panel)
                cornerRadii = floatArrayOf(dp(26f), dp(26f), dp(26f), dp(26f), 0f, 0f, 0f, 0f)
            }
            isClickable = true // taps inside don't dismiss
        }
        heard = TextView(context).apply {
            setTextColor(palette.dim)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
            gravity = Gravity.CENTER
        }
        reply = TextView(context).apply {
            setTextColor(palette.text)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
            setLineSpacing(dp(3f), 1f)
            gravity = Gravity.CENTER
            minHeight = dp(24f).toInt()
        }
        // The whole answer stays readable: the caption box grows up to ~40% of the screen, then scrolls
        // (following the voice while it speaks, or by finger).
        replyScroll = object : ScrollView(context) {
            override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                val cap = (resources.displayMetrics.heightPixels * 0.4f).toInt()
                super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(cap, MeasureSpec.AT_MOST))
            }
        }.apply {
            isVerticalScrollBarEnabled = false
            isVerticalFadingEdgeEnabled = true
            setFadingEdgeLength(dp(18f).toInt())
            overScrollMode = View.OVER_SCROLL_NEVER
            addView(reply, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        orb = OrbView(context, palette).apply {
            contentDescription = "語音球，點一下開始或結束說話"
            setOnClickListener { onOrbTap() }
            setOnLongClickListener { toggleDebug(); true }
        }
        action = TextView(context).apply {
            setTextColor(palette.accent)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            val p = dp(10f).toInt()
            setPadding(p, p / 2, p, p / 2)
            visibility = View.GONE
            setOnClickListener { onAction() }
        }
        seeing = TextView(context).apply {
            text = "正在看螢幕"
            setTextColor(palette.dim)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            gravity = Gravity.CENTER
            visibility = View.GONE
        }
        cont = TextView(context).apply {
            text = "開啟 App"
            setTextColor(palette.dim)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            val p = dp(10f).toInt()
            setPadding(p, p / 2, p, p / 2)
            visibility = View.GONE
            setOnClickListener { openApp() }
        }
        debug = TextView(context).apply {
            setTextColor(palette.dim)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
            typeface = android.graphics.Typeface.MONOSPACE
            gravity = Gravity.CENTER
            visibility = View.GONE
        }
        val lp = { h: Int -> LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, h) }
        panel.addView(seeing, lp(ViewGroup.LayoutParams.WRAP_CONTENT))
        panel.addView(heard, lp(ViewGroup.LayoutParams.WRAP_CONTENT))
        panel.addView(replyScroll, lp(ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(4f).toInt() })
        panel.addView(orb, LinearLayout.LayoutParams(dp(120f).toInt(), dp(120f).toInt()).apply { topMargin = dp(4f).toInt() })
        panel.addView(action, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        panel.addView(cont, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        panel.addView(debug, lp(ViewGroup.LayoutParams.WRAP_CONTENT))
        root.addView(panel, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM))
        val basePad = panel.paddingBottom
        panel.setOnApplyWindowInsetsListener { v, insets ->
            @Suppress("DEPRECATION")
            v.setPadding(v.paddingLeft, v.paddingTop, v.paddingRight, basePad + insets.systemWindowInsetBottom)
            insets
        }
        installSwipeDown()
        return root
    }

    /** Drag the strip down to put it away. */
    @SuppressLint("ClickableViewAccessibility")
    private fun installSwipeDown() {
        var downY = 0f
        var dragging = false
        val slop = dp(8f)
        val listener = View.OnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { downY = e.rawY; dragging = false }
                MotionEvent.ACTION_MOVE -> {
                    val dy = e.rawY - downY
                    if (!dragging && dy > slop) dragging = true
                    if (dragging) panel.translationY = dy.coerceAtLeast(0f)
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> if (dragging) {
                    if (panel.translationY > dp(70f)) dismiss()
                    else panel.animate().translationY(0f).setDuration(180).setInterpolator(DecelerateInterpolator()).start()
                    dragging = false
                    return@OnTouchListener true
                }
            }
            dragging
        }
        panel.setOnTouchListener(listener)
        // Children consume taps; let a vertical drag starting on text still move the strip.
        heard.setOnTouchListener(listener)
    }

    override fun onShow(args: Bundle?, showFlags: Int) {
        super.onShow(args, showFlags)
        // The content view is normally made before onShow; if a phone skipped it, make it now instead of showing nothing.
        if (!::panel.isInitialized) runCatching { setContentView(onCreateContentView()) }
        if (!::panel.isInitialized) return
        diag.clear()
        note("show")
        panel.animate().cancel()
        panel.translationY = dp(48f)
        panel.alpha = 0f
        panel.animate().translationY(0f).alpha(1f).setDuration(260).setInterpolator(DecelerateInterpolator(1.6f)).start()
        // If the animation never runs (window not drawn yet, animator paused), still end up visible.
        panel.postDelayed({ if (panel.alpha < 1f) { panel.animate().cancel(); panel.alpha = 1f; panel.translationY = 0f } }, 700)
        conversationId = null
        retry = Retry.None
        heard.text = ""
        reply.text = ""
        debug.text = ""
        val km = context.getSystemService(KeyguardManager::class.java)
        if (km?.isKeyguardLocked == true) {
            orb.mode = OrbView.Mode.IDLE
            setAction(Pending.NONE)
            reply.text = "手機鎖著，先解鎖再叫我"
            note("keyguard")
            return
        }
        start()
    }

    override fun onHide() {
        note("hide")
        stopAll()
        super.onHide()
    }

    override fun onDestroy() {
        stopAll()
        clearShot()
        scope.cancel()
        super.onDestroy()
    }

    override fun onHandleScreenshot(screenshot: Bitmap?) {
        lastShot = screenshot
    }

    override fun onHandleAssist(state: AssistState) {
        super.onHandleAssist(state)
        lastAssist = flatten(state.assistStructure)
    }

    private fun flatten(s: AssistStructure?): String {
        if (s == null) return ""
        val sb = StringBuilder()
        for (i in 0 until s.windowNodeCount) walk(s.getWindowNodeAt(i).rootViewNode, sb)
        return sb.toString().trim().take(4000)
    }

    private fun walk(n: AssistStructure.ViewNode?, sb: StringBuilder) {
        if (n == null) return
        val t = sequenceOf(n.text, n.contentDescription).map { it?.toString()?.trim() }.firstOrNull { !it.isNullOrBlank() }
        if (!t.isNullOrBlank() && t.length < 400) {
            if (sb.isNotEmpty()) sb.append('\n')
            sb.append(t)
        }
        for (i in 0 until n.childCount) walk(n.getChildAt(i), sb)
    }

    private fun clearShot() {
        lastShot = null
        lastAssist = ""
    }

    private val host = object : VoiceSession.Host {
        override val recorder get() = this@AssistantSession.recorder
        override val player get() = this@AssistantSession.player
        override var conversationId: String?
            get() = this@AssistantSession.conversationId
            set(v) { this@AssistantSession.conversationId = v }
        override var finishListening: Boolean
            get() = this@AssistantSession.finishListening
            set(v) { this@AssistantSession.finishListening = v }
        override fun setHeard(s: String) { heard.text = s }
        override fun setReply(s: CharSequence) { reply.text = s }
        override fun setSeeing(on: Boolean) { seeing.visibility = if (on) View.VISIBLE else View.GONE }
        override fun setMode(mode: OrbView.Mode) { orb.mode = mode }
        override fun setLevel(level: Float) { orb.level = level }
        override fun note(s: String) { this@AssistantSession.note(s) }
        override fun kick() { orb.kick() }
        override fun scrollToEnd() { this@AssistantSession.scrollToEnd() }
        override fun follow(charOffset: Int) { this@AssistantSession.follow(charOffset) }
        override fun caption(answer: String, spokenEnd: Int) = this@AssistantSession.caption(answer, spokenEnd)
        override fun screenBitmap() = lastShot
        override fun assistText() = lastAssist
        override fun clearScreenCapture() { clearShot() }
        override fun onRetrySpeak(answer: String, from: Int) { retry = Retry.Speak(answer, from) }
        override fun onRetryAsk(said: String) { retry = Retry.Ask(said) }
        override fun onRetryClear() { retry = Retry.None }
    }

    private fun stopAll() {
        job?.cancel()
        job = null
        recorder.cancel()
        player.release()
        if (::orb.isInitialized) { orb.level = 0f; orb.mode = OrbView.Mode.IDLE }
    }

    private fun dismiss() {
        stopAll()
        if (!::panel.isInitialized) { hide(); return }
        panel.animate().translationY(panel.height.toFloat().coerceAtLeast(dp(120f))).alpha(0f).setDuration(200)
            .withEndAction { hide() }.start()
    }

    private fun setAction(p: Pending) {
        pending = p
        action.text = when (p) {
            Pending.LOGIN -> "開啟 App 登入"
            Pending.MIC -> "允許使用麥克風"
            Pending.RETRY -> "點一下重試"
            Pending.NONE -> ""
        }
        action.visibility = if (p == Pending.NONE) View.GONE else View.VISIBLE
        action.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, if (p == Pending.RETRY) 16f else 14f)
        action.minHeight = Motion.minTouchPx(context)
        action.contentDescription = action.text
        cont.visibility = View.GONE
    }

    private fun onAction() {
        when (pending) {
            Pending.RETRY -> onOrbTap()
            Pending.LOGIN -> openApp()
            Pending.MIC -> {
                val i = Intent(context, MicPermissionActivity::class.java)
                try {
                    startAssistantActivity(i)
                } catch (_: RuntimeException) {
                    context.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            }
            Pending.NONE -> {}
        }
    }

    private fun openApp() {
        stopAll()
        val i = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .putExtra(Notifier.EXTRA_OPEN, "chat")
        try {
            context.startActivity(i)
        } catch (_: RuntimeException) {
        }
        hide()
    }

    /** What a tap on the orb does after a failure: redo just the step that failed. */
    private sealed class Retry {
        object None : Retry()
        class Ask(val said: String) : Retry()
        class Speak(val answer: String, val from: Int) : Retry()
    }
    private var retry: Retry = Retry.None

    private fun onOrbTap() {
        when (orb.mode) {
            OrbView.Mode.LISTENING -> finishListening = true
            OrbView.Mode.THINKING -> {
                // Waiting too long: stop, and let the next tap send the same question again.
                stopAll()
                val r = retry
                reply.text = when (r) {
                    is Retry.Ask -> "已停止。點語音球重送這個問題"
                    is Retry.Speak -> r.answer + "\n\n已停止。點語音球念出來"
                    Retry.None -> "已停止。點語音球再說一次"
                }
                note("cancel")
            }
            OrbView.Mode.SPEAKING -> { job?.cancel(); player.release(); retry = Retry.None; start() }
            OrbView.Mode.IDLE -> when (val r = retry) {
                is Retry.Ask -> launch { voice.askAndSpeak(r.said); voice.followUp() }
                is Retry.Speak -> launch { voice.speak(r.answer, r.from) }
                Retry.None -> start()
            }
        }
    }

    /** Long-press the orb: a small grey line with what happened (timings, retries, last error). */
    private fun toggleDebug() {
        debug.visibility = if (debug.visibility == View.VISIBLE) View.GONE else View.VISIBLE
        renderDebug()
    }

    private val diag = ArrayList<String>()
    private var t0 = 0L
    private fun note(s: String) {
        val now = android.os.SystemClock.elapsedRealtime()
        if (s == "show" || t0 == 0L) t0 = now
        diag.add("${(now - t0) / 100 / 10.0}s $s")
        while (diag.size > 14) diag.removeAt(0)
        if (::debug.isInitialized && debug.visibility == View.VISIBLE) renderDebug()
    }
    private fun renderDebug() { debug.text = "v" + cc.huhm.splinklez.BuildConfig.VERSION_NAME + " · " + diag.joinToString(" · ") }

    @Volatile private var finishListening = false

    private fun signedIn() = runCatching { Graph.session.session.value != null }.getOrDefault(false)

    private fun launch(block: suspend () -> Unit) {
        job?.cancel()
        // The cancelled run may still hold the mic (a second long-press while listening): free it before recording again.
        recorder.cancel()
        player.release()
        setAction(Pending.NONE)
        job = scope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                fail(e)
            }
        }
    }

    private fun fail(e: Throwable, prefix: String? = null) {
        orb.level = 0f
        orb.mode = OrbView.Mode.IDLE
        note("err ${e.javaClass.simpleName}: ${e.message ?: ""}".take(90))
        if (e is UnauthorizedException) {
            retry = Retry.None
            reply.text = "登入過期了，請先在 App 重新登入"
            setAction(Pending.LOGIN)
            return
        }
        val msg = Speech.friendlyError(e).trimEnd('。')
        val r = retry
        if (r is Retry.Speak) {
            // Only the voice failed: keep the answer on screen and say why under it.
            val sb = SpannableStringBuilder(caption(r.answer, Int.MAX_VALUE))
            val at = sb.length
            sb.append("\n\n語音沒出來：$msg。點「點一下重試」再念一次")
            sb.setSpan(ForegroundColorSpan(palette.accent), at, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            reply.text = sb
            setAction(Pending.RETRY)
            if (::orb.isInitialized) orb.contentDescription = "語音球，語音沒出來，點一下重試"
            return
        }
        val hint = if (r is Retry.Ask) "點下面的「點一下重試」，或點語音球重送。" else "點下面的「點一下重試」，或點語音球再試一次。"
        reply.text = listOfNotNull(prefix, "$msg。$hint").joinToString("\n")
        setAction(Pending.RETRY)
        if (::orb.isInitialized) {
            orb.contentDescription = "語音球，剛才沒成功，點一下重試"
            Motion.haptic(orb)
        }
    }

    private fun start() {
        job?.cancel()
        player.release()
        retry = Retry.None
        if (::orb.isInitialized) orb.contentDescription = "語音球，點一下開始或結束說話"
        if (!signedIn()) {
            orb.mode = OrbView.Mode.IDLE
            heard.text = ""
            reply.text = "請先在 App 登入"
            setAction(Pending.LOGIN)
            return
        }
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            orb.mode = OrbView.Mode.IDLE
            reply.text = "需要麥克風權限才能聽你說話"
            setAction(Pending.MIC)
            return
        }
        launch { voice.converse() }
    }

    private fun scrollToEnd() = replyScroll.post { replyScroll.smoothScrollTo(0, reply.height) }

    /** Keeps the line being spoken in the middle of the caption box. */
    private fun follow(charOffset: Int) {
        val layout = reply.layout ?: return
        val line = layout.getLineForOffset(charOffset.coerceIn(0, reply.text.length))
        val y = layout.getLineTop(line) + reply.paddingTop - replyScroll.height / 3
        replyScroll.smoothScrollTo(0, y.coerceAtLeast(0))
    }

    /** The whole answer with the first [spokenEnd] characters in the text colour and the rest dimmed. */
    private fun caption(answer: String, spokenEnd: Int): CharSequence {
        val sb = SpannableStringBuilder(answer)
        val end = spokenEnd.coerceIn(0, sb.length)
        if (end < sb.length) sb.setSpan(ForegroundColorSpan(palette.dim), end, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        return sb
    }
}
