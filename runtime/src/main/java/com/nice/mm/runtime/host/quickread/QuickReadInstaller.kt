package com.nice.mm.runtime.host.quickread

import android.app.Activity
import android.app.Application
import android.os.Bundle
import android.widget.Toast
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.host.HostCapability
import com.nice.mm.core.host.HostNotReadyException
import com.nice.mm.runtime.host.HostDomains
import com.nice.mm.runtime.host.HostEnvironment
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.atomic.AtomicBoolean

object QuickReadInstaller {
    @JvmStatic
    fun install(feature: FeatureContext, application: Application) {
        HostEnvironment.requireWorker()
        feature.requireHostCapability(HostCapability.QUICK_READ)
        feature.requireHostCapability(HostCapability.DIRECTORY)
        val directory = feature.capability(HostDomains.DIRECTORY).get()
        val operation = QuickReadOperation(feature, directory, application.classLoader)
        val running = AtomicBoolean()
        val main = QuickReadCallbacks(feature)
        feature.own(main)
        val drag =
            QuickReadDrag(feature, main) { completion ->
                if (!running.compareAndSet(false, true)) return@QuickReadDrag false
                try {
                    feature.submit {
                        val result =
                            try {
                                operation.markAllRead(application)
                            } catch (_: HostNotReadyException) {
                                QuickReadResult(false, "数据库或原生会话存储未就绪")
                            } catch (failure: Exception) {
                                feature.report(failure)
                                QuickReadResult(false, "全部已读失败")
                            }
                        if (feature.isActive) {
                            if (
                                !main.result(
                                    Runnable {
                                        running.set(false)
                                        if (feature.isActive) {
                                            completion(result.success)
                                            Toast.makeText(
                                                    application,
                                                    result.message,
                                                    Toast.LENGTH_SHORT,
                                                )
                                                .show()
                                        }
                                    }
                                )
                            )
                                running.set(false)
                        } else running.set(false)
                    }
                    true
                } catch (_: RejectedExecutionException) {
                    running.set(false)
                    false
                }
            }
        feature.own(drag)
        val lifecycle =
            object : Application.ActivityLifecycleCallbacks {
                override fun onActivityPaused(activity: Activity) {
                    if (feature.isActive && activity.javaClass.name == QuickReadDrag.LAUNCHER_UI)
                        drag.clearGesture()
                }

                override fun onActivityDestroyed(activity: Activity) = onActivityPaused(activity)

                override fun onActivityCreated(activity: Activity, state: Bundle?) = Unit

                override fun onActivityStarted(activity: Activity) = Unit

                override fun onActivityResumed(activity: Activity) = Unit

                override fun onActivityStopped(activity: Activity) = Unit

                override fun onActivitySaveInstanceState(activity: Activity, state: Bundle) = Unit
            }
        feature.listen {
            application.registerActivityLifecycleCallbacks(lifecycle)
            AutoCloseable {
                application.unregisterActivityLifecycleCallbacks(lifecycle)
            }
        }
        drag.install(application.classLoader)
    }
}

internal data class QuickReadResult(val success: Boolean, val message: String)
