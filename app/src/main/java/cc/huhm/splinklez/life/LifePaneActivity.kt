package cc.huhm.splinklez.life

import android.app.DatePickerDialog
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.ImageView
import android.widget.LinearLayout
import androidx.lifecycle.lifecycleScope
import cc.huhm.splinklez.extras.CITY_NAMES
import cc.huhm.splinklez.extras.Http
import cc.huhm.splinklez.extras.Net
import cc.huhm.splinklez.extras.PageActivity
import cc.huhm.splinklez.extras.objs
import cc.huhm.splinklez.extras.rise
import cc.huhm.splinklez.extras.s
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId

/**
 * 生活工具（除番茄鐘外）的原生畫面。每個工具都是原生檢視，資料來自網站的 JSON API
 * （/api/life/{kind}、/api/life/store）；沒有任何網頁嵌在 App 裡。圖片（雷達、衛星）以原生圖片載入。
 */
class LifePaneActivity : PageActivity() {
    private lateinit var box: LinearLayout
    private var city = "臺北市"
    private val tz = ZoneId.of("Asia/Taipei")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val slug = intent.getStringExtra(EXTRA_SLUG).orEmpty()
        val item = LifeCatalog.get(slug)
        val body = frame("生活", item?.group ?: "工具", item?.title ?: "生活工具")
        if (item == null) { body.add(tv("沒有這個工具。", 15f, dim = true), 18f); return }
        body.add(tv(item.summary, 14f, dim = true), 6f)
        if (item.needLogin && !signedIn()) { body.add(tv("請先在 App 登入，才能使用這個工具。", 15f, dim = true), 18f); return }
        city = cityOrDefault()
        box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        when (slug) {
            "aqi" -> { cityPicker(body) { reload() }; body.add(box, 6f); fetch("aqi") { aqi(it) } }
            "sea" -> { cityPicker(body) { reload() }; body.add(box, 6f); fetch("sea") { sea(it) } }
            "mountain" -> { body.add(box, 6f); fetch("mountain") { mountain(it) } }
            "radar" -> { body.add(box, 6f); fetch("radar") { radar(it) } }
            "uv" -> { cityPicker(body) { reload() }; body.add(box, 6f); fetch("uv") { uv(it) } }
            "trip" -> trip(body)
            "metro" -> metro(body)
            "fuel" -> { cityPicker(body) { reload() }; body.add(box, 6f); fetch("fuel") { fuel(it) } }
            "construction" -> { cityPicker(body) { reload() }; body.add(box, 6f); fetch("construction") { construction(it) } }
            "er" -> { cityPicker(body) { reload() }; body.add(box, 6f); fetch("er") { er(it) } }
            "idiom" -> { body.add(box, 6f); fetch("idiom") { idiom(it) } }
            "countdown" -> { body.add(box, 6f); fetch("countdown") { countdown(it) } }
            "invoice" -> invoice(body)
            "fx" -> fx(body)
            "utility" -> utility(body)
            "gobag" -> { body.add(box, 6f); gobag() }
            "ice" -> { body.add(box, 6f); ice() }
            "ledger" -> { body.add(box, 6f); ledger() }
            "trash-alert" -> { body.add(box, 6f); trashAlert() }
            else -> body.add(tv("這個工具還沒有原生畫面。", 15f, dim = true), 18f)
        }
    }

    // ── shared plumbing ──
    private var reload: () -> Unit = {}

    private fun cityPicker(body: LinearLayout, onPick: () -> Unit) {
        body.add(spinner(CITY_NAMES, city) { city = it; onPick() }, 10f)
    }

    /** GET /api/life/{kind}?city=… and paint with [paint]; `unavailable` and errors become a plain note. */
    private fun fetch(kind: String, extra: () -> String = { "" }, paint: LinearLayout.(JSONObject) -> Unit) {
        reload = {
            load(box) {
                val j = Http.call("GET", "/api/life/$kind?city=${Net.enc(city)}${extra()}", auth = false)
                box.removeAllViews()
                if (j.optBoolean("unavailable")) { box.add(tv(j.s("message").ifBlank { "這個項目暫時無法使用。" }, 15f, dim = true), 8f); return@load }
                box.paint(j)
                sourceLine(box, j)
            }
        }
        reload()
    }

    private fun hm(iso: String): String = runCatching { OffsetDateTime.parse(iso).atZoneSameInstant(tz).let { "${"%02d".format(it.hour)}:${"%02d".format(it.minute)}" } }.getOrDefault(iso)

    private fun LinearLayout.note(t: String, top: Float = 8f) { if (t.isNotBlank()) add(tv(t, 14f, dim = true), top) }

    // ── 天氣 ──
    private fun LinearLayout.aqi(j: JSONObject) {
        add(tv(j.s("headline"), 18f, bold = true, serif = true), 10f)
        val adv = j.optJSONObject("advice")
        adv?.s("general")?.let { note(it, 6f) }
        adv?.s("sensitive")?.let { if (it.isNotBlank()) add(tv("敏感族群：$it", 14f), 6f) }
        section(this, "未來預報")
        rows(this, j.optJSONArray("rows").objs().take(10).map { r -> row("${r.s("area")}　${r.s("date")} ${r.s("period")}", r.s("pollutant").takeIf { it.isNotBlank() }?.let { "主要污染物：$it" }, "AQI ${r.s("aqi")}　${r.s("band")}") })
    }

    private fun LinearLayout.sea(j: JSONObject) {
        val t = j.optJSONObject("tides")
        section(this, "潮汐　${t?.s("date").orEmpty()}", 10f)
        val st = t?.optJSONArray("stations").objs()
        if (st.isEmpty()) note("目前沒有這個縣市的潮汐資料。")
        rows(this, st.map { s ->
            row(s.s("name"), s.optJSONArray("events").objs().joinToString("　") { e -> "${hm(e.s("time"))} ${e.s("type")}" })
        })
        section(this, "海水浴場")
        val beaches = j.optJSONArray("beaches").objs()
        if (beaches.isEmpty()) note(j.s("beachNote").ifBlank { "目前沒有海水浴場水質資料。" }, 6f)
        rows(this, beaches.map { b -> row(b.s("name").ifBlank { b.s("title") }, listOf(b.s("note"), b.s("desc")).filter { it.isNotBlank() }.joinToString("　"), b.s("grade").ifBlank { b.s("level") }) })
    }

    private fun LinearLayout.mountain(j: JSONObject) {
        section(this, "測站", 10f)
        rows(this, j.optJSONArray("spots").objs().map { s ->
            val found = s.optBoolean("found")
            val sub = if (found) listOf(s.s("city"), s.s("weather").takeIf { it.isNotBlank() && it != "-99" }, s.s("wind").takeIf { it.isNotBlank() }?.let { "風 $it" }, s.optInt("rh", -1).takeIf { it >= 0 }?.let { "濕度 $it%" }).filterNotNull().filter { it.isNotBlank() }.joinToString("　") else "${s.s("city")}　測站目前沒有資料"
            row(s.s("name"), sub, if (found && !s.isNull("temp")) "%.1f°C".format(s.optDouble("temp")) else null)
        })
        j.optJSONObject("forecast")?.let { f -> section(this, "${f.s("city")}預報"); note("${f.s("wx")}　${f.optInt("minT")}–${f.optInt("maxT")}°C　降雨機率 ${f.optInt("pop")}%", 4f) }
    }

    private fun LinearLayout.radar(j: JSONObject) {
        j.optJSONArray("layers").objs().forEachIndexed { i, l ->
            add(tv(l.s("title"), 17f, bold = true, serif = true), if (i == 0) 12f else 22f)
            note(l.s("desc"), 2f)
            val img = ImageView(this@LifePaneActivity).apply { adjustViewBounds = true; scaleType = ImageView.ScaleType.FIT_CENTER; setBackgroundColor(ui.hair); minimumHeight = ui.px(180f); alpha = 0f }
            add(img, 8f)
            rise(img, i, ui)
            val src = l.s("src")
            lifecycleScope.launch {
                runCatching {
                    val bytes = Http.bytes(src)
                    val bmp = withContext(Dispatchers.Default) { decodeScaled(bytes, 1600) }
                    img.setImageBitmap(bmp); img.animate().alpha(1f).setDuration(380).start()
                }.onFailure { img.visibility = android.view.View.GONE; this@radar.note("這張圖暫時讀不到。", 4f) }
            }
        }
    }

    private fun decodeScaled(b: ByteArray, max: Int): Bitmap? {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(b, 0, b.size, o)
        var s = 1
        while (o.outWidth / s > max) s *= 2
        return BitmapFactory.decodeByteArray(b, 0, b.size, BitmapFactory.Options().apply { inSampleSize = s })
    }

    private fun LinearLayout.uv(j: JSONObject) {
        val v = j.optDouble("uvi", Double.NaN)
        add(tv(if (v.isNaN()) "—" else "%.1f".format(v), 54f, bold = true, serif = true), 12f)
        add(tv("${j.s("city")}　${j.s("level")}", 17f, bold = true), 0f)
        j.optJSONObject("advice")?.let { a -> note(a.s("short"), 8f); note(a.s("detail"), 4f) }
        note("測站：${j.s("site")}　${j.s("time")}", 8f)
    }

    private fun trip(body: LinearLayout) {
        var a = city; var b = CITY_NAMES.firstOrNull { it != city } ?: "臺中市"
        body.add(tv("出發的縣市", 13f, dim = true), 12f)
        body.add(spinner(CITY_NAMES, a) { a = it })
        body.add(tv("要比較的縣市", 13f, dim = true), 8f)
        body.add(spinner(CITY_NAMES, b) { b = it })
        body.add(box, 10f)
        val go = { fetch("trip", { "&a=${Net.enc(a)}&b=${Net.enc(b)}" }) { j ->
            j.s("hint").takeIf { it.isNotBlank() }?.let { add(tv(it, 16f, serif = true), 8f) }
            for (k in listOf("a", "b")) {
                val c = j.optJSONObject(k) ?: continue
                section(this, c.s("city"))
                rows(this, c.optJSONArray("periods").objs().map { p ->
                    row("${p.s("start").drop(5).take(11)} – ${p.s("end").drop(11).take(5)}", "${p.s("wx")}　降雨 ${p.optInt("pop")}%　${p.s("ci")}", "${p.optInt("minT")}–${p.optInt("maxT")}°C")
                })
            }
        } }
        body.add(ui.button("比較兩個縣市", true) { go() }, 8f)
        go()
    }

    // ── 交通 ──
    private fun metro(body: LinearLayout) {
        val systems = linkedMapOf("臺北捷運" to "TRTC", "桃園捷運" to "TYMC", "臺中捷運" to "TMRT", "高雄捷運" to "KRTC", "高雄輕軌" to "KLRT", "新北輕軌" to "NTDLRT")
        var sys = "臺北捷運"
        body.add(spinner(systems.keys.toList(), sys) { sys = it }, 10f)
        val q = field("站名，例如：中山、市政府")
        body.add(q, 8f)
        body.add(box, 8f)
        val go = { fetch("metro", { "&system=${systems[sys]}&q=${Net.enc(q.text.toString().trim())}" }) { j ->
            val etas = j.optJSONArray("etas").objs()
            if (j.s("station").isNotBlank()) add(tv(j.s("station"), 18f, bold = true, serif = true), 10f)
            if (etas.isEmpty()) note(j.s("note").ifBlank { "目前沒有即將到站的列車。" }, 8f)
            rows(this, etas.map { e -> row(e.s("dest").let { if (it.isBlank() || it == "—") "—" else "往 $it" }, e.s("line").ifBlank { null }, e.s("eta")) })
        } }
        body.add(ui.button("查詢到站時間", true) { go() }, 8f)
    }

    private fun LinearLayout.fuel(j: JSONObject) {
        val ps = j.optJSONArray("places").objs()
        if (ps.isEmpty()) note("這個縣市沒有找到站點。")
        rows(this, ps.take(30).map { p ->
            val sub = listOf(p.s("town") + p.s("address"), p.s("hours"), p.optJSONArray("fuels")?.let { f -> (0 until f.length()).joinToString("、") { f.optString(it) } }).filter { !it.isNullOrBlank() }.joinToString("　")
            row("${p.s("name")}（${p.s("kind")}）", sub, p.optDouble("km", Double.NaN).takeIf { !it.isNaN() }?.let { "%.1f 公里".format(it) }) {
                val lat = p.optDouble("lat"); val lon = p.optDouble("lon")
                runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("geo:$lat,$lon?q=$lat,$lon(${Uri.encode(p.s("name"))})"))) }
            }
        })
    }

    private fun LinearLayout.construction(j: JSONObject) {
        val rs = j.optJSONArray("rows").objs()
        if (rs.isEmpty()) note(j.s("note").ifBlank { "目前沒有施工或管制。" }, 10f)
        rows(this, rs.take(40).map { r -> row(r.s("title"), listOf(r.s("where"), r.s("when"), r.s("extra")).filter { it.isNotBlank() }.joinToString("　"), r.s("source")) })
    }

    // ── 防災 ──
    private fun LinearLayout.er(j: JSONObject) {
        val hs = j.optJSONArray("hospitals").objs()
        if (hs.isEmpty()) note("這個縣市目前沒有急診資料。", 10f)
        rows(this, hs.map { h ->
            row(h.s("name"), "${h.s("level")}　等看診 ${h.optInt("waitSee")}　等推床 ${h.optInt("waitBed")}　等病房 ${h.optInt("waitWard")}　等加護 ${h.optInt("waitIcu")}", h.s("busy"))
        })
        note("人數為急診即時等候人數，僅供參考；緊急狀況請直接撥 119。", 12f)
    }

    private fun gobag(): Unit = load(box) {
        val items = Http.call("GET", "/api/life/store?kind=gobag").optJSONArray("items") ?: JSONArray()
        paintGobag(items)
    }

    private fun paintGobag(items: JSONArray) {
        box.removeAllViews()
        val list = items.objs()
        val done = list.count { it.optBoolean("checked") }
        box.add(tv("已備齊 $done / ${list.size}", 17f, bold = true, serif = true), 10f)
        list.forEachIndexed { i, it ->
            val v = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, ui.px(6f), 0, ui.px(6f)) }
            v.addView(CheckBox(this).apply {
                text = it.s("name"); setTextColor(ui.palette.text); textSize = 15.5f; isChecked = it.optBoolean("checked")
                setOnCheckedChangeListener { _, on -> it.put("checked", on); saveGobag(items) }
            })
            val sub = listOf(it.s("note"), if (it.optBoolean("hasExpiry")) "效期：" + it.s("expiry").ifBlank { "未設定（點一下設定）" } else "").filter { s -> s.isNotBlank() }.joinToString("　")
            if (sub.isNotBlank()) v.addView(tv(sub, 13f, dim = true).apply { setPadding(ui.px(34f), 0, 0, 0) })
            if (it.optBoolean("hasExpiry")) v.setOnClickListener { _ -> pickDate(it.s("expiry")) { d -> it.put("expiry", d); saveGobag(items); paintGobag(items) } }
            box.addView(v); box.line(0f); rise(v, i, ui)
        }
    }

    private fun saveGobag(items: JSONArray) {
        lifecycleScope.launch { runCatching { Http.call("POST", "/api/life/store", JSONObject().put("kind", "gobag").put("items", items)) }.onFailure { toast(Net.why(it)) } }
    }

    private fun pickDate(cur: String, onDate: (String) -> Unit) {
        val d = runCatching { LocalDate.parse(cur) }.getOrDefault(LocalDate.now(tz).plusMonths(6))
        DatePickerDialog(this, { _, y, m, day -> onDate("%04d-%02d-%02d".format(y, m + 1, day)) }, d.year, d.monthValue - 1, d.dayOfMonth).show()
    }

    private fun ice(): Unit = load(box) {
        val c = Http.call("GET", "/api/life/store?kind=ice").optJSONObject("card") ?: JSONObject()
        box.removeAllViews()
        box.add(tv("只存在你的帳號，登入後才看得到。", 13f, dim = true), 6f)
        val name = field("姓名", initial = c.s("name")); val blood = field("血型（例如 O+）", initial = c.s("bloodType"))
        val allergy = field("過敏", initial = c.s("allergies"), lines = 2); val cond = field("慢性病或用藥", initial = c.s("conditions"), lines = 2)
        val notes = field("其他備註", initial = c.s("notes"), lines = 2)
        for ((i, f) in listOf(name, blood, allergy, cond, notes).withIndex()) { box.add(f, if (i == 0) 12f else 8f) }
        section(box, "緊急聯絡人")
        val existing = c.optJSONArray("contacts").objs()
        val cn = ArrayList<Triple<android.widget.EditText, android.widget.EditText, android.widget.EditText>>()
        for (i in 0 until 3) {
            val e = existing.getOrNull(i)
            val n = field("聯絡人 ${i + 1} 姓名", initial = e?.s("name").orEmpty()); val r = field("關係", initial = e?.s("relation").orEmpty()); val p = field("電話", initial = e?.s("phone").orEmpty())
            box.add(n, 8f); box.add(r, 4f); box.add(p, 4f); cn += Triple(n, r, p)
        }
        box.add(ui.button("儲存", true) {
            val card = JSONObject().put("name", name.text.toString()).put("bloodType", blood.text.toString()).put("allergies", allergy.text.toString())
                .put("conditions", cond.text.toString()).put("notes", notes.text.toString())
                .put("contacts", JSONArray().also { arr -> cn.forEach { (n, r, p) -> if (n.text.isNotBlank() || p.text.isNotBlank()) arr.put(JSONObject().put("name", n.text.toString()).put("relation", r.text.toString()).put("phone", p.text.toString())) } })
            lifecycleScope.launch { runCatching { Http.call("POST", "/api/life/store", JSONObject().put("kind", "ice").put("card", card)) }.onSuccess { toast("已儲存") }.onFailure { toast(Net.why(it)) } }
        }, 16f)
    }

    // ── 生活 ──
    private fun ledger(): Unit = load(box) {
        val month = LocalDate.now(tz).toString().take(7)
        val j = Http.call("GET", "/api/life/store?kind=ledger&month=$month")
        box.removeAllViews()
        val sum = j.optJSONObject("summary")
        box.add(tv("本月 $${"%,.0f".format(sum?.optDouble("total") ?: 0.0)}", 26f, bold = true, serif = true), 10f)
        box.add(tv("今天 $${"%,.0f".format(sum?.optDouble("today") ?: 0.0)}　共 ${sum?.optInt("count") ?: 0} 筆", 14f, dim = true), 2f)
        sum?.optJSONArray("byCat").objs().takeIf { it.isNotEmpty() }?.let { cats -> box.add(tv(cats.joinToString("　") { "${it.s("cat")} ${"%,.0f".format(it.optDouble("amount"))}" }, 13.5f, dim = true), 6f) }
        val cats = listOf("食", "衣", "住", "行", "教", "樂", "醫療", "其他"); var cat = "食"
        val amount = field("金額", number = true, decimal = true); val note = field("備註（選填）")
        box.add(amount, 16f); box.add(spinner(cats, cat) { cat = it }, 6f); box.add(note, 6f)
        box.add(ui.button("記一筆", true) {
            val a = amount.text.toString().toDoubleOrNull()
            if (a == null || a <= 0) { toast("請輸入金額"); return@button }
            lifecycleScope.launch {
                runCatching { Http.call("POST", "/api/life/store", JSONObject().put("kind", "ledger").put("date", LocalDate.now(tz).toString()).put("cat", cat).put("amount", a).put("note", note.text.toString())) }
                    .onSuccess { ledger() }.onFailure { toast(Net.why(it)) }
            }
        }, 10f)
        section(box, "這個月的紀錄")
        val es = j.optJSONArray("entries").objs()
        if (es.isEmpty()) box.add(tv("這個月還沒有紀錄。", 14f, dim = true), 6f)
        rows(box, es.map { e ->
            row("${e.s("cat")}　$${"%,.0f".format(e.optDouble("amount"))}", "${e.s("date")}　${e.s("note")}".trim()).also { v ->
                v.setOnLongClickListener {
                    AlertDialog.Builder(this@LifePaneActivity).setTitle("刪除這筆？").setNegativeButton("取消", null).setPositiveButton("刪除") { _, _ ->
                        lifecycleScope.launch { runCatching { Http.call("DELETE", "/api/life/store?kind=ledger&id=${Net.enc(e.s("id"))}") }.onSuccess { ledger() }.onFailure { toast(Net.why(it)) } }
                    }.show(); true
                }
            }
        })
        if (es.isNotEmpty()) box.add(tv("長按一筆可以刪除。", 12f, dim = true), 8f)
    }

    private fun trashAlert(): Unit = load(box) {
        val p = Http.call("GET", "/api/life/store?kind=trash-alert").optJSONObject("pref")
        box.removeAllViews()
        box.add(tv("伺服器依你設定的清運點，在垃圾車接近前推播通知你。", 13f, dim = true), 6f)
        var c = p?.s("city")?.takeIf { it in CITY_NAMES } ?: city
        box.add(spinner(CITY_NAMES, c) { c = it }, 12f)
        val q = field("路名或清運點，例如：忠孝東路", initial = p?.s("query").orEmpty())
        val lead = field("提前幾分鐘通知（5–120）", number = true, initial = (p?.optInt("leadMinutes", 20) ?: 20).toString())
        val on = CheckBox(this).apply { text = "開啟提醒"; setTextColor(ui.palette.text); isChecked = p?.optBoolean("enabled", true) ?: true }
        box.add(q, 8f); box.add(lead, 8f); box.add(on, 8f)
        box.add(ui.button("儲存", true) {
            lifecycleScope.launch {
                runCatching { Http.call("POST", "/api/life/store", JSONObject().put("kind", "trash-alert").put("city", c).put("query", q.text.toString().trim()).put("leadMinutes", lead.text.toString().toIntOrNull() ?: 20).put("enabled", on.isChecked)) }
                    .onSuccess { toast("已儲存") }.onFailure { toast(Net.why(it)) }
            }
        }, 14f)
    }

    private fun LinearLayout.idiom(j: JSONObject) {
        add(tv(j.s("word"), 40f, bold = true, serif = true), 14f)
        add(tv(j.s("meaning"), 17f), 8f)
        add(tv("例句：" + j.s("example"), 15f, dim = true), 8f)
        note(j.s("date"), 10f)
    }

    private fun LinearLayout.countdown(j: JSONObject) {
        val n = j.optJSONObject("next")
        if (n != null) {
            add(tv(if (n.optInt("days") == 0) "就是今天" else "還有 ${n.optInt("days")} 天", 34f, bold = true, serif = true), 14f)
            add(tv("${n.s("date")}（${n.s("weekday")}）${n.s("name")}", 16f), 4f)
        }
        section(this, "接下來的放假日")
        rows(this, j.optJSONArray("upcoming").objs().map { u -> row(u.s("name"), "${u.s("date")}（${u.s("weekday")}）", if (u.optInt("days") == 0) "今天" else "${u.optInt("days")} 天") })
    }

    // ── 工具 ──
    private fun invoice(body: LinearLayout) {
        val f = field("發票號碼，例如 AB12345678", initial = "")
        body.add(f, 12f); body.add(box, 10f)
        body.add(ui.button("對獎", true) {
            val raw = f.text.toString().trim()
            if (raw.length < 3) { toast("請輸入發票號碼"); return@button }
            load(box) {
                val j = Http.call("POST", "/api/life/invoice", JSONObject().put("invoice", raw), auth = false)
                box.removeAllViews()
                box.add(tv(j.s("text").ifBlank { "沒有查到結果" }, 18f, serif = true, bold = true), 8f)
                box.note(j.s("period").takeIf { it.isNotBlank() }?.let { "對照期別：$it" } ?: "", 6f)
                sourceLine(box, j)
            }
        }, 8f)
        body.add(tv("目前只能手動輸入號碼；對獎結果以財政部公告為準。", 12f, dim = true), 10f)
    }

    private fun fx(body: LinearLayout) {
        body.add(box, 8f)
        load(box) {
            val j = Http.call("GET", "/api/life/fx", auth = false)
            val rs = j.optJSONArray("rows").objs()
            box.removeAllViews()
            val codes = rs.map { it.s("code") }
            var from = codes.firstOrNull() ?: "USD"
            val amount = field("金額", number = true, decimal = true, initial = "100")
            val out = tv("", 18f, serif = true, bold = true)
            box.add(amount, 8f); box.add(spinner(codes, from) { from = it }, 6f)
            box.add(ui.button("換成新臺幣", true) {
                val a = amount.text.toString().toDoubleOrNull() ?: return@button
                lifecycleScope.launch {
                    runCatching { Http.call("POST", "/api/life/fx", JSONObject().put("amount", a).put("from", from).put("to", "TWD"), auth = false) }
                        .onSuccess { out.text = it.s("text") }.onFailure { out.text = Net.why(it) }
                }
            }, 8f)
            box.add(out, 10f)
            section(box, "臺灣銀行牌告匯率")
            rows(box, rs.map { r -> row("${r.s("code")} ${r.s("name")}", "現金 買 ${r.s("cashBuy")} / 賣 ${r.s("cashSell")}", "即期 ${r.s("spotSell")}") })
            sourceLine(box, j)
        }
    }

    private fun utility(body: LinearLayout) {
        val kwh = field("本期用電度數", number = true, decimal = true); val tons = field("本期用水度數（噸）", number = true, decimal = true)
        val months = (1..12).map { "${it} 月" }; var m = LocalDate.now(tz).monthValue
        body.add(kwh, 12f); body.add(tons, 8f); body.add(tv("計費月份（夏月 6–9 月電價較高）", 13f, dim = true), 10f)
        body.add(spinner(months, "$m 月") { m = it.removeSuffix(" 月").toInt() })
        body.add(box, 10f)
        body.add(ui.button("試算", true) {
            val k = kwh.text.toString().toDoubleOrNull(); val t = tons.text.toString().toDoubleOrNull()
            if (k == null && t == null) { toast("請至少輸入一項"); return@button }
            load(box) {
                val j = Http.call("POST", "/api/life/utility", JSONObject().put("kwh", k ?: 0.0).put("tons", t ?: 0.0).put("month", m), auth = false)
                box.removeAllViews()
                for ((key, label) in listOf("power" to "電費", "water" to "水費")) {
                    val p = j.optJSONObject(key) ?: continue
                    section(box, "$label　約 $${"%,.0f".format(p.optDouble("amount"))}", 6f)
                    rows(box, p.optJSONArray("lines").objs().map { l -> row("${l.optDouble("from").toInt()}–${l.optDouble("to").toInt()} 度", "${"%.1f".format(l.optDouble("kwh"))} × ${l.optDouble("rate")}", "$${"%,.1f".format(l.optDouble("amount"))}") })
                }
                box.add(tv(j.s("note"), 12f, dim = true), 12f)
            }
        }, 8f)
    }

    companion object {
        const val EXTRA_SLUG = "slug"
    }
}
