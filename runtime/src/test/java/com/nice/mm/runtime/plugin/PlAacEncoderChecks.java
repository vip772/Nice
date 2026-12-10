package com.nice.mm.runtime.plugin;

import android.app.Application;
import android.media.MediaCodec;
import android.os.SystemClock;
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
import java.util.function.Supplier;
import static com.nice.mm.runtime.plugin.HostScriptChecks.check;

/** Tests the real façade, queue, ADTS writer and output transaction; the Android codec is a double. */
public final class PlAacEncoderChecks {
    private static final long MIB = 1L << 20;
    private static final AtomicInteger late = new AtomicInteger();
    public static void returned(int ignored) { late.incrementAndGet(); }

    static void verify(FeatureContext feature, Path parent, List<Throwable> errors) throws Exception {
        Path tree = Files.createDirectory(parent.resolve("pl-aac-encode"));
        Path root = Files.createDirectories(tree.resolve("files/nice-plugins/encoder"));
        Files.write(root.resolve("in.pcm"), new byte[6000]);
        Files.write(root.resolve("bad.pcm"), new byte[1]);
        Path target = Files.writeString(root.resolve("out.aac"), "previous");
        Path external = Files.writeString(tree.resolve("outside.aac"), "outside");
        Path config = Files.writeString(root.resolve("config.properties"), "key=kept\n");
        var app = new Application() { @Override public File getFilesDir() { return tree.resolve("files").toFile(); } };
        var owner = new PluginOwner(feature, app, "encoder", tree, (id, state) -> {});
        var created = new ArrayList<MediaCodec>();
        var next = new AtomicReference<Supplier<MediaCodec>>(MediaCodec::new);
        var original = MediaCodec.factory;
        MediaCodec.factory = () -> { MediaCodec codec = next.get().get(); created.add(codec); return codec; };
        long clock = SystemClock.testNow;
        var entered = new CountDownLatch(1);
        var exit = new CountDownLatch(1);
        try {
            owner.start("""
                    nice.usePlCompatibility();
                    import com.nice.mm.runtime.plugin.PlAacEncoderChecks;
                    int global(value) { return encodePcmToAac("in.pcm", value, 0, 0); }
                    int alias(value) { return pcmToAac("in.pcm", value, 48000, 2); }
                    int facade(value) { return audioBridge.encodePcmToAac(nice.files().path("in.pcm"), value, 0, 0); }
                    int missing(value) { return audio.pcmToAac("missing.pcm", value, 0, 0); }
                    int invalid(value) { return pcmToAac("bad.pcm", value, 0, 0); }
                    int rate(value) { return pcmToAac("in.pcm", value, 12345, 1); }
                    void ui(value) {
                        try { global(value); throw new AssertionError("encode ran on UI"); }
                        catch (IllegalStateException expected) {}
                    }
                    void pending(value) { PlAacEncoderChecks.returned(global(value)); }
                    """);
            HostScriptChecks.awaitRunning(owner, errors);
            owner.synchronous("ui", "out.aac");
            check(created.isEmpty());
            check(call(owner, "global", "out.aac") == 0);
            byte[] mono = Files.readAllBytes(target);
            assertAdts(mono, 0x50, 0x40);
            MediaCodec first = created.get(0);
            check(first.released && first.outputs == 4 && first.sizes.equals(List.of(4096, 1904, 0)));
            check(first.times.equals(List.of(0L, 2048_000000L / 44100, 3000_000000L / 44100)));
            check(call(owner, "alias", "stereo.aac") == 0);
            assertAdts(Files.readAllBytes(root.resolve("stereo.aac")), 0x4c, 0x80);
            check(created.get(1).times.equals(List.of(0L, 1024_000000L / 48000, 1500_000000L / 48000)));
            check(call(owner, "facade", "out.aac") == 0);
            check(call(owner, "global", "") == -11 && call(owner, "alias", "") == -901);
            check(call(owner, "missing", "out.aac") == -901 && call(owner, "invalid", "out.aac") == -902);
            check(call(owner, "rate", "out.aac") == -902);
            for (String path : List.of("../outside.aac", "config.properties", "in.pcm", "bad/now.aac"))
                check(call(owner, "global", path) == -902);
            check(created.size() == 3 && Files.readString(external).equals("outside") && Files.readString(config).equals("key=kept\n"));
            noTemp(root);

            Path link = Files.createSymbolicLink(root.resolve("link.aac"), external);
            check(call(owner, "global", "link.aac") == -902 && Files.readString(external).equals("outside"));
            check(created.size() == 3);
            Files.delete(link);

            var occupied = new ArrayList<AutoCloseable>();
            var closed = new AtomicInteger();
            for (int i = 0; i < 64; i++) occupied.add(owner.own(closed::incrementAndGet));
            check(call(owner, "global", "out.aac") == -902 && created.size() == 3);
            check(owner.runtimeStatus().get("resources").equals(64));
            for (var slot : occupied) owner.release(slot);
            check(closed.get() == 64 && owner.runtimeStatus().get("resources").equals(0));
            noTemp(root);
            long used;
            try (var files = Files.list(root)) { used = files.mapToLong(PlAacEncoderChecks::size).sum(); }
            Path reserve1 = sparse(root.resolve("reserve1"), 32 * MIB);
            Path reserve2 = sparse(root.resolve("reserve2"), 32 * MIB - used - 19);
            check(call(owner, "global", "out.aac") == -902 && Arrays.equals(mono, Files.readAllBytes(target)));
            noTemp(root);
            try (var filler = FileChannel.open(reserve2, StandardOpenOption.WRITE)) { filler.truncate(filler.size() - 1); }
            check(call(owner, "global", "out.aac") == 0 && Arrays.equals(mono, Files.readAllBytes(target)));
            Files.delete(reserve1); Files.delete(reserve2);

            for (int failure = 0; failure < 4; failure++) {
                var failing = new MediaCodec();
                failing.badConfigure = failure == 0; failing.badFormat = failure == 1;
                failing.partial = failure == 2; failing.stall = failure == 3;
                next.set(() -> failing);
                check(call(owner, "global", "out.aac") == -902 && failing.released);
                check(Arrays.equals(mono, Files.readAllBytes(target)));
                check(owner.runtimeStatus().get("resources").equals(0));
                noTemp(root);
            }
            SystemClock.testNow = clock;
            var debt = new MediaCodec(); debt.releaseFailures = 2;
            next.set(() -> debt);
            int before = created.size();
            check(call(owner, "global", "out.aac") == -902 && owner.runtimeStatus().get("resources").equals(1));
            next.set(MediaCodec::new);
            check(call(owner, "global", "out.aac") == -902 && created.size() == before + 1 && debt.releases == 2);
            check(call(owner, "global", "out.aac") == 0 && debt.released && debt.releases == 3);
            check(owner.runtimeStatus().get("resources").equals(0));
            for (int i = 0; i < 20; i++) {
                check(call(owner, "global", "out.aac") == 0 && owner.runtimeStatus().get("resources").equals(0));
            }
            for (MediaCodec codec : created) check(codec.released);

            var blocked = new MediaCodec();
            blocked.inDequeue = () -> {
                entered.countDown();
                boolean interrupted = false;
                try {
                    for (;;) try { check(exit.await(6, TimeUnit.SECONDS)); break; }
                    catch (InterruptedException waitForActualExit) { interrupted = true; }
                } finally { if (interrupted) Thread.currentThread().interrupt(); }
            };
            next.set(() -> blocked);
            owner.event("pending", "out.aac");
            check(entered.await(5, TimeUnit.SECONDS));
            owner.close();
            check(!owner.cleanupComplete() && !blocked.released);
            exit.countDown();
            HostScriptChecks.awaitOwnerExit(owner);
            check(blocked.released && late.get() == 0 && Arrays.equals(mono, Files.readAllBytes(target)));
            noTemp(root);
        } finally {
            exit.countDown();
            owner.close(); HostScriptChecks.awaitOwnerExit(owner);
            MediaCodec.factory = original;
            SystemClock.testNow = clock;
            try (var files = Files.walk(tree)) {
                for (Path path : files.sorted(Comparator.reverseOrder()).toList()) Files.delete(path);
            }
        }
        System.out.println("PASS PL PCM-to-AAC: two script signatures and facade, ADTS and timestamps, private output peaks, timeout, release retry, actual-exit cancellation (MediaCodec double)");
    }

    private static int call(PluginOwner owner, String fn, String output) throws Exception {
        AtomicReference<Object> result = new AtomicReference<>();
        owner.execute(() -> result.set(owner.invoke(fn, output, true, 2000))).get(8, TimeUnit.SECONDS);
        check(owner.active() && result.get() instanceof Integer);
        return (Integer) result.get();
    }

    private static void assertAdts(byte[] bytes, int sample, int channel) {
        byte[] frame = {(byte) 0xff,(byte) 0xf1,(byte) sample,(byte) channel,1,0x5f,(byte) 0xfc,7,8,9};
        check(bytes.length == frame.length * 2);
        for (int i = 0; i < bytes.length; i++) check(bytes[i] == frame[i % frame.length]);
    }
    private static void noTemp(Path root) throws Exception {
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
}
