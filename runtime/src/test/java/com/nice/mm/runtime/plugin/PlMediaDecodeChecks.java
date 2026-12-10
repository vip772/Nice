package com.nice.mm.runtime.plugin;

import android.app.Application;
import com.nice.mm.core.feature.FeatureContext;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import me.yun.silk.AacCodec;

import static com.nice.mm.runtime.plugin.HostScriptChecks.check;

/** Real interpreter and private-file transaction; the Android decoder is a recording double. */
public final class PlMediaDecodeChecks {
    private static final long MAX_FILE = 32L * 1024 * 1024;
    private static final AtomicInteger RETURNS = new AtomicInteger();
    public static void returned(int code) { RETURNS.incrementAndGet(); }

    static void verify(FeatureContext feature, Path testRoot, List<Throwable> errors) throws Exception {
        Path tree = Files.createDirectory(testRoot.resolve("pl-decode"));
        Path root = Files.createDirectories(tree.resolve("files/nice-plugins/decode"));
        Path input = Files.writeString(root.resolve("in.m4a"), "fixture audio");
        Path config = Files.writeString(root.resolve("config.properties"), "key=preserved\n");
        Path outside = Files.writeString(tree.resolve("outside.pcm"), "outside");
        Path existing = Files.writeString(root.resolve("a.pcm"), "old!");
        Application app = new Application() {
            @Override public File getFilesDir() { return tree.resolve("files").toFile(); }
        };
        PluginOwner owner = new PluginOwner(feature, app, "decode", tree, (id, state) -> {});
        AtomicInteger calls = new AtomicInteger();
        AacCodec.Decoder success = (source, temporary, limit) -> {
            check(source.equals(input.toString()) && limit == MAX_FILE);
            Path staged = Path.of(temporary);
            check(root.equals(staged.getParent()) && staged.getFileName().toString().startsWith(".nice-media-")
                && !staged.equals(existing));
            calls.incrementAndGet();
            return write(staged, "pcm!");
        };
        AacCodec.decoder = success;
        CountDownLatch entered = new CountDownLatch(1), release = new CountDownLatch(1);
        try {
            owner.start("""
                    nice.usePlCompatibility();
                    import com.nice.mm.runtime.plugin.PlMediaDecodeChecks;
                    void eq(int expected, int actual) {
                        if (expected != actual) throw new AssertionError("decode status " + actual + ", expected " + expected);
                    }
                    void onLoad() {
                        eq(0, decodeAacFile("\u3000in.m4a\u00a0", "a.pcm"));
                        eq(0, aacToPcm(nice.files().path("in.m4a"), nice.files().path("b.pcm")));
                        eq(0, m4aToPcm("in.m4a", "c.raw"));
                        eq(0, decodeM4aFile("in.m4a", "d.raw"));
                        eq(-801, aacToPcm(null, null));
                        eq(-801, aacToPcm("missing.m4a", "a.pcm"));
                        eq(-801, aacToPcm("../else.m4a", "a.pcm"));
                        eq(-12, decodeAacFile("in.m4a", "../outside.pcm"));
                        eq(-12, decodeAacFile("in.m4a", "%s"));
                        eq(-12, decodeAacFile("in.m4a", "missing/fail.pcm"));
                        eq(-12, decodeAacFile("in.m4a", "in.m4a"));
                        eq(-12, m4aToPcm("in.m4a", "config.properties"));
                        eq(-12, m4aToPcm("in.m4a", null));
                        eq(-801, audio.decodeAacFile("missing.m4a", "a.pcm"));
                        eq(-12, audioBridge.aacToPcm("in.m4a", null));
                    }
                    void checkUi(event) {
                        try { aacToPcm("in.m4a", "a.pcm"); throw new AssertionError("UI media write accepted"); }
                        catch (IllegalStateException expected) {}
                    }
                    void symlink(event) { eq(-12, decodeAacFile("in.m4a", "link.pcm")); }
                    void decode(event) { eq(0, m4aToPcm("in.m4a", "a.pcm")); }
                    void failure(event) { eq(-802, m4aToPcm("in.m4a", "a.pcm")); }
                    void capacity(event) { eq(-12, m4aToPcm("in.m4a", "a.pcm")); }
                    void last(event) { eq(0, aacToPcm("in.m4a", "last.pcm")); }
                    void late(event) { PlMediaDecodeChecks.returned(aacToPcm("in.m4a", "a.pcm")); }
                    """.formatted(outside));
            HostScriptChecks.awaitRunning(owner, errors);
            owner.synchronous("checkUi", null);
            check(calls.get() == 4);
            for (String name : List.of("a.pcm", "b.pcm", "c.raw", "d.raw"))
                check(Files.readString(root.resolve(name)).equals("pcm!"));
            check(Files.readString(config).equals("key=preserved\n") && Files.readString(outside).equals("outside")
                && Files.readString(input).equals("fixture audio") && Files.notExists(root.resolve("missing")));
            Path link = Files.createSymbolicLink(root.resolve("link.pcm"), outside);
            invoke(owner, "symlink");
            check(calls.get() == 4 && Files.readString(outside).equals("outside"));
            Files.delete(link);

            AacCodec.decoder = (source, temporary, limit) -> { write(Path.of(temporary), "partial"); return -802; };
            invoke(owner, "failure");
            check(Files.readString(existing).equals("pcm!"));
            noTemporary(root);

            long current;
            try (var files = Files.list(root)) { current = files.mapToLong(PlMediaDecodeChecks::size).sum(); }
            Path filler1 = sparse(root.resolve("fill1"), MAX_FILE);
            Path filler2 = sparse(root.resolve("fill2"), MAX_FILE - current - 4);
            AacCodec.decoder = (source, temporary, limit) -> {
                check(limit == 4); return write(Path.of(temporary), "safe");
            };
            invoke(owner, "decode");
            check(Files.readString(existing).equals("safe"));
            AacCodec.decoder = (source, temporary, limit) -> {
                check(limit == 4); return write(Path.of(temporary), "large");
            };
            invoke(owner, "capacity");
            check(Files.readString(existing).equals("safe"));
            Path filler3 = sparse(root.resolve("fill3"), 3);
            AacCodec.decoder = (source, temporary, limit) -> { throw new AssertionError("unreserved decoder accepted"); };
            invoke(owner, "capacity");
            Files.delete(filler1); Files.delete(filler2); Files.delete(filler3);
            noTemporary(root);

            int nodes;
            try (var files = Files.list(root)) { nodes = 1 + (int) files.count(); }
            for (int i = nodes; i < 255; i++) Files.createFile(root.resolve("empty-" + i));
            AacCodec.decoder = success;
            invoke(owner, "last");
            check(calls.get() == 5);
            invoke(owner, "capacity");
            check(calls.get() == 5); // The old destination still counts while staging a replacement.
            Files.delete(root.resolve("empty-" + nodes));

            AacCodec.decoder = (source, temporary, limit) -> {
                entered.countDown();
                boolean interrupted = false;
                try {
                    for (;;) {
                        try { check(release.await(6, TimeUnit.SECONDS)); break; }
                        catch (InterruptedException ignored) { interrupted = true; }
                    }
                    return write(Path.of(temporary), "late");
                } finally { if (interrupted) Thread.currentThread().interrupt(); }
            };
            owner.event("late", null);
            check(entered.await(5, TimeUnit.SECONDS));
            owner.close();
            check(!owner.cleanupComplete());
            release.countDown();
            HostScriptChecks.awaitOwnerExit(owner);
            check(RETURNS.get() == 0 && Files.readString(existing).equals("safe"));
            noTemporary(root);
            System.out.println("PASS PL AAC/M4A decode: four real script aliases, private output transaction, byte/node peaks, rollback and actual-exit cancellation (Android decoder double)");
        } finally {
            release.countDown();
            owner.close();
            HostScriptChecks.awaitOwnerExit(owner);
            AacCodec.decoder = (source, output, limit) -> -803;
            try (var paths = Files.walk(tree)) {
                for (Path file : paths.sorted(Comparator.reverseOrder()).toList()) Files.delete(file);
            }
        }
    }

    private static void invoke(PluginOwner owner, String callback) throws Exception {
        owner.event(callback, null);
        owner.execute(() -> {}).get(5, TimeUnit.SECONDS);
        check(owner.active());
    }

    private static void noTemporary(Path root) throws IOException {
        try (var files = Files.list(root)) {
            check(files.noneMatch(p -> p.getFileName().toString().startsWith(".nice-media-")));
        }
    }

    private static int write(Path file, String bytes) {
        try { Files.writeString(file, bytes); return 0; }
        catch (IOException failure) { throw new AssertionError(failure); }
    }

    private static long size(Path file) {
        try { return Files.size(file); }
        catch (IOException failure) { throw new AssertionError(failure); }
    }

    private static Path sparse(Path file, long size) throws IOException {
        try (var channel = FileChannel.open(file, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)) {
            channel.position(size - 1);
            channel.write(ByteBuffer.wrap(new byte[]{1}));
        }
        return file;
    }
}