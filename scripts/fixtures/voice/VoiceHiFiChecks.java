package com.nice.mm.runtime;

import com.nice.mm.core.feature.VoiceHiFi;
import com.nice.mm.runtime.host.voice.VoiceHiFiDsp;
import com.nice.mm.runtime.host.voice.VoicePanelSilk;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import me.yun.silk.SilkCodec;

/** Synthetic samples only. Exercises actual worker code, not a real SILK encoder. */
public final class VoiceHiFiChecks {
    private static void check(boolean ok, String label) { if (!ok) throw new AssertionError(label); }
    static byte[] processed(Path work, byte[] input, int hz, String recipe) throws Exception {
        var pcm = Files.write(work.resolve("signal.pcm"), input);
        new VoiceHiFiDsp(hz, VoiceHiFi.parse(recipe)).process(pcm.toFile(), () -> true);
        byte[] out = Files.readAllBytes(pcm);
        check(out.length == input.length, "short final block");
        return out;
    }
    private static double rms(byte[] pcm) {
        var samples = ByteBuffer.wrap(pcm).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer();
        double squares = 0;
        int offset = samples.limit()/2;
        for (int i = offset; i < samples.limit(); i++) {
            double x = samples.get(i);
            squares += x*x;
        }
        return Math.sqrt(squares / (samples.limit() - offset));
    }
    private static double level(Path root, int frequency, int volume, String preset) throws Exception {
        var pcm = ByteBuffer.allocate(48000).order(ByteOrder.LITTLE_ENDIAN);
        for (int i = 0; i < 24000; i++) pcm.putShort((short)(volume * Math.sin(2*Math.PI*i*frequency/24000)));
        return rms(processed(root, pcm.array(), 24000, preset)) / rms(pcm.array());
    }
    public static void main(String[] args) throws Exception {
        var root = Path.of(System.getProperty("nice.install.files"));
        for (int hz : new int[]{8000, 16000, 22050, 24000, 44100, 48000, 96000, 192000}) {
            var zero = new byte[hz*2+14];
            check(Arrays.equals(zero, processed(root, zero, hz, "0")), "silence");
            var loud = ByteBuffer.allocate(zero.length).order(ByteOrder.LITTLE_ENDIAN);
            while (loud.hasRemaining()) loud.putShort((short)((loud.position() & 2) == 0 ? 32767 : -32768));
            var limited = ByteBuffer.wrap(processed(root, loud.array(), hz, "5,0,100,100,100,0,1")).order(ByteOrder.LITTLE_ENDIAN);
            while (limited.hasRemaining()) check(Math.abs((int)limited.getShort()) <= 29164, "peak limiter");
        }
        var noise = new byte[48000];
        var rng = new java.util.Random(123);
        for (int i = 0; i < noise.length; i += 2) {
            noise[i] = (byte)(rng.nextInt(201)-100); noise[i+1] = (byte)(noise[i] < 0 ? -1 : 0);
        }
        double quiet = rms(processed(root, noise, 24000, "4")) / rms(noise);
        double rumble = level(root, 18, 8000, "4");
        String flat = "5,0,0,0,0,0,1";
        check(quiet < .35 && rumble < .18, "soft noise reduction and high pass");
        check(level(root, 110, 6000, "3") > level(root, 110, 6000, "2"), "warm bass");
        check(level(root, 2800, 8000, "1") > level(root, 2800, 8000, flat), "speech presence");
        check(level(root, 8000, 6000, "5,0,0,0,100,0,1") > level(root, 8000, 6000, flat), "air");
        check(level(root, 1000, 27000, "5,0,0,0,0,100,1") < level(root, 1000, 27000, flat), "dynamic levelling");
        var pcm = Files.write(root.resolve("signal.pcm"), noise);
        int[] calls = {0};
        try {
            new VoiceHiFiDsp(24000, VoiceHiFi.preset(2)).process(pcm.toFile(), () -> ++calls[0] < 4);
            throw new AssertionError("ignored cancellation");
        } catch (IllegalStateException expected) { check(calls[0] == 4, "cancelled at block boundary"); }
        Files.write(pcm, new byte[3]);
        try {
            new VoiceHiFiDsp(24000, VoiceHiFi.preset(2)).process(pcm.toFile(), () -> true);
            throw new AssertionError("odd PCM");
        } catch (IllegalArgumentException expected) { /* Not a full sample. */ }
        SilkCodec.observe = true;
        for (int packets : new int[]{8198, 16396}) {
            var file = Files.write(root.resolve("long.silk"), VoicePlaybackChecks.framedSilk(2, packets));
            SilkCodec.reads = 0;
            VoicePanelSilk.INSTANCE.decode(SilkCodec.open(), file.toFile(), pcm.toFile(), 74L<<20, () -> true);
            check(Files.size(pcm) == packets*960L && (packets == 8198 ? SilkCodec.reads == 1 : SilkCodec.reads > 1),
                    "bounded decode and no repeated pre-roll");
        }
        System.out.printf(java.util.Locale.ROOT, "PASS DSP ratios quiet=%.3f rumble=%.3f; 8 rates, limiter, controls, cancellation, 8198/16396 packet doubles%n", quiet, rumble);
    }
}
