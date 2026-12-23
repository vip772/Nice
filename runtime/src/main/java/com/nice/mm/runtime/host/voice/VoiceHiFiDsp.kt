package com.nice.mm.runtime.host.voice

import com.nice.mm.core.feature.VoiceHiFi
import java.io.File
import java.io.RandomAccessFile
import kotlin.math.*

/** Worker-only, in-place on the operation's private mono PCM16-LE. One filter state per clip. */
internal class VoiceHiFiDsp(private val rate: Int, private val tone: VoiceHiFi) {
    init { require(rate in 8_000..192_000) }
    private val noise = tone.noise() / 100.0
    private val clarity = tone.clarity() / 100.0
    private val dynamics = tone.dynamics() / 100.0
    private val bassGain = tone.bass() * .005
    private val airGain = tone.air() * .004
    private fun pole(hz: Double) = 1.0 - exp(-2.0 * PI * min(hz, rate * .42) / rate)
    private val rumble = pole(20 + 46 * noise)
    private val low = pole(180.0)
    private val mid = pole(1300.0)
    private val high = pole(4100.0)
    private var dc = 0.0
    private var sub = 0.0
    private var body = 0.0
    private var middle = 0.0
    private var treble = 0.0
    private var floor = .003
    private var gain = 1.0
    private var deEss = 0.0

    fun process(pcm: File, current: () -> Boolean) {
        RandomAccessFile(pcm, "rw").use { file ->
            val length = file.length()
            require(length > 0 && length % 2 == 0L)
            // Batch disk traffic, but keep the 10 ms control rate and cancellation granularity.
            val frameBytes = rate / 100 * 2
            val block = ByteArray(16 * frameBytes)
            val samples = DoubleArray(frameBytes / 2)
            val highs = DoubleArray(samples.size)
            var offset = 0L
            while (offset < length) {
                check(current() && !Thread.currentThread().isInterrupted)
                val count = min(block.size.toLong(), length - offset).toInt()
                file.readFully(block, 0, count)
                var position = 0
                while (position < count) {
                    if (position > 0) check(current() && !Thread.currentThread().isInterrupted)
                    val bytes = min(frameBytes, count - position)
                    render(block, position, bytes / 2, samples, highs)
                    position += bytes
                }
                file.seek(offset)
                file.write(block, 0, count)
                offset += count
            }
        }
    }

    private fun render(bytes: ByteArray, start: Int, n: Int, signal: DoubleArray, highs: DoubleArray) {
        var energy = 0.0
        var hiss = 0.0
        for (i in 0 until n) {
            val x = ((bytes[start + i * 2].toInt() and 255) or (bytes[start + i * 2 + 1].toInt() shl 8)) / 32768.0
            // Two DC/rumble poles, then broad bass and presence bands. Keep state across blocks.
            dc += rumble * (x - dc)
            sub += rumble * (x - dc - sub)
            val clean = x - dc - sub
            body += low * (clean - body)
            middle += mid * (clean - middle)
            treble += high * (clean - treble)
            val top = clean - treble
            val shaped = clean + bassGain * body + clarity * (.65 * (treble - middle) - .18 * (middle - body))
            signal[i] = shaped
            highs[i] = top
            energy += shaped * shaped
            hiss += top * top
        }
        val rms = sqrt(energy / n)
        // Track quiet passages only. Soft expansion, not a hard gate that cuts off syllables.
        if (rms < .018) floor += (rms - floor) * (if (rms < floor) .07 else .012)
        val threshold = (.002 + floor * 1.9) * noise
        val quiet = ((threshold * 2 - rms) / (threshold + 1e-8)).coerceIn(0.0, 1.0)
        val expansion = 1.0 - .85 * noise * quiet
        // Bounded slow RMS levelling. Never lift silence, limit make-up gain to ~4 dB.
        val level = if (rms > .025) (.14 / rms).pow(.58 * dynamics).coerceIn(.45, 1.58) else 1.0
        val target = expansion * level
        val step = (target - gain) * (if (target < gain || gain < .98 && rms > .025) .65 else .08) / n
        val sibilance = ((sqrt(hiss / (energy + 1e-10)) - .4) * 2.8).coerceIn(0.0, 1.0)
        val essTarget = sibilance * (.18 + .30 * clarity + .16 * noise)
        val essStep = (essTarget - deEss) * (if (essTarget > deEss) .85 else .18) / n
        for (i in 0 until n) {
            gain += step
            deEss += essStep
            val x = (signal[i] + highs[i] * (airGain - deEss)) * gain
            // Smooth knee with ~1 dB headroom before SILK. Saturate even in manual bypass, never wrap.
            val excess = abs(x) - .72
            val y = if (tone.limiter() && excess > 0) sign(x) * (.72 + .17 * excess / (.17 + excess)) else x
            val value = (y * 32768).roundToInt().coerceIn(-32768, 32767)
            bytes[start + 2 * i] = value.toByte()
            bytes[start + 2 * i + 1] = (value shr 8).toByte()
        }
    }
}
