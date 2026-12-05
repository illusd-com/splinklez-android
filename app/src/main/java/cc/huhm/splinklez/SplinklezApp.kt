package cc.huhm.splinklez

import android.app.Application
import android.content.Context
import cc.huhm.splinklez.alerts.Notifier
import cc.huhm.splinklez.alerts.Push
import cc.huhm.splinklez.announce.AnnouncementEntry
import cc.huhm.splinklez.announce.AnnouncementPopup
import cc.huhm.splinklez.assistant.AgentHooks
import cc.huhm.splinklez.assistant.WakeWordService
import cc.huhm.splinklez.data.Graph
import cc.huhm.splinklez.location.AutoLocate
import cc.huhm.splinklez.location.LocateHooks

class SplinklezApp : Application() {
    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base)
        // Keep this method tiny. 1.5.7 called ExitReporter here and the phone
        // never reached MainActivity / 安全模式; class-loading OkHttp + exit
        // reasons at this point is a leading suspect.
        runCatching { LaunchGuard.install(this) }
    }

    override fun onCreate() {
        super.onCreate()
        runCatching { CrashCatcher.install(this) }
        runCatching { LaunchGuard.install(this) }
        runCatching { HookGuard.load(this) }
        if (LaunchGuard.isSafe) return
        runCatching { HookGuard.refresh(this) }
        safe("graph") { Graph.init(this) }
        safe("notifier") { Notifier.ensureChannels(this) }
        safe("announcementPopup") { AnnouncementPopup.install(this) }
        safe("announcementEntry") { AnnouncementEntry.install(this) }
        safe("push") { Push.watchSession(this) }
        safe("locateHooks") { LocateHooks.install(this) }
        safe("autoLocate") { AutoLocate.start(this) }
        safe("agentHooks") { AgentHooks.install(this) }
        safe("wakeWord") { WakeWordService.apply(this) }
    }

    private fun safe(name: String, block: () -> Unit) {
        try {
            block()
        } catch (t: Throwable) {
            CrashCatcher.record(this, t, "startup:$name")
        }
    }
}
