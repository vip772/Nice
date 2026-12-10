package com.nice.mm.runtime.plugin;

import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.feature.ScriptPluginSettings;
import com.nice.mm.core.host.HostNotReadyException;
import com.nice.mm.core.lifecycle.BudgetCache;
import com.nice.mm.core.lifecycle.DeferredCleanup;
import com.nice.mm.runtime.host.HostDirectory;
import com.nice.mm.runtime.host.groupleave.GroupLeaveDatabaseObserver;
import java.lang.ref.WeakReference;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.Function;
import java.util.function.Predicate;

/** One explicit PL cohort and account/database epoch. Only the plugin mailbox writes history. */
final class PlRoomHistory implements DeferredCleanup {
    record Room(Map<String, String> names, long weight, long revision, boolean complete) {}
    private static final int MAX_PENDING = ScriptPluginSettings.PL_ROOM_HISTORY_PENDING;
    private static final long ROOM_BYTES = 2L * 1024 * 1024;
    private final FeatureContext feature;
    private final HostDirectory directory;
    private final WeakReference<Object> db, writeDb;
    private final String account;
    private final BudgetCache<String, Room> cache;
    private final Predicate<Runnable> enqueue;
    private final Runnable onFault;
    private final Runnable drainTask = this::drain;
    private final Map<String, Boolean> pending = new LinkedHashMap<>();
    private volatile GroupLeaveDatabaseObserver observer;
    private boolean ready, closed, stale, scheduled, overlapping;
    private volatile boolean cacheCleared, directoryClosed;
    private String processing;
    // Only written by the mailbox, including retirement after actual mailbox exit.
    private long retained, revision;

    PlRoomHistory(FeatureContext feature, HostDirectory directory, BudgetCache<String, Room> cache,
            Predicate<Runnable> enqueue, Runnable onFault) throws Exception {
        this.feature = feature;
        this.directory = directory;
        this.cache = cache;
        this.enqueue = enqueue;
        this.onFault = onFault;
        Object read = directory.databaseIdentity(), write = directory.writeDatabaseIdentity();
        account = directory.account();
        if (PlScriptSettings.isBlank(account)) throw new HostNotReadyException();
        db = new WeakReference<>(read);
        writeDb = new WeakReference<>(write);
        checkEpoch();
    }

    void start(ClassLoader loader) throws Exception {
        observer = GroupLeaveDatabaseObserver.forScriptRoster(feature, directory, loader, this::committed, onFault);
        if (!observer.observesWriteDatabase(writeDb.get()))
            throw new RejectedExecutionException("PL room history write database changed");
        observer.install();
    }

    void warm() throws Exception {
        Object read = checkEpoch();
        directory.scriptVisitRosterNames(read, null, this::checkOpen, (room, names) -> update(room, names, false));
        checkEpoch();
        synchronized (this) {
            checkOpen();
            ready = true;
        }
    }

    /** No database access or member payload from a native callback. */
    private void committed(String room) {
        boolean wake = false, overflow = false;
        synchronized (this) {
            if (closed || stale || !feature.isActive()) return;
            boolean inProgress = room.equals(processing);
            if (inProgress) overlapping = true;
            if (pending.containsKey(room)) pending.put(room, Boolean.TRUE);
            else if (pending.size() == MAX_PENDING) overflow = true;
            else pending.put(room, inProgress);
            if (!overflow && !scheduled) { scheduled = true; wake = true; }
        }
        if (overflow || wake && !enqueue.test(drainTask)) fault();
    }

    private void drain() {
        try {
            for (int i = 0; i < 4; i++) {
                String room;
                boolean missed;
                synchronized (this) {
                    if (closed || stale || pending.isEmpty()) { scheduled = false; return; }
                    var next = pending.entrySet().iterator().next();
                    room = next.getKey();
                    missed = next.getValue();
                    pending.remove(room);
                    processing = room;
                    overlapping = false;
                }
                Object read = checkEpoch();
                // An empty current roster must not erase last-known departed names.
                final class Row { Map<String, String> names = Map.of(); }
                var row = new Row();
                directory.scriptVisitRosterNames(read, room, this::checkOpen, (id, names) -> row.names = names);
                checkEpoch();
                update(room, row.names, missed);
            }
            synchronized (this) {
                if (closed || stale || pending.isEmpty()) { scheduled = false; return; }
            }
            if (!enqueue.test(drainTask)) fault();
        } catch (Exception | LinkageError failure) {
            fault();
        }
    }

    private void update(String room, Map<String, String> changes, boolean missed) {
        Room old = cache.get(room);
        boolean knownBaseline = !missed && (old == null || old.complete());
        var next = new HashMap<String, String>();
        // After a gap, only retain names (including observed clearings) from the new
        // baseline. Subsequent departures can use those names; older unknown members cannot.
        if (!missed && old != null) next.putAll(old.names());
        for (var entry : changes.entrySet()) {
            if (knownBaseline && entry.getValue().isEmpty()) next.remove(entry.getKey());
            else next.put(entry.getKey(), entry.getValue());
        }
        long weight = 240L + 2L * room.length();
        for (var entry : next.entrySet()) {
            weight += 160L + 2L * (entry.getKey().length() + entry.getValue().length());
            if (weight > ROOM_BYTES) throw new RejectedExecutionException("PL room history entry capacity");
        }
        synchronized (this) {
            checkOpen();
            boolean completedRefresh = room.equals(processing);
            boolean complete = knownBaseline && !(completedRefresh && overlapping);
            boolean save = !next.isEmpty() || !complete;
            long total = retained - (old == null ? 0 : old.weight()) + (save ? weight : 0);
            if (total > ScriptPluginSettings.PL_ROOM_HISTORY_RETAINED_BYTES
                    || old == null && save && cache.size() >= ScriptPluginSettings.PL_ROOM_HISTORY_ROOMS)
                throw new RejectedExecutionException("PL room history capacity");
            try {
                if (old != null) cache.remove(room);
                if (save) cache.put(room, new Room(next, weight, ++revision, complete), weight);
                retained = total;
            } catch (Exception failure) {
                throw new RejectedExecutionException("PL room history cache unavailable", failure);
            }
            if (completedRefresh) processing = null;
        }
    }

    synchronized boolean enabled() {
        GroupLeaveDatabaseObserver source = observer;
        return !closed && !stale && feature.isActive() && (source == null || source.isAvailable());
    }

    /** Re-read only successful system insertions from the pinned live message storage. */
    void join(PlStoredMessageTap tap, PlStoredMessageTap.Stamp stamp) {
        if (!enabled()) return;
        try {
            if (stamp.database().get() != db.get()) return;
            Object read = checkEpoch();
            var value = tap.read(stamp, read, account);
            if (value == null || !Integer.toString(stamp.type()).equals(value.getType())) return;
            var names = PlRoomJoinNames.from(value.getTalker(), value.getContent());
            if (names.isEmpty()) return;
            checkEpoch();
            update(stamp.talker(), names, false);
        } catch (Exception | LinkageError failure) {
            fault();
        }
    }

    private synchronized void checkOpen() {
        if (!enabled())
            throw new RejectedExecutionException("PL room history unavailable");
    }

    Object checkEpoch() throws Exception {
        checkOpen();
        Object read = db.get(), write = writeDb.get();
        if (read == null || write == null || directory.databaseIdentity() != read
                || directory.writeDatabaseIdentity() != write || !account.equals(directory.account())
                || directory.databaseIdentity() != read || directory.writeDatabaseIdentity() != write)
            throw new RejectedExecutionException("PL room history account or database changed");
        checkOpen();
        return read;
    }

    /** No historical map escapes replacement. Check the observed revision at result delivery. */
    static final class Lookup implements Function<String, String> {
        private final PlRoomHistory history;
        private final Object read;
        private final String account, room;
        private long version = -1;
        Lookup(PlRoomHistory history, Object read, String account, String room) {
            this.history = history;
            this.read = read;
            this.account = account;
            this.room = room == null ? "" : PlScriptCompatibility.trimSpaces(room);
        }
        @Override public String apply(String member) {
            if (!HostDirectory.isScriptChatroom(room)) return null;
            if (history == null) throw new RejectedExecutionException("PL room history not ready");
            synchronized (history) {
                Room value = checkedRoom();
                version = value == null ? 0 : value.revision();
                if (value == null) return null;
                String name = value.names().get(PlScriptCompatibility.trimSpaces(member));
                if (name == null && !value.complete())
                    throw new RejectedExecutionException("PL room history continuity unavailable");
                return name;
            }
        }
        private Room checkedRoom() {
            history.checkOpen();
            if (!history.ready || history.db.get() != read || !history.account.equals(account)
                    || room.equals(history.processing) || history.pending.containsKey(room))
                throw new RejectedExecutionException("PL room history not current");
            Room value = history.cache.get(room);
            if (version >= 0 && version != (value == null ? 0 : value.revision()))
                throw new RejectedExecutionException("PL room history continuity unavailable");
            return value;
        }
        void verify(HostDirectory reader) throws Exception {
            if (version < 0) return;
            if (reader.writeDatabaseIdentity() != history.writeDb.get())
                throw new RejectedExecutionException("PL room history write database changed");
            synchronized (history) { checkedRoom(); }
        }
    }

    void fault() {
        synchronized (this) {
            if (closed || stale || !feature.isActive()) return;
            stale = true;
            pending.clear();
        }
        try { feature.report(new IllegalStateException("PL room history continuity unavailable")); }
        finally { onFault.run(); }
    }

    private void clearCache() {
        try { cache.removeIf((key, value) -> true); retained = 0; cacheCleared = true; }
        catch (Exception failure) { feature.reportCleanup(new IllegalStateException("PL room history cache release failed")); }
    }

    @Override public void close() {
        synchronized (this) {
            closed = true;
            ready = false;
            pending.clear();
            processing = null;
        }
        if (!cacheCleared) clearCache();
        var watched = observer;
        if (watched != null) watched.close();
        if (!directoryClosed && (watched == null || watched.cleanupComplete())) {
            directory.close();
            directoryClosed = true;
        }
    }
    @Override public boolean cleanupComplete() { return directoryClosed && cacheCleared; }
}
