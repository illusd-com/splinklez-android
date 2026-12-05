package cc.huhm.splinklez.assistant

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.util.Base64
import cc.huhm.splinklez.BuildConfig
import cc.huhm.splinklez.data.Graph
import cc.huhm.splinklez.data.UnauthorizedException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.MediaType.Companion.toMediaType
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.concurrent.TimeUnit

/** Compress a photo to JPEG ≤1280 px / ~800 KB and upload it for the agent to look at. */
object AgentImage {
    private val http = OkHttpClient.Builder().connectTimeout(20, TimeUnit.SECONDS).readTimeout(45, TimeUnit.SECONDS).writeTimeout(45, TimeUnit.SECONDS).build()

    fun shrink(ctx: Context, uri: Uri): ByteArray {
        val bm: Bitmap = if (Build.VERSION.SDK_INT >= 28) {
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(ctx.contentResolver, uri)) { d, info, _ ->
                val s = info.size
                val scale = minOf(1f, 1280f / maxOf(s.width, s.height))
                d.setTargetSize((s.width * scale).toInt().coerceAtLeast(1), (s.height * scale).toInt().coerceAtLeast(1))
                d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        } else {
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            ctx.contentResolver.openInputStream(uri).use { BitmapFactory.decodeStream(it, null, o) }
            var sample = 1
            while (maxOf(o.outWidth, o.outHeight) / (sample * 2) >= 1280) sample *= 2
            val raw = ctx.contentResolver.openInputStream(uri).use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) }
                ?: throw IllegalStateException("讀不到這張圖片")
            val scale = minOf(1f, 1280f / maxOf(raw.width, raw.height))
            if (scale < 1f) Bitmap.createScaledBitmap(raw, (raw.width * scale).toInt(), (raw.height * scale).toInt(), true) else raw
        }
        for (q in intArrayOf(86, 75, 62, 50)) {
            val out = ByteArrayOutputStream()
            bm.compress(Bitmap.CompressFormat.JPEG, q, out)
            if (out.size() <= 800 * 1024) return out.toByteArray()
            if (q == 50) return out.toByteArray()
        }
        throw IllegalStateException("圖片壓縮失敗")
    }

    fun shrinkBitmap(bm: Bitmap): ByteArray {
        val scale = minOf(1f, 1280f / maxOf(bm.width, bm.height).coerceAtLeast(1))
        val src = if (scale < 1f) Bitmap.createScaledBitmap(bm, (bm.width * scale).toInt().coerceAtLeast(1), (bm.height * scale).toInt().coerceAtLeast(1), true) else bm
        for (q in intArrayOf(86, 75, 62, 50)) {
            val out = ByteArrayOutputStream()
            src.compress(Bitmap.CompressFormat.JPEG, q, out)
            if (out.size() <= 800 * 1024) return out.toByteArray()
            if (q == 50) return out.toByteArray()
        }
        throw IllegalStateException("圖片壓縮失敗")
    }

    data class Uploaded(val id: String, val name: String)

    suspend fun upload(jpeg: ByteArray, name: String = "photo.jpg"): Uploaded = withContext(Dispatchers.IO) {
        val token = Graph.session.session.value?.token ?: throw UnauthorizedException()
        val body = JSONObject()
            .put("name", name)
            .put("data", Base64.encodeToString(jpeg, Base64.NO_WRAP))
            .toString()
            .toRequestBody("application/json; charset=utf-8".toMediaType())
        val req = Request.Builder()
            .url(BuildConfig.API_BASE + "/api/vm/upload")
            .header("authorization", "Bearer $token")
            .header("user-agent", "Splinklez-Android/" + BuildConfig.VERSION_NAME)
            .post(body)
            .build()
        http.newCall(req).execute().use { res ->
            val text = res.body?.string().orEmpty()
            val j = runCatching { JSONObject(text) }.getOrNull()
            if (!res.isSuccessful) throw IllegalStateException(j?.optString("error")?.ifBlank { null } ?: "上傳失敗")
            val f = j?.optJSONObject("file") ?: throw IllegalStateException("上傳失敗")
            Uploaded(f.getString("id"), f.optString("name", name))
        }
    }

    fun filesArray(files: List<Uploaded>): JSONArray {
        val a = JSONArray()
        for (f in files) a.put(JSONObject().put("id", f.id).put("name", f.name))
        return a
    }
}
