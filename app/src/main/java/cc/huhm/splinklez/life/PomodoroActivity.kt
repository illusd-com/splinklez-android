package cc.huhm.splinklez.life

import android.os.Bundle
import android.os.CountDownTimer
import android.view.Gravity
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.ComponentActivity
import cc.huhm.splinklez.announce.Ui
import cc.huhm.splinklez.extras.header

/** 離線番茄鐘。計時只留在這台裝置上。 */
class PomodoroActivity : ComponentActivity() {
    private var workMin = 25
    private var breakMin = 5
    private var mode = "work"
    private var leftMs = 25 * 60_000L
    private var running = false
    private var done = 0
    private var timer: CountDownTimer? = null
    private lateinit var ui: Ui
    private lateinit var clock: TextView
    private lateinit var status: TextView
    private lateinit var startBtn: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ui = Ui(this)
        ui.styleWindow(this)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(ui.bg) }
        val top = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; val p = ui.px(20f); setPadding(p, ui.px(14f), p, 0) }
        header(top, ui, "生活", "在這台裝置上計時", "番茄鐘") { finish() }
        root.addView(top)
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; val p = ui.px(20f); setPadding(p, ui.px(16f), p, ui.px(80f)) }
        col.addView(ui.text("計時只在這台裝置上進行，不會上傳。", 14f, ui.palette.dim))
        clock = ui.text(fmt(leftMs), 56f, bold = true, serif = true).apply { gravity = Gravity.CENTER }
        col.addView(clock, ui.lp(top = 20f))
        status = ui.text("專注　今天完成 0 輪", 15f)
        col.addView(status, ui.lp(top = 8f))
        val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        startBtn = ui.button("開始", true) { toggle() }
        actions.addView(startBtn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        actions.addView(ui.button("重設", false) { reset() }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = ui.px(8f) })
        col.addView(actions, ui.lp(top = 16f))
        col.addView(ui.text("專注與休息時間可在開始前調整（分鐘）。", 13f, ui.palette.dim), ui.lp(top = 16f))
        val times = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        times.addView(ui.button("專注 25", false) { if (!running) { workMin = 25; reset() } })
        times.addView(ui.button("專注 15", false) { if (!running) { workMin = 15; reset() } }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginStart = ui.px(8f) })
        times.addView(ui.button("休息 5", false) { if (!running) { breakMin = 5; if (mode == "break") { leftMs = breakMin * 60_000L; render() } } }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginStart = ui.px(8f) })
        col.addView(times, ui.lp(top = 8f))
        root.addView(ScrollView(this).apply { addView(col); isFillViewport = true }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
    }

    private fun fmt(ms: Long): String {
        val s = ((ms + 500) / 1000).coerceAtLeast(0)
        return "%02d:%02d".format(s / 60, s % 60)
    }

    private fun render() {
        clock.text = fmt(leftMs)
        val label = if (mode == "work") "專注" else "休息"
        status.text = "${label}　今天完成 $done 輪"
        startBtn.text = if (running) "暫停" else "開始"
    }

    private fun toggle() {
        if (running) {
            timer?.cancel(); running = false; render(); return
        }
        running = true
        render()
        timer?.cancel()
        timer = object : CountDownTimer(leftMs, 200) {
            override fun onTick(ms: Long) { leftMs = ms; clock.text = fmt(ms) }
            override fun onFinish() {
                if (mode == "work") {
                    done += 1
                    mode = "break"
                    leftMs = breakMin * 60_000L
                    status.text = "休息一下。今天完成 $done 輪。"
                } else {
                    mode = "work"
                    leftMs = workMin * 60_000L
                    status.text = "開始下一輪。"
                }
                running = false
                render()
            }
        }.start()
    }

    private fun reset() {
        timer?.cancel()
        running = false
        mode = "work"
        leftMs = workMin * 60_000L
        render()
    }

    override fun onDestroy() {
        timer?.cancel()
        super.onDestroy()
    }
}
