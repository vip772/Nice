package com.nice.mm.runtime.host.home
import android.content.Context
internal object HomeMusicStyleTwoBackground {
    const val SLOT = "home_music_style2_background"
    fun revision(context: Context) = HomeImages.revision(context, SLOT)
    fun load(context: Context) = HomeImages.load(context, SLOT)
}
