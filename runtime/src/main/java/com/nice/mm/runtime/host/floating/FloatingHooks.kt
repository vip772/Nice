package com.nice.mm.runtime.host.floating

import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.feature.FeatureInvocation
import java.lang.reflect.Executable

/** UI mutations are explicit modifying subscriptions, never read-only success observers. */
internal object FloatingHooks {
    fun after(context: FeatureContext, target: Executable, callback: (FeatureInvocation) -> Unit) {
        context.modify(target) { call ->
            val result = call.proceed()
            if (context.isActive) callback(call)
            result
        }
    }
}
