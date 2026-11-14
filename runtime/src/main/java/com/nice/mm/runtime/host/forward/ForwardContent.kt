package com.nice.mm.runtime.host.forward
internal data class ScheduledTaskContentItem(val type: Int, val value: String)
internal object ScheduledTaskSettings {
    const val TYPE_TEXT=0; const val TYPE_IMAGE=1; const val TYPE_VIDEO=2; const val TYPE_FILE=3
    const val TYPE_EMOJI=4; const val TYPE_VOICE=5; const val TYPE_XML=6; const val TYPE_FAVORITE=7
    const val SEND_CHANNEL_MODULE=0; const val SEND_CHANNEL_OFFICIAL=1
}
