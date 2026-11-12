package com.nice.mm.runtime.host.profile

import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.host.CapabilityLease
import com.nice.mm.core.host.DexLocator
import com.nice.mm.core.host.DexQuery
import com.nice.mm.runtime.host.HostDomains

/** At most one DEX lease for both fallback paths of this generation. */
internal class ProfileTargets(private val context: FeatureContext) {
    private var dex: CapabilityLease<DexLocator>? = null

    fun locate(query: DexQuery): java.lang.reflect.Method {
        val current = dex ?: context.capability(HostDomains.DEX).also { dex = it }
        return current.get().locate(query, null)
    }
}
