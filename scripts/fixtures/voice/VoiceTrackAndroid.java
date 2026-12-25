import android.media.MediaExtractor;
import android.os.Looper;
import com.nice.mm.runtime.host.voice.VoicePlaybackAudio;
import java.io.File;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Random;
import java.util.concurrent.atomic.AtomicReference;
import kotlin.Unit;
import me.yun.silk.SilkCodec;

/** Standalone ART regression on generated files only. No chat, host, UI or audio output. */
public final class VoiceTrackAndroid {
    private static final int FRAMES = 189;
    private static void check(boolean ok) { if (!ok) throw new AssertionError(); }

    private static void prepare(File src, File dir, String format, int bps) throws Exception {
        var job = new VoicePlaybackAudio(dir, SilkCodec::open);
        var info = new AtomicReference<VoicePlaybackAudio.Facts>();
        var timing = new AtomicReference<VoicePlaybackAudio.Facts>();
        check(!dir.exists());
        try (var fd = job.prepare(src, () -> true, null, "voice_preview", null,
                f -> { timing.set(f); return Unit.INSTANCE; }, f -> { info.set(f); return Unit.INSTANCE; })) {
            check(format.equals(info.get().getFormat()) && info.get().getDuration() > 0 && info.get().getSampleRate() > 0);
            if (bps > 0) {
                check(timing.get().getDuration() == FRAMES * 20 && timing.get().getSilkBps() == bps);
                check(job.verifyMp3(new File(dir, "audio.mp3")));
            } else check(timing.get() == null);
            job.cleanup(); // The receiver must still be able to read the whole descriptor.
            check(fd.getStatSize() > 0);
            var media = new MediaExtractor();
            try {
                media.setDataSource(fd.getFileDescriptor());
                media.selectTrack(0);
                var data = ByteBuffer.allocate(65536);
                long last = -1;
                // AAC priming may have a negative timestamp; only track index indicates EOS.
                while (media.getSampleTrackIndex() >= 0) {
                    data.clear();
                    check(media.readSampleData(data, 0) > 0);
                    last = media.getSampleTime();
                    if (!media.advance()) break;
                }
                check(media.getSampleTrackIndex() < 0);
                check(last >= (bps > 0 ? (FRAMES - 1) * 20000L : 0));
            } finally { media.release(); }
        } finally { job.cleanup(); }
        check(job.clean() && !dir.exists());
    }

    private static void run(File root) throws Exception {
        var work = Files.createTempDirectory(root.toPath(), "tracks-");
        var dir = work.resolve("job").toFile();
        var pcm = work.resolve("signal.pcm");
        var raw = work.resolve("signal.silk");
        var file = work.resolve("signal.amr");
        try {
            var noise = new byte[FRAMES * 960];
            new Random(189).nextBytes(noise);
            Files.write(pcm, noise);
            check(SilkCodec.open().pcmToPanelSilk(pcm.toString(), raw.toString(), 24000, 10 << 20, () -> true) == 0);
            var data = Files.readAllBytes(raw);
            int end = data.length - 2;
            check(data[0] == 2 && data[end] == -1 && data[end + 1] == -1);
            int bps = (int)((end - 10 - FRAMES * 2) * 8000L / (FRAMES * 20));
            // EOF and each known end word, both with and without padding.
            byte[][] tails = { {}, {0, 0}, {0, -128}, {-1, -1}, new byte[20104],
                    Arrays.copyOf(new byte[]{0, -128}, 20104), Arrays.copyOf(new byte[]{-1, -1}, 1027) };
            for (int marker : new int[]{0, 2, 3}) {
                data[0] = (byte)marker;
                byte[] audio = Arrays.copyOfRange(data, marker == 0 ? 1 : 0, end);
                for (byte[] tail : tails) {
                    byte[] source = ByteBuffer.allocate(audio.length + tail.length).put(audio).put(tail).array();
                    Files.write(file, source);
                    var modified = Files.getLastModifiedTime(file);
                    prepare(file.toFile(), dir, "SILK", bps);
                    check(Arrays.equals(source, Files.readAllBytes(file)) && modified.equals(Files.getLastModifiedTime(file)));
                }
            }
            System.out.println("PASS " + (3 * tails.length) + " SILK variants, 3780 ms, payload bitrate, MP3 through last sample, source intact");
            for (String[] test : new String[][]{{"aac","AAC"}, {"m4a","AAC"}, {"amr","AMR-NB"}, {"awb","AMR-WB"},
                    {"mp3","MP3"}, {"wav","WAV"}, {"flac","FLAC"}, {"ogg","VORBIS"}, {"opus","OPUS"}}) {
                prepare(new File(root, "a." + test[0]), dir, test[1], 0);
            }
            System.out.println("PASS 9 Android audio tracks, detected type, sample rate, duration and FD read through EOS");
        } finally {
            Files.deleteIfExists(file); Files.deleteIfExists(raw); Files.deleteIfExists(pcm); Files.delete(work);
        }
    }

    public static void main(String[] args) throws Exception {
        if (Looper.getMainLooper() == null) Looper.prepareMainLooper();
        var failure = new AtomicReference<Throwable>();
        Thread worker = new Thread(() -> {
            try { run(new File(args[0])); } catch (Throwable e) { failure.set(e); }
        });
        worker.start(); worker.join();
        if (failure.get() != null) throw new AssertionError(failure.get());
    }
}
