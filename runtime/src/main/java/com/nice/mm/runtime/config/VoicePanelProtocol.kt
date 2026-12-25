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
    const val SELECT_PLAYLIST = 9
    const val DELETE = 10
    const val ADD_GROUP = 11
    const val RENAME_GROUP = 12
    const val SEARCH = 13
    const val PREVIEW_AUDIO = 14
    const val SEND_SONG = 15
    const val DELETE_GROUP = 16
    const val TOGGLE_AUDIO = 17
    const val PLAYBACK = 18
    const val COMPARE = 19
    const val STOP_COMPARE = 20
    const val HIFI = "hifi"
    const val TONE = "tone"
    const val CONTROLS = "controls"
    const val RATES = "rates"
    const val STATE = "state"
    const val IDLE = 0
    const val PREPARING = 1
    const val PLAYING = 2
    const val PAUSED = 3
    const val DELETABLE = "deletable"
    const val REVISION = "revision"
    const val INDEX = "index"
    const val NAME = "name"
    const val QUERY = "query"
    const val GROUPS = "groups"
    const val GROUP = "group"
    const val ROWS = "rows"
    const val SONGS = "songs"
    const val ARTISTS = "artists"
    const val PLAYLIST = "playlist"
    const val RENAMEABLE = "renameable"
    const val PICK = "pick"
    const val NOTE = "note"
}
