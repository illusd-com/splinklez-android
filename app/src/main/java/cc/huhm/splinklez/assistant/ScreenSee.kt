package cc.huhm.splinklez.assistant

import android.app.Activity
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.DisplayMetrics
import android.view.WindowManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import cc.huhm.splinklez.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/**
 * MediaProjection fallback for when Splinklez is not the default assistant.
 * The projection is held only after the user grants the system dialog, and only in memory.
 */
object ScreenSee {
    @Volatile var projection: MediaProjection? = null
        private set

    fun hold(p: MediaProjection?) {
        if (projection !== p) runCatching { projection?.stop() }
        projection = p
    }

    fun drop() {
        runCatching { projection?.stop() }
        projection = null
    }

    fun hasProjection() = projection != null

    suspend fun grab(ctx: Context): Bitmap? {
        val p = projection ?: return null
        val wm = ctx.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val metrics = DisplayMetrics()
        @Suppress("DEPRECATION")
        wm.defaultDisplay.getRealMetrics(metrics)
        val w = metrics.widthPixels.coerceAtLeast(1)
        val h = metrics.heightPixels.coerceAtLeast(1)
        val density = metrics.densityDpi
        return withContext(Dispatchers.Main) {
            withTimeoutOrNull(2500) {
                suspendCancellableCoroutine { cont ->
                    val reader = ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 2)
                    var vd: VirtualDisplay? = null
                    val handler = Handler(Looper.getMainLooper())
                    reader.setOnImageAvailableListener({ r ->
                        val img = r.acquireLatestImage() ?: return@setOnImageAvailableListener
                        try {
                            val plane = img.planes[0]
                            val buf = plane.buffer
                            val pixelStride = plane.pixelStride
                            val rowStride = plane.rowStride
                            val rowPadding = rowStride - pixelStride * w
                            val bmp = Bitmap.createBitmap(w + rowPadding / pixelStride, h, Bitmap.Config.ARGB_8888)
                            bmp.copyPixelsFromBuffer(buf)
                            val cropped = if (bmp.width != w) Bitmap.createBitmap(bmp, 0, 0, w, h) else bmp
                            if (cont.isActive) cont.resume(cropped)
                        } catch (_: Exception) {
                            if (cont.isActive) cont.resume(null)
                        } finally {
                            img.close()
                            runCatching { vd?.release() }
                            runCatching { reader.close() }
                        }
                    }, handler)
                    vd = try {
                        p.createVirtualDisplay(
                            "spz-see", w, h, density,
                            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                            reader.surface, null, handler,
                        )
                    } catch (_: Exception) {
                        runCatching { reader.close() }
                        if (cont.isActive) cont.resume(null)
                        null
                    }
                    cont.invokeOnCancellation {
                        runCatching { vd?.release() }
                        runCatching { reader.close() }
                    }
                }
            }
        }
    }
}

/** One-shot activity that shows the system screen-capture consent dialog. */
class ScreenConsentActivity : Activity() {
    override fun onCreate(savedInstanceState: android.os.Bundle?) {
        super.onCreate(savedInstanceState)
        val mgr = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        @Suppress("DEPRECATION")
        startActivityForResult(mgr.createScreenCaptureIntent(), 91)
    }

    @Deprecated("deprecated onActivityResult")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 91 && resultCode == RESULT_OK && data != null) {
            val i = Intent(this, ScreenGrabService::class.java)
                .putExtra(ScreenGrabService.EXTRA_CODE, resultCode)
                .putExtra(ScreenGrabService.EXTRA_DATA, data)
            ContextCompat.startForegroundService(this, i)
        } else {
            WakePrefs.setScreenRead(this, false)
        }
        finish()
    }
}

/**
 * Holds the MediaProjection after the user grants it. Required on Android 14+
 * (projection tokens must be used from a mediaProjection foreground service).
 */
class ScreenGrabService : Service() {
    private var callback: MediaProjection.Callback? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP || !WakePrefs.screenRead(this)) {
            ScreenSee.drop()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }
        val type = if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION else 0
        try {
            ServiceCompat.startForeground(this, FG_ID, notice(), type)
        } catch (_: Exception) {
            stopSelf()
            return START_NOT_STICKY
        }
        val code = intent?.getIntExtra(EXTRA_CODE, 0) ?: 0
        val data = if (Build.VERSION.SDK_INT >= 33) intent?.getParcelableExtra(EXTRA_DATA, Intent::class.java)
        else @Suppress("DEPRECATION") intent?.getParcelableExtra(EXTRA_DATA)
        if (code != 0 && data != null && ScreenSee.projection == null) {
            val mgr = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            val p = runCatching { mgr.getMediaProjection(code, data) }.getOrNull()
            if (p != null) {
                val cb = object : MediaProjection.Callback() {
                    override fun onStop() {
                        ScreenSee.hold(null)
                        stopSelf()
                    }
                }
                callback = cb
                p.registerCallback(cb, Handler(Looper.getMainLooper()))
                ScreenSee.hold(p)
            }
        }
        if (ScreenSee.projection == null) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    private fun notice() = NotificationCompat.Builder(this, CH).also { b ->
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CH, "讀取螢幕", NotificationManager.IMPORTANCE_MIN).apply {
                description = "僅在你允許語音助理看螢幕時顯示。"
                setShowBadge(false)
            },
        )
        val open = android.app.PendingIntent.getActivity(
            this, 3,
            Intent(this, AssistantSetupActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE,
        )
        b.setSmallIcon(R.drawable.ic_stat_notify)
            .setContentTitle("語音助理可以看螢幕")
            .setContentText("可在設定裡關閉")
            .setContentIntent(open)
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_MIN)
    }.build()

    override fun onDestroy() {
        runCatching { ScreenSee.projection?.unregisterCallback(callback ?: return@runCatching) }
        super.onDestroy()
    }

    companion object {
        const val ACTION_STOP = "cc.huhm.splinklez.STOP_SCREEN"
        const val EXTRA_CODE = "code"
        const val EXTRA_DATA = "data"
        const val CH = "screen_see"
        const val FG_ID = 7102

        fun stop(ctx: Context) {
            ScreenSee.drop()
            ctx.stopService(Intent(ctx, ScreenGrabService::class.java))
        }
    }
}
