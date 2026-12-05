package cc.huhm.splinklez.assistant

import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.Manifest
import cc.huhm.splinklez.data.ApiException
import cc.huhm.splinklez.data.TtsClip
import cc.huhm.splinklez.data.UnauthorizedException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import kotlin.coroutines.coroutineContext
import kotlin.math.log10

/**
 * Shared listen → ask → speak → follow-up loop used by the default-assistant session
 * and the wake-word overlay. Keeps screen captures and tool actions on the phone.
 */
class VoiceSession(private val ctx: Context, private val host: Host) {

    interface Host {
        val recorder: LevelRecorder
        val player: AssistantPlayer
        var conversationId: String?
        var finishListening: Boolean
        fun setHeard(s: String)
        fun setReply(s: CharSequence)
        fun setSeeing(on: Boolean)
        fun setMode(mode: OrbView.Mode)
        fun setLevel(level: Float)
        fun note(s: String)
        fun kick()
        fun scrollToEnd()
        fun follow(charOffset: Int)
        fun caption(answer: String, spokenEnd: Int): CharSequence
        fun screenBitmap(): Bitmap?
        fun assistText(): String
        fun clearScreenCapture()
        fun onRetrySpeak(answer: String, from: Int)
        fun onRetryAsk(said: String)
        fun onRetryClear()
    }

    /** Records until ~1.2 s of quiet after speech, a tap, or 30 s. Null when nothing was said. */
    suspend fun listen(followUp: Boolean = false): File? {
        host.finishListening = false
        if (!followUp) host.setHeard("")
        host.setReply(if (followUp) "還可以接著說…" else "請說…")
        MicGate.acquire()
        try {
            try {
                withContext(Dispatchers.IO) { host.recorder.start() }
            } catch (e: Exception) {
                host.recorder.cancel()
                host.setMode(OrbView.Mode.IDLE)
                if (!followUp) host.setReply("麥克風現在沒辦法用（可能有別的 App 在錄音），點語音球再試一次")
                host.note("mic ${e.javaClass.simpleName}")
                return null
            }
            host.note(if (followUp) "listen+" else "listen")
            host.setMode(OrbView.Mode.LISTENING)
            val ep = Endpointer(
                quietMs = 1200,
                waitMs = if (followUp) 6_000 else 7_000,
                maxMs = if (followUp) 12_000 else 30_000,
            )
            host.recorder.amplitude()
            while (coroutineContext.isActive) {
                delay(Endpointer.TICK)
                val amp = host.recorder.amplitude()
                host.setLevel((((log10(amp + 1.0) - 2.4) / 2.0).coerceIn(0.0, 1.0)).toFloat())
                val v = ep.feed(amp)
                if (host.finishListening || v == Endpointer.Verdict.END) break
                if (v == Endpointer.Verdict.NOTHING) {
                    host.recorder.cancel()
                    host.setLevel(0f)
                    host.setMode(OrbView.Mode.IDLE)
                    if (!followUp) host.setReply("沒有聽到聲音，點語音球再說一次")
                    host.note("silence")
                    return null
                }
            }
            host.setLevel(0f)
            val f = withContext(Dispatchers.IO) { host.recorder.stop() }
            if (f == null) {
                host.setMode(OrbView.Mode.IDLE)
                if (!followUp) host.setReply("太短了，點語音球再說一次")
                host.note("short")
            }
            return f
        } finally {
            MicGate.release()
        }
    }

    suspend fun converse() {
        val audio = listen() ?: return
        host.setMode(OrbView.Mode.THINKING)
        host.setReply("聽聽看你說了什麼…")
        host.note("stt")
        val said = try {
            VoiceChat.withRetry(2, onRetry = { n, e -> host.note("stt retry$n ${e.javaClass.simpleName}") }) {
                VoiceChat.speechToText(audio)
            }
        } finally {
            audio.delete()
        }
        host.note("heard ${said.length}")
        host.setHeard(said)
        askAndSpeak(said)
        followUp()
    }

    suspend fun followUp(maxTurns: Int = 3) {
        repeat(maxTurns) {
            val audio = listen(followUp = true) ?: return
            host.setMode(OrbView.Mode.THINKING)
            host.setReply("聽聽看你說了什麼…")
            val said = try {
                VoiceChat.withRetry(2, onRetry = { n, e -> host.note("stt+ retry$n ${e.javaClass.simpleName}") }) {
                    VoiceChat.speechToText(audio)
                }
            } finally {
                audio.delete()
            }
            if (said.isBlank()) return
            host.setHeard(said)
            askAndSpeak(said)
        }
    }

    suspend fun askAndSpeak(said: String) {
        host.setHeard(said)
        host.onRetryAsk(said)
        host.setMode(OrbView.Mode.THINKING)
        host.setReply("想一下…")
        val local = VoiceActions.handleSpoken(ctx, said)
        if (local != null) {
            host.note("local")
            host.onRetryClear()
            speak(local.spoken, 0)
            return
        }
        host.note("chat")
        val answer = ask(said)
        host.note("answer ${answer.length}")
        host.onRetryClear()
        speak(answer, 0)
    }

    private data class PendingConfirm(
        val summary: String,
        val alerts: JSONObject?,
        val settings: JSONObject?,
        val toolId: String?,
    )

    /** Streams the agent's answer; runs phone actions; never appends a continue-in-app deflection. */
    suspend fun ask(message: String): String {
        val filesAndNote = attachScreen()
        val all = StringBuilder()
        val sinceTool = StringBuilder()
        var error: String? = null
        var done = false
        val confirms = ArrayList<PendingConfirm>()
        val phoneLines = ArrayList<String>()
        val sent = message + filesAndNote.second
        VoiceChat.stream(sent, host.conversationId, filesAndNote.first).collect { ev ->
            when (ev.optString("type")) {
                "meta" -> ev.optString("conversationId").takeIf { it.isNotBlank() && it != "null" }?.let { host.conversationId = it }
                "delta" -> {
                    val t = ev.optString("text")
                    all.append(t)
                    sinceTool.append(t)
                    val live = Speech.clean(sinceTool.toString())
                    if (live.isNotBlank()) { host.setReply(live); host.scrollToEnd() }
                }
                "tool" -> if (ev.optString("status") == "start") {
                    sinceTool.clear()
                    val n = ev.optString("name")
                    host.setReply(if (n == "phone_action") "正在幫你做…" else "正在查資料…")
                    host.note("tool $n")
                }
                "phone" -> {
                    val r = VoiceActions.runPhone(ctx, ev)
                    phoneLines += r.spoken
                    host.note("phone ${ev.optString("action")}")
                }
                "confirm" -> confirms += PendingConfirm(
                    ev.optString("summary").ifBlank { "要套用這個設定嗎？" },
                    ev.optJSONObject("alerts"),
                    ev.optJSONObject("settings"),
                    null,
                )
                "tool_confirm" -> confirms += PendingConfirm(
                    ev.optString("label").ifBlank { "要執行這個動作嗎？" },
                    null, null,
                    ev.optString("id").ifBlank { null },
                )
                "error" -> error = ev.optString("message").ifBlank { "代理人出了點問題" }
                "done" -> done = true
            }
        }
        var answer = Speech.clean(sinceTool.toString()).ifBlank { Speech.clean(all.toString()) }
        answer = stripDeflection(answer)
        if (phoneLines.isNotEmpty()) {
            val extra = phoneLines.joinToString(" ")
            answer = if (answer.isBlank()) extra else "$answer $extra"
        }
        if (confirms.isNotEmpty()) {
            val q = confirms.first().summary.ifBlank { "要我現在執行嗎？" }
            answer = if (answer.isBlank()) "$q 說好或不要。" else "${stripDeflection(answer)} $q 說好或不要。"
        }
        if (answer.isBlank()) {
            throw ApiException(502, error ?: if (done) "這次沒有想出答案" else "連線中斷了")
        }
        if (!done) host.note("stream cut")
        // Stash confirms on the host via a side channel: handled after speak in maybeConfirm.
        pending = confirms
        return answer
    }

    private var pending: List<PendingConfirm> = emptyList()

    suspend fun maybeConfirm() {
        val list = pending
        pending = emptyList()
        if (list.isEmpty()) return
        val audio = listen(followUp = true) ?: return
        val said = try {
            VoiceChat.withRetry(2) { VoiceChat.speechToText(audio) }
        } finally {
            audio.delete()
        }
        host.setHeard(said)
        when {
            VoiceConfirm.soundsNo(said) -> speak("好，已取消。", 0)
            VoiceConfirm.soundsYes(said) -> {
                try {
                    for (c in list) {
                        if (c.toolId != null) VoiceConfirm.decideTool(c.toolId, true)
                        else VoiceConfirm.applySettings(c.alerts, c.settings)
                    }
                    speak("好，已幫你套用。", 0)
                } catch (e: UnauthorizedException) {
                    throw e
                } catch (_: Exception) {
                    speak("這次沒有套用成功，再試一次。", 0)
                }
            }
            else -> speak("我沒聽清楚是好還是不要，先不動。", 0)
        }
    }

    private suspend fun attachScreen(): Pair<JSONArray?, String> {
        if (!WakePrefs.screenRead(ctx)) return null to ""
        val bmp = host.screenBitmap() ?: ScreenSee.grab(ctx)
        val text = host.assistText()
        if (bmp == null && text.isBlank()) return null to ""
        host.setSeeing(true)
        try {
            var files: JSONArray? = null
            if (bmp != null) {
                val jpeg = AgentImage.shrinkBitmap(bmp)
                val up = AgentImage.upload(jpeg, "screen.jpg")
                files = AgentImage.filesArray(listOf(up))
                host.note("see img")
            }
            val note = if (text.isNotBlank()) "\n\n〔目前畫面上的文字：\n${text.take(4000)}\n〕" else ""
            return files to note
        } catch (e: Exception) {
            host.note("see ${e.javaClass.simpleName}")
            return null to if (text.isNotBlank()) "\n\n〔目前畫面上的文字：\n${text.take(4000)}\n〕" else ""
        } finally {
            host.clearScreenCapture()
            host.setSeeing(false)
        }
    }

    /**
     * Reads [answer] aloud from piece [from] on. Same pipelined TTS as before.
     */
    suspend fun speak(answer: String, from: Int) {
        val spoken = Speech.clip(answer, 1200).removeSuffix("…")
        val pieces = Speech.chunks(spoken)
        val starts = IntArray(pieces.size + 1).also { a -> for (k in pieces.indices) a[k + 1] = a[k] + pieces[k].length }
        host.onRetrySpeak(answer, from)
        host.setReply(host.caption(answer, starts[from.coerceIn(0, pieces.size)]))
        host.scrollToEnd()
        if (pieces.isEmpty()) { host.setMode(OrbView.Mode.IDLE); host.onRetryClear(); return }
        host.setMode(OrbView.Mode.THINKING)
        val muted = host.player.muted()
        if (muted) host.note("muted")
        coroutineScope {
            fun fetch(k: Int) = async {
                try {
                    Result.success(
                        VoiceChat.withRetry(2, onRetry = { n, e -> host.note("tts$k retry$n ${e.javaClass.simpleName}") }) {
                            withTimeoutOrNull(38_000L) { VoiceChat.textToSpeech(pieces[k]) }
                                ?: throw ApiException(504, "語音太久沒出來")
                        },
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    Result.failure(e)
                }
            }
            var next = fetch(from)
            for (k in from until pieces.size) {
                host.onRetrySpeak(answer, k)
                val got = next.await()
                next = if (k + 1 < pieces.size) fetch(k + 1) else async { Result.failure<TtsClip>(IllegalStateException("end")) }
                val err = got.exceptionOrNull()
                if (err is ApiException && err.code == 400) {
                    host.note("skip$k")
                    continue
                }
                val clip = got.getOrElse { e ->
                    next.cancel()
                    host.setReply(host.caption(answer, starts[k]))
                    throw e
                }
                host.note("say$k ${pieces[k].length}")
                host.setMode(OrbView.Mode.SPEAKING)
                if (muted && k == from) host.setHeard("媒體音量是 0，調大聲才聽得到")
                var last = -1
                val n = clip.alignment.characters.size
                try {
                    host.player.play(clip) { sec, dur ->
                        val frac = if (n > 0) (clip.alignment.indexAt(sec) + 1).toDouble() / n else if (dur > 0) sec / dur else 0.0
                        val pos = starts[k] + (pieces[k].length * frac.coerceIn(0.0, 1.0)).toInt()
                        if (pos != last) {
                            last = pos
                            host.kick()
                            host.setReply(host.caption(answer, pos))
                            host.follow(pos)
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    next.cancel()
                    throw e
                }
            }
        }
        host.player.release()
        host.onRetryClear()
        host.setMode(OrbView.Mode.IDLE)
        host.note("spoken")
        host.setReply(answer)
        maybeConfirm()
    }

    companion object {
        private val DEFLECT = Regex("(?:這個操作需要你確認，)?請在\\s*(?:App|APP|app|應用程式)\\s*(?:裡面|中|裏)?(?:繼續|操作|確認|完成)[。.]?")

        fun stripDeflection(s: String): String = DEFLECT.replace(s, " ").replace(Regex("\\s+"), " ").trim()

        fun hasMic(ctx: Context) =
            ctx.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    }
}
