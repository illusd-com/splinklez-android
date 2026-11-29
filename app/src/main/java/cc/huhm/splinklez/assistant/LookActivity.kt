package cc.huhm.splinklez.assistant

import android.graphics.BitmapFactory
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.FileProvider
import androidx.lifecycle.lifecycleScope
import cc.huhm.splinklez.announce.Ui
import cc.huhm.splinklez.data.Graph
import cc.huhm.splinklez.extras.header
import cc.huhm.splinklez.announce.RecordFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File

/**
 * 看圖問代理人：從相簿或相機挑一張圖（先在手機上縮小），寫一句問題，答案由看圖模型整理後再交給代理人。
 * Kept as its own screen so we do not have to hook the recovered chat UI.
 */
class LookActivity : ComponentActivity() {
    private lateinit var ui: Ui
    private lateinit var thumbs: LinearLayout
    private lateinit var question: EditText
    private lateinit var answer: TextView
    private lateinit var status: TextView
    private lateinit var asks: LinearLayout
    private val files = mutableListOf<AgentImage.Uploaded>()
    private var cameraUri: Uri? = null
    private var lastQuestion = ""
    private var failBar: android.view.View? = null

    private val pick = registerForActivityResult(ActivityResultContracts.GetContent()) { uri -> if (uri != null) add(uri) }
    private val take = registerForActivityResult(ActivityResultContracts.TakePicture()) { ok -> if (ok) cameraUri?.let { add(it) } }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ui = Ui(this)
        ui.styleWindow(this)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(ui.bg) }
        val top = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; val p = ui.px(20f); setPadding(p, ui.px(14f), p, ui.px(8f)) }
        header(top, ui, "代理人", "報價・路況・發票", "看圖") { finish() }
        root.addView(top, ui.lp())
        if (runCatching { Graph.session.session.value }.getOrNull() == null) {
            top.addView(ui.text("請先在 App 登入，才能請代理人看圖。", 15f, ui.palette.dim), ui.lp(top = 18f))
            setContentView(root)
            return
        }
        val scroll = ScrollView(this)
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; val p = ui.px(20f); setPadding(p, 0, p, p) }
        col.addView(ui.text("先選一張截圖或照片，再寫你想問的事。圖片會在手機上縮小後才送出，看完就不會在伺服器上留下原圖。發票可以請它對過中獎號碼。", 14f, ui.palette.dim), ui.lp(top = 10f))
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row.addView(btn("相簿") { pick.launch("image/*") }, lpBtn())
        row.addView(btn("拍照") { launchCamera() }.apply { (layoutParams as LinearLayout.LayoutParams).marginStart = ui.px(10f) }, lpBtn())
        col.addView(row, ui.lp(top = 14f))
        thumbs = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        col.addView(thumbs, ui.lp(top = 10f))
        question = EditText(this).apply {
            hint = "例如：這張發票有中獎嗎、這是哪裡的路況、幫我整理這張報價"
            setTextColor(ui.palette.text)
            setHintTextColor(ui.palette.dim)
            setBackgroundColor(0x00000000)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            minLines = 2
            maxLines = 5
        }
        col.addView(question, ui.lp(top = 8f))
        col.addView(btn("送出") { send() }.apply { gravity = Gravity.CENTER }, ui.lp(top = 10f, w = ViewGroup.LayoutParams.WRAP_CONTENT))
        status = ui.text("", 13f, ui.palette.dim)
        col.addView(status, ui.lp(top = 10f))
        asks = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(asks, ui.lp(top = 8f))
        answer = TextView(this).apply {
            setTextColor(ui.palette.text)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            setLineSpacing(ui.dp(4f), 1f)
            typeface = Typeface.SERIF
        }
        col.addView(answer, ui.lp(top = 8f))
        scroll.addView(col)
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        root.setOnApplyWindowInsetsListener { v, insets ->
            @Suppress("DEPRECATION")
            v.setPadding(insets.systemWindowInsetLeft, insets.systemWindowInsetTop, insets.systemWindowInsetRight, insets.systemWindowInsetBottom)
            insets
        }
        setContentView(root)
    }

    private fun lpBtn() = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)

    private fun btn(label: String, onClick: () -> Unit) = ui.text(label, 15f, if (ui.palette.dark) getColor(cc.huhm.splinklez.R.color.ink) else 0xffffffff.toInt()).apply {
        gravity = Gravity.CENTER
        val p = ui.px(12f)
        setPadding(p * 2, p, p * 2, p)
        background = android.graphics.drawable.GradientDrawable().apply { setColor(ui.palette.accent); cornerRadius = ui.dp(22f) }
        setOnClickListener { onClick() }
    }

    private fun launchCamera() {
        val dir = File(cacheDir, "images").apply { mkdirs() }
        val f = File(dir, "capture.jpg")
        val uri = FileProvider.getUriForFile(this, "$packageName.files", f)
        cameraUri = uri
        take.launch(uri)
    }

    private fun add(uri: Uri) {
        if (files.size >= 3) { status.text = "一次最多 3 張圖"; return }
        lifecycleScope.launch {
            status.text = "處理圖片中…"
            try {
                val jpeg = withContext(Dispatchers.Default) { AgentImage.shrink(this@LookActivity, uri) }
                val up = AgentImage.upload(jpeg, "photo.jpg")
                files.add(up)
                val iv = ImageView(this@LookActivity).apply {
                    val px = ui.px(56f)
                    layoutParams = LinearLayout.LayoutParams(px, px).apply { marginEnd = ui.px(8f) }
                    scaleType = ImageView.ScaleType.CENTER_CROP
                    setImageBitmap(BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size))
                    contentDescription = "已選的圖片"
                }
                thumbs.addView(iv)
                status.text = "已加上 ${files.size} 張圖"
            } catch (e: Exception) {
                status.text = e.message ?: "圖片處理失敗"
            }
        }
    }

    private fun send() {
        val q = question.text.toString().trim()
        if (files.isEmpty()) { status.text = "請先選一張圖片"; return }
        if (runCatching { Graph.session.session.value }.getOrNull() == null) { status.text = "請先登入"; return }
        lastQuestion = q.ifBlank { "幫我看看這張圖" }
        failBar?.let { asks.removeView(it) }
        failBar = null
        answer.text = ""
        asks.removeAllViews()
        status.text = "代理人正在看圖…"
        lifecycleScope.launch {
            val buf = StringBuilder()
            VoiceChat.stream(q.ifBlank { "幫我看看這張圖" }, null, AgentImage.filesArray(files), null, false)
                .catch { e -> showFail(e.message ?: "對話中斷了") }
                .collect { ev ->
                    when (ev.optString("type")) {
                        "delta" -> { buf.append(ev.optString("text")); answer.text = buf.toString() }
                        "tool" -> if (ev.optString("status") == "start") status.text = "正在${ev.optString("label").ifBlank { ev.optString("name") }}…"
                        "tool_confirm" -> addAsk(ev)
                        "error" -> showFail(ev.optString("message").ifBlank { "對話中斷了" })
                        "done" -> { status.text = if (buf.isBlank()) "沒有收到回答，再試一次" else "完成"; Reminders.sync(this@LookActivity) }
                    }
                }
        }
    }

    private fun addAsk(ev: JSONObject) {
        val id = ev.optString("id")
        val label = ev.optString("label")
        val row = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; val p = ui.px(8f); setPadding(p, p, p, p) }
        row.addView(ui.text("執行「$label」？", 14f, ui.palette.text), ui.lp())
        val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val run = ui.text("執行", 14f, ui.palette.accent).apply {
            setPadding(0, ui.px(8f), ui.px(16f), ui.px(8f))
            setOnClickListener { decide(id, true, row) }
        }
        val cancel = ui.text("不用", 14f, ui.palette.dim).apply {
            setPadding(0, ui.px(8f), 0, ui.px(8f))
            setOnClickListener { decide(id, false, row) }
        }
        actions.addView(run); actions.addView(cancel)
        row.addView(actions, ui.lp())
        asks.addView(row, ui.lp(top = 6f))
    }

    private fun showFail(raw: String) {
        status.text = ""
        failBar?.let { asks.removeView(it) }
        val bar = RecordFormat.viewFailBar(ui, raw, onRetry = { send() }, onIgnore = {
            failBar?.let { asks.removeView(it) }
            failBar = null
            status.text = "已略過這一步"
        })
        failBar = bar
        asks.addView(bar, ui.lp(top = 6f))
    }

    private fun decide(id: String, run: Boolean, row: LinearLayout) {
        lifecycleScope.launch {
            try {
                val token = Graph.session.session.value?.token ?: return@launch
                val body = JSONObject().put("action", if (run) "run" else "cancel").toString()
                    .toRequestBody("application/json; charset=utf-8".toMediaType())
                val req = Request.Builder()
                    .url(cc.huhm.splinklez.BuildConfig.API_BASE + "/api/agent/tool-calls/$id")
                    .header("authorization", "Bearer $token")
                    .post(body)
                    .build()
                withContext(Dispatchers.IO) { OkHttpClient().newCall(req).execute().close() }
                row.alpha = 0.5f
                if (run) Reminders.sync(this@LookActivity)
            } catch (_: Exception) {
                status.text = "沒有送出你的決定，再試一次"
            }
        }
    }
}
