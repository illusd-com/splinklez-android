package cc.huhm.splinklez.assistant

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import android.Manifest
import android.content.pm.PackageManager
import cc.huhm.splinklez.BuildConfig
import cc.huhm.splinklez.MainActivity
import cc.huhm.splinklez.R
import cc.huhm.splinklez.alerts.Notifier
import cc.huhm.splinklez.data.Graph
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/** Local AlarmManager reminders, synced from /api/reminders so the server will not also push them. */
object Reminders {
    const val CH = "reminder"
    const val ACTION = "cc.huhm.splinklez.REMINDER"
    private const val PREF = "spz_reminders"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val http = OkHttpClient.Builder().connectTimeout(15, TimeUnit.SECONDS).readTimeout(20, TimeUnit.SECONDS).build()

    fun ensureChannel(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CH, "提醒", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "你請代理人設定的提醒。"
            },
        )
    }

    fun sync(ctx: Context) {
        val app = ctx.applicationContext
        scope.launch { runCatching { pullAndArm(app) } }
    }

    suspend fun pullAndArm(ctx: Context) {
        val token = Graph.session.session.value?.token ?: return
        val req = Request.Builder()
            .url(BuildConfig.API_BASE + "/api/reminders")
            .header("authorization", "Bearer $token")
            .header("user-agent", "Splinklez-Android/" + BuildConfig.VERSION_NAME)
            .build()
        val text = withContext(Dispatchers.IO) {
            http.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return@withContext null
                res.body?.string()
            }
        } ?: return
        val arr = JSONObject(text).optJSONArray("reminders") ?: JSONArray()
        val seen = mutableSetOf<String>()
        val am = ctx.getSystemService(AlarmManager::class.java)
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val id = o.optString("id")
            val title = o.optString("title")
            val body = o.optString("body")
            val at = o.optLong("fireAt")
            if (id.isBlank() || at <= 0L) continue
            seen += id
            schedule(ctx, am, id, title, body, at)
            armOnServer(token, id)
        }
        cancelMissing(ctx, am, seen)
    }

    private fun armOnServer(token: String, id: String) {
        val body = JSONObject().put("arm", id).toString().toRequestBody("application/json; charset=utf-8".toMediaType())
        val req = Request.Builder()
            .url(BuildConfig.API_BASE + "/api/reminders")
            .header("authorization", "Bearer $token")
            .header("user-agent", "Splinklez-Android/" + BuildConfig.VERSION_NAME)
            .post(body)
            .build()
        runCatching { http.newCall(req).execute().close() }
    }

    fun schedule(ctx: Context, am: AlarmManager, id: String, title: String, body: String, at: Long) {
        if (at < System.currentTimeMillis() - 30_000) return
        val pi = pending(ctx, id, title, body)
        try {
            if (Build.VERSION.SDK_INT >= 31 && am.canScheduleExactAlarms()) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
            } else {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
            }
        } catch (_: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        }
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
            .putString(id, JSONObject().put("title", title).put("body", body).put("at", at).toString())
            .apply()
    }

    fun rescheduleAll(ctx: Context) {
        ensureChannel(ctx)
        val am = ctx.getSystemService(AlarmManager::class.java)
        val pref = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        for ((id, raw) in pref.all) {
            val o = runCatching { JSONObject(raw as String) }.getOrNull() ?: continue
            schedule(ctx, am, id, o.optString("title"), o.optString("body"), o.optLong("at"))
        }
        sync(ctx)
    }

    private fun cancelMissing(ctx: Context, am: AlarmManager, keep: Set<String>) {
        val pref = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        val gone = pref.all.keys.filter { it !in keep }
        for (id in gone) {
            am.cancel(pending(ctx, id, "", ""))
            pref.edit().remove(id).apply()
        }
    }

    private fun pending(ctx: Context, id: String, title: String, body: String): PendingIntent {
        val i = Intent(ctx, ReminderReceiver::class.java).setAction(ACTION)
            .putExtra("id", id).putExtra("title", title).putExtra("body", body)
        val code = id.hashCode()
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        return PendingIntent.getBroadcast(ctx, code, i, flags)
    }

    fun show(ctx: Context, title: String, body: String) {
        ensureChannel(ctx)
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val open = PendingIntent.getActivity(
            ctx, 0,
            Intent(ctx, MainActivity::class.java).putExtra(Notifier.EXTRA_OPEN, "chat").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val n = NotificationCompat.Builder(ctx, CH)
            .setSmallIcon(R.drawable.ic_stat_notify)
            .setContentTitle(title.ifBlank { "提醒" })
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(ctx).notify((System.currentTimeMillis() % Int.MAX_VALUE).toInt(), n)
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Reminders.ACTION) return
        Reminders.show(context, intent.getStringExtra("title").orEmpty(), intent.getStringExtra("body").orEmpty())
        val id = intent.getStringExtra("id")
        if (!id.isNullOrBlank()) {
            context.getSharedPreferences("spz_reminders", Context.MODE_PRIVATE).edit().remove(id).apply()
        }
    }
}
