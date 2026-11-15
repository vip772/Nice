package com.nice.mm.runtime.host.home
import android.content.Context
internal object HomeExtensionSettings {
    const val PREFS = "home"
    const val ENABLE = "enable"
    const val CALENDAR = "calendar"
    const val CALENDAR_EFFECT = "calendar_effect"
    const val CALENDAR_EFFECT_STYLE = "calendar_effect_style"
    const val RECENT = "recent"
    const val CALENDAR_ALPHA = "calendar_alpha"
    const val ORBIT_COLOR = "orbit_color"
    const val ORBIT_SIZE = "orbit_size"
    const val ORBIT_GAP = "orbit_gap"
    const val DEFAULT_ORBIT_SIZE = 5 // diameter, dp
    const val DEFAULT_ORBIT_GAP = 4 // avatar edge to orbit centre, dp
    const val AVATAR_ORBIT = "avatar_orbit"
    const val RECENT_ALPHA = "recent_alpha"
    const val FAVORITES = "favorites"
    const val FAVORITE_IDS = "favorite_ids"
    const val WEATHER = "weather"
    const val WEATHER_ALPHA = "weather_alpha"
    const val MUSIC = "music"
    const val MUSIC_ALPHA = "music_alpha"
    const val MUSIC_STYLE_TWO_HEIGHT = "music_style_two_height"
    const val LYRIC_COLOR = "music_lyric_color"
    const val LYRIC_ALPHA = "music_lyric_alpha"
    const val LYRIC_X = "music_lyric_x"
    const val LYRIC_Y = "music_lyric_y"
    const val MUSIC_STYLE = "music_style"
    const val MUSIC_AVATAR_SLOT = "home_music_avatar"
    const val MUSIC_THREE_AVATAR_SLOT = "home_music_three_avatar"
    const val CALENDAR_CONTENT_HEIGHT_DP = 150
    const val MUSIC_STYLE_TWO_HEIGHT_DP = CALENDAR_CONTENT_HEIGHT_DP - 45
    const val PHOTO = "photo"
    const val PHOTO_SLOT = "home_extension_photo"
    const val PHOTO_HEIGHT = "photo_height"
    const val PHOTO_WIDTH = "photo_width"
    const val PHOTO_ALPHA = "photo_alpha"
    const val ORDER = "order"
    fun order(value: String?) = (value.orEmpty().split(",").filter { it in listOf("calendar", "contacts", "photo", "weather", "music") } + listOf("calendar", "contacts", "photo", "weather", "music")).distinct()
    fun favorites(value: String?) = value.orEmpty().split(",").filter { it.isNotBlank() }.distinct().take(8)
    const val GREETING = "greeting"
    const val DEFAULT_GREETING = "愿你今天也有好心情"
    fun preferences(context: Context) = HomeServices.of(context).preferences
}
