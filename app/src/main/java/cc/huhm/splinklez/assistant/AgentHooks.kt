package cc.huhm.splinklez.assistant

import android.app.Activity
import android.app.Application
import android.os.Bundle
import cc.huhm.splinklez.MainActivity

/** Syncs upcoming reminders whenever the app comes to the foreground, and after boot via [Reminders.rescheduleAll]. */
object AgentHooks {
    fun install(app: Application) {
        Reminders.ensureChannel(app)
        Reminders.rescheduleAll(app)
        app.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityResumed(activity: Activity) {
                if (activity is MainActivity || activity is LookActivity || activity is AgentCalendarActivity || activity is AgentRolesActivity) {
                    Reminders.sync(activity)
                }
            }
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}
            override fun onActivityStarted(activity: Activity) {}
            override fun onActivityPaused(activity: Activity) {}
            override fun onActivityStopped(activity: Activity) {}
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
            override fun onActivityDestroyed(activity: Activity) {}
        })
    }
}
