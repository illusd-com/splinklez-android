package cc.huhm.splinklez.assistant

import android.content.Context
import java.util.concurrent.atomic.AtomicInteger

/** Opt-in wake-word and screen-reading flags. Both are off until the user turns them on in 設定. */
object WakePrefs {
    private const val PREF = "spz_voice"
    const val KEY_WAKE = "wake_word"
    const val KEY_SCREEN = "screen_read"

    private fun p(ctx: Context) = ctx.applicationContext.getSharedPreferences(PREF, Context.MODE_PRIVATE)

    fun wakeEnabled(ctx: Context) = p(ctx).getBoolean(KEY_WAKE, false)
    fun setWakeEnabled(ctx: Context, on: Boolean) = p(ctx).edit().putBoolean(KEY_WAKE, on).apply()

    fun screenRead(ctx: Context) = p(ctx).getBoolean(KEY_SCREEN, false)
    fun setScreenRead(ctx: Context, on: Boolean) = p(ctx).edit().putBoolean(KEY_SCREEN, on).apply()
}

/**
 * The orb and the wake-word service both need the microphone. While a session is listening
 * or thinking, the wake service releases the mic so the two never overlap.
 */
object MicGate {
    private val holds = AtomicInteger(0)
    val blocked: Boolean get() = holds.get() > 0
    fun acquire() { holds.incrementAndGet() }
    fun release() { holds.updateAndGet { n -> if (n > 0) n - 1 else 0 } }
}
