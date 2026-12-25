import java.io.File;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.util.Random;
import me.yun.silk.AacCodec;
import me.yun.silk.SilkCodec;

/** Standalone ART check in an empty scratch directory. No host, media library or network. */
public final class PanelSilkNative {
    private static final String IN = "signal.pcm", OUT = "out.silk", DECODED = "out.pcm";
    private static final int LIMIT = 10 << 20;
    private static void check(boolean ok) { if (!ok) throw new AssertionError(); }
    private static void signal(int hz, int count, boolean silent) throws Exception {
        ByteBuffer b = ByteBuffer.allocate(count * 2).order(ByteOrder.LITTLE_ENDIAN);
        Random r = new Random(71);
        for (int i = 0; !silent && i < count; ++i) {
            double t = i / (double) hz, s = Math.sin(1382*t) + .7*Math.sin(2073*t) + .4*Math.sin(4134*t)
                + .3*Math.sin(2*Math.PI*(900*t + 200*t*t)) + .18*Math.sin(43811*t)
                + (.09 + .3*Math.exp(-12*(t % .25))) * r.nextGaussian();
            b.putShort((short)(7000*s));
        }
        Files.write(new File(IN).toPath(), b.array());
    }
    private static int verify(SilkCodec c, int ms, String mode) throws Exception {
        byte[] data = Files.readAllBytes(new File(OUT).toPath());
        check(data[0] == 2 && new String(data, 1, 9, "US-ASCII").equals("#!SILK_V3"));
        int size = 0, count = 0, p = 10;
        while (p < data.length) {
            int n = (data[p++] & 255) | (data[p++] & 255) << 8;
            if (n == 65535) break;
            check(n > 0 && n <= 1024);
            p += n; size += n; count++;
        }
        check(p == data.length && count * 20 == ms && c.getDuration(OUT) == ms);
        check(c.silkToPcm(OUT, DECODED, 24000) == 0 && new File(DECODED).length() == ms * 48L);
        System.out.println(mode + " ms=" + ms + " bytes=" + p + " payload_bps=" + size*8000L/ms);
        return p;
    }
    private static short[] firstTwelve(String path) throws Exception {
        byte[] data = new byte[12 * 48000];
        try (java.io.DataInputStream stream = new java.io.DataInputStream(new java.io.FileInputStream(path))) {
            stream.readFully(data);
        }
        short[] samples = new short[data.length / 2];
        ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(samples);
        return samples;
    }

    // Diagnostic for the 24 kHz synthetic mixture only, not a listening score.
    // Locate the codec delay on second 0; compare seconds [1,11) with no gain fitting.
    private static void distortion(String side) throws Exception {
        short[] reference = firstTwelve(IN), decoded = firstTwelve(DECODED);
        int delay = 0;
        double best = Double.POSITIVE_INFINITY;
        for (int d = 0; d <= 1200; ++d) {
            double sum = 0;
            for (int i = 0; i < 24000; i += 8) {
                double delta = reference[i] - decoded[i + d];
                sum += delta * delta;
            }
            if (sum < best) { best = sum; delay = d; }
        }
        double energy = 0, error = 0;
        for (int i = 24000; i < 11 * 24000; ++i) {
            double value = reference[i], delta = value - decoded[i + delay];
            energy += value * value;
            error += delta * delta;
        }
        System.out.println(side + " delay_samples=" + delay + " aligned_snr_db=" + 10 * Math.log10(energy / error));
    }

    public static void main(String[] args) throws Exception {
        SilkCodec c = SilkCodec.open();
        signal(44100, 44100*12, false);
        check(c.pcmToSilk(IN, OUT, 24000, 44100, 1) == 0);
        int low = verify(c, 12000, "legacy");
        check(c.pcmToPanelSilk(IN, OUT, 44100, LIMIT, () -> true) == 0);
        int high = verify(c, 12000, "panel");
        check(high > low);
        check(c.silkToMp3(OUT, "out.mp3", 24000) == 0 && new File("out.mp3").length() > 0);
        check(c.pcmToPanelSilk(IN, OUT, 44100, high, () -> true) == 0);
        check(c.pcmToPanelSilk(IN, OUT, 44100, high - 1, () -> true) != 0 && new File(OUT).length() < high);
        int[] polls = {0};
        check(c.pcmToPanelSilk(IN, OUT, 44100, LIMIT, () -> ++polls[0] < 2) != 0 && polls[0] == 2);
        for (int hz : new int[]{8000,11025,12000,16000,22050,24000,32000,44100,48000,64000,88200,96000,176400,192000}) {
            signal(hz, hz + 1, false);
            check(c.pcmToPanelSilk(IN, OUT, hz, LIMIT, () -> true) == 0);
            verify(c, 1020, "tail-" + hz);
        }
        signal(24000, 48000, true);
        check(c.pcmToPanelSilk(IN, OUT, 24000, LIMIT, () -> true) == 0);
        verify(c, 2000, "silence");
        System.out.println("PASS real JNI, legacy playback, bounds, cancellation, partial frames");
        // Reuse generated MP3, not a local music file. Include the actual Android track reader.
        try (AacCodec.OwnedMonoDecoder reader = new AacCodec.OwnedMonoDecoder()) {
            File track = new File("out.mp3"), pcm = new File("track.pcm");
            AacCodec.PcmDecodeResult result = reader.decode(track.getAbsolutePath(), pcm.getAbsolutePath(),
                    64L << 20, () -> true);
            check(result.getCode() == 0 && result.getSampleRate() == 24000);
            long bps = reader.getAudioBytes() * 8L * 48000 / pcm.length();
            check(reader.getAudioBytes() <= track.length() && bps > 63000 && bps < 65000);
            System.out.println("MP3 track bytes=" + reader.getAudioBytes() + " decoded_bps=" + bps);
        }
        signal(24000, 24000 * 12, false);
        byte[] part = Files.readAllBytes(new File(IN).toPath());
        try (java.io.FileOutputStream out = new java.io.FileOutputStream(IN)) {
            for (int i = 0; i < 15; i++) out.write(part);
            out.write(part, 0, 4800 * 48);
        }
        check(c.pcmToSilk(IN, OUT, 24000, 24000, 1) == 0);
        int baseline = verify(c, 184800, "legacy-long");
        distortion("legacy");
        check(c.pcmToPanelSilk(IN, OUT, 24000, LIMIT, () -> true) == 0);
        check(verify(c, 184800, "panel-long") > baseline);
        distortion("panel");
        System.out.println("PASS long round trip");
    }
}
