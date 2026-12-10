package com.nice.mm.runtime.plugin;

import android.app.Application;
import android.media.MediaCodec;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.feature.ScriptPluginSettings;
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
import static com.nice.mm.runtime.plugin.HostScriptChecks.check;

/** Real interpreter, owner and output transaction; platform codecs and muxer are explicit doubles. */
public final class PlM4aEncoderChecks {
    private static final long MIB = 1L << 20;
    private static final AtomicInteger LATE = new AtomicInteger();
    public static void returned(int code) { LATE.incrementAndGet(); }
    private static final String SCRIPT = """
            nice.usePlCompatibility();
            import com.nice.mm.runtime.plugin.PlM4aEncoderChecks;
            int m4a(value) { return encodePcmToM4a("in.pcm", value, 0, 0); }
            int alternate(value) { return pcmToM4a("in.pcm", value, 48000, 2); }
            int facade(value) { return audioBridge.pcmToM4a(nice.files().path("in.pcm"), value, 0, 0); }
            int missing(value) { return audio.encodePcmToM4a("missing.pcm", value, 0, 0); }
            int invalid(value) { return pcmToM4a("odd.pcm", value, 44100, 1); }
            int aac(value) { return pcmToAac("in.pcm", value, 0, 0); }
            void ui(value) {
                try { m4a(value); throw new AssertionError("Encoded on main"); }
                catch (IllegalStateException expected) {}
            }
            void pending(value) { PlM4aEncoderChecks.returned(m4a(value)); }
            """;

    static void verify(FeatureContext feature, Path parent, List<Throwable> errors) throws Exception {
        Path tree = Files.createDirectory(parent.resolve("pl-pcm-m4a"));
        Path root = createInput(tree, "pcm-m4a");
        Path target = Files.writeString(root.resolve("out.m4a"), "previous");
        Path external = Files.writeString(tree.resolve("outside.m4a"), "outside");
        Path config = Files.writeString(root.resolve("config.properties"), "key=kept\n");
        Files.write(root.resolve("odd.pcm"), new byte[1]);
        var app = new Application() { @Override public File getFilesDir() { return tree.resolve("files").toFile(); } };
        var owner = new PluginOwner(feature, app, "pcm-m4a", tree, (id, state) -> {});
        var muxers = new ArrayList<MediaMuxer>();
        var options = new AtomicReference<Consumer<MediaMuxer>>(muxer -> {});
        var originalMuxer = MediaMuxer.setup;
        var originalCodec = MediaCodec.factory;
        MediaMuxer.setup = muxer -> { options.get().accept(muxer); muxers.add(muxer); };
        try {
            owner.start(SCRIPT);
            HostScriptChecks.awaitRunning(owner, errors);
            owner.synchronous("ui", "out.m4a");
            check(muxers.isEmpty());
            check(call(owner, "m4a", "out.m4a") == 0);
            byte[] mono = Files.readAllBytes(target);
            check(Arrays.equals(mono, new byte[]{'m','u','x',':',7,8,9,7,8,9,'e','n','d'}));
            MediaMuxer first = last(muxers);
            check(first.released && !Files.exists(first.path) && first.format.getInteger(MediaFormat.KEY_SAMPLE_RATE) == 44100
                    && first.format.getInteger(MediaFormat.KEY_CHANNEL_COUNT) == 1);
            check(first.times.equals(List.of(0L, 2048_000000L / 44100)));
            MediaCodec.factory = () -> { var codec = new MediaCodec(); codec.dataAtEos = true; return codec; };
            check(call(owner, "alternate", "stereo.m4a") == 0);
            MediaMuxer stereo = last(muxers);
            check(stereo.format.getInteger(MediaFormat.KEY_SAMPLE_RATE) == 48000
                    && stereo.format.getInteger(MediaFormat.KEY_CHANNEL_COUNT) == 2);
            check(stereo.times.equals(List.of(0L, 1024_000000L / 48000, 1500_000000L / 48000)) && stereo.released);
            MediaCodec.factory = originalCodec;
            check(call(owner, "facade", "out.m4a") == 0);
            check(call(owner, "m4a", "") == -911 && call(owner, "alternate", "  ") == -911);
            check(call(owner, "missing", "out.m4a") == -911 && call(owner, "invalid", "out.m4a") == -912);
            Path link = Files.createSymbolicLink(root.resolve("link.m4a"), external);
            for (String path : List.of("../outside.m4a", "config.properties", "in.pcm", "missing/out", "link.m4a"))
                check(call(owner, "m4a", path) == -912);
            Files.delete(link);
            check(muxers.size() == 3 && Files.readString(external).equals("outside") && Files.readString(config).equals("key=kept\n"));
            noStage(root);

            long used;
            try (var files = Files.list(root)) { used = files.mapToLong(PlM4aEncoderChecks::size).sum(); }
            long admissible = 128 * 1024 + 2 * 64 + 6;
            Path filler1 = sparse(root.resolve("filler1"), 32 * MIB);
            Path filler2 = sparse(root.resolve("filler2"), 32 * MIB - used - admissible + 1);
            check(call(owner, "m4a", "out.m4a") == -912 && last(muxers).writes == 1 && last(muxers).released);
            noStage(root);
            try (var filler = FileChannel.open(filler2, StandardOpenOption.WRITE)) { filler.truncate(filler.size() - 1); }
            check(call(owner, "m4a", "out.m4a") == 0 && Arrays.equals(mono, Files.readAllBytes(target)));
            options.set(muxer -> muxer.padding = (int) admissible);
            check(call(owner, "m4a", "out.m4a") == -912 && Arrays.equals(mono, Files.readAllBytes(target)));
            Files.delete(filler1); Files.delete(filler2);
            noStage(root);

            for (int count : new int[]{ScriptPluginSettings.PCM_M4A_MAX_SAMPLES, ScriptPluginSettings.PCM_M4A_MAX_SAMPLES + 1}) {
                options.set(muxer -> {});
                MediaCodec.factory = () -> { var codec = new MediaCodec(); codec.syntheticSampleCount = count; return codec; };
                int expected = count == ScriptPluginSettings.PCM_M4A_MAX_SAMPLES ? 0 : -912;
                check(call(owner, "m4a", "bound.m4a") == expected);
                check(last(muxers).writes == ScriptPluginSettings.PCM_M4A_MAX_SAMPLES && last(muxers).released);
                noStage(root);
            }
            MediaCodec.factory = originalCodec;
            for (Consumer<MediaMuxer> failure : List.<Consumer<MediaMuxer>>of(
                    muxer -> muxer.stopFailures = 1, muxer -> muxer.writeFails = true)) {
                options.set(failure);
                check(call(owner, "m4a", "out.m4a") == -912 && last(muxers).released);
                check(Arrays.equals(mono, Files.readAllBytes(target)) && owner.runtimeStatus().get("resources").equals(0));
                noStage(root);
            }
            options.set(muxer -> muxer.releaseFailures = 3);
            check(call(owner, "m4a", "out.m4a") == -912);
            MediaMuxer debt = last(muxers);
            check(debt.releaseCalls == 2 && Files.size(debt.path) > 0 && owner.runtimeStatus().get("resources").equals(1));
            options.set(muxer -> {});
            int opened = muxers.size();
            check(call(owner, "aac", "other.aac") == -902 && muxers.size() == opened && debt.releaseCalls == 3);
            check(Files.exists(debt.path) && Arrays.equals(mono, Files.readAllBytes(target)));
            check(call(owner, "m4a", "out.m4a") == 0 && debt.released && !Files.exists(debt.path));
            check(owner.runtimeStatus().get("resources").equals(0));
            noStage(root);

            // A release error immediately before a main-thread stop is retried by the final owner worker.
            options.set(muxer -> muxer.releaseFailures = 2);
            check(call(owner, "m4a", "out.m4a") == -912);
            MediaMuxer retiring = last(muxers);
            check(retiring.releaseCalls == 2 && Files.exists(retiring.path));
            owner.close(); HostScriptChecks.awaitOwnerExit(owner);
            check(retiring.releaseCalls == 3 && retiring.released && !Files.exists(retiring.path));
            options.set(muxer -> {});
            checkCancellation(app, feature, tree, errors, options, muxers);
            options.set(muxer -> {});
            checkCoexistence(app, feature, tree, errors);
            for (MediaMuxer muxer : muxers) check(muxer.released && !Files.exists(muxer.path));
        } finally {
            owner.close(); HostScriptChecks.awaitOwnerExit(owner);
            MediaMuxer.setup = originalMuxer; MediaCodec.factory = originalCodec;
            try (var files = Files.walk(tree)) {
                for (Path path : files.sorted(Comparator.reverseOrder()).toList()) Files.delete(path);
            }
        }
        System.out.println("PASS PL PCM-to-M4A: two globals and facade, MP4 track/sample/EOS sequencing, private peak quota, sample cap, deferred stage release, actual worker exit, 20 peer generations (MediaCodec/MediaMuxer doubles)");
    }

    private static void checkCancellation(Application app, FeatureContext feature, Path tree, List<Throwable> errors,
                                          AtomicReference<Consumer<MediaMuxer>> options, List<MediaMuxer> muxers) throws Exception {
        Path root = createInput(tree, "m4a-block");
        Path target = Files.writeString(root.resolve("out.m4a"), "previous");
        var worker = new PluginOwner(feature, app, "m4a-block", tree, (id, state) -> {});
        var entered = new CountDownLatch(1);
        var resume = new CountDownLatch(1);
        LATE.set(0);
        options.set(muxer -> muxer.inWrite = () -> {
            entered.countDown();
            boolean interrupted = false;
            try {
                while (true) try { check(resume.await(5, TimeUnit.SECONDS)); break; }
                catch (InterruptedException waitingForNativeExit) { interrupted = true; }
            } finally { if (interrupted) Thread.currentThread().interrupt(); }
        });
        try {
            worker.start(SCRIPT); HostScriptChecks.awaitRunning(worker, errors);
            worker.event("pending", "out.m4a");
            check(entered.await(5, TimeUnit.SECONDS));
            MediaMuxer blocked = last(muxers);
            worker.close();
            check(!worker.cleanupComplete() && blocked.releaseCalls == 0 && Files.exists(blocked.path));
            resume.countDown(); HostScriptChecks.awaitOwnerExit(worker);
            check(blocked.released && LATE.get() == 0 && Files.readString(target).equals("previous"));
            noStage(root);
        } finally { resume.countDown(); worker.close(); HostScriptChecks.awaitOwnerExit(worker); }
    }

    private static void checkCoexistence(Application app, FeatureContext feature, Path tree, List<Throwable> errors) throws Exception {
        createInput(tree, "m4a-cycle");
        var peer = new PluginOwner(feature, app, "plain-audio", tree, (id, state) -> {});
        try {
            peer.start("int ping(value) { nice.files().text(\"p\", value); return nice.files().text(\"p\").length(); }");
            HostScriptChecks.awaitRunning(peer, errors);
            for (int i = 0; i < 20; i++) {
                var generation = new PluginOwner(feature, app, "m4a-cycle", tree, (id, state) -> {});
                try {
                    generation.start(SCRIPT); HostScriptChecks.awaitRunning(generation, errors);
                    check(call(generation, "m4a", "cycle.m4a") == 0 && call(peer, "ping", "while") == 5);
                } finally { generation.close(); HostScriptChecks.awaitOwnerExit(generation); }
                check(call(peer, "ping", "after") == 5);
            }
        } finally { peer.close(); HostScriptChecks.awaitOwnerExit(peer); }
    }

    private static Path createInput(Path tree, String id) throws Exception {
        Path root = Files.createDirectories(tree.resolve("files/nice-plugins").resolve(id));
        Files.write(root.resolve("in.pcm"), new byte[6000]);
        return root;
    }
    private static MediaMuxer last(List<MediaMuxer> muxers) { return muxers.get(muxers.size() - 1); }
    private static void noStage(Path root) throws Exception {
        try (var files = Files.list(root)) { check(files.noneMatch(p -> p.getFileName().toString().startsWith(".nice-media-"))); }
    }
    private static long size(Path path) {
        try { return Files.size(path); } catch (Exception failure) { throw new AssertionError(failure); }
    }
    private static Path sparse(Path path, long size) throws Exception {
        try (var out = FileChannel.open(path, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)) {
            out.position(size - 1); out.write(ByteBuffer.wrap(new byte[]{1}));
        }
        return path;
    }
    private static int call(PluginOwner owner, String fn, String arg) throws Exception {
        AtomicReference<Object> result = new AtomicReference<>();
        owner.execute(() -> result.set(owner.invoke(fn, arg, true, 2000))).get(8, TimeUnit.SECONDS);
        check(owner.active() && result.get() instanceof Integer);
        return (Integer) result.get();
    }
}
