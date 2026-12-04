package cc.huhm.splinklez

import android.content.Context
import android.os.Handler
import android.os.Looper
import java.util.concurrent.atomic.AtomicBoolean

/**
 * [launch_in_progress] is written synchronously in [install] *before* Compose/intro,
 * and cleared only after home has stayed up for 5 seconds. If the next launch still
 * sees the marker, [isSafe] is set and MainActivity shows a plain-Views 安全模式
 * (no Compose). A native/ART crash that CrashCatcher cannot see still leaves the marker.
 */
object LaunchGuard {
    private const val PREF = "launch_guard"
    private const val KEY_IN_PROGRESS = "launch_in_progress"
    private const val KEY_SAFE = "safe_mode"
    private const val CLEAR_AFTER_MS = 5_000L

    @Volatile
    var isSafe: Boolean = false
        private set

    private val installed = AtomicBoolean(false)
    private val main = Handler(Looper.getMainLooper())
    private var clearPosted = false

    fun install(ctx: Context) {
        if (!installed.compareAndSet(false, true)) return
        val app = ctx.applicationContext
        val p = app.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        if (p.getBoolean(KEY_IN_PROGRESS, false)) {
            p.edit().putBoolean(KEY_SAFE, true).commit()
        }
        isSafe = p.getBoolean(KEY_SAFE, false)
        // Only arm the crash marker when we are about to start the Compose path.
        if (!isSafe) {
            p.edit().putBoolean(KEY_IN_PROGRESS, true).commit()
        }
    }

    /** Call once Compose is showing; clears the crash marker after 5 s if we survive. */
    fun scheduleHomeSettled(ctx: Context) {
        if (isSafe || clearPosted) return
        clearPosted = true
        val app = ctx.applicationContext
        main.postDelayed({
            runCatching {
                app.getSharedPreferences(PREF, Context.MODE_PRIVATE)
                    .edit()
                    .putBoolean(KEY_IN_PROGRESS, false)
                    .commit()
                BootProbe.clearBootMarker(app)
            }
        }, CLEAR_AFTER_MS)
    }

    /** 「重試」: leave safe mode and let the next process start try Compose again. */
    fun clearSafeMode(ctx: Context) {
        isSafe = false
        ctx.applicationContext.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_SAFE, false)
            .putBoolean(KEY_IN_PROGRESS, false)
            .commit()
    }
}
