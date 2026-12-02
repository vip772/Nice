package com.nice.mm.core.realtail;

import java.util.ArrayDeque;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.IntUnaryOperator;
import java.util.function.LongSupplier;

/**
 * Bounded pl group-query timing without private threads or platform tasks. Owner operations belong
 * on the request adapter's managed lane; Completion may arrive on another thread. onVisible may start
 * a request immediately, as in pl. pump drives the ordinary FIFO, retry timers and watchdog.
 * After an event/pump, replace one owner timer using nextDelayMillis; -1 means no timer is needed.
 * onWorkChanged, Starter and result notifications run outside the scheduler monitor.
 */
public final class GroupRealNameTailScheduler implements AutoCloseable {
    public static final int MESSAGE_QUEUE_LIMIT = 12;
    public static final int VISIBLE_QUEUE_LIMIT = 80;
    public static final int MAX_TRACKED = 256;
    public static final int STATE_WEIGHT_BYTES = 1024;
    public static final int BASE_WEIGHT_BYTES = 4096;
    public static final int ATTEMPT_WEIGHT_BYTES = 1024;
    public static final long MAX_WEIGHT_BYTES =
            BASE_WEIGHT_BYTES + (long) MAX_TRACKED * STATE_WEIGHT_BYTES + ATTEMPT_WEIGHT_BYTES;
    public static final long QUERY_TIMEOUT_MS = 12_000;
    public static final long BUSY_STALE_MS = 15_000;
    public static final long MESSAGE_GAP_MS = 3_000;
    public static final long VISIBLE_GAP_MS = 5_000;
    public static final long NO_RESULT_COOLDOWN_MS = 6_000;
    public static final long FAILED_RETRY_COOLDOWN_MS = 60_000;

    @FunctionalInterface
    public interface Completion {
        void complete(String maskedName);
    }

    @FunctionalInterface
    public interface Starter {
        /** Return false for a rejected/failed send. The caller extracts only scene.r.f. */
        boolean start(String room, String member, Completion completion) throws Exception;
    }

    private record Key(String room, String member) {}

    private static final class State {
        final Key key;
        long lastMessage = -1;
        long lastVisible = -1;
        long cooldownUntil;
        int failures;
        boolean retryPending;
        boolean queued;

        State(Key key) { this.key = key; }
    }

    private static final class Attempt {
        final State state;
        final long epoch;
        final long token;
        final long startedAt;

        Attempt(State state, long epoch, long token, long startedAt) {
            this.state = state;
            this.epoch = epoch;
            this.token = token;
            this.startedAt = startedAt;
        }
    }

    private final GroupRealNameTailStore store;
    private final LongSupplier clock;
    private final IntUnaryOperator randomBelow;
    private final Starter starter;
    private final Consumer<String> onSaved;
    private final Runnable onWorkChanged;
    // One table owns every cooldown, trigger timestamp and retry; FIFO entries reference it.
    private final LinkedHashMap<Key, State> states = new LinkedHashMap<>();
    private final ArrayDeque<State> queue = new ArrayDeque<>();
    private String self = "";
    private boolean closed;
    private long epoch;
    private long nextToken;
    private long nextDispatchAt;
    private Attempt active;

    /** The runtime prepares the source query's ensureReady path before admitting any events. */
    public GroupRealNameTailScheduler(
            GroupRealNameTailStore store, LongSupplier clock, IntUnaryOperator randomBelow,
            Starter starter, Consumer<String> onSaved, Runnable onWorkChanged) {
        this.store = Objects.requireNonNull(store);
        this.clock = Objects.requireNonNull(clock);
        this.randomBelow = Objects.requireNonNull(randomBelow);
        this.starter = Objects.requireNonNull(starter);
        this.onSaved = Objects.requireNonNull(onSaved);
        this.onWorkChanged = Objects.requireNonNull(onWorkChanged);
    }

    public boolean onMessage(String rawRoom, String rawMember) {
        String room = GroupRealNameTailRules.trim(rawRoom);
        String member = GroupRealNameTailRules.trim(rawMember);
        if (!valid(room, member)) return false;
        boolean admitted;
        synchronized (this) {
            if (!eligible(member) || queue.size() >= MESSAGE_QUEUE_LIMIT) return false;
            long now = now();
            State state = stateFor(new Key(room, member), now);
            if (state == null) return false;
            if (state.lastMessage >= 0 && now - state.lastMessage < MESSAGE_GAP_MS) return false;
            state.lastMessage = now;
            // The source timestamp advances even when retry cooldown rejects the task.
            if (state.cooldownUntil > now) return false;
            admitted = enqueue(state, now);
            if (admitted) state.retryPending = false;
        }
        if (admitted) onWorkChanged.run();
        return admitted;
    }

    /**
     * Source order: ordinary enqueue first, then a separately rate-limited immediate attempt.
     * The five-second timestamp does not throttle ordinary FIFO admission. Queue-full only rejects
     * the FIFO branch; an idle visible request can still occupy the single active attempt.
     * No 120 ms query delay belongs here: pl uses that delay only for failed renderer application.
     */
    public boolean onVisible(String rawRoom, String rawMember) {
        String room = GroupRealNameTailRules.trim(rawRoom);
        String member = GroupRealNameTailRules.trim(rawMember);
        State direct = null;
        long capturedEpoch;
        boolean admitted = false;
        boolean recovered;
        synchronized (this) {
            if (closed) return false;
            long now = now();
            recovered = recoverStaleBusy(now);
            capturedEpoch = epoch;
            if (valid(room, member) && eligible(member)) {
                State state = stateFor(new Key(room, member), now);
                if (state != null) {
                    if (queue.size() < VISIBLE_QUEUE_LIMIT && state.cooldownUntil <= now)
                        admitted = enqueue(state, now);
                    if (state.cooldownUntil <= now
                            && (state.lastVisible < 0 || now - state.lastVisible >= VISIBLE_GAP_MS)) {
                        state.lastVisible = now;
                        direct = state;
                    }
                }
            }
        }
        // A host may dispatch its FIFO wake here; whichever branch acquires busy first wins.
        if (admitted || recovered) onWorkChanged.run();
        if (direct == null) return admitted;
        Attempt attempt = null;
        synchronized (this) {
            if (closed || epoch != capturedEpoch || !eligible(member) || direct.cooldownUntil > now())
                return admitted;
            if (active == null) {
                attempt = begin(direct, now());
            } else if (queue.size() < VISIBLE_QUEUE_LIMIT) {
                admitted |= enqueue(direct, now());
            }
        }
        if (attempt != null) {
            send(attempt);
            onWorkChanged.run(); // Arm its watchdog even without a FIFO entry.
            return true;
        }
        return admitted;
    }

    /** Starts at most one ordinary request; true means Starter was called, even if rejected. */
    public boolean pump() {
        Attempt attempt = null;
        synchronized (this) {
            if (closed) return false;
            long now = now();
            // Retry callbacks enqueue even while another query is busy, as source delayed tasks do.
            promoteRetries(now);
            if (active != null && now - active.startedAt >= QUERY_TIMEOUT_MS) {
                noResult(active.state, now);
                active = null;
            }
            if (active != null || now < nextDispatchAt) return false;
            while (!queue.isEmpty()) {
                State state = queue.removeFirst();
                state.queued = false;
                if (store.hasTail(state.key.member())) {
                    state.failures = 0;
                    state.retryPending = false;
                    state.cooldownUntil = 0;
                    continue;
                }
                if (state.cooldownUntil > now || state.key.member().equals(self)) continue;
                attempt = begin(state, now);
                break;
            }
        }
        if (attempt == null) return false;
        send(attempt);
        return true;
    }

    private Attempt begin(State state, long now) {
        Attempt attempt = new Attempt(state, epoch, ++nextToken, now);
        active = attempt;
        return attempt;
    }

    private void send(Attempt attempt) {
        try {
            boolean sent = starter.start(attempt.state.key.room(), attempt.state.key.member(),
                    masked -> complete(attempt, masked));
            if (!sent) failed(attempt);
        } catch (Exception failure) {
            failed(attempt);
            throw new IllegalStateException("Real-name request initiation failed", failure);
        }
    }

    private void complete(Attempt attempt, String raw) {
        boolean saved = false;
        synchronized (this) {
            if (!isActive(attempt)) return;
            long now = now();
            State state = attempt.state;
            String name = GroupRealNameTailRules.normalizeMaskedName(raw);
            // Deadline order is determined by the owner pump/callback, as the source watchdog race.
            if (name.isEmpty()) {
                noResult(state, now);
            } else {
                saved = store.saveTail(state.key.member(), name);
                state.failures = 0;
                state.cooldownUntil = 0;
                state.retryPending = false;
                nextDispatchAt = now + queryGap();
            }
            active = null;
        }
        try {
            if (saved && isCurrentEpoch(attempt.epoch)) onSaved.accept(attempt.state.key.member());
        } finally {
            onWorkChanged.run();
        }
    }

    private void failed(Attempt attempt) {
        synchronized (this) {
            if (!isActive(attempt)) return;
            long now = now();
            State state = attempt.state;
            state.failures = Math.min(2, state.failures + 1);
            state.retryPending = state.failures == 1;
            state.cooldownUntil = now + (state.retryPending
                    ? 8_000 + random(7_000) : FAILED_RETRY_COOLDOWN_MS);
            nextDispatchAt = now + queryGap();
            active = null;
        }
        onWorkChanged.run();
    }

    private void noResult(State state, long now) {
        state.failures = 0;
        state.retryPending = false;
        state.cooldownUntil = now + NO_RESULT_COOLDOWN_MS;
        nextDispatchAt = now + queryGap();
    }

    private void promoteRetries(long now) {
        for (State state : states.values()) {
            if (!state.retryPending || state.cooldownUntil > now) continue;
            if (store.hasTail(state.key.member())) {
                state.retryPending = false;
                continue;
            }
            if (queue.size() >= VISIBLE_QUEUE_LIMIT) break;
            // Source delayed retry removes retryUntil before enqueue, not retryCount.
            state.cooldownUntil = 0;
            enqueue(state, now);
            state.retryPending = false;
        }
    }

    /** A fresh enqueue starts an idle source worker even if an older resume timer is still pending. */
    private boolean enqueue(State state, long now) {
        if (state.queued || queue.size() >= VISIBLE_QUEUE_LIMIT) return false;
        queue.addLast(state);
        state.queued = true;
        if (active == null) nextDispatchAt = now;
        return true;
    }

    private boolean recoverStaleBusy(long now) {
        if (active == null || now - active.startedAt < BUSY_STALE_MS) return false;
        // pl recovery only invalidates the old tokens/querying set; it adds no result cooldown.
        active = null;
        return true;
    }

    private boolean eligible(String member) {
        return !closed && !member.equals(self) && !store.hasTail(member)
                && (active == null || !active.state.key.member().equals(member));
    }

    private static boolean valid(String room, String member) {
        return GroupRealNameTailRules.isRoom(room) && GroupRealNameTailRules.isSupportedQueryId(member);
    }

    private State stateFor(Key key, long now) {
        State existing = states.get(key);
        if (existing != null) return existing;
        if (states.size() >= MAX_TRACKED) {
            Iterator<State> iterator = states.values().iterator();
            while (iterator.hasNext()) {
                State candidate = iterator.next();
                if (!candidate.queued && !candidate.retryPending
                        && (active == null || active.state != candidate)
                        && candidate.failures == 0 && candidate.cooldownUntil <= now
                        && (candidate.lastMessage < 0 || now - candidate.lastMessage >= MESSAGE_GAP_MS)
                        && (candidate.lastVisible < 0 || now - candidate.lastVisible >= VISIBLE_GAP_MS))
                    iterator.remove();
            }
        }
        if (states.size() >= MAX_TRACKED) return null;
        State created = new State(key);
        states.put(key, created);
        return created;
    }

    /** No-result/failed cooldowns without queued or automatic work do not retain an idle timer. */
    public synchronized long nextDelayMillis() {
        if (closed) return -1;
        long now = now();
        long next = active == null
                ? queue.isEmpty() ? Long.MAX_VALUE : nextDispatchAt
                : active.startedAt + QUERY_TIMEOUT_MS;
        if (queue.size() < VISIBLE_QUEUE_LIMIT) {
            for (State state : states.values()) {
                if (state.retryPending) next = Math.min(next, state.cooldownUntil);
            }
        }
        return next == Long.MAX_VALUE ? -1 : Math.max(0, next - now);
    }

    /** Invalidate old account results before the runtime restores that account's persistent cache. */
    public void resetEpoch(String selfWxid) {
        synchronized (this) {
            if (closed) return;
            epoch++;
            self = GroupRealNameTailRules.trim(selfWxid);
            active = null;
            queue.clear();
            states.clear();
            nextDispatchAt = 0;
            store.clear();
        }
        onWorkChanged.run();
    }

    @Override
    public void close() {
        synchronized (this) {
            if (closed) return;
            closed = true;
            epoch++;
            active = null;
            queue.clear();
            states.clear();
        }
        // The separately owned store may still need one final bounded persistent snapshot.
        onWorkChanged.run();
    }

    private boolean isActive(Attempt attempt) {
        return !closed && active == attempt && epoch == attempt.epoch && active.token == attempt.token;
    }

    private synchronized boolean isCurrentEpoch(long value) { return !closed && epoch == value; }

    private long now() {
        long now = clock.getAsLong();
        if (now < 0) throw new IllegalArgumentException("Nonnegative monotonic clock required");
        return now;
    }

    private int random(int bound) {
        int value = randomBelow.applyAsInt(bound);
        if (value < 0 || value >= bound) throw new IllegalArgumentException("Random value outside bound");
        return value;
    }

    private long queryGap() { return 800L + random(700); }

    public synchronized int queuedCount() { return queue.size(); }
    public synchronized int trackedCount() { return states.size(); }
    public synchronized boolean isBusy() { return active != null; }
    public synchronized long epoch() { return epoch; }
    public synchronized boolean isClosed() { return closed; }
    public synchronized long weightBytes() {
        return BASE_WEIGHT_BYTES + (long) states.size() * STATE_WEIGHT_BYTES
                + (active == null ? 0 : ATTEMPT_WEIGHT_BYTES);
    }
}
