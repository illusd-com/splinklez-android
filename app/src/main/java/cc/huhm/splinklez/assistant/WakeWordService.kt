package cc.huhm.splinklez.assistant

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import cc.huhm.splinklez.R
import org.vosk.Model
import org.vosk.Recognizer
import org.json.JSONObject
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Opt-in microphone foreground service. Listens on-device with a grammar-limited Vosk
 * recognizer for 「Hey Splinklez」 / 「Hey Spinklez」 (and close pronunciations). Off by default.
 */
class WakeWordService : Service() {
    private var rec: AudioRecord? = null
    private var model: Model? = null
    private var recognizer: Recognizer? = null
    private var thread: Thread? = null
    private val running = AtomicBoolean(false)
    @Volatile private var cooldownUntil = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP || !WakePrefs.wakeEnabled(this)) {
            WakePrefs.setWakeEnabled(this, false)
            stopAndDie()
            return START_NOT_STICKY
        }
        if (ContextCompat.checkSelfPermission(this, android.Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            stopAndDie()
            return START_NOT_STICKY
        }
        if (!WakeModel.ready(this)) {
            stopAndDie()
            return START_NOT_STICKY
        }
        val type = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else 0
        try {
            ServiceCompat.startForeground(this, FG_ID, buildNotification(), type)
        } catch (_: Exception) {
            stopAndDie()
            return START_NOT_STICKY
        }
        if (!running.get()) startLoop()
        return START_STICKY
    }

    private fun startLoop() {
        running.set(true)
        thread = Thread({
            try {
                val m = Model(WakeModel.dir(this).absolutePath)
                model = m
                val recg = Recognizer(m, SAMPLE.toFloat(), GRAMMAR)
                recg.setWords(false)
                recognizer = recg
                val min = AudioRecord.getMinBufferSize(SAMPLE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
                val bufSize = maxOf(min, SAMPLE / 5 * 2) // ~200 ms
                val ar = AudioRecord(
                    MediaRecorder.AudioSource.MIC,
                    SAMPLE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    bufSize,
                )
                rec = ar
                if (ar.state != AudioRecord.STATE_INITIALIZED) return@Thread
                val buf = ShortArray(SAMPLE / 10) // 100 ms
                var started = false
                while (running.get()) {
                    if (MicGate.blocked) {
                        if (started) {
                            runCatching { ar.stop() }
                            started = false
                            recg.reset()
                        }
                        Thread.sleep(120)
                        continue
                    }
                    if (!started) {
                        ar.startRecording()
                        started = true
                    }
                    val n = ar.read(buf, 0, buf.size)
                    if (n <= 0) continue
                    val end = recg.acceptWaveForm(buf, n)
                    val raw = if (end) recg.result else recg.partialResult
                    if (heard(raw) && SystemClock.elapsedRealtime() >= cooldownUntil) {
                        cooldownUntil = SystemClock.elapsedRealtime() + 2500
                        recg.reset()
                        onWake()
                    }
                }
                if (started) runCatching { ar.stop() }
            } catch (_: Throwable) {
                // Missing model or a device that cannot record: leave the notification so the user can turn it off.
            } finally {
                runCatching { rec?.release() }
                rec = null
                runCatching { recognizer?.close() }
                recognizer = null
                runCatching { model?.close() }
                model = null
            }
        }, "spz-wake").also { it.start() }
    }

    private fun heard(raw: String?): Boolean {
        if (raw.isNullOrBlank()) return false
        val t = runCatching {
            val j = JSONObject(raw)
            j.optString("text").ifBlank { j.optString("partial") }
        }.getOrDefault(raw)
        val s = t.lowercase().replace("-", " ").replace(Regex("[^a-z ]"), " ").replace(Regex("\\s+"), " ").trim()
        if (s.isBlank()) return false
        return PHRASES.any { s == it || s.endsWith(" $it") || s.contains(it) }
    }

    private fun onWake() {
        val app = applicationContext
        val h = android.os.Handler(mainLooper)
        h.post {
            MicGate.acquire()
            if (!SplinklezVoiceService.showNow()) {
                runCatching {
                    startActivity(
                        Intent(app, VoiceOverlayActivity::class.java)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                    )
                }
            }
            // Overlay / session will keep the mic gate until they finish listening.
            // Release our extra hold after a short moment so a failed launch cannot pin the gate.
            h.postDelayed({ MicGate.release() }, 800)
        }
    }

    private fun buildNotification(): Notification {
        ensureChannel()
        val open = PendingIntent.getActivity(
            this, 1,
            Intent(this, AssistantSetupActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val stop = PendingIntent.getService(
            this, 2,
            Intent(this, WakeWordService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CH)
            .setSmallIcon(R.drawable.ic_stat_notify)
            .setContentTitle("Splinklez 正在聽喚醒詞")
            .setContentText("說 Hey Splinklez 叫我 · 點關閉可關掉")
            .setContentIntent(open)
            .setOngoing(true)
            .setSilent(true)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .addAction(0, "關閉", stop)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    private fun ensureChannel() {
        val nm = getSystemService(NotificationManager::class.java)
        val ch = NotificationChannel(CH, "喚醒詞", NotificationManager.IMPORTANCE_LOW).apply {
            description = "開啟喚醒詞時會常駐顯示，方便隨時關閉。"
            setShowBadge(false)
        }
        nm.createNotificationChannel(ch)
    }

    private fun stopAndDie() {
        running.set(false)
        runCatching { rec?.stop() }
        thread?.interrupt()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        running.set(false)
        runCatching { rec?.stop() }
        runCatching { rec?.release() }
        rec = null
        thread = null
        runCatching { recognizer?.close() }
        recognizer = null
        runCatching { model?.close() }
        model = null
        super.onDestroy()
    }

    companion object {
        const val ACTION_STOP = "cc.huhm.splinklez.STOP_WAKE"
        const val CH = "wake_word"
        const val FG_ID = 7101
        private const val SAMPLE = 16000
        // Grammar-limited spotting. Accept the two spellings the user uses, plus close slips.
        private const val GRAMMAR =
            """["hey splinklez", "hey spinklez", "hey sprinkles", "hey sprinkle is", "a splinklez", "[unk]"]"""
        private val PHRASES = listOf(
            "hey splinklez", "hey spinklez", "hey sprinkles", "hey sprinkle is",
            "hey sprinkle", "a splinklez", "a spinklez",
        )

        fun apply(ctx: Context) {
            val app = ctx.applicationContext
            if (WakePrefs.wakeEnabled(app) && WakeModel.ready(app) &&
                ContextCompat.checkSelfPermission(app, android.Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
            ) {
                runCatching { ContextCompat.startForegroundService(app, Intent(app, WakeWordService::class.java)) }
            } else {
                runCatching { app.stopService(Intent(app, WakeWordService::class.java)) }
            }
        }
    }
}
