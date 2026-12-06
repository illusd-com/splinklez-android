package cc.huhm.splinklez.extras

import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import cc.huhm.splinklez.BuildConfig
import cc.huhm.splinklez.announce.Ui
import cc.huhm.splinklez.data.Graph
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

/** JSON calls with the app's session token, for the native screens (GET, POST, PATCH, DELETE). */
object Http {
    suspend fun call(method: String, path: String, body: JSONObject? = null, auth: Boolean = true, timeoutMs: Long = 25_000): JSONObject =
        withTimeout(timeoutMs) {
            withContext(Dispatchers.IO) {
                val b = Request.Builder().url(BuildConfig.API_BASE + path).header("accept", "application/json").header("user-agent", Net.ua)
                if (auth) runCatching { Graph.session.session.value?.token }.getOrNull()?.let { b.header("authorization", "Bearer $it") }
                val rb = (body ?: if (method == "GET") null else JSONObject()).let { it?.toString()?.toRequestBody("application/json; charset=utf-8".toMediaType()) }
                b.method(method, if (method == "GET") null else rb)
                Net.http.newCall(b.build()).execute().use { res ->
                    val text = res.body?.string().orEmpty()
                    val j = runCatching { JSONObject(text) }.getOrElse { JSONObject() }
                    if (!res.isSuccessful) throw Net.HttpError(j.optString("error").ifBlank { "伺服器暫時沒有回應（${res.code}）" })
                    j
                }
            }
        }

    suspend fun bytes(path: String, timeoutMs: Long = 25_000): ByteArray = withTimeout(timeoutMs) {
        withContext(Dispatchers.IO) {
            val r = Request.Builder().url(BuildConfig.API_BASE + path).header("user-agent", Net.ua).build()
            Net.http.newCall(r).execute().use { res ->
                if (!res.isSuccessful) throw Net.HttpError("圖片暫時讀不到（${res.code}）")
                res.body?.bytes() ?: ByteArray(0)
            }
        }
    }
}

fun JSONObject.s(k: String): String = optString(k).let { if (it == "null") "" else it }
fun JSONArray?.objs(): List<JSONObject> = if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }

/**
 * Base for the standalone native screens: header, a scrolling column, insets, and small view builders.
 * No web content anywhere: every row is a native view fed by the site's JSON APIs.
 */
abstract class PageActivity : ComponentActivity() {
    protected lateinit var ui: Ui
    protected lateinit var col: LinearLayout

    protected fun frame(kicker: String, rest: String, title: String): LinearLayout {
        ui = Ui(this)
        ui.styleWindow(this)
        col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; val p = ui.px(20f); setPadding(p, ui.px(14f), p, ui.px(120f)) }
        header(col, ui, kicker, rest, title) { finish() }
        val scroll = ScrollView(this).apply { setBackgroundColor(ui.bg); isFillViewport = true; addView(col) }
        scroll.setOnApplyWindowInsetsListener { v, insets ->
            @Suppress("DEPRECATION")
            v.setPadding(insets.systemWindowInsetLeft, insets.systemWindowInsetTop, insets.systemWindowInsetRight, insets.systemWindowInsetBottom)
            insets
        }
        setContentView(scroll)
        return col
    }

    protected fun signedIn(): Boolean = runCatching { Graph.session.session.value }.getOrNull() != null

    protected fun tv(text: CharSequence, size: Float = 15f, dim: Boolean = false, bold: Boolean = false, serif: Boolean = false): TextView =
        ui.text(text, size, if (dim) ui.palette.dim else ui.palette.text, bold, serif)

    protected fun LinearLayout.add(v: View, top: Float = 0f): View { addView(v, ui.lp(top = top)); return v }

    protected fun LinearLayout.line(top: Float = 10f) = addView(View(this@PageActivity).apply { setBackgroundColor(ui.hair) }, ui.lp(h = ui.px(1f), top = top))

    protected fun section(box: LinearLayout, title: String, top: Float = 18f) { box.add(tv(title, 19f, bold = true, serif = true), top) }

    /** A list row: title, optional dim sub line, optional right-aligned value. */
    protected fun row(title: String, sub: String? = null, value: String? = null, onClick: (() -> Unit)? = null): LinearLayout {
        val v = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, ui.px(10f), 0, ui.px(10f)) }
        val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        top.addView(tv(title, 16f, bold = true), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        if (!value.isNullOrBlank()) top.addView(tv(value, 15f).apply { gravity = Gravity.END; setPadding(ui.px(10f), 0, 0, 0) })
        v.addView(top)
        if (!sub.isNullOrBlank()) v.addView(tv(sub, 13f, dim = true), ui.lp(top = 2f))
        if (onClick != null) { v.isClickable = true; v.setOnClickListener { onClick() } }
        return v
    }

    protected fun rows(box: LinearLayout, items: List<View>) {
        items.forEachIndexed { i, r ->
            box.addView(r)
            box.line(0f)
            rise(r, i, ui)
        }
    }

    protected fun field(hint: String, number: Boolean = false, decimal: Boolean = false, initial: String = "", lines: Int = 1): EditText = EditText(this).apply {
        this.hint = hint
        setText(initial)
        setTextColor(ui.palette.text)
        setHintTextColor(ui.palette.dim)
        textSize = 16f
        inputType = when {
            number && decimal -> InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            number -> InputType.TYPE_CLASS_NUMBER
            lines > 1 -> InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            else -> InputType.TYPE_CLASS_TEXT
        }
        if (lines > 1) { minLines = lines; gravity = Gravity.TOP }
        val p = ui.px(10f)
        setPadding(p, p, p, p)
        background = android.graphics.drawable.GradientDrawable().apply { cornerRadius = ui.dp(8f); setStroke(ui.px(1f), ui.hair) }
    }

    protected fun spinner(items: List<String>, selected: String? = null, onPick: (String) -> Unit): Spinner = Spinner(this).apply {
        adapter = ArrayAdapter(this@PageActivity, android.R.layout.simple_spinner_dropdown_item, items)
        setSelection(items.indexOf(selected).coerceAtLeast(0))
        var first = true
        onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) { if (first) { first = false; if (items[pos] == selected) return }; onPick(items[pos]) }
            override fun onNothingSelected(p: AdapterView<*>?) {}
        }
    }

    protected fun cityOrDefault(): String = runCatching { Graph.prefs.city }.getOrDefault("臺北市").takeIf { it in CITY_NAMES } ?: "臺北市"

    /** Runs [work] with a loading line in [box]; failures show a reason and 重試. Cancels the previous load on this box. */
    private val jobs = HashMap<LinearLayout, Job>()
    protected fun load(box: LinearLayout, work: suspend () -> Unit) {
        jobs[box]?.cancel()
        box.removeAllViews()
        box.addView(tv("讀取中…", 14f, dim = true), ui.lp(top = 6f))
        jobs[box] = lifecycleScope.launch {
            try {
                work()
            } catch (e: Exception) {
                if (e is CancellationException && e !is TimeoutCancellationException) throw e
                box.removeAllViews()
                box.addView(tv("暫時讀不到：${Net.why(e)}", 15f, dim = true), ui.lp(top = 6f))
                box.addView(ui.button("重試", false) { load(box, work) }, ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, top = 10f))
            }
        }
    }

    protected fun sourceLine(box: LinearLayout, j: JSONObject) {
        val src = j.s("source")
        if (src.isNotBlank()) box.add(tv("資料：$src", 12f, dim = true), 14f)
    }

    protected fun toast(msg: String) = android.widget.Toast.makeText(this, msg, android.widget.Toast.LENGTH_SHORT).show()

    protected fun openExternal(url: String) {
        runCatching { startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url)).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
}
