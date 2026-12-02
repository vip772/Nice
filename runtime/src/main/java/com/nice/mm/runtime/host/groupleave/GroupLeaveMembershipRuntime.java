package com.nice.mm.runtime.host.groupleave;

import android.os.SystemClock;
import com.nice.mm.core.feature.FeatureContext;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.RejectedExecutionException;

/** Bounded membership diff state. Inputs are detached, complete committed database snapshots. */
public final class GroupLeaveMembershipRuntime implements AutoCloseable {
    public static final long WARMUP_MILLIS = 15_000L;
    private static final int MAX_GROUPS = 512, MAX_MEMBERS = 5000;
    private static final long MAX_RETAINED_BYTES = 6L * 1024 * 1024;
    private static final int MAX_GROUP_ID = 512, MAX_MEMBER_ID = 512, MAX_NICK = 4096;

    /** Immutable detached values; provider-produced snapshots are validated only once. */
    public static final class Snapshot {
        private final String groupId;
        private final List<String> memberIds;
        private final Map<String, String> groupNicknames, inviters;
        private final boolean complete, canonical;
        public Snapshot(String groupId, List<String> memberIds, Map<String, String> groupNicknames,
                        Map<String, String> inviters, boolean complete) {
            this(groupId, memberIds, groupNicknames, inviters, complete, false);
        }
        private Snapshot(String groupId, List<String> memberIds, Map<String, String> groupNicknames,
                         Map<String, String> inviters, boolean complete, boolean canonical) {
            this.groupId = groupId;
            this.memberIds = memberIds == null ? List.of() : List.copyOf(memberIds);
            this.groupNicknames = groupNicknames == null ? Map.of() : Map.copyOf(groupNicknames);
            this.inviters = inviters == null ? Map.of() : Map.copyOf(inviters);
            this.complete = complete;
            this.canonical = canonical;
        }
        public String groupId() { return groupId; }
        public List<String> memberIds() { return memberIds; }
        public Map<String, String> groupNicknames() { return groupNicknames; }
        public Map<String, String> inviters() { return inviters; }
        public boolean complete() { return complete; }
    }
    public enum Result { BASELINE, UNCHANGED, DIFF, WARMUP, INVALIDATED, IGNORED }
    public interface Listener {
        default void onMemberSnapshot(String groupId, List<String> members, Map<String, String> groupNicknames) { }
        default void onMemberLeft(String groupId, String memberId, String previousGroupNickname) { }
        default void onMemberJoined(String groupId, String memberId, String inviterId, String groupNickname) { }
        default void onRoomDataChanged(String groupId, Map<String, String> detachedInviters) { }
        default void onWarmup(String groupId) { }
    }
    private record State(Snapshot snapshot, long warmupUntil) { }

    private final FeatureContext feature;
    private final Listener listener;
    private final com.nice.mm.core.lifecycle.BudgetCache<String, State> snapshots;
    private final LinkedHashMap<String, Long> lru = new LinkedHashMap<>(32, .75f, true);
    private long retainedBytes;
    private boolean closed;

    public GroupLeaveMembershipRuntime(FeatureContext feature, Listener listener) throws Exception {
        this.feature = java.util.Objects.requireNonNull(feature);
        this.listener = java.util.Objects.requireNonNull(listener);
        snapshots = feature.cache();
        feature.own(this);
    }

    /** Preloaded snapshots establish a baseline but never start the new-room warmup. */
    public synchronized void preload(Snapshot snapshot) {
        if (!available()) return;
        Snapshot checked = validate(snapshot);
        if (checked == null || checked.memberIds().isEmpty() || get(checked.groupId()) != null) return;
        if (!store(checked.groupId(), new State(checked, 0L))) return;
        listener.onMemberSnapshot(checked.groupId(), checked.memberIds(), checked.groupNicknames());
    }

    /** Returns WARMUP when this observation must suppress member events and inviter flushing. */
    public synchronized Result observe(Snapshot snapshot) {
        if (!available()) return Result.IGNORED;
        Snapshot current = validate(snapshot);
        if (current == null || !current.complete() || current.memberIds().isEmpty()) {
            if (snapshot != null && validGroup(snapshot.groupId())) remove(snapshot.groupId());
            return Result.INVALIDATED;
        }
        long now = SystemClock.elapsedRealtime();
        State previous = get(current.groupId());
        if (previous == null) {
            if (!store(current.groupId(), new State(current, now + WARMUP_MILLIS))) return Result.INVALIDATED;
            listener.onMemberSnapshot(current.groupId(), current.memberIds(), current.groupNicknames());
            listener.onWarmup(current.groupId());
            return Result.BASELINE;
        }
        Set<String> remaining = new LinkedHashSet<>(current.memberIds());
        var left = new ArrayList<String>();
        for (String member : previous.snapshot().memberIds()) {
            if (!remaining.remove(member)) left.add(member);
        }
        var joined = new ArrayList<>(remaining);
        if (left.isEmpty() && joined.isEmpty()) {
            if (!store(current.groupId(), new State(current, previous.warmupUntil()))) return Result.INVALIDATED;
            listener.onMemberSnapshot(current.groupId(), current.memberIds(), current.groupNicknames());
            return Result.UNCHANGED;
        }
        boolean inWarmup = previous.warmupUntil() > now;
        boolean bulkPureJoin = left.isEmpty() && joined.size() >= 10;
        if (inWarmup || bulkPureJoin) {
            if (!store(current.groupId(), new State(current, now + WARMUP_MILLIS))) return Result.INVALIDATED;
            listener.onMemberSnapshot(current.groupId(), current.memberIds(), current.groupNicknames());
            listener.onWarmup(current.groupId());
            return Result.WARMUP;
        }
        // Publish the new baseline before callbacks so reentrant observations cannot duplicate events.
        if (!store(current.groupId(), new State(current, 0L))) return Result.INVALIDATED;
        listener.onMemberSnapshot(current.groupId(), current.memberIds(), current.groupNicknames());
        for (String member : left) {
            String oldNick = previous.snapshot().groupNicknames().getOrDefault(member, "");
            listener.onMemberLeft(current.groupId(), member, oldNick);
        }
        for (String member : joined) {
            String inviter = current.inviters().getOrDefault(member, "");
            String nick = current.groupNicknames().getOrDefault(member, "");
            listener.onMemberJoined(current.groupId(), member, inviter, nick);
        }
        return Result.DIFF;
    }

    /** Roomdata-only updates flush pending inviter details but never become membership diffs. */
    public synchronized Result roomDataChanged(Snapshot snapshot) {
        if (!available()) return Result.IGNORED;
        Snapshot current = validate(snapshot);
        if (current == null || !current.complete() || current.memberIds().isEmpty()) {
            if (snapshot != null && validGroup(snapshot.groupId())) remove(snapshot.groupId());
            return Result.INVALIDATED;
        }
        State previous = get(current.groupId());
        if (previous == null) {
            if (!store(current.groupId(), new State(current,
                    SystemClock.elapsedRealtime() + WARMUP_MILLIS))) return Result.INVALIDATED;
            listener.onMemberSnapshot(current.groupId(), current.memberIds(), current.groupNicknames());
            listener.onWarmup(current.groupId());
            return Result.BASELINE;
        }
        Set<String> oldMembers = new LinkedHashSet<>(previous.snapshot().memberIds());
        if (oldMembers.size() != current.memberIds().size() || !oldMembers.containsAll(current.memberIds())) {
            // Membership changed without a corresponding memberlist signal. Do not infer a diff.
            if (!store(current.groupId(), new State(current,
                    SystemClock.elapsedRealtime() + WARMUP_MILLIS))) return Result.INVALIDATED;
            listener.onMemberSnapshot(current.groupId(), current.memberIds(), current.groupNicknames());
            listener.onWarmup(current.groupId());
            return Result.WARMUP;
        }
        if (!store(current.groupId(), new State(current, previous.warmupUntil()))) return Result.INVALIDATED;
        listener.onMemberSnapshot(current.groupId(), current.memberIds(), current.groupNicknames());
        if (previous.warmupUntil() <= SystemClock.elapsedRealtime()) {
            listener.onRoomDataChanged(current.groupId(), current.inviters());
            return Result.UNCHANGED;
        }
        listener.onWarmup(current.groupId());
        return Result.WARMUP;
    }

    /** Missing/deleted groups are forgotten without synthesizing leave events. */
    public synchronized void invalidate(String groupId) { if (validGroup(groupId)) remove(groupId); }
    public synchronized boolean hasBaseline(String groupId) { return validGroup(groupId) && get(groupId) != null; }
    public synchronized void removeAbsent(Set<String> liveGroups) {
        if (!available() || liveGroups == null) return;
        for (String group : new ArrayList<>(lru.keySet())) if (!liveGroups.contains(group)) remove(group);
    }

    private boolean available() { return !closed && feature.isActive(); }
    private static Snapshot validate(Snapshot snapshot) {
        if (snapshot == null || !snapshot.complete()) return null;
        return snapshot.canonical ? snapshot : canonicalSnapshot(snapshot.groupId(), snapshot.memberIds(),
                snapshot.groupNicknames(), snapshot.inviters());
    }
    /** One canonical factory for the provider and detached external observations. */
    static Snapshot canonicalSnapshot(String group, List<String> memberIds,
                                      Map<String, String> groupNicknames, Map<String, String> sourceInviters) {
        if (!validGroup(group) || memberIds == null || groupNicknames == null || sourceInviters == null
                || memberIds.size() > MAX_MEMBERS || groupNicknames.size() > MAX_MEMBERS
                || sourceInviters.size() > MAX_MEMBERS) return null;
        var members = new LinkedHashSet<String>();
        for (String member : memberIds) if (!validMember(member) || !members.add(member)) return null;
        var nicks = new LinkedHashMap<String, String>();
        for (var entry : groupNicknames.entrySet()) {
            if (!members.contains(entry.getKey()) || !validName(entry.getValue(), MAX_NICK)) return null;
            if (!entry.getValue().isBlank()) nicks.put(entry.getKey(), entry.getValue());
        }
        var inviters = new LinkedHashMap<String, String>();
        for (var entry : sourceInviters.entrySet()) {
            if (!members.contains(entry.getKey()) || entry.getValue() == null) return null;
            if (entry.getValue().isBlank()) continue;
            if (!validMember(entry.getValue())) return null;
            if (!entry.getKey().equals(entry.getValue())) inviters.put(entry.getKey(), entry.getValue());
        }
        Snapshot result = new Snapshot(group, memberIds, nicks, inviters, true, true);
        try { weight(result); return result; }
        catch (RejectedExecutionException overweight) { return null; }
    }
    private static boolean validGroup(String value) {
        return value != null && value.length() <= MAX_GROUP_ID
                && (value.endsWith("@chatroom") || value.endsWith("@im.chatroom"));
    }
    private static boolean validMember(String value) {
        return value != null && !value.isBlank() && value.length() <= MAX_MEMBER_ID && value.indexOf('\u0000') < 0;
    }
    private static boolean validName(String value, int max) {
        return value != null && value.length() <= max && value.indexOf('\u0000') < 0;
    }
    private State get(String key) {
        State value = snapshots.get(key);
        if (value != null) lru.get(key);
        return value;
    }

    private boolean store(String key, State value) {
        final long weight;
        try { weight = weight(value.snapshot()); }
        catch (RuntimeException | Error capacity) {
            remove(key);
            feature.report(capacity);
            return false;
        }
        if (weight > MAX_RETAINED_BYTES) {
            remove(key);
            feature.report(new RejectedExecutionException("Membership snapshot exceeds aggregate state budget"));
            return false;
        }
        State previous = snapshots.get(key);
        if (previous != null) {
            remove(key);
        }
        while (lru.size() >= MAX_GROUPS || retainedBytes > MAX_RETAINED_BYTES - weight) {
            if (lru.isEmpty()) {
                feature.report(new RejectedExecutionException("Membership state admission unavailable"));
                return false;
            }
            String evictedKey = lru.keySet().iterator().next();
            remove(evictedKey);
        }
        try {
            snapshots.put(key, value, weight);
            lru.put(key, weight);
            retainedBytes += weight;
            return true;
        } catch (Exception | Error failure) {
            remove(key);
            feature.report(failure);
            return false;
        }
    }
    private static long weight(Snapshot snapshot) {
        long bytes = 256L + 2L * snapshot.groupId().length();
        for (String member : snapshot.memberIds()) {
            bytes += 112L + 2L * member.length();
            String nick = snapshot.groupNicknames().get(member), inviter = snapshot.inviters().get(member);
            if (nick != null) bytes += 2L * nick.length();
            if (inviter != null) bytes += 2L * inviter.length();
            if (bytes > 3L * 1024 * 1024) throw new RejectedExecutionException("Membership snapshot exceeds state budget");
        }
        return bytes;
    }
    private void remove(String key) {
        Long weight = lru.remove(key);
        try { snapshots.remove(key); }
        catch (Exception failure) { feature.report(failure); }
        if (weight != null) retainedBytes = Math.max(0L, retainedBytes - weight);
    }
    @Override public synchronized void close() {
        if (closed) return;
        closed = true;
        lru.clear();
        retainedBytes = 0;
        snapshots.close();
    }
}
