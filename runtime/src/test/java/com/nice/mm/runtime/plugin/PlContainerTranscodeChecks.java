package com.nice.mm.runtime.plugin;

import android.app.Application;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import com.nice.mm.core.feature.FeatureContext;
import java.io.File;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.Supplier;
import me.yun.silk.AacCodec;
import static com.nice.mm.runtime.plugin.HostScriptChecks.check;

/** Real codec adapter, BeanShell, owner and file transaction; Android media APIs are doubles. */
public final class PlContainerTranscodeChecks {
    private static final byte[] MONO = {0x18, (byte) 0xfc, 0x52, 3};
    private static final byte[] ADTS = {(byte) 0xff, (byte) 0xf1, 0x4c, 0x40, 1, 0x5f, (byte) 0xfc, 7, 8, 9};
    private static final String SCRIPT = """
            nice.usePlCompatibility();
            import com.nice.mm.runtime.plugin.PlContainerTranscodeChecks;
            int ma(out) { return mp4ToAac("in.mp4", out, 8000); }
            int mm(out) { return mp4ToM4a("in.mp4", out, 24000); }
            int aa(out) { return m4aToAac("in.m4a", out, 96000); }
            int am(out) { return m4aToM4a("in.m4a", out, 8000); }
            int facade(out) { return audioBridge.mp4ToAac(nice.files().path("in.mp4"), out, 0); }
            int missing(out) { return audio.m4aToM4a("missing", out, 0); }
            int raw(out) { return decodeM4aFile("in.m4a", out); }
            void onUi(out) { try { ma(out); throw new AssertionError("Unexpected UI decode"); } catch (IllegalStateException expected) {} }
            void inFlight(out) { PlContainerTranscodeChecks.returned(ma(out)); }
            """;
    private static final AtomicInteger LATE = new AtomicInteger();
    public static void returned(int result) { LATE.incrementAndGet(); }

    static void verify(FeatureContext feature, Path parent, List<Throwable> errors) throws Exception {
        Path tree = Files.createDirectory(parent.resolve("pl-transcode"));
        Path root = Files.createDirectories(tree.resolve("files/nice-plugins/transcode"));
        Path input = Files.write(root.resolve("in.mp4"), new byte[]{1, 2, 3});
        Files.write(root.resolve("in.m4a"), new byte[]{3, 2, 1});
        Path target = Files.writeString(root.resolve("out"), "OLD");
        Path outside = Files.writeString(tree.resolve("outside"), "KEEP");
        var app = new Application() { @Override public File getFilesDir() { return tree.resolve("files").toFile(); } };
        var extractors = new ArrayList<MediaExtractor>();
        var decoders = new ArrayList<MediaCodec>();
        var encoders = new ArrayList<MediaCodec>();
        var extractorOption = new AtomicReference<Consumer<MediaExtractor>>(extractor -> {});
        var decoderOption = new AtomicReference<Supplier<MediaCodec>>(MediaCodec::new);
        var originalExtractor = MediaExtractor.setup;
        var originalDecode = MediaCodec.decodeFactory;
        var originalEncode = MediaCodec.factory;
        MediaExtractor.setup = value -> { extractors.add(value); extractorOption.get().accept(value); };
        MediaCodec.decodeFactory = () -> { var codec = decoderOption.get().get(); decoders.add(codec); return codec; };
        MediaCodec.factory = () -> {
            check(last(extractors).released && last(decoders).released);
            var codec = new MediaCodec(); codec.capture = true; encoders.add(codec); return codec;
        };
        var owner = new PluginOwner(feature, app, "transcode", tree, (id, state) -> {});
        var entered = new CountDownLatch(1);
        var resume = new CountDownLatch(1);
        try {
            owner.start(SCRIPT); HostScriptChecks.awaitRunning(owner, errors);
            owner.synchronous("onUi", "out"); check(extractors.isEmpty());
            for (String fn : List.of("ma", "mm", "aa", "am", "facade")) {
                check(call(owner, fn, "out") == 0);
                var encoder = last(encoders); var extractor = last(extractors); var decoder = last(decoders);
                check(extractor.selected == 1 && extractor.inspected == 2 && extractor.released && decoder.released);
                check(decoder.times.get(0) == 700 && decoder.outputs == 3 && encoder.released);
                check(encoder.format.getInteger(MediaFormat.KEY_SAMPLE_RATE) == 48000
                        && encoder.format.getInteger(MediaFormat.KEY_CHANNEL_COUNT) == 1);
                check(encoder.captured.size() == 1 && Arrays.equals(encoder.captured.get(0), MONO));
                byte[] expected = fn.equals("mm") || fn.equals("am") ? new byte[]{'m','u','x',':',7,8,9,'e','n','d'} : ADTS;
                check(Arrays.equals(Files.readAllBytes(target), expected)); noStages(root);
            }
            for (String fn : List.of("ma", "aa")) check(call(owner, fn, " ") == -901);
            for (String fn : List.of("mm", "am")) check(call(owner, fn, " ") == -911);
            check(call(owner, "missing", "out") == -801);
            for (String name : List.of("../outside", "config.properties", "in.mp4")) check(call(owner, "ma", name) == -1051);
            check(Files.readString(outside).equals("KEEP") && Files.size(input) == 3 && extractors.size() == 5);
            extractorOption.set(value -> value.videoOnly = true);
            check(call(owner, "am", "out") == -2802 && last(extractors).released && encoders.size() == 5);
            extractorOption.set(value -> value.failOpen = true);
            check(call(owner, "ma", "out") == -2803 && last(extractors).released && encoders.size() == 5);
            extractorOption.set(value -> {});
            decoderOption.set(() -> { var codec = new MediaCodec(); codec.decodeFormat.setInteger(MediaFormat.KEY_PCM_ENCODING, 4); return codec; });
            check(call(owner, "ma", "out") == -2803 && last(decoders).released && encoders.size() == 5);
            decoderOption.set(MediaCodec::new);
            check(Arrays.equals(Files.readAllBytes(target), ADTS)); noStages(root);

            // Prove the existing four decode aliases load the real owned decoder, and the legacy
            // voice-transfer call still receives its original MonoPCM API and releases independently.
            check(call(owner, "raw", "plain.pcm") == 0 && Arrays.equals(Files.readAllBytes(root.resolve("plain.pcm")), MONO));
            var legacy = new AtomicReference<AacCodec.PcmDecodeResult>();
            Path legacyFile = root.resolve("legacy.pcm");
            owner.execute(() -> legacy.set(AacCodec.decodeVoiceToMonoPcm(input.toString(), legacyFile.toString(), 256)))
                    .get(6, TimeUnit.SECONDS);
            check(legacy.get().getCode() == 0 && legacy.get().getSampleRate() == 48000
                    && Arrays.equals(Files.readAllBytes(legacyFile), MONO) && last(extractors).released && last(decoders).released);

            checkQuota(owner, root, target, extractors);
            int completed = encoders.size();
            extractorOption.set(value -> value.releaseFailures = 3);
            check(call(owner, "ma", "out") == -2803 && encoders.size() == completed);
            var debt = last(extractors);
            check(debt.releases == 2 && last(decoders).released && stages(root) == 1 && owner.runtimeStatus().get("resources").equals(1));
            extractorOption.set(value -> {});
            check(call(owner, "ma", "out") == -1051 && debt.releases == 3 && last(extractors) == debt && stages(root) == 1);
            check(call(owner, "ma", "out") == 0 && debt.released && owner.runtimeStatus().get("resources").equals(0)); noStages(root);
            decoderOption.set(() -> { var codec = new MediaCodec(); codec.releaseFailures = 2; return codec; });
            check(call(owner, "raw", "plain.pcm") == -803 && last(extractors).released && stages(root) == 1);
            decoderOption.set(MediaCodec::new);
            check(call(owner, "ma", "out") == 0); noStages(root);

            checkPeers(feature, app, tree, owner, errors);
            completed = encoders.size();
            extractorOption.set(value -> value.inRead = () -> {
                entered.countDown(); boolean interrupted = false;
                try {
                    for (;;) try { check(resume.await(6, TimeUnit.SECONDS)); break; }
                    catch (InterruptedException waitingForActualExit) { interrupted = true; }
                } finally { if (interrupted) Thread.currentThread().interrupt(); }
            });
            LATE.set(0);
            owner.event("inFlight", "out"); check(entered.await(5, TimeUnit.SECONDS));
            owner.close(); check(!owner.cleanupComplete() && !last(extractors).released && !last(decoders).released && stages(root) == 1);
            resume.countDown(); HostScriptChecks.awaitOwnerExit(owner);
            check(last(extractors).released && last(decoders).released && LATE.get() == 0
                    && encoders.size() == completed && Arrays.equals(Files.readAllBytes(target), ADTS)); noStages(root);
            for (var value : extractors) check(value.released);
            for (var value : decoders) check(value.released);
            for (var value : encoders) check(value.released);
        } finally {
            resume.countDown(); owner.close(); HostScriptChecks.awaitOwnerExit(owner);
            MediaExtractor.setup = originalExtractor; MediaCodec.decodeFactory = originalDecode; MediaCodec.factory = originalEncode;
            try (var files = Files.walk(tree)) { for (Path file : files.sorted(Comparator.reverseOrder()).toList()) Files.delete(file); }
        }
        System.out.println("PASS PL container transcode: four globals + facade, real AacCodec/BeanShell, stereo downmix and decoder rate, no overlapping leases, disk/node peak boundaries, release-debt gating, 20 peers and actual-exit rollback (Android media doubles)");
    }

    private static void checkQuota(PluginOwner owner, Path root, Path target, List<MediaExtractor> extractors) throws Exception {
        long used = 0;
        try (var files = Files.list(root)) { for (var path : files.toList()) used += Files.size(path); }
        long mib = 1L << 20;
        Path one = sparse(root.resolve("filler-one"), 32 * mib), two = sparse(root.resolve("filler-two"), 32 * mib - used - 11);
        check(call(owner, "ma", "out") == -2803 && Arrays.equals(Files.readAllBytes(target), ADTS)); noStages(root);
        try (var file = FileChannel.open(two, StandardOpenOption.WRITE)) { file.truncate(file.size() - 2); }
        check(call(owner, "ma", "out") == -902 && Arrays.equals(Files.readAllBytes(target), ADTS)); noStages(root);
        try (var file = FileChannel.open(two, StandardOpenOption.WRITE)) { file.truncate(file.size() - 1); }
        check(call(owner, "ma", "out") == 0 && Arrays.equals(Files.readAllBytes(target), ADTS)); noStages(root);
        Files.delete(one); Files.delete(two);
        int nodes;
        try (var files = Files.list(root)) { nodes = 1 + (int) files.count(); }
        for (int i = nodes; i < 255; i++) Files.createFile(root.resolve("n-" + i));
        int opened = extractors.size();
        check(call(owner, "ma", "out") == -1051 && extractors.size() == opened);
        Files.delete(root.resolve("n-254"));
        check(call(owner, "ma", "out") == 0 && extractors.size() == opened + 1); noStages(root);
        for (int i = nodes; i < 254; i++) Files.delete(root.resolve("n-" + i));
    }

    private static void checkPeers(FeatureContext feature, Application app, Path tree, PluginOwner owner,
                                   List<Throwable> errors) throws Exception {
        for (int i = 0; i < 20; i++) {
            var peer = new PluginOwner(feature, app, "ordinary", tree, (id, state) -> {});
            try {
                peer.start("int ordinary(value) { return value.length(); }");
                HostScriptChecks.awaitRunning(peer, errors);
                check(call(peer, "ordinary", "peer") == 4 && call(owner, "ma", "out") == 0);
            } finally { peer.close(); HostScriptChecks.awaitOwnerExit(peer); }
            check(call(owner, "ma", "out") == 0);
        }
    }
    private static Path sparse(Path path, long length) throws Exception {
        try (var file = FileChannel.open(path, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)) {
            file.position(length - 1); file.write(ByteBuffer.wrap(new byte[]{1}));
        }
        return path;
    }
    private static long stages(Path root) throws Exception {
        try (var files = Files.list(root)) { return files.filter(p -> p.getFileName().toString().startsWith(".nice-media-")).count(); }
    }
    private static void noStages(Path root) throws Exception { check(stages(root) == 0); }
    private static <T> T last(List<T> values) { return values.get(values.size() - 1); }
    private static int call(PluginOwner owner, String fn, String out) throws Exception {
        var result = new AtomicReference<Object>();
        owner.execute(() -> result.set(owner.invoke(fn, out, true, 2000))).get(8, TimeUnit.SECONDS);
        check(owner.active() && result.get() instanceof Integer);
        return (Integer) result.get();
    }
}
