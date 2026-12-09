package com.nice.mm.runtime.platform;
import android.app.Application;
import android.os.Looper;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.lifecycle.BudgetCache;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Arrays;
/** Worker-only atomic persistence, 8192 records, 256 KiB arrays; no host content or user identifiers on disk. */
public final class RecallRecords implements AutoCloseable {
    private static final int CAPACITY = 8192, MAGIC = 0x4e524331;
    private final FeatureContext context;
    private final java.util.function.Supplier<File> directory;
    private final java.util.Map<String, long[]> hashes = new java.util.HashMap<>();
    private final long[] first = new long[CAPACITY], second = new long[CAPACITY];
    private final long[] local = new long[CAPACITY], server = new long[CAPACITY];
    private long[] index = new long[0];
    private int size, next;
    private String account = "";
    private File file;
    private final Object ioLock = new Object();
    private volatile boolean closed;
    public RecallRecords(FeatureContext context, Application application) throws Exception {
        this(context, () -> application.getDir("nice_recall_records", 0));
    }
    public RecallRecords(FeatureContext context, java.util.function.Supplier<File> directory) throws Exception {
        this.context = context; this.directory = directory;
        // One charged state slot: 4 retained arrays + 2 index arrays + 4 load/persist scratch arrays.
        // Also reserve 64 bounded talker digests and map overhead within the original feature budget.
        // Per-room slots used to compete with the notice state and content schema at 64 rooms.
        BudgetCache<String, Object> memory = context.cache();
        memory.put("recall-record-arrays", this, 10L * CAPACITY * Long.BYTES + 1024
                + 64L * (128 + 2 * 256) + 2048);
        context.own(this);
    }
    private static long[] digest(String value) {
        try {
            byte[] bytes = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            java.nio.ByteBuffer buffer = java.nio.ByteBuffer.wrap(bytes);
            return new long[]{buffer.getLong(), buffer.getLong()};
        } catch (java.security.NoSuchAlgorithmException impossible) { throw new IllegalStateException(impossible); }
    }
    private long[] room(String talker) {
        long[] value = hashes.get(talker);
        if (value != null) return value;
        value = digest(talker);
        // All production callers bound talkers to 256; do not retain larger external inputs.
        if (talker.length() <= 256) {
            if (hashes.size() >= 64) hashes.clear();
            hashes.put(talker, value);
        }
        return value;
    }
    public void account(String username) throws IOException {
        synchronized (ioLock) { loadAccount(username); }
    }
    private void loadAccount(String username) throws IOException {
        worker();
        if (username == null || username.isBlank() || username.length() > 256) throw new IOException("Account unavailable");
        long[] digest = digest(username);
        String token = Long.toHexString(digest[0]) + "_" + Long.toHexString(digest[1]);
        synchronized (this) {
            if (closed || token.equals(account)) return;
            clear(); account = ""; file = null;
        }
        File source = new File(directory.get(), token + ".bin");
        long[][] data = new long[4][CAPACITY];
        int count = 0;
        if (source.isFile()) {
            if (source.length() > 8L + CAPACITY * 32L) throw new IOException("Recall records size");
            try (DataInputStream input = new DataInputStream(new BufferedInputStream(new FileInputStream(source)))) {
                if (input.readInt() != MAGIC) throw new IOException("Recall records version");
                count = input.readInt();
                if (count < 0 || count > CAPACITY) throw new IOException("Recall records count");
                for (int i = 0; i < count; i++) for (int j = 0; j < 4; j++) data[j][i] = input.readLong();
                if (input.read() != -1) throw new IOException("Recall records trailing bytes");
            }
        }
        synchronized (this) {
            if (closed || !context.isActive()) return;
            clear(); account = token; file = source;
            System.arraycopy(data[0], 0, first, 0, count); System.arraycopy(data[1], 0, second, 0, count);
            System.arraycopy(data[2], 0, local, 0, count); System.arraycopy(data[3], 0, server, 0, count);
            size = count; next = count % CAPACITY; rebuildIndex();
        }
    }
    private static long key(long first, long second, long id, boolean server) {
        long value = first ^ Long.rotateLeft(second, 23) ^ (server ? ~id : id);
        value ^= value >>> 33; value *= 0xff51afd7ed558ccdL; value ^= value >>> 33;
        return value;
    }
    private void rebuildIndex() {
        long[] updated = new long[size * 2];
        for (int i = 0; i < size; i++) {
            updated[i * 2] = key(first[i], second[i], local[i], false);
            updated[i * 2 + 1] = key(first[i], second[i], server[i], true);
        }
        Arrays.sort(updated); index = updated;
    }
    public synchronized boolean contains(String talker, long id, long serverId) {
        if (closed || size == 0 || (id <= 0 && serverId <= 0) || account.isEmpty() || talker == null || talker.isBlank()) return false;
        long[] key = room(talker);
        if ((id <= 0 || Arrays.binarySearch(index, key(key[0], key[1], id, false)) < 0) &&
                (serverId <= 0 || Arrays.binarySearch(index, key(key[0], key[1], serverId, true)) < 0)) return false;
        for (int i = 0; i < size; i++) {
            if (first[i] == key[0] && second[i] == key[1] &&
                    ((id > 0 && local[i] == id) || (serverId > 0 && server[i] == serverId))) return true;
        }
        return false;
    }
    public void mark(String talker, long id, long serverId) throws IOException {
        synchronized (ioLock) { markRecord(talker, id, serverId); }
    }
    private void markRecord(String talker, long id, long serverId) throws IOException {
        worker();
        synchronized (this) {
            if (closed || !context.isActive() || file == null || (id <= 0 && serverId <= 0) || contains(talker, id, serverId)) return;
            long[] key = room(talker);
            first[next] = key[0]; second[next] = key[1]; local[next] = id; server[next] = serverId;
            next = (next + 1) % CAPACITY; size = Math.min(CAPACITY, size + 1); rebuildIndex();
        }
        persist();
    }
    private void persist() throws IOException {
        final File destination;
        final long[][] snapshot;
        final int count;
        synchronized (this) {
            if (closed || !context.isActive() || file == null) return;
            destination = file; count = size;
            snapshot = new long[][]{Arrays.copyOf(first, count), Arrays.copyOf(second, count),
                    Arrays.copyOf(local, count), Arrays.copyOf(server, count)};
        }
        File temporary = new File(destination.getPath() + ".tmp");
        try {
            try (FileOutputStream stream = new FileOutputStream(temporary);
                 DataOutputStream output = new DataOutputStream(new BufferedOutputStream(stream))) {
                output.writeInt(MAGIC); output.writeInt(count);
                for (int i = 0; i < count; i++) for (int j = 0; j < 4; j++) output.writeLong(snapshot[j][i]);
                output.flush(); stream.getFD().sync();
            }
            if (!closed && context.isActive() && !temporary.renameTo(destination)) throw new IOException("Recall records replace");
        } finally { if (temporary.exists()) temporary.delete(); }
    }
    private static void worker() {
        if (Looper.myLooper() == Looper.getMainLooper()) throw new IllegalStateException("Main-thread recall storage");
    }
    private void clear() {
        Arrays.fill(first, 0); Arrays.fill(second, 0); Arrays.fill(local, 0); Arrays.fill(server, 0); size = next = 0; index = new long[0];
    }
    @Override public synchronized void close() { closed = true; clear(); hashes.clear(); file = null; account = ""; }
}
