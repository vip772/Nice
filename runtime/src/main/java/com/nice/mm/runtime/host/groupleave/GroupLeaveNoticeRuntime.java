package com.nice.mm.runtime.host.groupleave;

import android.app.Application;
import android.content.ContentResolver;
import android.database.Cursor;
import android.os.Bundle;
import android.os.Looper;
import android.os.SystemClock;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.feature.GroupLeaveMonitorSettings;
import com.nice.mm.core.host.HostReflection;
import com.nice.mm.runtime.config.ConfigStore;
import com.nice.mm.runtime.host.HostDirectory;
import com.nice.mm.runtime.host.HostDomains;
import com.nice.mm.runtime.platform.LocalSystemMessages;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.RejectedExecutionException;

/**
 * Worker-only detached membership events. The membership adapter serializes calls; no native
 * message, room, member, database or Activity object is retained by this runtime.
 */
public final class GroupLeaveNoticeRuntime implements AutoCloseable {
    public static final long RETAINED_BYTES = 384L * 1024;
    private static final long DEDUP_MS = 5000, OBSERVED_MS = 120000, PENDING_MS = 120000;
    private static final int MAX_STATE_ITEMS = 2048;
    private final FeatureContext feature;
    private final ContentResolver resolver;
    private final HostDirectory directory;
    private final Method query;
    private final LocalSystemMessages messages;
    private final String account, leaveTemplate, inviteTemplate, color, countEpoch;
    private final boolean leaveEnabled, inviteEnabled, specific;
    private final Set<String> groups;
    private final LinkedHashMap<String, Item> state = new LinkedHashMap<>();
    private long retained;
    private boolean closed;

    private record Item(Object value, long weight) { }
    private record Name(String group, String observed, long expiresAt) { }
    private record Pending(int count, long updatedAt) { }
    @FunctionalInterface private interface Operation { void run() throws Exception; }

    public GroupLeaveNoticeRuntime(FeatureContext feature, Application application) throws Exception {
        requireWorker();
        this.feature = feature;
        resolver = application.getContentResolver();
        leaveEnabled = feature.setting(GroupLeaveMonitorSettings.ENABLED);
        inviteEnabled = feature.setting(GroupLeaveMonitorSettings.INVITE_DETAIL_ENABLE);
        countEpoch = feature.setting(GroupLeaveMonitorSettings.COUNT_EPOCH);
        leaveTemplate = feature.setting(GroupLeaveMonitorSettings.LEAVE_NOTICE_TEXT);
        inviteTemplate = feature.setting(GroupLeaveMonitorSettings.INVITE_NOTICE_TEXT);
        color = GroupLeaveLinksRuntime.cleanColor(feature.setting(GroupLeaveMonitorSettings.WXID_COLOR));
        specific = "specific".equals(feature.setting(GroupLeaveMonitorSettings.NOTICE_SCOPE));
        var selected = new java.util.HashSet<String>();
        for (String value : feature.setting(GroupLeaveMonitorSettings.NOTICE_GROUPS).split("[|,]"))
            if (!value.isBlank()) selected.add(value.trim());
        groups = Set.copyOf(selected);
        directory = feature.capability(HostDomains.DIRECTORY).get();
        account = directory.account();
        query = HostReflection.findMethod(directory.databaseIdentity().getClass(), "B", String.class, String[].class);
        if (query.getReturnType() != Cursor.class) throw new NoSuchMethodException("Notice directory query signature");
        feature.listen(() -> this);
        var reservation = feature.<String, Object>cache();
        reservation.put("notice-state", state, RETAINED_BYTES);
        messages = leaveEnabled || inviteEnabled ? new LocalSystemMessages(feature, application.getClassLoader()) : null;
        if (messages != null) new GroupLeaveLinksRuntime(feature, application);
    }

    /** Preload aligned room nicknames before a removal can delete native roomdata. */
    public void onMemberSnapshot(String room, List<String> members, Map<String, String> roomNicknames) {
        execute(() -> {
            room(room);
            if (members == null || members.size() > 5000 || roomNicknames == null)
                throw new IllegalArgumentException("Notice member snapshot capacity");
            for (String member : members) {
                String name = roomNicknames.get(member);
                if (name != null && !name.isBlank()) rememberGroupName(room, member, name);
            }
        });
    }

    public void rememberMemberDisplay(String room, String member, String groupNickname) {
        execute(() -> rememberGroupName(room, member, groupNickname));
    }

    /** Bounded observed invitation name used by automatic reply fallback. */
    public String observedMemberName(String room, String member) {
        requireWorker();
        identities(room, member);
        if (!feature.isActive()) return "";
        synchronized (this) { if (closed) return ""; }
        Name cached = get(key("name", room, member), Name.class);
        return cached != null && cached.expiresAt() >= SystemClock.elapsedRealtime() ? cached.observed() : "";
    }

    private void rememberGroupName(String room, String member, String groupNickname) {
        identities(room, member);
        String group = cleanName(groupNickname, member);
        if (group.isEmpty()) return;
        String key = key("name", room, member);
        Name current = get(key, Name.class);
        Name next = new Name(group, current == null ? "" : current.observed(), current == null ? 0 : current.expiresAt());
        put(key, next, 144L + 2L * (group.length() + next.observed().length()));
    }

    public void onMemberLeft(String room, String member) {
        execute(() -> {
            identities(room, member);
            if (!leaveEnabled || !inScope(room)) return;
            long elapsed = SystemClock.elapsedRealtime();
            expire(elapsed);
            String dedup = key("left", room, member);
            Long previous = get(dedup, Long.class);
            if (previous != null && elapsed - previous <= DEDUP_MS) return;
            requireAccount();
            GroupLeaveNoticeText.MemberDisplay display = display(room, member, elapsed);
            String content = GroupLeaveNoticeText.leave(leaveTemplate, color, directory.groupTitle(room), display, System.currentTimeMillis());
            put(dedup, elapsed, 80);
            long inserted = messages.insert(room, content, System.currentTimeMillis(), "Nice_group_leave_" + member + "_" + elapsed);
            if (inserted <= 0) throw new IllegalStateException("Local leave notice not stored");
        });
    }

    /** Only roomdata supplies inviter identities; unresolved additions retain their pending count. */
    public void onMemberJoined(String room, String invitee, String inviter) {
        execute(() -> {
            identities(room, invitee);
            long elapsed = SystemClock.elapsedRealtime();
            expire(elapsed);
            if (GroupLeaveNoticeText.validMember(room, inviter) && !invitee.equals(inviter)) {
                completeInvite(room, invitee, inviter, 1, elapsed);
                return;
            }
            String pendingKey = key("pending", room, invitee);
            Pending old = get(pendingKey, Pending.class);
            int count = old == null ? 1 : Math.addExact(old.count(), 1);
            put(pendingKey, new Pending(count, elapsed), 96);
        });
    }

    /** The adapter passes only the detached member-to-inviter entries decoded from current roomdata. */
    public void onRoomDataChanged(String room, Map<String, String> inviters) {
        execute(() -> {
            room(room);
            if (inviters == null || inviters.size() > 5000) throw new IllegalArgumentException("Notice inviter snapshot capacity");
            long elapsed = SystemClock.elapsedRealtime();
            expire(elapsed);
            for (String pendingKey : keys("pending|" + room + "|")) {
                String invitee = pendingKey.substring(pendingKey.lastIndexOf('|') + 1);
                String inviter = inviters.get(invitee);
                if (!GroupLeaveNoticeText.validMember(room, inviter) || invitee.equals(inviter)) continue;
                Pending pending = get(pendingKey, Pending.class);
                if (pending == null) continue;
                // Remove before IPC: an unknown persistence reply must not replay the increment.
                remove(pendingKey);
                completeInvite(room, invitee, inviter, pending.count(), elapsed);
            }
        });
    }

    /** Clears unresolved additions during the source's new-room/bulk snapshot warmup. */
    public void clearPendingInviteDetails(String room) {
        execute(() -> {
            room(room);
            for (String pendingKey : keys("pending|" + room + "|")) remove(pendingKey);
        });
    }
    public void clearPending(String room) { clearPendingInviteDetails(room); }

    /** Only the shared AddMsg system-message allowlist may call this with detached strings. */
    public void onObservedInviteMessage(String room, String sender, String content, String xml) {
        execute(() -> {
            room(room);
            if (content == null || xml == null || content.length() > GroupLeaveNoticeText.MAX_TEXT || xml.length() > GroupLeaveNoticeText.MAX_TEXT)
                throw new IllegalArgumentException("Invitation source capacity");
            String raw = content + '\n' + xml;
            if (!GroupLeaveNoticeText.looksLikeJoin(raw)) return;
            long elapsed = SystemClock.elapsedRealtime();
            expire(elapsed);
            List<GroupLeaveNoticeText.InviteMember> members = GroupLeaveNoticeText.members(room, content, xml);
            boolean nameCapacityRejected = false;
            for (GroupLeaveNoticeText.InviteMember member : members)
                if (!rememberObservedName(room, member, elapsed)) nameCapacityRejected = true;
            // Name-cache capacity is per item; keep checking smaller later names and report once.
            if (nameCapacityRejected) feature.report(new RejectedExecutionException("Notice state capacity"));
            // Source behavior: observed messages supply names only. Inviter/count resolution
            // stays exclusively on real membership additions and later roomdata updates.
        });
    }

    private void completeInvite(String room, String invitee, String inviter, int delta, long elapsed) throws Exception {
        identities(room, invitee);
        if (!GroupLeaveNoticeText.validMember(room, inviter) || invitee.equals(inviter)) return;
        requireAccount();
        Bundle request = new Bundle();
        request.putString("account", account);
        request.putString("room", room);
        request.putString("inviter", inviter);
        request.putInt("delta", delta);
        request.putString("epoch", countEpoch);
        if (!feature.isActive()) return;
        Bundle reply = resolver.call(ConfigStore.URI, "group-leave-invite-count", null, request);
        if (!feature.isActive()) return;
        if (reply == null || !reply.getBoolean("ok", false))
            throw new IllegalStateException("Invitation count persistence unacknowledged");
        // Removal rotates the snapshot epoch; old-generation callbacks acknowledge without replay.
        if (!reply.getBoolean("tracked", true)) return;
        if (reply.getInt("count", 0) < 1)
            throw new IllegalStateException("Invitation count persistence unacknowledged");
        if (!inviteEnabled || !inScope(room)) return;
        requireAccount();
        String content = GroupLeaveNoticeText.invite(inviteTemplate, color, directory.groupTitle(room),
                display(room, inviter, elapsed), display(room, invitee, elapsed), reply.getInt("count"), System.currentTimeMillis());
        long inserted = messages.insert(room, content, System.currentTimeMillis(), "Nice_group_invite_" + invitee + "_" + elapsed);
        if (inserted <= 0) throw new IllegalStateException("Local invitation notice not stored");
    }
    private GroupLeaveNoticeText.MemberDisplay display(String room, String member, long elapsed) throws Exception {
        String nickname = "", remark = "";
        Object db = directory.databaseIdentity();
        try (Cursor cursor = (Cursor) HostReflection.invoke(query, db,
                "SELECT substr(nickname,1,4097),substr(conRemark,1,4097) FROM rcontact WHERE username=? LIMIT 1", new String[]{member})) {
            if (cursor != null && cursor.moveToFirst()) {
                nickname = cleanName(cursor.isNull(0) ? "" : cursor.getString(0), member);
                remark = cleanName(cursor.isNull(1) ? "" : cursor.getString(1), member);
            }
        }
        Name cached = get(key("name", room, member), Name.class);
        String group = cached == null ? "" : cached.group();
        if (group.isEmpty() && cached != null && cached.expiresAt() >= elapsed) group = cached.observed();
        if (group.isEmpty()) {
            String fresh = directory.memberDisplayName(room, member);
            if (!fresh.equals(member) && !fresh.equals(nickname) && !fresh.equals(remark)) group = fresh;
        }
        return new GroupLeaveNoticeText.MemberDisplay(group, nickname, remark, member);
    }
    private boolean rememberObservedName(String room, GroupLeaveNoticeText.InviteMember member, long elapsed) throws Exception {
        String value = cleanName(member.name(), member.member());
        if (value.isEmpty()) return true;
        String nameKey = key("name", room, member.member());
        Name old = get(nameKey, Name.class);
        Name next = new Name(old == null ? "" : old.group(), value, elapsed + OBSERVED_MS);
        return putObservedName(nameKey, next, 144L + 2L * (next.group().length() + value.length()));
    }
    private synchronized boolean putObservedName(String key, Name value, long payloadBytes) {
        if (closed || !feature.isActive()) throw new RejectedExecutionException("Notice generation closed");
        long weight = 96L + 2L * key.length() + payloadBytes;
        Item old = state.get(key);
        long next = retained - (old == null ? 0 : old.weight()) + weight;
        if (next > RETAINED_BYTES || old == null && state.size() == MAX_STATE_ITEMS) return false;
        state.put(key, new Item(value, weight));
        retained = next;
        return true;
    }
    private void requireAccount() throws Exception {
        if (!feature.isActive()) throw new RejectedExecutionException("Notice generation closed");
        if (!account.equals(directory.account())) {
            feature.requestReinstallation();
            throw new RejectedExecutionException("Notice account changed");
        }
    }
    private boolean inScope(String room) { return !specific || groups.contains(room); }
    private void execute(Operation operation) {
        requireWorker();
        if (!feature.isActive()) return;
        synchronized (this) { if (closed) return; }
        try { operation.run(); }
        catch (Exception failure) { feature.report(failure); }
    }
    private static void requireWorker() {
        if (Looper.myLooper() == Looper.getMainLooper()) throw new RejectedExecutionException("Notice events require worker");
    }
    private static String cleanName(String value, String member) {
        if (value == null) return "";
        String clean = value.trim();
        if (clean.length() > 4096) throw new IllegalArgumentException("Notice name capacity");
        return clean.equals(member) || clean.equals("null") ? "" : clean;
    }
    private static void room(String room) {
        if (!GroupLeaveNoticeText.validRoom(room)) throw new IllegalArgumentException("Notice room identity");
    }
    private static void identities(String room, String member) {
        room(room);
        if (!GroupLeaveNoticeText.validMember(room, member)) throw new IllegalArgumentException("Notice member identity");
    }
    private static String key(String type, String room, String member) { return type + '|' + room + '|' + member; }
    private synchronized <T> T get(String key, Class<T> type) {
        Item value = state.get(key);
        return value == null ? null : type.cast(value.value());
    }
    private synchronized void put(String key, Object value, long payloadBytes) {
        if (closed || !feature.isActive()) throw new RejectedExecutionException("Notice generation closed");
        long weight = 96L + 2L * key.length() + payloadBytes;
        Item old = state.get(key);
        long next = retained - (old == null ? 0 : old.weight()) + weight;
        if (next > RETAINED_BYTES || old == null && state.size() == MAX_STATE_ITEMS)
            throw new RejectedExecutionException("Notice state capacity");
        state.put(key, new Item(value, weight));
        retained = next;
    }
    private synchronized void remove(String key) {
        Item value = state.remove(key);
        if (value != null) retained -= value.weight();
    }
    private synchronized List<String> keys(String prefix) {
        var keys = new ArrayList<String>();
        for (String key : state.keySet()) if (key.startsWith(prefix)) keys.add(key);
        return keys;
    }
    private synchronized void expire(long now) {
        var items = state.entrySet().iterator();
        while (items.hasNext()) {
            var entry = items.next();
            Object value = entry.getValue().value();
            boolean expired = value instanceof Long time && now - time > DEDUP_MS
                    || value instanceof Pending pending && now - pending.updatedAt() > PENDING_MS;
            if (value instanceof Name name && name.expiresAt() > 0 && now > name.expiresAt()) {
                if (name.group().isEmpty()) expired = true;
                else {
                    long released = 2L * name.observed().length();
                    retained -= released;
                    entry.setValue(new Item(new Name(name.group(), "", 0), entry.getValue().weight() - released));
                }
            }
            if (expired) { retained -= entry.getValue().weight(); items.remove(); }
        }
    }
    @Override public synchronized void close() { closed = true; state.clear(); retained = 0; }
}
