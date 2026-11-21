package com.nice.mm.runtime.features.membertitle

import android.app.Application
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.runtime.host.membertitle.MemberTitleServices

/** Independent group-member badges; all platform work belongs to the current enable generation. */
object MemberTitleFeature {
    @JvmStatic fun install(context: FeatureContext, application: Application) = MemberTitleServices.install(context, application)
}
