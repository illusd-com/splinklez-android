package cc.huhm.splinklez

import android.content.Context
import android.os.Handler
import android.os.Looper
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Detects a crash on the previous launch (the process died before home had been
 * stable for [CLEAR_AFTER_MS]) and turns on safe mode: 1.5.0+ home first-frame
 * hooks become no-ops, so the next start shows a 1.4.0-equivalent 頭版.
 *
 * [launch_in_progress] is written synchronously in [install] (before the intro)
 * and cleared only after home has stayed up for 5 seconds. A native/ART crash
 * that CrashCatcher cannot see still leaves the marker set.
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
        // Durable write: a crash about a second later must still see this marker.
        p.edit().putBoolean(KEY_IN_PROGRESS, true).commit()
    }

    /** Call once the activity is showing; clears the crash marker after 5 s if we survive. */
    fun scheduleHomeSettled(ctx: Context) {
        if (clearPosted) return
        clearPosted = true
        val app = ctx.applicationContext
        main.postDelayed({
            runCatching {
                app.getSharedPreferences(PREF, Context.MODE_PRIVATE)
                    .edit()
                    .putBoolean(KEY_IN_PROGRESS, false)
                    .commit()
            }
        }, CLEAR_AFTER_MS)
    }
}
