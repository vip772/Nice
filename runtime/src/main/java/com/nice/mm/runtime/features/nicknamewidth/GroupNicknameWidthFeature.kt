package com.nice.mm.runtime.features.nicknamewidth

import android.app.Application
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.runtime.host.nicknamewidth.GroupNicknameWidthRuntime

/** Independent group-chat nickname width feature. */
object GroupNicknameWidthFeature {
    @JvmStatic
    fun install(context: FeatureContext, application: Application) =
        GroupNicknameWidthRuntime.install(context, application)
}
