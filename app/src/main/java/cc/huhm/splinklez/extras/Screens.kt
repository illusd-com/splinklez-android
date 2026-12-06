package cc.huhm.splinklez.extras

import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import cc.huhm.splinklez.announce.Ui

/** Header used by the 1.3.0 screens: ← 返回, kicker, serif title, hairline. */
fun header(col: LinearLayout, ui: Ui, kicker: String, rest: String, title: String, onBack: () -> Unit) {
    col.addView(ui.text("← 返回", 14f, ui.palette.dim).apply {
        setPadding(0, ui.px(6f), ui.px(12f), ui.px(6f))
        setOnClickListener { onBack() }
    }, ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT))
    col.addView(ui.kicker(kicker, rest), ui.lp(top = 6f))
    col.addView(ui.text(title, 26f, bold = true, serif = true), ui.lp(top = 4f))
    col.addView(View(col.context).apply { setBackgroundColor(ui.palette.text) }, ui.lp(h = ui.px(1.5f), top = 10f))
}

/** Rows rise in one after another. */
fun rise(v: View, i: Int, ui: Ui) {
    v.alpha = 0f
    v.translationY = ui.dp(12f)
    v.animate().alpha(1f).translationY(0f).setStartDelay(45L * i.coerceAtMost(10)).setDuration(340).setInterpolator(android.view.animation.DecelerateInterpolator(1.6f)).start()
}

/** A pill that toggles (filter chips, direction picker). */
fun pill(ui: Ui, label: String, on: Boolean, onClick: () -> Unit) = ui.text(label, 13.5f, if (on) ui.onAccent else ui.palette.text).apply {
    val p = ui.px(8f)
    setPadding(p * 2, p, p * 2, p)
    background = android.graphics.drawable.GradientDrawable().apply {
        cornerRadius = ui.dp(18f)
        if (on) setColor(ui.palette.accent) else setStroke(ui.px(1f), ui.hair)
    }
    setOnClickListener {
        animate().scaleX(0.95f).scaleY(0.95f).setDuration(70).withEndAction { animate().scaleX(1f).scaleY(1f).setDuration(120).start() }.start()
        onClick()
    }
}

