package com.nice.mm.runtime.host.avatar
import com.nice.mm.core.feature.FeatureContext
/** Source custom-avatar precedence without foreign settings reads or retained host UI/bitmap objects.
 * Exactly one round-owner lease, counted via FeatureContext; late generations cannot clear a newer lease.
 */
internal object AvatarShapeState {
    private class Lease(val feature: FeatureContext, val factor: Float) : AutoCloseable {
        override fun close() { synchronized(AvatarShapeState) { if (current === this) current = null } }
    }
    @Volatile private var current: Lease? = null
    @Synchronized fun open(feature: FeatureContext, factor: Float): AutoCloseable {
        check(feature.id() == "round_avatar" && feature.isActive())
        check(current == null) { "Avatar shape owner still present" }
        return Lease(feature, factor).also { current = it }
    }
    fun factor(native: Float): Float {
        val state = current
        return if (state != null && state.feature.isActive()) state.factor else native
    }
}
