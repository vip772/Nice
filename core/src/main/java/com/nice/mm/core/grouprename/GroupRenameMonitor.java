package com.nice.mm.core.grouprename;

import com.nice.mm.core.membertitle.MemberTitleModel;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.RejectedExecutionException;

/** Source snapshot comparison, warmup, bulk suppression and local-insert dedup; worker confined. */
public final class GroupRenameMonitor {
    public static final long WARMUP_MS = 15000;
    public static final long DEDUP_MS = 5000;
    public static final int BULK_THRESHOLD = 10;
    public static final long SNAPSHOT_BYTES = 8L * 1024 * 1024;
    public static final int MAX_RECENT = 256;
    public record Rename(String memberId, String oldName, String newName) { }
    private record Snapshot(Set<String> members, Map<String, String> names, long weight) { }
    private record InsertKey(String group, Rename rename) { }
    private final Map<String, Snapshot> snapshots = new LinkedHashMap<>();
    private final Map<String, Long> warmups = new LinkedHashMap<>();
    private final Map<InsertKey, Long> recent = new LinkedHashMap<>();
    private long bytes;
    private boolean closed;

    public void preload(String room, Set<String> members, Map<String, String> names) {
        if (closed || members.isEmpty() || snapshots.containsKey(room)) return;
        store(room, members, names);
    }
    public List<Rename> change(String room, Set<String> members, Map<String, String> names,
                               boolean memberListChanged, boolean roomDataChanged, long now) {
        if (closed || !memberListChanged && !roomDataChanged || members.isEmpty()) return List.of();
        Snapshot previous = snapshots.get(room);
        Map<String, String> previousNames = previous == null || names.isEmpty() ? null : previous.names();
        Set<String> previousMembers = previous == null ? null : previous.members();
        // Source only replaces members on a memberlist write; roomdata-only writes retain its baseline.
        Set<String> baseline = memberListChanged || previous == null ? members : previous.members();
        Map<String, String> nextNames = names.isEmpty() && previous != null ? previous.names() : names;
        store(room, baseline, nextNames);
        int joined = 0, left = 0;
        if (previousMembers != null) {
            for (String member : members) if (!previousMembers.contains(member)) joined++;
            for (String member : previousMembers) if (!members.contains(member)) left++;
        }
        Long until = warmups.get(room);
        boolean warming = until != null && now <= until;
        if (until != null && !warming) warmups.remove(room);
        boolean bulk = left == 0 && joined >= BULK_THRESHOLD;
        List<Rename> result = new ArrayList<>();
        if (!warming && !bulk && !names.isEmpty() && previousNames != null && !previousNames.isEmpty() && previousMembers != null) {
            for (String member : previousMembers) {
                if (!members.contains(member)) continue;
                String oldName = trim(previousNames.get(member));
                String newName = trim(names.get(member));
                if (!oldName.equals(newName)) result.add(new Rename(member, oldName, newName));
            }
        }
        if (previousMembers == null || memberListChanged && bulk) warmups.put(room, now + WARMUP_MS);
        return result.size() >= BULK_THRESHOLD ? List.of() : List.copyOf(result);
    }
    /** As in source, admitted keys are recorded before the native insertion attempt. */
    public boolean admitInsert(String room, Rename rename, long now) {
        if (closed) return false;
        if (recent.size() >= 128) recent.entrySet().removeIf(entry -> now - entry.getValue() > DEDUP_MS);
        InsertKey key = new InsertKey(room, rename);
        Long previous = recent.get(key);
        if (previous != null && now - previous < DEDUP_MS) return false;
        if (previous == null && recent.size() >= MAX_RECENT) throw new RejectedExecutionException("Rename dedup capacity");
        recent.put(key, now); return true;
    }
    private void store(String room, Set<String> members, Map<String, String> names) {
        if (!GroupRenameConfig.isGroup(room) || members.size() > 4096 || names.size() > 4096)
            throw new RejectedExecutionException("Rename room capacity");
        long weight = 512L + room.length() * 2L;
        for (String member : members) {
            if (member.isEmpty() || member.length() > 512) throw new IllegalArgumentException("Rename member capacity");
            weight += 128L + member.length() * 2L;
        }
        for (Map.Entry<String, String> entry : names.entrySet()) {
            if (entry.getKey().length() > 512 || entry.getValue().length() > 4096)
                throw new RejectedExecutionException("Rename nickname capacity");
            weight += 128L + 2L * (entry.getKey().length() + entry.getValue().length());
        }
        Snapshot previous = snapshots.get(room);
        long next = bytes + weight - (previous == null ? 0 : previous.weight());
        if (next > SNAPSHOT_BYTES || previous == null && snapshots.size() >= GroupRenameConfig.MAX_GROUPS)
            throw new RejectedExecutionException("Rename snapshot capacity");
        snapshots.put(room, new Snapshot(java.util.Collections.unmodifiableSet(new LinkedHashSet<>(members)),
                java.util.Collections.unmodifiableMap(new LinkedHashMap<>(names)), weight));
        bytes = next;
    }
    public long weight() { return bytes; }
    public int roomCount() { return snapshots.size(); }
    public void close() { closed = true; snapshots.clear(); warmups.clear(); recent.clear(); bytes = 0; }
    private static String trim(String value) { return MemberTitleModel.trimWhitespace(value == null ? "" : value); }
}
