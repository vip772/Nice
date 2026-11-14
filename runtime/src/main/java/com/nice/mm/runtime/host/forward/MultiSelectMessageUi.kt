package com.nice.mm.runtime.host.forward

import android.os.Looper
import java.lang.reflect.Method

internal class MultiSelectMessageUi(private val host: ForwardHost) {
    fun resolveExitTarget(root: Any?, exitMethod: Method, logger: (String, Throwable?) -> Unit): ExitTarget? {
        val owner = host.multiResolver.component(root, exitMethod.declaringClass)
        if (owner == null) {
            logger("未找到多选消息原生退出组件", null)
            return null
        }
        return ExitTarget(owner, exitMethod, host)
    }

    class ExitTarget internal constructor(private val owner: Any, private val method: Method, private val host: ForwardHost) {
        fun exit(logger: (String, Throwable?) -> Unit): Boolean {
            check(Looper.myLooper() == Looper.getMainLooper())
            if (!host.context.isActive()) return false
            return runCatching { KavaReflector.invokeOrThrow(method, owner); true }
                .getOrElse { logger("退出多选状态失败", it); false }
        }
    }
}
