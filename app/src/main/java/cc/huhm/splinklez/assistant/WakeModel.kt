package cc.huhm.splinklez.assistant

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit
import java.util.zip.ZipInputStream

/** Downloads the small English Vosk model once, for on-device 「Hey Splinklez / Hey Spinklez」 spotting. */
object WakeModel {
    const val URL = "https://alphacephei.com/vosk/models/vosk-model-small-en-us-0.15.zip"
    private const val DIR = "vosk-model-small-en-us-0.15"

    private val http = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(5, TimeUnit.MINUTES)
        .followRedirects(true)
        .build()

    fun dir(ctx: Context) = File(ctx.applicationContext.filesDir, "vosk/$DIR")

    fun ready(ctx: Context): Boolean {
        val d = dir(ctx)
        return File(d, "am/final.mdl").isFile || File(d, "conf/model.conf").isFile || File(d, "conf/mfcc.conf").isFile
    }

    /**
     * Ensures the model is on disk. [onProgress] receives 0–100 while downloading.
     * Safe to call again: a complete model is left untouched.
     */
    suspend fun ensure(ctx: Context, onProgress: (Int) -> Unit = {}): File = withContext(Dispatchers.IO) {
        val dest = dir(ctx)
        if (ready(ctx)) { onProgress(100); return@withContext dest }
        dest.parentFile?.mkdirs()
        val tmpZip = File(dest.parentFile, "$DIR.zip.part")
        val req = Request.Builder().url(URL).header("user-agent", "Splinklez-Android").build()
        http.newCall(req).execute().use { res ->
            if (!res.isSuccessful) throw IllegalStateException("下載語音模型失敗（${res.code}）")
            val body = res.body ?: throw IllegalStateException("下載語音模型失敗")
            val total = body.contentLength()
            var read = 0L
            body.byteStream().use { input ->
                FileOutputStream(tmpZip).use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        out.write(buf, 0, n)
                        read += n
                        if (total > 0) onProgress(((read * 90) / total).toInt().coerceIn(0, 90))
                    }
                }
            }
        }
        onProgress(92)
        val unpack = File(dest.parentFile, "$DIR.unpack")
        if (unpack.exists()) unpack.deleteRecursively()
        unpack.mkdirs()
        ZipInputStream(tmpZip.inputStream().buffered()).use { zis ->
            while (true) {
                val e = zis.nextEntry ?: break
                val out = File(unpack, e.name)
                if (e.isDirectory) out.mkdirs()
                else {
                    out.parentFile?.mkdirs()
                    FileOutputStream(out).use { zis.copyTo(it) }
                }
                zis.closeEntry()
            }
        }
        tmpZip.delete()
        // The zip has a single top-level folder with the model name.
        val inner = unpack.listFiles()?.singleOrNull { it.isDirectory } ?: unpack
        if (dest.exists()) dest.deleteRecursively()
        if (!inner.renameTo(dest)) {
            inner.copyRecursively(dest, overwrite = true)
            unpack.deleteRecursively()
        } else {
            unpack.deleteRecursively()
        }
        if (!ready(ctx)) {
            dest.deleteRecursively()
            throw IllegalStateException("語音模型解壓後不完整，請再試一次")
        }
        onProgress(100)
        dest
    }
}
