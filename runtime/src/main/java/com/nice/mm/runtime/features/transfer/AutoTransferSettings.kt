package com.nice.mm.runtime.features.transfer

import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.runtime.host.payment.PaymentTemplateTimeFormatter

/** Immutable generation snapshot, rebuilt only when this feature's settings change. */
class AutoTransferSettings(val featureContext: FeatureContext) {
    private val values = com.nice.mm.core.feature.AutoTransferSettings.snapshot(featureContext)
    fun getBoolean(key: String, def: Boolean): Boolean = values[key] as? Boolean ?: def
    fun getInt(key: String, def: Int): Int = values[key] as? Int ?: def
    fun getLong(key: String, def: Long): Long = (values[key] as? Number)?.toLong() ?: def
    fun getString(key: String, def: String): String = values[key] as? String ?: def
    fun contains(key: String): Boolean = values.containsKey(key)
    fun isEnabled(): Boolean = featureContext.isActive() && getBoolean(KEY_ENABLE, false)
    private val templates by lazy { TransferRuleConfig.parseTemplates(getString(TransferRuleConfig.KEY_TEMPLATES, "")) }
    private val bindings by lazy { TransferRuleConfig.parseBindings(getString(TransferRuleConfig.KEY_BINDINGS, "")) }
    fun ruleTemplates(): List<TransferRuleTemplate> = templates
    fun ruleBindings(): List<TransferRuleBinding> = bindings
    companion object {

        const val KEY_ENABLE = "transfer_auto_enable"
        const val KEY_MODE = "transfer_mode"
        const val KEY_WHITELIST = "transfer_whitelist"
        const val KEY_BLACKLIST = "transfer_blacklist"
        const val KEY_REFUND_REJECTED = "transfer_refund_rejected"
        const val KEY_DELAY_MS = "transfer_delay_ms"
        const val KEY_DELAY_MODE = "transfer_delay_mode"
        const val KEY_DELAY_RANDOM_MIN = "transfer_delay_random_min"
        const val KEY_DELAY_RANDOM_MAX = "transfer_delay_random_max"
        const val KEY_RECEIVE_ACCOUNT = "transfer_receive_account"

        const val KEY_AMOUNT_ENABLE = "transfer_amount_enable"
        const val KEY_AMOUNT_COND = "transfer_amount_cond"
        const val KEY_AMOUNT_VALUE = "transfer_amount_value"
        const val KEY_AMOUNT_ACTION = "transfer_amount_action"

        const val KEY_KEYWORD_MODE = "transfer_keyword_mode"
        const val KEY_KEYWORDS = "transfer_keywords"

        const val KEY_REPLY_ENABLE = "transfer_reply_enable"
        const val KEY_REPLY_TEXT = "transfer_reply_text"
        const val KEY_REPLY_ITEMS = "transfer_reply_items_v1"
        const val KEY_REPLY_GROUP_ITEMS = "transfer_reply_group_items_v1"

        const val KEY_QUIET_ENABLE = "transfer_quiet_enable"
        const val KEY_QUIET_START_SECOND = "transfer_quiet_start_second"
        const val KEY_QUIET_END_SECOND = "transfer_quiet_end_second"
        const val KEY_NOTIFY_SYSTEM_ENABLE = "transfer_notify_system_enable"
        const val KEY_NOTIFY_TOAST_ENABLE = "transfer_notify_toast_enable"
        const val KEY_NOTIFY_SOUND_ENABLE = "transfer_notify_sound_enable"
        const val KEY_NOTIFY_SOUND_MODE = "transfer_notify_sound_mode"
        const val KEY_NOTIFY_SOUND_URI = "transfer_notify_sound_uri"
        const val KEY_NOTIFY_TEXT = "transfer_notify_text"
        const val KEY_NOTIFY_TOAST_TEXT = "transfer_notify_toast_text"
        const val KEY_TIME_FORMAT = "transfer_time_format"
        const val DEFAULT_TIME_FORMAT = PaymentTemplateTimeFormatter.DEFAULT_PATTERN

        const val NOTIFY_SOUND_MODE_SYSTEM = 0
        const val NOTIFY_SOUND_MODE_CUSTOM = 1
    }
}
