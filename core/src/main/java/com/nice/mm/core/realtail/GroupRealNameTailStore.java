package com.nice.mm.core.realtail;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Account-local successful masked names, without a TTL. The runtime owns disk/account selection.
 * At most 512 entries; new successes evict this store's least recently used success only.
 * Budget 768 bytes per entry plus 4 KiB table overhead (not a measured Java heap size).
 * serialize needs at most two MAX_SERIALIZED_BYTES buffers; restore stages one extra cache.
 */
public final class GroupRealNameTailStore {
    public static final int MAX_ENTRIES = 512;
    public static final int ENTRY_WEIGHT_BYTES = 768;
    public static final int BASE_WEIGHT_BYTES = 4096;
    public static final long MAX_WEIGHT_BYTES = BASE_WEIGHT_BYTES + (long) MAX_ENTRIES * ENTRY_WEIGHT_BYTES;
    public static final int MAX_SERIALIZED_BYTES = 160 * 1024;
    private static final int MAGIC = 0x4e525431; // NRT1
    private static final int VERSION = 1;

    private final int capacity;
    private final LinkedHashMap<String, String> names = new LinkedHashMap<>(16, 0.75f, true);
    private long revision;

    public GroupRealNameTailStore() {
        this(MAX_ENTRIES);
    }

    public GroupRealNameTailStore(int capacity) {
        if (capacity < 1 || capacity > MAX_ENTRIES) throw new IllegalArgumentException("Cache capacity");
        this.capacity = capacity;
    }

    public synchronized String cachedTail(String rawMember) {
        String member = GroupRealNameTailRules.trim(rawMember);
        if (!GroupRealNameTailRules.isSupportedQueryId(member)) return "";
        String value = names.get(member);
        if (value == null) return "";
        if (GroupRealNameTailRules.isLegacySingleTail(value)) {
            names.remove(member);
            revision++;
            return "";
        }
        return value;
    }

    public boolean hasTail(String member) {
        return !cachedTail(member).isEmpty();
    }

    /** Like the source, a newly returned single letter is removed on the next cache read. */
    public synchronized boolean saveTail(String rawMember, String rawName) {
        String member = GroupRealNameTailRules.trim(rawMember);
        if (!GroupRealNameTailRules.isSupportedQueryId(member)) return false;
        String name = GroupRealNameTailRules.normalizeMaskedName(rawName);
        if (name.isEmpty()) return false;
        String previous = names.put(member, name);
        if (names.size() > capacity) names.remove(names.entrySet().iterator().next().getKey());
        if (!name.equals(previous)) revision++;
        return true;
    }

    public synchronized int size() {
        return names.size();
    }

    public synchronized long weightBytes() {
        return BASE_WEIGHT_BYTES + (long) names.size() * ENTRY_WEIGHT_BYTES;
    }

    /** Changes when persistent content changes; reads that only affect LRU order do not count. */
    public synchronized long revision() {
        return revision;
    }

    public synchronized void clear() {
        if (!names.isEmpty()) {
            names.clear();
            revision++;
        }
    }

    /** Bounded modified UTF-8 preserves every source UTF-16 code unit, including lone surrogates. */
    public synchronized byte[] serialize() {
        if (names.values().removeIf(GroupRealNameTailRules::isLegacySingleTail)) revision++;
        try {
            // Each ID is ASCII (80 bytes), and each name is at most 64 modified-UTF chars (192 bytes).
            ByteArrayOutputStream buffer = new ByteArrayOutputStream(12 + names.size() * 276);
            DataOutputStream output = new DataOutputStream(buffer);
            output.writeInt(MAGIC);
            output.writeInt(VERSION);
            output.writeInt(names.size());
            for (Map.Entry<String, String> entry : names.entrySet()) {
                output.writeUTF(entry.getKey());
                output.writeUTF(entry.getValue());
            }
            output.flush();
            return buffer.toByteArray();
        } catch (IOException impossible) {
            throw new IllegalStateException("In-memory real-name encoding", impossible);
        }
    }

    /**
     * Atomic replacement: malformed/oversize input preserves existing names. Invalid/legacy records
     * in a well-formed bounded snapshot are discarded, as source cache reads discard those records.
     */
    public synchronized boolean restore(byte[] encoded) {
        if (encoded == null || encoded.length < 12 || encoded.length > MAX_SERIALIZED_BYTES) return false;
        LinkedHashMap<String, String> restored = new LinkedHashMap<>(16, 0.75f, true);
        try {
            DataInputStream input = new DataInputStream(new ByteArrayInputStream(encoded));
            if (input.readInt() != MAGIC || input.readInt() != VERSION) return false;
            int count = input.readInt();
            if (count < 0 || count > capacity) return false;
            for (int i = 0; i < count; i++) {
                String member = readBoundedUtf(input, GroupRealNameTailRules.MAX_MEMBER_LENGTH * 3);
                String rawName = readBoundedUtf(input, GroupRealNameTailRules.MAX_NAME_LENGTH * 3);
                String name = GroupRealNameTailRules.normalizeMaskedName(rawName);
                if (!GroupRealNameTailRules.isSupportedQueryId(member) || name.isEmpty()
                        || GroupRealNameTailRules.isLegacySingleTail(name)) continue;
                if (restored.putIfAbsent(GroupRealNameTailRules.trim(member), name) != null) return false;
            }
            if (input.available() != 0) return false;
        } catch (IOException malformed) {
            return false;
        }
        names.clear();
        names.putAll(restored);
        revision++;
        return true;
    }

    private static String readBoundedUtf(DataInputStream input, int maxBytes) throws IOException {
        int length = input.readUnsignedShort();
        if (length > maxBytes) throw new IOException("Real-name field length");
        byte[] field = new byte[length + 2];
        field[0] = (byte) (length >>> 8);
        field[1] = (byte) length;
        input.readFully(field, 2, length);
        return new DataInputStream(new ByteArrayInputStream(field)).readUTF();
    }
}
