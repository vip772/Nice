package com.nice.mm.runtime.host.sidepanel

import android.content.SharedPreferences

internal object SidePanelAppearance {
    const val OPACITY = "panel_opacity"
    const val BACKGROUND = "panel_background_revision"
    const val PHOTO = "panel_photo_revision"
    const val EFFECT = "panel_effect"
    const val EFFECT_KIND = "panel_effect_kind"
    const val LIGHTNING = "panel_lightning"
    const val WIDTH = "panel_lightning_width"
    const val COLORS = "panel_lightning_colors"
    const val ORDER = "panel_card_order"

    fun cardEnabled(id: String) = "panel_card_enabled_$id"

    fun cardOpacity(id: String) = "panel_card_opacity_$id"

    fun isPhoto(id: String) =
        id == "photo" || id == "home_extension_photo" || id.matches(Regex("photo_[a-f0-9]+"))

    fun photoRevision(id: String) = if (id == "photo") PHOTO else "${id}_revision"

    fun photoHeight(prefs: SharedPreferences, id: String) =
        prefs.getInt("${id}_height", 170).coerceIn(80, 500)

    fun extraPhotos(prefs: SharedPreferences): List<String> =
        prefs
            .getString("extra_photos", "")
            .orEmpty()
            .split(',')
            .filter { it.startsWith("photo_") && isPhoto(it) }
            .distinct()

    fun addPhoto(prefs: SharedPreferences): String {
        val id =
            (1..8)
                .map { "photo_" + it.toString(16).padStart(8, '0') }
                .firstOrNull { it !in extraPhotos(prefs) } ?: return ""
        prefs.edit().putString("extra_photos", (extraPhotos(prefs) + id).joinToString(",")).apply()
        return id
    }

    fun removePhoto(prefs: SharedPreferences, id: String) {
        if (id !in extraPhotos(prefs)) return
        val prefs = prefs
        prefs
            .edit()
            .putString("extra_photos", extraPhotos(prefs).filter { it != id }.joinToString(","))
            .putString(ORDER, order(prefs).filter { it != id }.joinToString(","))
            .remove(cardOpacity(id))
            .remove(cardEnabled(id))
            .remove("${id}_height")
            .apply()
        prefs.edit().putString(id, "").apply()
    }

    val cards = listOf("clock", "photo", "shortcuts", "weather")

    fun order(prefs: SharedPreferences): List<String> {
        val available = cards + extraPhotos(prefs)
        val saved =
            prefs.getString(ORDER, "").orEmpty().split(',').filter { it in available }.distinct()
        return saved + available.filter { it !in saved }
    }

    fun colors(prefs: SharedPreferences): IntArray =
        PanelPalette.parts(prefs.getString(COLORS, PanelPalette.DEFAULT).orEmpty())
            .map(android.graphics.Color::parseColor)
            .toIntArray()
}
