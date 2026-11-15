package com.nice.mm.runtime;

import com.nice.mm.runtime.host.home.HomeAttachmentCache;
import java.io.*;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;

/** Real production cache and filesystem; no media/network decoder substitutions in this check. */
public final class HomeAttachmentChecks {
    static void check(boolean value, String message) { if (!value) throw new AssertionError(message); }
    static String reference(byte[] bytes) throws Exception {
        return "nice-media:" + HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)) + ".png";
    }
    interface IO { void run() throws Exception; }
    static void refused(IO action) throws Exception {
        try { action.run(); } catch (IOException expected) { return; }
        throw new AssertionError("Expected capacity/digest/cancellation rejection");
    }
    public static void main(String[] args) throws Exception { run(); }
    static void run() throws Exception {
        Path temporary = Files.createTempDirectory("nice-home-attachments-");
        try {
            AtomicInteger notifications = new AtomicInteger();
            var cache = new HomeAttachmentCache(temporary.toFile(), notifications::incrementAndGet);
            Map<String,byte[]> content = new HashMap<>();
            byte[] initial = {1,2,3}; String first = reference(initial); content.put(first, initial);
            HomeAttachmentCache.Source source = ref -> new ByteArrayInputStream(content.get(ref));
            File selected = cache.prepare(List.of(first), source, () -> true).get(first);
            cache.publish(List.of(selected));
            AutoCloseable playing = cache.acquire(selected);
            check(playing != null, "Playing file gets lease");
            for (int i = 0; i < 80; i++) {
                byte[] bytes = {(byte)i, 9, 8, 7}; String ref = reference(bytes); content.put(ref, bytes);
                File latest = cache.prepare(List.of(ref), source, () -> true).get(ref);
                cache.publish(List.of(latest)); cache.trim();
                check(selected.isFile() && latest.isFile(), "Swap keeps playing and latest files");
                check(Objects.requireNonNull(temporary.toFile().list()).length == 2, "80 swaps do not accumulate disk files");
            }
            playing.close(); playing.close(); cache.trim();
            check(!selected.exists() && notifications.get() == 1, "Last reader releases once and old file is reclaimed");
            check(cache.acquire(selected) == null, "Retired paths cannot be reacquired");
            String bad = "nice-media:" + "0".repeat(64) + ".png";
            refused(() -> cache.prepare(List.of(bad), ref -> new ByteArrayInputStream(initial), () -> true));
            try (var paths = Files.list(temporary)) { check(paths.noneMatch(p -> p.toString().endsWith(".import")), "Bad digest leaves no partial publication"); }
            String cancelled = reference(new byte[]{42});
            refused(() -> cache.prepare(List.of(cancelled), ref -> new ByteArrayInputStream(new byte[]{42}), () -> false));
            check(!Files.exists(temporary.resolve(cancelled.substring(11))), "Cancelled work never publishes");
            refused(() -> cache.prepare(List.of("../../outside.png"), source, () -> true));
            refused(() -> cache.prepare(java.util.stream.IntStream.range(0,6).mapToObj(i -> "nice-media:"+String.format("%064x",i)+".png").toList(), source, () -> true));
            // Sparse real files cover hard limits without allocating hundreds of MiB of heap.
            Map<String,File> large = new HashMap<>();
            for (int i = 20; i < 23; i++) {
                String ref = "nice-media:" + String.format("%064x",i) + ".png";
                File file = temporary.resolve(ref.substring(11)).toFile();
                try (RandomAccessFile handle = new RandomAccessFile(file,"rw")) { handle.setLength(HomeAttachmentCache.MAX_FILE_BYTES); }
                large.put(ref,file);
            }
            refused(() -> cache.prepare(large.keySet(), source, () -> true));
            cache.prepare(List.of(), source, () -> true);cache.publish(List.of());cache.trim();
            Map<String,File> pinned=new HashMap<>();List<AutoCloseable> leases=new ArrayList<>();
            for(int i=30;i<35;i++){
                String ref="nice-media:"+String.format("%064x",i)+".png";File file=temporary.resolve(ref.substring(11)).toFile();
                try(RandomAccessFile handle=new RandomAccessFile(file,"rw")){handle.setLength(HomeAttachmentCache.MAX_FILE_BYTES);}
                pinned.put(ref,file);
            }
            cache.publish(pinned.values());for(File file:pinned.values())leases.add(cache.acquire(file));
            refused(()->cache.prepare(List.of(cancelled),ref->new InputStream(){long remaining=13L*1024*1024;public int read(){return remaining-- >0?1:-1;}public int read(byte[] block){if(remaining<=0)return -1;int n=(int)Math.min(remaining,block.length);remaining-=n;return n;}},()->true));
            for(AutoCloseable lease:leases)lease.close();
            cache.publish(List.of()); cache.prepare(List.of(), source, () -> true); cache.trim();
            check(Objects.requireNonNull(temporary.toFile().list()).length == 0, "Unused files are removed");
            File held = cache.prepare(List.of(first), source, () -> true).get(first); cache.publish(List.of(held));
            AutoCloseable reading = cache.acquire(held);
            List<AutoCloseable> readers=new ArrayList<>();for(int i=1;i<HomeAttachmentCache.MAX_READERS;i++)readers.add(cache.acquire(held));
            check(cache.acquire(held)==null,"Reader budget cannot be bypassed");for(AutoCloseable reader:readers)reader.close();cache.close();
            check(!cache.cleanupComplete() && cache.acquire(held) == null, "Closing retains in-flight reader accounting");
            reading.close(); check(cache.cleanupComplete(), "Actual reader exit completes ownership");
            refused(() -> cache.prepare(List.of(first), source, () -> true));
            System.out.println("PASS real attachment disk: 80 swaps, live-player lease, retired-file reclaim, digest/partial/cancel/path/slot/256MiB selected/512MiB total/32-reader rejection and actual-exit cleanup");
        } finally {
            try (var files = Files.walk(temporary)) { for (Path path : files.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(path); }
        }
    }
}
