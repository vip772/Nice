package com.nice.mm.runtime.features.floating.memberstatistics

import com.nice.mm.runtime.features.BaseFeature
import com.nice.mm.runtime.core.FeatureContext
import com.nice.mm.runtime.ui.FeatureSettingsProvider
import com.nice.mm.runtime.ui.SimpleFeatureSettingsProvider

class MemberStatisticsFeature : BaseFeature() {
    override fun featureId() = ID
    override fun name() = "群员性别好友统计"
    override fun isEnabled(context: FeatureContext) = true

    override fun onFeatureInit(context: FeatureContext) {
        registerSettingsProvider(MemberStatisticsSettingsProvider())
    }

    override fun onFeatureInstall(context: FeatureContext) {
        val runtime = MemberStatisticsRuntime(context) { 
            // In a real implementation, we would bridge this to the header decoration logic
            // For now, we register the runtime in the feature context for the UI layer to access
        }
        context.trackResource(runtime)
    }

    companion object {
        const val ID = "floating_chat_header_member_statistics"
    }
}

class MemberStatisticsSettingsProvider : SimpleFeatureSettingsProvider(
    MemberStatisticsFeature.ID,
    "群员性别好友统计",
    "群名称下方显示性别人数与好友人数，可独立开启",
    FeatureSettingsProvider.CATEGORY_PRACTICAL,
    true
)
