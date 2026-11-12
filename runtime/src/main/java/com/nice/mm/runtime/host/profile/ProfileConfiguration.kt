package com.nice.mm.runtime.host.profile

import com.nice.mm.core.config.SettingKey
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.feature.ProfileExtensionSettings as S

/** Read-only view of the one Nice configuration snapshot; no legacy preference stores. */
internal class ProfileConfiguration(private val context: FeatureContext) {
    fun preferences(name: String): Values = Values(name)

    inner class Values(private val name: String) {
        private fun enabled(): SettingKey<Boolean> =
            when (name) {
                ProfileIdSettings.PREFS_NAME -> S.SHOW_ID
                ProfileAddTimeSettings.PREFS_NAME -> S.ADD_TIME
                ProfileGroupJoinTimeSettings.PREFS_NAME -> S.JOIN_TIME
                ProfileGroupInviterSettings.PREFS_NAME -> S.INVITER
                ProfileRealNameTailSettings.PREFS_NAME -> S.REAL_NAME
                else -> error("Unknown profile setting")
            }

        fun getBoolean(key: String, default: Boolean): Boolean =
            context.isActive && context.setting(enabled())

        fun getString(key: String, default: String): String =
            context.setting(
                when (name) {
                    ProfileAddTimeSettings.PREFS_NAME -> S.ADD_COLOR
                    ProfileGroupJoinTimeSettings.PREFS_NAME -> S.JOIN_COLOR
                    ProfileGroupInviterSettings.PREFS_NAME -> S.INVITER_COLOR
                    ProfileRealNameTailSettings.PREFS_NAME ->
                        if (key == ProfileRealNameTailSettings.KEY_PREFIX) S.PREFIX
                        else S.REAL_COLOR
                    else -> error("Unknown profile text setting")
                }
            )
    }
}
