package com.nice.mm.runtime.config

import android.os.Bundle

/** Ephemeral facts about one original message and its source audio, not saved in settings. */
data class VoicePlaybackInfo(
    val declaredMs: Int = 0,
    val actualMs: Int = 0,
    val format: String = "",
    val bytes: Long = 0,
    val sampleRate: Int = 0,
    val sender: String = "",
    val sentAt: Long = 0,
) {
    fun write() = Bundle().apply {
        putInt("declaredMs", declaredMs); putInt("actualMs", actualMs)
        putString("format", format.take(48)); putLong("bytes", bytes)
        putInt("sampleRate", sampleRate); putString("sender", sender.take(128)); putLong("sentAt", sentAt)
    }

    companion object {
        @JvmStatic fun read(data: Bundle?) = if (data == null) VoicePlaybackInfo() else VoicePlaybackInfo(
            data.getInt("declaredMs").coerceAtLeast(0), data.getInt("actualMs").coerceAtLeast(0),
            data.getString("format").orEmpty().take(48), data.getLong("bytes").coerceAtLeast(0),
            data.getInt("sampleRate").coerceAtLeast(0), data.getString("sender").orEmpty().take(128),
            data.getLong("sentAt").coerceAtLeast(0),
        )
    }
}