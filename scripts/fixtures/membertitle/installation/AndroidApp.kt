package android.app

import android.content.Context
import android.os.Bundle

open class Activity : Context() {
    var isDestroyed = false
    var isFinishing = false
}
class Application : Context() {
    val callbacks = mutableSetOf<ActivityLifecycleCallbacks>()
    fun registerActivityLifecycleCallbacks(value: ActivityLifecycleCallbacks) { check(callbacks.add(value)) }
    fun unregisterActivityLifecycleCallbacks(value: ActivityLifecycleCallbacks) { check(callbacks.remove(value)) }
    interface ActivityLifecycleCallbacks {
        fun onActivityCreated(activity: Activity, state: Bundle?)
        fun onActivityStarted(activity: Activity)
        fun onActivityResumed(activity: Activity)
        fun onActivityPaused(activity: Activity)
        fun onActivityStopped(activity: Activity)
        fun onActivitySaveInstanceState(activity: Activity, state: Bundle)
        fun onActivityDestroyed(activity: Activity)
    }
}
