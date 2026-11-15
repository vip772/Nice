package com.nice.mm.runtime.host.sidepanel

import android.content.SharedPreferences

/** Settings for the Nice-native home side drawer. */
object HomeSidePanelSettings {
    const val PREFS_NAME = "Nice_home_side_panel"
    const val KEY_ENABLE = "enable"
    const val KEY_SHOW_PROFILE = "show_profile"
    const val KEY_SIGNATURE = "signature"
    const val KEY_SHORTCUTS = "shortcuts"
    const val KEY_SIGNATURE_TIP_SHOWN = "signature_tip_shown"
    const val MAX_SHORTCUTS = 8

    const val DEFAULT_ENABLE = false
    const val DEFAULT_SIGNATURE = "Nice 快捷面板"

    enum class Shortcut(
        val id: String,
        val title: String,
        val subtitle: String,
        val emoji: String,
    ) {
        QR_CODE("qrcode", "二维码", "展示个人二维码", "▦"),
        PAY("pay", "收付款", "付款码 / 收款", "¥"),
        SERVICE("service", "服务", "支付与服务", "◈"),
        FAVORITE("favorite", "收藏", "我的收藏", "★"),
        SCAN("scan", "扫一扫", "扫描二维码", ""),
        CLEAR_UNREAD("clear_unread", "清空未读", "标记全部会话已读", ""),
        SETTINGS("settings", "设置", "微信设置", ""),
        WALLET("wallet", "钱包", "我的钱包", "");

        companion object {
            val defaultOrder = listOf(QR_CODE, PAY, FAVORITE)

            fun fromId(value: String): Shortcut? = entries.firstOrNull { it.id == value.trim() }
        }
    }

    fun enabled(prefs: SharedPreferences): Boolean = prefs.getBoolean(KEY_ENABLE, DEFAULT_ENABLE)

    fun signature(prefs: SharedPreferences): String =
        prefs.getString(KEY_SIGNATURE, DEFAULT_SIGNATURE)?.trim()?.takeIf { it.isNotEmpty() }
            ?: DEFAULT_SIGNATURE

    fun shortcuts(prefs: SharedPreferences): List<Shortcut> {
        val raw = prefs.getString(KEY_SHORTCUTS, null) ?: return Shortcut.defaultOrder
        val parsed = raw.split(',').mapNotNull(Shortcut::fromId).distinct().take(MAX_SHORTCUTS)
        return parsed
    }

    fun saveSignature(prefs: SharedPreferences, value: String) {
        prefs
            .edit()
            .putString(KEY_SIGNATURE, value.trim().ifEmpty { DEFAULT_SIGNATURE })
            .putBoolean(KEY_SIGNATURE_TIP_SHOWN, true)
            .apply()
    }

    fun signatureTipShown(prefs: SharedPreferences): Boolean =
        prefs.getBoolean(KEY_SIGNATURE_TIP_SHOWN, false)

    fun markSignatureTipShown(prefs: SharedPreferences) {
        prefs.edit().putBoolean(KEY_SIGNATURE_TIP_SHOWN, true).apply()
    }

    fun saveShortcuts(prefs: SharedPreferences, values: List<Shortcut>) {
        prefs
            .edit()
            .putString(
                KEY_SHORTCUTS,
                values.distinct().take(MAX_SHORTCUTS).joinToString(",") { it.id },
            )
            .apply()
    }
}
