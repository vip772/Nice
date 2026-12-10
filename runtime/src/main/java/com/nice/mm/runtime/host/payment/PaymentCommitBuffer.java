package com.nice.mm.runtime.host.payment;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;

/** Owned, bounded transaction events. No host calls or callbacks while holding the lock. */
public final class PaymentCommitBuffer implements AutoCloseable {
    private static final int MAX_TRANSACTIONS = 16, MAX_EVENTS = 256;
    private final com.nice.mm.core.lifecycle.StateCapacity bytes;
    private final com.nice.mm.core.lifecycle.StateCapacity eventDomain, transactionDomain;
    public PaymentCommitBuffer() { this(PaymentTransactionCapacity.redPacketWrapper()); }
    /** A dedicated adapter supplies independent cross-generation reservations. */
    public PaymentCommitBuffer(PaymentTransactionCapacity.Domain domain) {
        this(java.util.Objects.requireNonNull(domain).events(), domain.bytes(), domain.transactions());
    }
    public PaymentCommitBuffer(com.nice.mm.core.lifecycle.StateCapacity events,
            com.nice.mm.core.lifecycle.StateCapacity byteDomain,
            com.nice.mm.core.lifecycle.StateCapacity transactions) {
        eventDomain = new com.nice.mm.core.lifecycle.StateCapacity(MAX_EVENTS, java.util.Objects.requireNonNull(events));
        transactionDomain = new com.nice.mm.core.lifecycle.StateCapacity(MAX_TRANSACTIONS, java.util.Objects.requireNonNull(transactions));
        bytes = new com.nice.mm.core.lifecycle.StateCapacity(2L * 1024 * 1024,
                java.util.Objects.requireNonNull(byteDomain));
    }
    private int transactions;
    private long retainedBytes;
    private static final class Batch {
        final Object database;
        final Thread thread = Thread.currentThread();
        final List<Runnable> events = new ArrayList<>();
        boolean ready;
        long bytes;
        Batch(Object database) { this.database = database; }
    }
    private final IdentityHashMap<Object, Batch> batches = new IdentityHashMap<>();
    private int count;
    private boolean closed;
    public void add(Object database, Object root, Runnable event) { add(database, root, 256, event); }
    public synchronized void add(Object database, Object root, long estimate, Runnable event) {
        if (closed) return;
        if (estimate < 0 || estimate > 2L * 1024 * 1024) throw new java.util.concurrent.RejectedExecutionException("Payment commit byte capacity exceeded");
        discardStale(database, root, false);
        Batch batch = batches.get(root);
        if (count >= MAX_EVENTS || (batch == null && transactions >= MAX_TRANSACTIONS))
            throw new java.util.concurrent.RejectedExecutionException("Payment commit buffer capacity exceeded");
        boolean newBatch = batch == null;
        eventDomain.replace(0, 1);
        boolean transactionReserved = false, bytesReserved = false;
        try {
            if (newBatch) { transactionDomain.replace(0, 1); transactionReserved = true; }
            bytes.replace(retainedBytes, retainedBytes + estimate);
            bytesReserved = true;
            if (newBatch) {
                batch = new Batch(database);
                batch.events.add(event);
                batches.put(root, batch);
                transactions++;
            } else batch.events.add(event);
            batch.bytes += estimate;
            retainedBytes += estimate;
            count++;
        } catch (RuntimeException | Error failure) {
            if (bytesReserved) bytes.replace(retainedBytes + estimate, retainedBytes);
            if (transactionReserved) transactionDomain.replace(1, 0);
            eventDomain.replace(1, 0);
            throw failure;
        }
    }

    private void discardStale(Object database, Object root, boolean ending) {
        var iterator = batches.entrySet().iterator();
        while (iterator.hasNext()) {
            var entry = iterator.next();
            Batch batch = entry.getValue();
            if (batch.database == database && batch.thread == Thread.currentThread() && (entry.getKey() != root || (ending && batch.ready))) {
                release(batch);
                iterator.remove();
            }
        }
    }
    public synchronized void ending(Object database, Object top, Object root, boolean commit) {
        if (closed) return;
        discardStale(database, root, true);
        Batch batch = batches.get(root);
        if (batch != null) batch.ready = top == root && commit;
        if (top == root && !commit && batch != null) {
            release(batch);
            batches.remove(root);
        }
    }
    /** Failed host end discards this thread's queued database events, including nested failures. */
    public synchronized void failed(Object database) {
        var iterator = batches.values().iterator();
        while (iterator.hasNext()) {
            Batch batch = iterator.next();
            if (batch.database == database && batch.thread == Thread.currentThread()) {
                release(batch);
                iterator.remove();
            }
        }
    }
    public void ended(Object database) {
        Batch delivery = null;
        synchronized (this) {
            if (closed) return;
            var iterator = batches.values().iterator();
            while (iterator.hasNext()) {
                Batch batch = iterator.next();
                if (batch.database == database && batch.thread == Thread.currentThread() && batch.ready) {
                    delivery = batch;
                    iterator.remove();
                    break;
                }
            }
        }
        if (delivery == null) return;
        Throwable firstFailure = null;
        try {
            for (Runnable event : delivery.events) {
                synchronized (this) { if (closed) break; }
                try { event.run(); }
                catch (RuntimeException | Error failure) {
                    if (firstFailure == null) firstFailure = failure;
                }
            }
        } finally {
            synchronized (this) { release(delivery); }
        }
        if (firstFailure instanceof Error error) throw error;
        if (firstFailure instanceof RuntimeException failure) throw failure;
    }
    private void release(Batch batch) {
        count -= batch.events.size();
        transactions--;
        eventDomain.replace(batch.events.size(), 0);
        transactionDomain.replace(1, 0);
        bytes.replace(retainedBytes, retainedBytes - batch.bytes);
        retainedBytes -= batch.bytes;
    }
    public synchronized boolean hasPendingEvents(Object root) {
        return root != null && batches.containsKey(root);
    }
    /** Includes detached deliveries whose callbacks are still entered. */
    public boolean isDrained() { return transactionDomain.used() == 0; }

    @Override public synchronized void close() {
        closed = true;
        for (Batch batch : batches.values()) release(batch);
        batches.clear();
        // Running delivery retains its byte/count reservation until its finally block.
    }
}
