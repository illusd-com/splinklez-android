package cc.huhm.splinklez.assistant

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.KeyguardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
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
import android.widget.TextView
import cc.huhm.splinklez.MainActivity
import cc.huhm.splinklez.alerts.Notifier
import cc.huhm.splinklez.data.Graph
import cc.huhm.splinklez.data.UnauthorizedException
import cc.huhm.splinklez.polish.Motion
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Compact bottom bar used when the user says the wake word but Splinklez is not
 * the default digital assistant (so a VoiceInteractionSession cannot open).
 */
class VoiceOverlayActivity : Activity() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var job: Job? = null
    private lateinit var recorder: LevelRecorder
    private lateinit var player: AssistantPlayer
    private lateinit var session: VoiceSession
    private var conversationId: String? = null
    private var finishListening = false

    private lateinit var palette: Palette
    private lateinit var panel: LinearLayout
    private lateinit var heard: TextView
    private lateinit var reply: TextView
    private lateinit var seeing: TextView
    private lateinit var orb: OrbView
    private lateinit var action: TextView

    private enum class Pending { NONE, LOGIN, MIC, RETRY }
    private var pending = Pending.NONE
    private sealed class Retry {
        object None : Retry()
        class Ask(val said: String) : Retry()
        class Speak(val answer: String, val from: Int) : Retry()
    }
    private var retry: Retry = Retry.None

    private fun dp(v: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, resources.displayMetrics)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        palette = Palette.load(this)
        window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT
        if (Build.VERSION.SDK_INT >= 21) {
            window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
        }
        recorder = LevelRecorder(this)
        player = AssistantPlayer(this)
        session = VoiceSession(this, host)

        val root = FrameLayout(this).apply {
            setBackgroundColor(Color.TRANSPARENT)
            setOnClickListener { finish() }
        }
        panel = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            val pad = dp(12f).toInt()
            setPadding(pad, dp(10f).toInt(), pad, dp(10f).toInt())
            background = GradientDrawable().apply {
                setColor(palette.panel)
                cornerRadius = dp(20f)
            }
            elevation = dp(8f)
            isClickable = true
        }
        orb = OrbView(this, palette).apply {
            contentDescription = "語音球，點一下開始或結束說話"
            setOnClickListener { onOrbTap() }
        }
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        seeing = TextView(this).apply {
            text = "正在看螢幕"
            setTextColor(palette.dim)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            visibility = View.GONE
        }
        heard = TextView(this).apply {
            setTextColor(palette.dim)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        reply = TextView(this).apply {
            setTextColor(palette.text)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            maxLines = 3
            ellipsize = TextUtils.TruncateAt.END
        }
        action = TextView(this).apply {
            setTextColor(palette.accent)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            visibility = View.GONE
            setOnClickListener { onAction() }
        }
        col.addView(seeing)
        col.addView(heard)
        col.addView(reply)
        col.addView(action)
        panel.addView(orb, LinearLayout.LayoutParams(dp(52f).toInt(), dp(52f).toInt()))
        panel.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = dp(8f).toInt() })
        val wrap = FrameLayout(this)
        wrap.addView(panel, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM).apply {
            leftMargin = dp(12f).toInt(); rightMargin = dp(12f).toInt(); bottomMargin = dp(20f).toInt()
        })
        root.addView(wrap, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        val base = (panel.layoutParams as FrameLayout.LayoutParams)
        panel.setOnApplyWindowInsetsListener { _, insets ->
            @Suppress("DEPRECATION")
            (panel.layoutParams as FrameLayout.LayoutParams).bottomMargin = dp(20f).toInt() + insets.systemWindowInsetBottom
            panel.requestLayout()
            insets
        }
        installSwipe(panel)
        setContentView(root)
        panel.translationY = dp(48f)
        panel.alpha = 0f
        panel.animate().translationY(0f).alpha(1f).setDuration(240).setInterpolator(DecelerateInterpolator(1.6f)).start()

        val km = getSystemService(KeyguardManager::class.java)
        if (km?.isKeyguardLocked == true) {
            reply.text = "手機鎖著，先解鎖再叫我"
            return
        }
        start()
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun installSwipe(v: View) {
        var downY = 0f
        var dragging = false
        val slop = dp(8f)
        v.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { downY = e.rawY; dragging = false; false }
                MotionEvent.ACTION_MOVE -> {
                    val dy = e.rawY - downY
                    if (!dragging && dy > slop) dragging = true
                    if (dragging) panel.translationY = dy.coerceAtLeast(0f)
                    dragging
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> if (dragging) {
                    if (panel.translationY > dp(64f)) finish()
                    else panel.animate().translationY(0f).setDuration(180).setInterpolator(DecelerateInterpolator()).start()
                    dragging = false
                    true
                } else false
                else -> false
            }
        }
    }

    private val host = object : VoiceSession.Host {
        override val recorder get() = this@VoiceOverlayActivity.recorder
        override val player get() = this@VoiceOverlayActivity.player
        override var conversationId: String?
            get() = this@VoiceOverlayActivity.conversationId
            set(v) { this@VoiceOverlayActivity.conversationId = v }
        override var finishListening: Boolean
            get() = this@VoiceOverlayActivity.finishListening
            set(v) { this@VoiceOverlayActivity.finishListening = v }
        override fun setHeard(s: String) { heard.text = s }
        override fun setReply(s: CharSequence) { reply.text = s }
        override fun setSeeing(on: Boolean) { seeing.visibility = if (on) View.VISIBLE else View.GONE }
        override fun setMode(mode: OrbView.Mode) { orb.mode = mode }
        override fun setLevel(level: Float) { orb.level = level }
        override fun note(s: String) {}
        override fun kick() { orb.kick() }
        override fun scrollToEnd() {}
        override fun follow(charOffset: Int) {}
        override fun caption(answer: String, spokenEnd: Int): CharSequence {
            val sb = SpannableStringBuilder(answer)
            val end = spokenEnd.coerceIn(0, sb.length)
            if (end < sb.length) sb.setSpan(ForegroundColorSpan(palette.dim), end, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            return sb
        }
        override fun screenBitmap(): Bitmap? = null
        override fun assistText(): String = ""
        override fun clearScreenCapture() {}
        override fun onRetrySpeak(answer: String, from: Int) { retry = Retry.Speak(answer, from) }
        override fun onRetryAsk(said: String) { retry = Retry.Ask(said) }
        override fun onRetryClear() { retry = Retry.None }
    }

    private fun start() {
        job?.cancel()
        player.release()
        retry = Retry.None
        if (!signedIn()) {
            orb.mode = OrbView.Mode.IDLE
            reply.text = "請先在 App 登入"
            setAction(Pending.LOGIN)
            return
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            orb.mode = OrbView.Mode.IDLE
            reply.text = "需要麥克風權限才能聽你說話"
            setAction(Pending.MIC)
            return
        }
        launch { session.converse() }
    }

    private fun signedIn() = runCatching { Graph.session.session.value != null }.getOrDefault(false)

    private fun launch(block: suspend () -> Unit) {
        job?.cancel()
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

    private fun fail(e: Throwable) {
        orb.level = 0f
        orb.mode = OrbView.Mode.IDLE
        if (e is UnauthorizedException) {
            retry = Retry.None
            reply.text = "登入過期了，請先在 App 重新登入"
            setAction(Pending.LOGIN)
            return
        }
        reply.text = Speech.friendlyError(e).trimEnd('。') + "。點一下再試。"
        setAction(Pending.RETRY)
        Motion.haptic(orb)
    }

    private fun setAction(p: Pending) {
        pending = p
        action.text = when (p) {
            Pending.LOGIN -> "開啟 App 登入"
            Pending.MIC -> "允許使用麥克風"
            Pending.RETRY -> "再試一次"
            Pending.NONE -> ""
        }
        action.visibility = if (p == Pending.NONE) View.GONE else View.VISIBLE
    }

    private fun onAction() {
        when (pending) {
            Pending.RETRY -> onOrbTap()
            Pending.LOGIN -> {
                startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP).putExtra(Notifier.EXTRA_OPEN, "chat"))
                finish()
            }
            Pending.MIC -> startActivity(Intent(this, MicPermissionActivity::class.java))
            Pending.NONE -> {}
        }
    }

    private fun onOrbTap() {
        when (orb.mode) {
            OrbView.Mode.LISTENING -> finishListening = true
            OrbView.Mode.THINKING, OrbView.Mode.SPEAKING -> { job?.cancel(); player.release(); start() }
            OrbView.Mode.IDLE -> when (val r = retry) {
                is Retry.Ask -> launch { session.askAndSpeak(r.said); session.followUp() }
                is Retry.Speak -> launch { session.speak(r.answer, r.from) }
                Retry.None -> start()
            }
        }
    }

    override fun onDestroy() {
        job?.cancel()
        recorder.cancel()
        player.release()
        scope.cancel()
        super.onDestroy()
    }
}
