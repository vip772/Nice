package com.nice.mm.runtime.plugin;

import android.app.Application;
import com.nice.mm.core.feature.FeatureContext;
import java.io.File;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Comparator;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import me.yun.silk.AacCodec;
import me.yun.silk.SilkCodec;

import static com.nice.mm.runtime.plugin.HostScriptChecks.check;

public final class PlUtilityChecks {
    private static final AtomicInteger INITIALIZATIONS = new AtomicInteger();
    private static final AtomicInteger RETURNS = new AtomicInteger();
    private static PlScriptAudio captured;
    public static void capture(PlScriptAudio adapter) { captured = adapter; }
    public static final class LookupTarget { static { INITIALIZATIONS.incrementAndGet(); } }
    public static String lookupName() { return LookupTarget.class.getName(); }
    public static void verifyLookup(Class<?> value) {
        check(value == LookupTarget.class && INITIALIZATIONS.get() == 0);
    }
    public static void returned(int type) { RETURNS.incrementAndGet(); }

    static void verify(FeatureContext feature, Path testRoot, List<Throwable> errors) throws Exception {
        Path tree = Files.createDirectory(testRoot.resolve("pl-utilities"));
        Path normal = Files.createDirectories(tree.resolve("files/nice-plugins/utility"));
        Path inside = Files.writeString(normal.resolve("demo.dat"), "fixture bytes");
        Path outside = Files.writeString(tree.resolve("outside.dat"), "not plugin input");
        Files.writeString(normal.getParent().resolve("other.dat"), "outside plugin");
        Files.createSymbolicLink(normal.resolve("linked.dat"), outside);
        Files.createDirectory(normal.resolve("folder"));
        try (var large = FileChannel.open(normal.resolve("large.dat"), StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)) {
            large.position(32L * 1024 * 1024);
            large.write(ByteBuffer.wrap(new byte[]{1}));
        }
        Path notPrivate = Files.createDirectories(tree.resolve("foreign/blocked"));
        Files.writeString(notPrivate.resolve("wrong.dat"), "outside plugin root");
        Path blockedFiles = Files.createDirectory(tree.resolve("blocked-files"));
        Files.createSymbolicLink(blockedFiles.resolve("nice-plugins"), notPrivate.getParent());
        Application normalApp = new Application() {
            @Override public File getFilesDir() { return tree.resolve("files").toFile(); }
        };
        Application blockedApp = new Application() {
            @Override public File getFilesDir() { return blockedFiles.toFile(); }
        };
        Queue<Path> probes = new ConcurrentLinkedQueue<>();
        SilkCodec.reader = input -> { probes.add(Path.of(input)); return 4; };
        Queue<Path> durations = new ConcurrentLinkedQueue<>();
        SilkCodec.duration = input -> { durations.add(Path.of(input)); return 3_000_000_000L; };
        Queue<Path> metadata = new ConcurrentLinkedQueue<>();
        AacCodec.reader = input -> { metadata.add(Path.of(input)); return new AacCodec.AudioInfo(48000, 2); };
        PluginOwner utility = new PluginOwner(feature, normalApp, "utility", tree, (id, state) -> {});
        PluginOwner blocked = new PluginOwner(feature, blockedApp, "blocked", tree, (id, state) -> {});
        PluginOwner plain = new PluginOwner(feature, normalApp, "plain", tree, (id, state) -> {});
        CountDownLatch began = new CountDownLatch(1), release = new CountDownLatch(1);
        try {
            utility.start("""
                    nice.usePlCompatibility();
                    import com.nice.mm.runtime.plugin.PlUtilityChecks;
                    void onLoad() {
                        if (audio != audioBridge) throw new AssertionError("audio aliases must have one identity");
                        PlUtilityChecks.capture(audio);
                        PlUtilityChecks.verifyLookup(findClass(PlUtilityChecks.lookupName()));
                        try { findClass("test.absent.NotThere"); throw new AssertionError("missing class resolved"); }
                        catch (ClassNotFoundException expected) {}
                        if (getFileType("\u3000demo.dat\u00a0") != 4) throw new AssertionError("relative media");
                        if (audioBridge.getFileType(nice.files().path("demo.dat")) != 4) throw new AssertionError("private absolute media");
                        if (getFileType(null) != 0 || getFileType("  ") != 0 || getFileType("missing.dat") != 0
                            || getFileType("folder") != 0 || getFileType("large.dat") != 0 || getFileType("linked.dat") != 0
                            || getFileType("../other.dat") != 0) throw new AssertionError("invalid media probed");
                        if (getFileType("%s") != 0)
                            throw new AssertionError("path escaped");
                        if (getDuration("demo.dat") != 3000000000L || getDurationLimited(nice.files().path("demo.dat")) != 60000L
                            || getDuration("large.dat") != 0L || getDurationLimited("linked.dat") != 0L || getDuration(null) != 0L)
                            throw new AssertionError("duration return and cap");
                        if (!getErrorMessage(0).equals("成功") || !getErrorMessage(-802).equals("AAC/M4A 解码错误 (未找到音频轨道)")
                            || !getErrorMessage(-901).equals("错误码: -901 → 未知错误"))
                            throw new AssertionError("media error contract");
                        Map info = audio.getAudioInfo(nice.files().path("demo.dat"));
                        if (info.size() != 2 || info.get("sampleRate").intValue() != 48000
                            || info.get("channelCount").intValue() != 2 || !getAudioInfo("linked.dat").isEmpty()
                            || !getAudioInfo(null).isEmpty()) throw new AssertionError("audio metadata ABI");
                    }
                    void checkUnavailable(event) {
                        if (getFileType("demo.dat") != 0 || getDuration("demo.dat") != 0L || !getAudioInfo("demo.dat").isEmpty())
                            throw new AssertionError("backend failure changed the result contract");
                    }
                    void checkUi(event) {
                        try { getFileType("demo.dat"); throw new AssertionError("UI file operation accepted"); }
                        catch (IllegalStateException expected) {}
                        try { getDurationLimited("demo.dat"); throw new AssertionError("UI duration probe accepted"); }
                        catch (IllegalStateException expected) {}
                        try { findClass("java.lang.String"); throw new AssertionError("UI class lookup accepted"); }
                        catch (IllegalStateException expected) {}
                    }
                    void blockedNative(event) { PlUtilityChecks.returned(getFileType("demo.dat")); }
                    """.formatted(outside));
            HostScriptChecks.awaitRunning(utility, errors);
            utility.synchronous("checkUi", null);
            PlScriptAudio outsideOwner = captured;
            CompletableFuture.runAsync(() -> {
                try { outsideOwner.getFileType("demo.dat"); throw new AssertionError("foreign thread probed"); }
                catch (IllegalStateException expected) { }
            }).get(5, TimeUnit.SECONDS);
            check(inside.equals(probes.poll()) && inside.equals(probes.poll()) && probes.isEmpty());
            check(inside.equals(durations.poll()) && inside.equals(durations.poll()) && durations.isEmpty());
            check(inside.equals(metadata.poll()) && metadata.isEmpty());
            blocked.start("""
                    nice.usePlCompatibility();
                    void onLoad() {
                        if (getFileType("wrong.dat") != 0 || getFileType("wrong.dat") != 0)
                            throw new AssertionError("unvalidated root reused");
                    }
                    """);
            HostScriptChecks.awaitRunning(blocked, errors);
            check(probes.isEmpty());
            plain.start("""
                    Class findClass(String n) { return String.class; }
                    int getFileType(String p) { return 77; }
                    void onLoad() {
                        if (getFileType("demo.dat") != 77 || findClass("bogus") != String.class)
                            throw new AssertionError("ordinary script namespace changed");
                    }
                    """);
            HostScriptChecks.awaitRunning(plain, errors);
            SilkCodec.reader = input -> { throw new UnsatisfiedLinkError("JNI unavailable (double)"); };
            SilkCodec.duration = input -> { throw new UnsatisfiedLinkError("JNI unavailable (double)"); };
            AacCodec.reader = input -> { throw new IllegalStateException("Extractor construction failed (double)"); };
            utility.event("checkUnavailable", null);
            utility.execute(() -> {}).get(5, TimeUnit.SECONDS);
            check(utility.active());
            SilkCodec.reader = input -> {
                began.countDown();
                boolean interrupted = false;
                try {
                    for (;;) {
                        try { check(release.await(6, TimeUnit.SECONDS)); break; }
                        catch (InterruptedException ignored) { interrupted = true; }
                    }
                } finally { if (interrupted) Thread.currentThread().interrupt(); }
                return 4;
            };
            utility.event("blockedNative", null);
            check(began.await(5, TimeUnit.SECONDS));
            utility.close();
            check(!utility.cleanupComplete() && plain.active() && blocked.active());
            release.countDown();
            HostScriptChecks.awaitOwnerExit(utility);
            check(RETURNS.get() == 0);
            try { outsideOwner.getFileType("demo.dat"); throw new AssertionError("closed facade probed"); }
            catch (java.util.concurrent.RejectedExecutionException expected) { }
            System.out.println("PASS PL named lookup and private media metadata: no initialization, two-key ABI, audio/audioBridge identity, duration and error text, worker identity, containment, backend fallback and actual-exit cleanup (JNI and Android doubles)");
        } finally {
            release.countDown();
            utility.close(); blocked.close(); plain.close();
            HostScriptChecks.awaitOwnerExit(utility);
            HostScriptChecks.awaitOwnerExit(blocked);
            HostScriptChecks.awaitOwnerExit(plain);
            SilkCodec.reader = path -> 0;
            SilkCodec.duration = path -> 0;
            AacCodec.reader = path -> null;
            captured = null;
            try (var paths = Files.walk(tree)) {
                for (var file : paths.sorted(Comparator.reverseOrder()).toList()) Files.delete(file);
            }
        }
    }
}
