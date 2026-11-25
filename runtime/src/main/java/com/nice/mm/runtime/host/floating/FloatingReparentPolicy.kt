package com.nice.mm.runtime.host.floating

/** The old view returns only for the root being moved or a partially failed detach/add. */
internal object FloatingReparentPolicy {
    @JvmStatic fun shouldRestore(
        parentIsFloatingRoot: Boolean,
        parentIsNull: Boolean,
        removedFromOriginal: Boolean,
        successfullyAddedToFloatingRoot: Boolean,
    ): Boolean = parentIsFloatingRoot ||
        (parentIsNull && removedFromOriginal && !successfullyAddedToFloatingRoot)
}
