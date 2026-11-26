package com.nice.mm.runtime.host.homebar

import android.app.Activity
import com.nice.mm.core.lifecycle.DeferredCleanup
import java.util.ArrayList

/**
 * Restores FragmentStatePagerAdapter's positional cache after the host page set was remapped.
 *
 * This object belongs to the WindowSession and must survive every cleanup retry. Native adapter
 * detach/attach calls are never replayed after an ambiguous exception: FragmentStatePagerAdapter
 * may already have destroyed or recreated fragments even when the pager still reports its prior
 * adapter state.
 */
internal class HomeBarPagerRestore(
    private val targets: HomeBarTargets,
    private val activity: Activity,
    private val pager: Any,
    private val mainTab: Any,
    private val adapter: Any,
    private val logicalItem: Int,
    private val requiresNativeReset: Boolean,
) : DeferredCleanup {
    private enum class Phase {
        READY,
        DETACH_UNCERTAIN,
        DETACH_EXTERNAL_UNCERTAIN,
        DETACHED,
        CLEAR_FRAGMENTS,
        CLEAR_SAVED_STATE,
        CLEAR_PRIMARY_ITEM,
        ATTACH_UNCERTAIN,
        ATTACHED,
        SELECTING,
        COMPLETE,
    }

    private var phase = if (requiresNativeReset) Phase.READY else Phase.COMPLETE

    init {
        check(logicalItem in 0..3) { "Home bar logical tab outside native range" }
    }

    /** Returns false while the containing session and its resource charge must remain retained. */
    fun restore(): Boolean {
        if (phase == Phase.COMPLETE) return true
        if (activity.isDestroyed) return complete()

        when (phase) {
            Phase.READY -> {
                if (targets.mainTabAdapter.get(mainTab) !== adapter) return complete()
                when (readPagerAdapter()) {
                    adapter -> detachOnce()
                    null -> {
                        phase = Phase.DETACH_EXTERNAL_UNCERTAIN
                        return false
                    }
                    else -> return complete()
                }
            }
            Phase.DETACH_UNCERTAIN -> {
                if (targets.mainTabAdapter.get(mainTab) !== adapter) return complete()
                when (readPagerAdapter()) {
                    null -> phase = Phase.DETACHED
                    adapter -> return false
                    else -> return complete()
                }
            }
            Phase.DETACH_EXTERNAL_UNCERTAIN -> {
                if (targets.mainTabAdapter.get(mainTab) !== adapter) return complete()
                val current = readPagerAdapter()
                return if (current == null || current === adapter) false else complete()
            }
            Phase.DETACHED, Phase.CLEAR_FRAGMENTS, Phase.CLEAR_SAVED_STATE,
            Phase.CLEAR_PRIMARY_ITEM -> {
                val current = readPagerAdapter()
                if (current != null && current !== adapter) return complete()
                if (current === adapter) return complete()
                if (targets.mainTabAdapter.get(mainTab) !== adapter) return complete()
            }
            Phase.ATTACH_UNCERTAIN -> {
                when (readPagerAdapter()) {
                    adapter -> phase = Phase.ATTACHED
                    null -> return false
                    else -> return complete()
                }
                if (targets.mainTabAdapter.get(mainTab) !== adapter) return complete()
            }
            Phase.ATTACHED, Phase.SELECTING -> {
                if (readPagerAdapter() !== adapter || targets.mainTabAdapter.get(mainTab) !== adapter)
                    return complete()
            }
            Phase.COMPLETE -> return true
        }
        if (!clearAdapterState()) return false

        when (phase) {
            Phase.CLEAR_PRIMARY_ITEM, Phase.DETACHED -> attachOnce()
            else -> Unit
        }
        if (phase == Phase.COMPLETE) return true
        if (phase != Phase.ATTACHED && phase != Phase.SELECTING) return false

        phase = Phase.SELECTING
        if (targets.pagerCurrent.invoke(pager) as Int != logicalItem) {
            // Selection is a host API with a read-back state; unlike adapter replacement it can
            // be retried without repeating fragment destruction or attachment.
            targets.pagerSet.invoke(pager, logicalItem, false)
        }
        check(targets.pagerCurrent.invoke(pager) as Int == logicalItem) {
            "Home bar native pager did not restore its logical tab"
        }
        return complete()
    }

    private fun detachOnce() {
        when (readPagerAdapter()) {
            adapter -> Unit
            else -> {
                complete()
                return
            }
        }
        phase = Phase.DETACH_UNCERTAIN
        try {
            targets.pagerSetAdapter.invoke(pager, null)
        } catch (failure: Throwable) {
            if (activity.isDestroyed) {
                complete()
                throw failure
            }
            when (readPagerAdapter()) {
                null -> phase = Phase.DETACHED
                adapter -> phase = Phase.DETACH_UNCERTAIN
                else -> phase = Phase.COMPLETE
            }
            throw failure
        }
        when (readPagerAdapter()) {
            null -> phase = Phase.DETACHED
            adapter -> phase = Phase.DETACH_UNCERTAIN
            else -> phase = Phase.COMPLETE
        }
    }

    private fun clearAdapterState(): Boolean {
        if (phase == Phase.DETACHED) phase = Phase.CLEAR_FRAGMENTS
        if (phase == Phase.CLEAR_FRAGMENTS) {
            (targets.adapterFragments.get(adapter) as? ArrayList<*>)
                ?: error("Native FragmentStatePagerAdapter fragment cache changed type")
            @Suppress("UNCHECKED_CAST")
            (targets.adapterFragments.get(adapter) as ArrayList<Any?>).clear()
            phase = Phase.CLEAR_SAVED_STATE
        }
        if (phase == Phase.CLEAR_SAVED_STATE) {
            @Suppress("UNCHECKED_CAST")
            val saved = targets.adapterSavedState.get(adapter) as? ArrayList<Any?>
                ?: error("Native FragmentStatePagerAdapter saved-state cache changed type")
            saved.clear()
            phase = Phase.CLEAR_PRIMARY_ITEM
        }
        if (phase == Phase.CLEAR_PRIMARY_ITEM) {
            targets.adapterPrimaryItem.set(adapter, null)
        }
        return phase == Phase.CLEAR_PRIMARY_ITEM || phase == Phase.ATTACH_UNCERTAIN ||
            phase == Phase.ATTACHED || phase == Phase.SELECTING || phase == Phase.COMPLETE
    }

    private fun attachOnce() {
        check(phase == Phase.DETACHED || phase == Phase.CLEAR_PRIMARY_ITEM)
        phase = Phase.ATTACH_UNCERTAIN
        try {
            targets.pagerSetAdapter.invoke(pager, adapter)
        } catch (failure: Throwable) {
            if (activity.isDestroyed) {
                complete()
                throw failure
            }
            when (readPagerAdapter()) {
                adapter -> phase = Phase.ATTACHED
                null -> phase = Phase.ATTACH_UNCERTAIN
                else -> phase = Phase.COMPLETE
            }
            throw failure
        }
        when (readPagerAdapter()) {
            adapter -> phase = Phase.ATTACHED
            null -> phase = Phase.ATTACH_UNCERTAIN
            else -> phase = Phase.COMPLETE
        }
    }

    private fun readPagerAdapter(): Any? = targets.pagerAdapter.invoke(pager)

    private fun complete(): Boolean {
        phase = Phase.COMPLETE
        return true
    }

    override fun close() {
        restore()
    }

    override fun cleanupComplete(): Boolean = phase == Phase.COMPLETE
}
