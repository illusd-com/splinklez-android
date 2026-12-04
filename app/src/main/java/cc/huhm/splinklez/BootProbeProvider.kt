package cc.huhm.splinklez

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.Build
import android.util.Log
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter

/**
 * Runs before [android.app.Application.onCreate] (high [android:initOrder]) with no
 * OkHttp / Compose / Firebase dependencies. Writes a boot marker and installs a
 * file-only crash handler so a death before Application code still leaves a trace
 * that the next launch can auto-POST.
 */
class BootProbeProvider : ContentProvider() {
    override fun onCreate(): Boolean {
        val ctx = context ?: return true
        runCatching { BootProbe.installHandler(ctx) }
        runCatching { BootProbe.noteBoot(ctx) }
        return true
    }

    override fun query(uri: Uri, p: Array<out String>?, s: String?, a: Array<out String>?, o: String?): Cursor? = null
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, v: ContentValues?): Uri? = null
    override fun delete(uri: Uri, s: String?, a: Array<out String>?): Int = 0
    override fun update(uri: Uri, v: ContentValues?, s: String?, a: Array<out String>?): Int = 0
}

object BootProbe {
    private const val TAG = "SpzBoot"
    private const val BOOT_FILE = "boot_started"
    const val INCOMPLETE_FILE = "incomplete_boot.txt"
    private const val MAX = 32_000
    @Volatile private var handlerInstalled = false

    fun dir(ctx: android.content.Context): File = ctx.applicationContext.noBackupFilesDir

    fun installHandler(ctx: android.content.Context) {
        if (handlerInstalled) return
        handlerInstalled = true
        val app = ctx.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching { writeCrash(app, error, "uncaught-provider") }
            if (previous != null) previous.uncaughtException(thread, error)
            else {
                Log.e(TAG, "uncaught", error)
                android.os.Process.killProcess(android.os.Process.myPid())
            }
        }
    }

    fun noteBoot(ctx: android.content.Context) {
        val d = dir(ctx)
        d.mkdirs()
        val started = File(d, BOOT_FILE)
        if (started.exists()) {
            val prev = runCatching { started.readText() }.getOrDefault("")
            File(d, INCOMPLETE_FILE).writeText(
                buildString {
                    append("where=incomplete_boot
")
                    append("version=").append(BuildConfig.VERSION_NAME)
                    append(" (").append(BuildConfig.VERSION_CODE).append(")
")
                    append("device=").append(Build.MANUFACTURER).append(' ').append(Build.MODEL).append('
')
                    append("android=").append(Build.VERSION.RELEASE)
                    append(" sdk=").append(Build.VERSION.SDK_INT).append('
')
                    append("time=").append(System.currentTimeMillis()).append('
')
                    append("previousBoot=
").append(prev.take(4_000))
                }.take(MAX)
            )
        }
        started.writeText(
            buildString {
                append("t=").append(System.currentTimeMillis()).append('
')
                append("version=").append(BuildConfig.VERSION_NAME)
                append(" (").append(BuildConfig.VERSION_CODE).append(")
")
                append("sdk=").append(Build.VERSION.SDK_INT).append('
')
            }
        )
    }

    fun clearBootMarker(ctx: android.content.Context) {
        runCatching { File(dir(ctx), BOOT_FILE).delete() }
    }

    fun pendingIncomplete(ctx: android.content.Context): String? = runCatching {
        val f = File(dir(ctx), INCOMPLETE_FILE)
        if (f.exists()) f.readText().takeIf { it.isNotBlank() } else null
    }.getOrNull()

    fun clearIncomplete(ctx: android.content.Context) {
        runCatching { File(dir(ctx), INCOMPLETE_FILE).delete() }
    }

    private fun writeCrash(ctx: android.content.Context, error: Throwable, where: String) {
        val d = dir(ctx)
        d.mkdirs()
        val sw = StringWriter()
        sw.append("where=").append(where).append('
')
        sw.append("version=").append(BuildConfig.VERSION_NAME)
            .append(" (").append(BuildConfig.VERSION_CODE.toString()).append(")
")
        sw.append("device=").append(Build.MANUFACTURER).append(' ').append(Build.MODEL).append('
')
        sw.append("android=").append(Build.VERSION.RELEASE)
            .append(" sdk=").append(Build.VERSION.SDK_INT.toString()).append('
')
        sw.append("time=").append(System.currentTimeMillis().toString()).append('
')
        error.printStackTrace(PrintWriter(sw))
        File(d, "last_crash.txt").writeText(sw.toString().take(MAX))
    }
}
