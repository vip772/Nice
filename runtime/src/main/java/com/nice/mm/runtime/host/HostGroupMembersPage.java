package com.nice.mm.runtime.host;

import android.os.Bundle;
import android.os.ResultReceiver;
import android.os.SystemClock;
import com.nice.mm.core.host.HostProfile;
import com.nice.mm.core.lifecycle.SharedTasks;
import com.nice.mm.core.lifecycle.TaskOwner;
import com.nice.mm.runtime.config.CustomNotificationGroupMembersProtocol;
import com.nice.mm.runtime.config.ContactDirectoryProtocol;
import java.lang.ref.WeakReference;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Dedicated read-only group-member transport for custom notification rules.
 * Each page revalidates account/database and the ordered membership fingerprint.
 * Sessions retain only bounded identity metadata, a digest and a weak database identity.
 */
public final class HostGroupMembersPage implements AutoCloseable {
    // A reply may enqueue the next page before its sending task returns: one running + one queued.
    private static final int MAX_PENDING_REQUESTS = 2;
    private final SharedTasks tasks = new SharedTasks(1, 1, 1);
    private final TaskOwner owner = tasks.open("settings.custom_notification.members", MAX_PENDING_REQUESTS, ignored -> { });
    private final ClassLoader loader;
    private final HostProfile profile;
    private final AtomicBoolean closed = new AtomicBoolean();
    private final Map<String, Session> sessions = new HashMap<>();
    // Guarded by sessions; cancellation keeps its task charged until that worker actually exits.
    private final List<PendingRequest> pending = new ArrayList<>(MAX_PENDING_REQUESTS);
    private volatile HostDirectory directory;

    private static final class PendingRequest {
        final String session;
        final String token;
        final AtomicBoolean cancelled = new AtomicBoolean();
        PendingRequest(String session, String token) { this.session = session; this.token = token; }
    }

    private static final class Session {
        final String token;
        final String group;
        final String account;
        final WeakReference<Object> database;
        final byte[] fingerprint;
        final int total;
        int nextOffset;
        long touchedAt;

        Session(String token, String group, String account, Object database, Snapshot snapshot, long now) {
            this.token = token;
            this.group = group;
            this.account = account;
            this.database = new WeakReference<>(database);
            this.fingerprint = snapshot.fingerprint();
            this.total = snapshot.total();
            this.touchedAt = now;
        }
    }

    /** The list exists only for one worker call; no second full member-list copy is made. */
    private record Snapshot(List<String> members, byte[] fingerprint, int total) { }

    public HostGroupMembersPage(ClassLoader loader) { this(loader, HostProfile.V8078_3180); }

    public HostGroupMembersPage(ClassLoader loader, HostProfile profile) {
        this.loader = loader;
        this.profile = profile;
    }

    @SuppressWarnings("deprecation")
    public void request(Bundle data) {
        ResultReceiver reply = data == null ? null : data.getParcelable("reply");
        if (reply == null || closed.get()) return;
        if (data.getInt("version") != CustomNotificationGroupMembersProtocol.VERSION) {
            reply.send(1, null);
            return;
        }
        String session = data.getString("session", "");
        String group = data.getString("group", "");
        String token = data.getString("token", "");
        String account = data.getString("account", "");
        int offset = data.getInt("offset", 0);
        boolean verify = data.getBoolean("verify");
        boolean close = data.getBoolean("close");
        if (!CustomNotificationGroupMembersProtocol.validSession(session) || token == null || account == null ||
                (!close && !CustomNotificationGroupMembersProtocol.validGroup(group)) ||
                offset < 0 || offset > CustomNotificationGroupMembersProtocol.MAX_GROUP_MEMBERS ||
                (!token.isEmpty() && !CustomNotificationGroupMembersProtocol.validToken(token)) ||
                (!account.isEmpty() && !CustomNotificationGroupMembersProtocol.validMember(account))) {
            reply.send(1, null);
            return;
        }
        // Close only touches <=4 sessions and <=2 pending identities. It must not compete
        // with the old reply and the replacement page for the single worker queue position.
        if (close) {
            closeSession(session, token);
            if (!closed.get()) reply.send(0, null);
            return;
        }
        PendingRequest request = new PendingRequest(session, token);
        boolean admitted;
        synchronized (sessions) {
            admitted = !closed.get() && pending.size() < MAX_PENDING_REQUESTS;
            if (admitted) pending.add(request);
        }
        if (!admitted) {
            if (!closed.get()) reply.send(1, null);
            return;
        }
        try {
            owner.submit(() -> {
                try {
                    if (!current(request)) return;
                    expireSessions();
                    if (verify) verifySession(session, token, group, account, reply, request);
                    else page(session, token, group, account, offset, reply, request);
                } catch (Exception failure) {
                    if (current(request)) reply.send(1, null);
                } finally {
                    synchronized (sessions) { pending.remove(request); }
                }
            });
        } catch (RuntimeException rejected) {
            synchronized (sessions) { pending.remove(request); }
            if (current(request)) reply.send(1, null);
        }
    }

    private boolean current(PendingRequest request) { return !closed.get() && !request.cancelled.get(); }

    private void page(String sessionId, String token, String group, String expectedAccount, int offset,
                      ResultReceiver reply, PendingRequest request) throws Exception {
        HostDirectory host = directory();
        String account = host.account();
        Object database = host.databaseIdentity();
        if (!CustomNotificationGroupMembersProtocol.validMember(account) ||
                !expectedAccount.isEmpty() && !expectedAccount.equals(account))
            throw new IllegalStateException("Group member account changed");
        Session session = null;
        if (token.isEmpty()) {
            if (offset != 0) throw new IllegalArgumentException("Group member page must start at zero");
            synchronized (sessions) {
                if (sessions.containsKey(sessionId)) throw new IllegalStateException("Group member session exists");
                if (sessions.size() >= CustomNotificationGroupMembersProtocol.MAX_SESSIONS)
                    throw new java.util.concurrent.RejectedExecutionException("Group member sessions full");
            }
        } else {
            synchronized (sessions) { session = sessions.get(sessionId); }
            if (!matches(session, token, group, account, database) || offset != session.nextOffset)
                throw new IllegalStateException("Group member session changed");
        }
        try {
            Snapshot snapshot = snapshot(host, group, request);
            if (session != null && !matches(snapshot, session))
                throw new IllegalStateException("Group member list changed");
            if (offset > snapshot.total()) throw new IllegalArgumentException("Group member offset");
            int limit = Math.min(CustomNotificationGroupMembersProtocol.MAX_PAGE_ITEMS, snapshot.total() - offset);
            ArrayList<Bundle> rows = new ArrayList<>(limit);
            ArrayList<String> pageIds = new ArrayList<>(limit);
            int position = 0;
            for (String id : snapshot.members()) {
                if (id == null || id.isBlank()) continue;
                if (position++ < offset) continue;
                if (pageIds.size() == limit) break;
                pageIds.add(id);
            }
            Map<String, ArrayList<String>> pageAliases = host.contactSearchAliases(pageIds);
            int bytes = 4096;
            for (String id : pageIds) {
                if (!current(request)) return;
                String name;
                try { name = host.memberDisplayName(group, id); }
                catch (Exception unavailable) { name = id; }
                name = boundedName(name, id);
                ArrayList<String> aliases = pageAliases.getOrDefault(id, new ArrayList<>());
                int rowBytes = ContactDirectoryProtocol.notificationRowBytes(id, name, "", aliases);
                if (bytes + rowBytes > CustomNotificationGroupMembersProtocol.MAX_PAGE_BYTES) break;
                Bundle row = new Bundle();
                row.putString("id", id);
                row.putString("name", name);
                row.putStringArrayList(CustomNotificationGroupMembersProtocol.SEARCH_ALIASES, aliases);
                rows.add(row);
                bytes += rowBytes;
            }
            if (limit > 0 && rows.isEmpty()) throw new IllegalStateException("Group member page capacity");
            int end = offset + rows.size();
            if (!account.equals(host.account()) || database != host.databaseIdentity())
                throw new IllegalStateException("Group member account changed");
            if (!current(request)) return;
            if (session == null) session = new Session(UUID.randomUUID().toString(), group, account, database,
                    snapshot, SystemClock.elapsedRealtime());
            synchronized (sessions) {
                if (!current(request)) return;
                Session existing = sessions.get(sessionId);
                if (token.isEmpty()) {
                    if (existing != null || sessions.size() >= CustomNotificationGroupMembersProtocol.MAX_SESSIONS)
                        throw new IllegalStateException("Group member session unavailable");
                    sessions.put(sessionId, session);
                } else if (existing != session) throw new IllegalStateException("Group member session expired");
                session.nextOffset = end;
                session.touchedAt = SystemClock.elapsedRealtime();
            }
            Bundle result = identity(sessionId, session);
            result.putInt("offset", offset);
            result.putInt("next", end);
            result.putInt("total", snapshot.total());
            result.putBoolean("more", end < snapshot.total());
            result.putParcelableArrayList("rows", rows);
            if (current(request)) reply.send(0, result);
        } catch (Exception failure) {
            removeSession(sessionId, session);
            throw failure;
        }
    }

    private void verifySession(String sessionId, String token, String group, String expectedAccount,
                               ResultReceiver reply, PendingRequest request) throws Exception {
        Session session;
        synchronized (sessions) { session = sessions.get(sessionId); }
        if (session == null || !token.equals(session.token) || !group.equals(session.group))
            throw new IllegalStateException("Group member session missing");
        try {
            HostDirectory host = directory();
            String account = host.account();
            Object database = host.databaseIdentity();
            if (!matches(session, token, group, account, database) ||
                    !expectedAccount.isEmpty() && !expectedAccount.equals(account) ||
                    !matches(snapshot(host, group, request), session) ||
                    !account.equals(host.account()) || database != host.databaseIdentity())
                throw new IllegalStateException("Group member identity or list changed");
            if (!current(request)) return;
            session.touchedAt = SystemClock.elapsedRealtime();
            if (current(request)) reply.send(0, identity(sessionId, session));
        } catch (Exception failure) {
            removeSession(sessionId, session);
            throw failure;
        }
    }

    private static boolean matches(Session session, String token, String group, String account, Object database) {
        return session != null && token.equals(session.token) && group.equals(session.group) &&
                session.account.equals(account) && session.database.get() == database;
    }

    private static boolean matches(Snapshot snapshot, Session session) {
        return snapshot.total() == session.total && MessageDigest.isEqual(snapshot.fingerprint(), session.fingerprint);
    }

    private Snapshot snapshot(HostDirectory host, String group, PendingRequest request) throws Exception {
        List<String> members = host.members(group);
        if (members == null || members.size() > CustomNotificationGroupMembersProtocol.MAX_GROUP_MEMBERS + 1)
            throw new java.util.concurrent.RejectedExecutionException("Group member capacity");
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        Set<String> seen = new HashSet<>();
        int total = 0;
        for (String id : members) {
            if (!current(request)) throw new java.util.concurrent.RejectedExecutionException("Group member picker cancelled");
            if (id == null || id.isBlank()) continue; // Includes the source list's optional trailing separator.
            if (!CustomNotificationGroupMembersProtocol.validMember(id) || !seen.add(id) ||
                    ++total > CustomNotificationGroupMembersProtocol.MAX_GROUP_MEMBERS)
                throw new IllegalStateException("Group member identity or capacity");
            // Length-prefixed UTF-16 avoids ambiguous concatenation and a second encoded full-list buffer.
            digest.update((byte) (id.length() >>> 8));
            digest.update((byte) id.length());
            for (int index = 0; index < id.length(); index++) {
                char character = id.charAt(index);
                digest.update((byte) (character >>> 8));
                digest.update((byte) character);
            }
        }
        return new Snapshot(members, digest.digest(), total);
    }

    private static String boundedName(String name, String fallback) {
        if (name == null || name.isBlank()) name = fallback;
        for (int index = 0; index < name.length(); index++) {
            char character = name.charAt(index);
            if (character == 0) throw new IllegalStateException("Group member name invalid");
            if (Character.isHighSurrogate(character)) {
                if (++index >= name.length() || !Character.isLowSurrogate(name.charAt(index)))
                    throw new IllegalStateException("Group member name invalid");
            } else if (Character.isLowSurrogate(character)) throw new IllegalStateException("Group member name invalid");
        }
        int end = Math.min(name.length(), CustomNotificationGroupMembersProtocol.MAX_NAME_CHARS);
        if (end < name.length() && Character.isHighSurrogate(name.charAt(end - 1))) end--;
        return name.substring(0, end);
    }

    private static Bundle identity(String sessionId, Session session) {
        Bundle result = new Bundle();
        result.putInt("version", CustomNotificationGroupMembersProtocol.VERSION);
        result.putString("session", sessionId);
        result.putString("token", session.token);
        result.putString("account", session.account);
        result.putString("group", session.group);
        return result;
    }

    private HostDirectory directory() throws Exception {
        if (closed.get()) throw new java.util.concurrent.RejectedExecutionException("Group member picker closed");
        HostDirectory current = directory;
        if (current == null) {
            current = new HostDirectory(loader, profile);
            directory = current;
        }
        if (closed.get()) {
            current.close();
            throw new java.util.concurrent.RejectedExecutionException("Group member picker closed");
        }
        return current;
    }

    private void closeSession(String sessionId, String token) {
        synchronized (sessions) {
            Session session = sessions.get(sessionId);
            // Empty-token cancellation is needed when the caller closes before its initial reply arrives.
            if (session != null && (token.isEmpty() || token.equals(session.token))) sessions.remove(sessionId);
            for (PendingRequest request : pending) {
                if (request.session.equals(sessionId) && (token.isEmpty() || request.token.isEmpty() || token.equals(request.token)))
                    request.cancelled.set(true);
            }
        }
    }

    private void removeSession(String sessionId, Session expected) {
        synchronized (sessions) {
            if (expected != null && sessions.get(sessionId) == expected) sessions.remove(sessionId);
        }
    }

    private void expireSessions() {
        long now = SystemClock.elapsedRealtime();
        synchronized (sessions) {
            Iterator<Map.Entry<String, Session>> iterator = sessions.entrySet().iterator();
            while (iterator.hasNext()) {
                if (now - iterator.next().getValue().touchedAt >
                        CustomNotificationGroupMembersProtocol.SESSION_TTL_MILLIS) iterator.remove();
            }
        }
    }

    @Override public void close() {
        if (!closed.compareAndSet(false, true)) return;
        synchronized (sessions) {
            sessions.clear();
            for (PendingRequest request : pending) request.cancelled.set(true);
            pending.clear();
        }
        HostDirectory current = directory;
        if (current != null) current.close();
        try { owner.close(); } finally { tasks.close(); }
    }
}
