package com.nice.mm.runtime.host.message
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.feature.MessageDetailsSettings as S
/** Read-only typed snapshot. Configuration edits replace the owned Nice generation. */
internal class MessageConfiguration(private val context: FeatureContext) {
    fun getString(key: String, fallback: String): String = when(key) {
        S.KEY_MESSAGE_DETAILS_LIGHT_BG -> context.setting(S.LIGHT_BG)
        S.KEY_MESSAGE_DETAILS_LIGHT_TEXT -> context.setting(S.LIGHT_TEXT)
        S.KEY_MESSAGE_DETAILS_DARK_BG -> context.setting(S.DARK_BG)
        S.KEY_MESSAGE_DETAILS_DARK_TEXT -> context.setting(S.DARK_TEXT)
        S.KEY_MESSAGE_DETAILS_FORMAT -> context.setting(S.FORMAT)
        S.KEY_MESSAGE_DETAILS_TIME_FORMAT -> context.setting(S.TIME_FORMAT)
        S.KEY_MESSAGE_DETAILS_POSITION -> context.setting(S.POSITION)
        else -> fallback
    }
    fun getInt(key: String, fallback: Int): Int = when(key) {
        S.KEY_MESSAGE_DETAILS_AVATAR_GAP -> context.setting(S.AVATAR_GAP)
        S.KEY_MESSAGE_DETAILS_LEFT_MARGIN -> context.setting(S.LEFT_MARGIN)
        S.KEY_MESSAGE_DETAILS_RIGHT_MARGIN -> context.setting(S.RIGHT_MARGIN)
        S.KEY_MESSAGE_DETAILS_TEXT_SIZE -> context.setting(S.TEXT_SIZE)
        else -> fallback
    }
    fun getBoolean(key: String, fallback: Boolean): Boolean = when(key) {
        S.KEY_MESSAGE_DETAILS -> context.setting(S.ENABLED)
        S.KEY_MESSAGE_DETAILS_CLICK_SHOW -> context.setting(S.CLICK_SHOW)
        S.KEY_MESSAGE_DETAILS_FORMAT_CONTENT -> context.setting(S.FORMAT_CONTENT)
        else -> fallback
    }
}
