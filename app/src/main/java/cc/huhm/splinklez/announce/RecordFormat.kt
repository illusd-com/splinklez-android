package cc.huhm.splinklez.announce

import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** Shared date / title / summary hierarchy for 公告 and 更新日誌 list rows. */
object RecordFormat {
    fun row(ui: Ui, date: String, title: String, summary: String?, onClick: (() -> Unit)? = null): LinearLayout {
        val col = LinearLayout(ui.ctx).apply { orientation = LinearLayout.VERTICAL }
        val padV = ui.px(14f)
        col.setPadding(0, padV, 0, padV)
        if (onClick != null) {
            col.isClickable = true
            col.setOnClickListener { onClick() }
        }
        col.addView(ui.text(date, 12f, ui.palette.dim))
        col.addView(ui.text(title, 18f, bold = true, serif = true), ui.lp(top = 2f))
        if (!summary.isNullOrBlank()) {
            col.addView(ui.text(summary, 14f, ui.palette.dim).apply {
                maxLines = 3
                ellipsize = android.text.TextUtils.TruncateAt.END
            }, ui.lp(top = 2f))
        }
        return col
    }

    fun pager(ui: Ui, scroll: ScrollView, hasMore: Boolean, showTop: Boolean, onMore: () -> Unit, onTop: () -> Unit): LinearLayout? {
        if (!hasMore && !showTop) return null
        val row = LinearLayout(ui.ctx).apply { orientation = LinearLayout.HORIZONTAL }
        if (hasMore) {
            val more = ui.text("顯示更多", 14f, ui.palette.accent).apply {
                val p = ui.px(12f)
                setPadding(0, p, ui.px(20f), p)
                minHeight = ui.px(48f)
                setOnClickListener { onMore() }
            }
            row.addView(more)
        }
        if (showTop) {
            val top = ui.text("回到頂部", 14f, ui.palette.dim).apply {
                val p = ui.px(12f)
                setPadding(0, p, 0, p)
                minHeight = ui.px(48f)
                setOnClickListener { scroll.smoothScrollTo(0, 0); onTop() }
            }
            row.addView(top)
        }
        return row
    }

    fun viewFailBar(ui: Ui, message: String, onRetry: () -> Unit, onIgnore: () -> Unit): LinearLayout {
        val col = LinearLayout(ui.ctx).apply { orientation = LinearLayout.VERTICAL }
        col.addView(ui.text(cc.huhm.splinklez.polish.PolishText.plainToolError(message), 14f, ui.palette.dim), ui.lp(top = 8f))
        val row = LinearLayout(ui.ctx).apply { orientation = LinearLayout.HORIZONTAL }
        val retry = ui.text("重新執行", 15f, ui.palette.accent).apply {
            val p = ui.px(12f); setPadding(0, p, ui.px(20f), p); minHeight = ui.px(48f)
            setOnClickListener { onRetry() }
        }
        val ignore = ui.text("忽略這步", 15f, ui.palette.dim).apply {
            val p = ui.px(12f); setPadding(0, p, 0, p); minHeight = ui.px(48f)
            setOnClickListener { onIgnore() }
        }
        row.addView(retry); row.addView(ignore)
        col.addView(row, ui.lp())
        return col
    }
}
