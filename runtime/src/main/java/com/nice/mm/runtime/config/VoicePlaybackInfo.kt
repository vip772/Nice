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
    val silkBps: Int = 0,
) {
    fun write() = Bundle().apply {
        putInt("silkBps", silkBps)
        putInt("declaredMs", declaredMs); putInt("actualMs", actualMs)
        putString("format", format.take(48)); putLong("bytes", bytes)
        putInt("sampleRate", sampleRate); putString("sender", sender.take(128)); putLong("sentAt", sentAt)
    }

    companion object {
        @JvmStatic fun read(data: Bundle?) = if (data == null) VoicePlaybackInfo() else VoicePlaybackInfo(
            data.getInt("declaredMs").coerceAtLeast(0), data.getInt("actualMs").coerceAtLeast(0),
            data.getString("format").orEmpty().take(48), data.getLong("bytes").coerceAtLeast(0),
            data.getInt("sampleRate").coerceAtLeast(0), data.getString("sender").orEmpty().take(128),
            data.getLong("sentAt").coerceAtLeast(0), data.getInt("silkBps").coerceAtLeast(0),
        )
    }
}
/** Decimal bits/s. Zero means unmeasured, not silence or the encoder's target. */
object VoiceBitrate {
    fun average(bytes: Long, millis: Long): Int {
        if (bytes !in 1..(Long.MAX_VALUE / 8000) || millis <= 0) return 0
        val bps = bytes * 8000 / millis
        return if (bps in 1..Int.MAX_VALUE.toLong()) bps.toInt() else 0
    }

    fun text(bps: Int): String {
        if (bps <= 0) return "未知"
        val tenths = (bps + 50L) / 100
        return "${tenths / 10}.${tenths % 10} kbps"
    }

    // A Nice rate category only, not a WeChat flag or a claim about audible quality.
    fun silk(bps: Int) = if (bps >= 64_000) "SILK · 高码率" else "SILK"
}
