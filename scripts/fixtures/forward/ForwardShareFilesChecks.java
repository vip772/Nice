package com.nice.mm.runtime;

import com.nice.mm.runtime.host.forward.ForwardShareFiles;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicLong;

/** Real bounded disk store. Android Binder/grant enforcement remains a separate device boundary. */
public final class ForwardShareFilesChecks {
    private static void check(boolean value, String label) { if (!value) throw new AssertionError(label); }
    private interface Work { void run() throws Exception; }
    private static void denied(Work work) throws Exception {
        try { work.run(); throw new AssertionError("Expected file rejection"); } catch (IOException expected) { }
    }
    public static void main(String[] args) throws Exception {
        Path root = Files.createTempDirectory("nice-share-check-");
        try {
            AtomicLong now = new AtomicLong(1_800_000_000_000L);
            Set<String> revoked = new HashSet<>();
            ForwardShareFiles store = new ForwardShareFiles(root.toFile(), now::get, revoked::add);
            denied(() -> store.stage(0, "jpg")); denied(() -> store.stage(ForwardShareFiles.MAX_FILE + 1, "jpg"));
            for (String bad : List.of("../escape", "", "x.bin", "00000000000000000000000000000000_1_0_jpg")) denied(() -> store.readable(bad));
            String token = store.stage(4, "JPG");
            check(store.writable(token).length() == 0, "Staging never preallocates successful-looking bytes");
            denied(() -> store.commit(token)); denied(() -> store.readable(token));
            Files.write(store.writable(token).toPath(), new byte[]{1,2}); denied(() -> store.commit(token));
            Files.write(store.writable(token).toPath(), new byte[]{1,2,3,4}); store.commit(token);
            check(Arrays.equals(Files.readAllBytes(store.readable(token).toPath()), new byte[]{1,2,3,4}), "Published bytes unchanged");
            check(store.extension(token).equals("jpg"), "Extension normalized");
            ForwardShareFiles restarted = new ForwardShareFiles(root.toFile(), now::get, revoked::add);
            check(restarted.readable(token).length() == 4, "Published handoff survives owner/process restart");
            try (FileInputStream open = new FileInputStream(restarted.readable(token))) {
                now.addAndGet(ForwardShareFiles.LIFETIME_MS); denied(() -> restarted.readable(token));
                check(open.read() == 1, "An already-open descriptor survives unlink");
                check(revoked.contains(token), "Expiry revokes grants");
            }
            for (int i=0; i<32; i++) store.stage(1, "bin");
            denied(() -> restarted.stage(1, "bin"));
            now.addAndGet(ForwardShareFiles.LIFETIME_MS);
            String next = restarted.stage(1, "../bad"); check(restarted.extension(next).equals("bin"), "Invalid extension sanitized");
            restarted.abort(next); restarted.abort(next);
            check(root.toFile().list().length == 0, "Lazy cleanup clears expired entries, repeated abort safe");
            String a = store.stage(ForwardShareFiles.MAX_FILE, "bin");
            String b = restarted.stage(ForwardShareFiles.MAX_FILE, "bin");
            denied(() -> store.stage(60L*1024*1024, "bin"));
            check(store.writable(a).length()==0 && store.writable(b).length()==0, "Budget reserves metadata bytes before writes");
            store.abort(a); store.abort(b);
            String link = store.stage(1, "bin"); Path part = store.writable(link).toPath(); Files.delete(part);
            Path outside = Files.createTempFile("nice-share-outside-", ".txt");
            try { Files.createSymbolicLink(part, outside); denied(() -> store.writable(link)); denied(() -> store.stage(1,"bin")); }
            finally { Files.deleteIfExists(part); Files.deleteIfExists(outside); }
            System.out.println("PASS real share store incomplete writes, publication, restart, 24h access expiry/unlink, revocation, 32-file/256MiB reservations, invalid paths/symlinks and idempotent abort");
        } finally {
            try (var files=Files.walk(root)) { for (Path file:files.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(file); }
        }
    }
}