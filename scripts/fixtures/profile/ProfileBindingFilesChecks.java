package com.nice.mm.runtime.host.profile;

import android.content.Context;
import android.util.AtomicFile;
import com.nice.mm.core.feature.FeatureContext;
import java.io.File;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.concurrent.RejectedExecutionException;

/** Production stores and real feature owner; disk/AtomicFile boundary is an explicit JVM fixture. */
public final class ProfileBindingFilesChecks {
    private static int assertions;
    private static final String CACHE = "profile-real-name-cache";
    private static final String HISTORY = "profile-join-bindings";

    private static void check(boolean value, String message) {
        assertions++;
        if (!value) throw new AssertionError(message);
    }
    private static Path directory(Context context, String name) {
        return context.getNoBackupFilesDir().toPath().resolve("nice").resolve(name);
    }
    private static Path file(Context context, String name, String key) throws Exception {
        byte[] digest = MessageDigest.getInstance("SHA-256")
                .digest(key.getBytes(StandardCharsets.UTF_8));
        return directory(context, name).resolve(HexFormat.of().formatHex(digest) + ".json");
    }
    private static int count(Path directory) throws Exception {
        if (!Files.isDirectory(directory)) return 0;
        try (var files = Files.list(directory)) { return (int) files.count(); }
    }
    private static long bytes(Path directory) throws Exception {
        try (var files = Files.list(directory)) {
            return files.mapToLong(path -> path.toFile().length()).sum();
        }
    }
    private static void denied(Runnable action, String reason) {
        try { action.run(); throw new AssertionError("Expected refusal: " + reason); }
        catch (IllegalStateException expected) {
            check(reason.equals(expected.getMessage()), "Specific refusal: " + reason);
        }
    }
    private static void reset(Context context) throws Exception {
        Path root = context.getNoBackupFilesDir().toPath().resolve("nice");
        if (Files.exists(root)) try (var files = Files.walk(root)) {
            for (Path path : files.sorted(java.util.Comparator.reverseOrder()).toList())
                Files.delete(path);
        }
    }
    private static void sparse(Context context, String name, String key, int length, long age)
            throws Exception {
        Path target = file(context, name, key);
        Files.createDirectories(target.getParent());
        try (var data = new RandomAccessFile(target.toFile(), "rw")) { data.setLength(length); }
        Files.setLastModifiedTime(target, FileTime.fromMillis(age));
    }

    public static void run(Context context, FeatureContext owner, Runnable disable) throws Exception {
        String previous = System.getProperty("nice.profile.files");
        Path root = Files.createTempDirectory("nice-profile-binding-capacity-");
        System.setProperty("nice.profile.files", root.toString());
        try {
            var history = new ProfileBindingFiles(context, owner);
            history.write("group-history", "preserve-members-and-floors");
            var names = new ProfileRealNameStore(context, owner);
            Path cache = directory(context, CACHE);
            for (int i = 0; i < 128; i++) {
                String key = "wxid_cache_" + i;
                names.saveTail(key, "*张");
                Files.setLastModifiedTime(file(context, CACHE, key), FileTime.fromMillis(1000 + i));
            }
            check(count(cache) == 128, "Exactly 128 existing real-name files");
            names.saveTail("wxid_cache_128", "*李");
            check(count(cache) == 128, "129th contact saves within original file limit");
            check(!Files.exists(file(context, CACHE, "wxid_cache_0")), "Only oldest save evicted");
            check(Files.exists(file(context, CACHE, "wxid_cache_1")), "Newer cached name retained");
            check("*李".equals(names.cachedTail("wxid_cache_128")), "New name persists and reads back");
            check("".equals(names.cachedTail("wxid_cache_0")), "Evicted name is a normal cache miss");
            check("preserve-members-and-floors".equals(history.read("group-history")),
                    "Real-name eviction preserves group history");
            names.saveTail("wxid_cache_1", "*王");
            names.saveTail("wxid_cache_129", "*赵");
            check(count(cache) == 128, "Existing update at full count does not grow cache");
            check("*王".equals(names.cachedTail("wxid_cache_1")), "Updated save retained");
            check(!Files.exists(file(context, CACHE, "wxid_cache_2")), "Next oldest evicted after update");
            long savedAt = Files.getLastModifiedTime(file(context, CACHE, "wxid_cache_1")).toMillis();
            names.cachedTail("wxid_cache_1");
            check(Files.getLastModifiedTime(file(context, CACHE, "wxid_cache_1")).toMillis() == savedAt,
                    "Cache reads do not write metadata");
            for (int i = 130; i < 256; i++) {
                names.saveTail("wxid_cache_" + i, "*钱");
                if (i % 32 == 31) {
                    check(count(cache) == 128, "Cache remains bounded across more than 128 contacts");
                    check(bytes(cache) <= 32L * 1024 * 1024, "Committed disk bytes bounded");
                }
            }
            check("*钱".equals(new ProfileRealNameStore(context, owner).cachedTail("wxid_cache_255")),
                    "A new store generation reads existing files without migration");
            File[] snapshot = cache.toFile().listFiles();
            Arrays.sort(snapshot);
            AtomicFile.fail = true;
            try {
                denied(() -> names.saveTail("wxid_write_failure", "*孙"), "Profile binding write failed");
            } finally { AtomicFile.fail = false; }
            File[] after = cache.toFile().listFiles();
            Arrays.sort(after);
            check(Arrays.equals(snapshot, after), "Start-write failure cannot evict existing cache");
            AtomicFile.failFinish = true;
            try {
                denied(() -> names.saveTail("wxid_cache_255", "*周"), "Profile binding write failed");
            } finally { AtomicFile.failFinish = false; }
            check("*钱".equals(names.cachedTail("wxid_cache_255")), "Failed update preserves old value");
            check(count(cache) == 128, "Failed update removes staged new file");
            names.saveTail("wxid_invalid_value", "12345");
            check(count(cache) == 128, "Rejected name does not evict any cache");
            android.os.Looper.onMain(() -> denied(
                    () -> names.saveTail("wxid_main_thread", "*吴"), "Host service requires worker thread"));
            check(count(cache) == 128, "Main-thread rejection precedes filesystem changes");

            reset(context);
            for (int i = 0; i < 32; i++) sparse(context, CACHE, "wxid_sparse_" + i, 1024 * 1024, 1000 + i);
            names.saveTail("wxid_disk_limit", "*郑");
            check(count(cache) == 32, "Byte quota prunes even with file count below 128");
            check(bytes(cache) <= 32L * 1024 * 1024, "Byte cap not enlarged");
            check(!Files.exists(file(context, CACHE, "wxid_sparse_0")), "Byte pruning uses oldest file");
            check("*郑".equals(names.cachedTail("wxid_disk_limit")), "New name saved after byte pruning");
            reset(context);
            // Updating a previously empty cache entry at the byte boundary must exclude the target.
            sparse(context, CACHE, "wxid_update_target", 0, 1);
            for (int i = 0; i < 32; i++) sparse(context, CACHE, "wxid_sparse_" + i, 1024 * 1024, 1000 + i);
            names.saveTail("wxid_update_target", "*冯");
            check("*冯".equals(names.cachedTail("wxid_update_target")), "Pruning never deletes update target");
            check(!Files.exists(file(context, CACHE, "wxid_sparse_0")), "Update prunes another old file");
            check(count(cache) == 32, "Update honors disk quota without adding a file slot");

            reset(context);
            for (int i = 0; i < 128; i++) history.write("group-" + i, "history-" + i);
            denied(() -> history.write("group-129", "new-history"), "Profile binding group capacity");
            check(count(directory(context, HISTORY)) == 128, "Group-history file limit retained");
            for (int i = 0; i < 128; i++)
                check(("history-" + i).equals(history.read("group-" + i)), "All existing group histories preserved");
            history.write("group-0", "updated-history");
            check("updated-history".equals(history.read("group-0")), "History update allowed at full count");
            denied(() -> history.write("oversize", "x".repeat(1024 * 1024 + 1)), "Profile binding capacity");
            reset(context);
            for (int i = 0; i < 32; i++) sparse(context, HISTORY, "group-" + i, 1024 * 1024, 1000 + i);
            denied(() -> history.write("over-bytes", "new"), "Profile binding disk capacity");
            check(count(directory(context, HISTORY)) == 32, "History byte refusal deletes nothing");
            check(bytes(directory(context, HISTORY)) == 32L * 1024 * 1024, "History byte cap retained");

            reset(context);
            for (int i = 0; i < 128; i++) names.saveTail("wxid_closing_" + i, "*陈");
            history.write("group-close", "keep-after-close");
            snapshot = cache.toFile().listFiles();
            Arrays.sort(snapshot);
            // Close the real FeatureRegistry generation after startWrite, before commit/eviction.
            AtomicFile.afterStart = disable;
            try { names.saveTail("wxid_closed_during_write", "*褚"); }
            finally { AtomicFile.afterStart = null; }
            check(!owner.isActive(), "Real feature generation was disabled");
            after = cache.toFile().listFiles();
            Arrays.sort(after);
            check(Arrays.equals(snapshot, after), "Close during staging neither evicts nor commits");
            check("keep-after-close".equals(Files.readString(file(context, HISTORY, "group-close"))),
                    "Feature close preserves history on disk");
            try { names.saveTail("wxid_late_callback", "*卫"); throw new AssertionError("Late write accepted"); }
            catch (RejectedExecutionException expected) { check(true, "Late callback refused by real owner"); }
            check(count(cache) == 128, "Late callback leaves disk unchanged");
        } finally {
            AtomicFile.fail = false;
            AtomicFile.failFinish = false;
            AtomicFile.afterStart = null;
            System.setProperty("nice.profile.files", previous);
            try (var files = Files.walk(root)) {
                for (Path file : files.sorted(java.util.Comparator.reverseOrder()).toList()) Files.delete(file);
            }
        }
        System.out.println("PASS real ProfileBindingFiles/ProfileRealNameStore " + assertions
                + " assertions: 129th contact, 256 saves, byte quota, preserved group history,"
                + " failed writes, worker-only access and real-owner close/late callback; JVM filesystem boundary");
    }
}
