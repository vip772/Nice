package com.nice.mm.runtime.host.quickread

import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.runtime.host.HostDirectory
import java.util.function.BooleanSupplier

/** Single-conversation native read adapter shared as code, with no shared switch, state or hooks. */
object NotificationReadAccess {
    @JvmStatic
    fun markRead(feature: FeatureContext, directory: HostDirectory, loader: ClassLoader, talker: String): Boolean =
        QuickReadOperation(feature, directory, loader).markConversationRead(talker)

    @JvmStatic
    fun markRead(
        feature: FeatureContext,
        directory: HostDirectory,
        loader: ClassLoader,
        talker: String,
        actionCurrent: BooleanSupplier,
    ): Boolean = QuickReadOperation(feature, directory, loader).markConversationRead(talker, actionCurrent)
}
