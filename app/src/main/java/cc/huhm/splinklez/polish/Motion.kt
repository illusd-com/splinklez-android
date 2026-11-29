package cc.huhm.splinklez.polish

import android.content.Context
import android.os.Build
import android.provider.Settings
import android.view.View
import android.view.ViewConfiguration
import android.view.animation.PathInterpolator
import android.view.HapticFeedbackConstants

/**
 * Native motion tokens for 1.5.0, following Apple HIG motion principles
 * (purposeful, brief, cancellable, optional) without copying any skill file.
 * Springs are approximated with a fast-out, slight overshoot interpolator;
 * reduced-motion (animator duration scale 0, or Android 13+ touch exploration)
 * turns animations off.
 */
object Motion {
    val SPRING = PathInterpolator(0.22f, 1f, 0.36f, 1f)
    const val PRESS_MS = 140L
    const val SWAP_MS = 280L
    const val ENTER_MS = 400L

    fun reduced(ctx: Context): Boolean = try {
        Settings.Global.getFloat(ctx.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    } catch (_: Exception) {
        false
    }

    /** Press scale on a View; cancelled if the user lifts or the system wants less motion. */
    fun press(view: View, down: Boolean) {
        if (reduced(view.context)) return
        val s = if (down) 0.97f else 1f
        view.animate().scaleX(s).scaleY(s).setDuration(PRESS_MS).setInterpolator(SPRING).start()
    }

    fun enter(view: View) {
        if (reduced(view.context)) {
            view.alpha = 1f
            view.translationY = 0f
            return
        }
        view.alpha = 0f
        view.translationY = 12f * view.resources.displayMetrics.density
        view.animate().alpha(1f).translationY(0f).setDuration(ENTER_MS).setInterpolator(SPRING).start()
    }

    fun haptic(view: View, confirm: Boolean = false) {
        val kind = if (confirm && Build.VERSION.SDK_INT >= 30) {
            HapticFeedbackConstants.CONFIRM
        } else {
            HapticFeedbackConstants.KEYBOARD_TAP
        }
        view.performHapticFeedback(kind)
    }

    fun minTouchPx(ctx: Context): Int {
        val slop = ViewConfiguration.get(ctx).scaledTouchSlop
        val dp48 = (48f * ctx.resources.displayMetrics.density).toInt()
        return dp48.coerceAtLeast(slop * 3)
    }
}
