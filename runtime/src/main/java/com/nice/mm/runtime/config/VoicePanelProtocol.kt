package com.nice.mm.runtime.config

/** One pair of receivers per window. No chat ID, audio, native object or absolute path crosses IPC. */
object VoicePanelProtocol {
    const val RECEIVER = "com.nice.mm.voice_panel.reply"
    const val READY = 1
    const val SELECT_GROUP = 2
    const val RENAME = 3
    const val SEND = 4
    const val COLLECT = 5
    const val CANCEL = 6
    const val CONTENT = 7
    const val CLOSE = 8
    const val REVISION = "revision"
    const val INDEX = "index"
    const val NAME = "name"
    const val GROUPS = "groups"
    const val GROUP = "group"
    const val ROWS = "rows"
    const val PICK = "pick"
    const val NOTE = "note"
}
