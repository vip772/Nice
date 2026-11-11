package com.nice.mm.core.feature;

import java.util.ArrayDeque;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Function;

/** Bounded serialized read/derive/compare/commit transactions on an externally owned worker. */
public final class PaymentTransactions implements AutoCloseable {
    private static final com.nice.mm.core.lifecycle.ResourceBudget IN_FLIGHT =
            new com.nice.mm.core.lifecycle.ResourceBudget(64, 32, 8);
    public enum Result { COMMITTED, UNCHANGED, CONFLICT, REFUSED, FAILED }
    public interface Transport {
        PaymentSettingSnapshot read();
        Result commit(Map<String, Object> expected, Map<String, Object> changes);
    }
    @FunctionalInterface public interface Worker { void submit(Runnable work); }
    private record Entry(Function<PaymentSettingSnapshot, Map<String, Object>> derive,
                         java.util.function.Supplier<Result> operation,
                         Consumer<Result> completion, AutoCloseable permit) { }
    private final ArrayDeque<Entry> pending = new ArrayDeque<>();
    private final int capacity;
    private final Worker worker;
    private final Transport transport;
    private final BooleanSupplier active;
    private final Consumer<Throwable> errors;
    private volatile PaymentSettingSnapshot snapshot;
    private boolean scheduled;
    private boolean starting;
    private boolean closed;
    private int admitted;

    public PaymentTransactions(int capacity, Worker worker, Transport transport, BooleanSupplier active,
                               Consumer<Throwable> errors, PaymentSettingSnapshot initial) {
        if (capacity < 1 || capacity > 128) throw new IllegalArgumentException("Invalid transaction capacity");
        this.capacity = capacity;
        this.worker = Objects.requireNonNull(worker);
        this.transport = Objects.requireNonNull(transport);
        this.active = Objects.requireNonNull(active);
        this.errors = Objects.requireNonNull(errors);
        snapshot = Objects.requireNonNull(initial);
    }
    public PaymentSettingSnapshot snapshot() { return snapshot; }

    /** False is admission failure; admitted callbacks run only while this generation remains active. */
    public boolean submit(Function<PaymentSettingSnapshot, Map<String, Object>> derive,
                          Consumer<Result> completion) {
        return admit(Objects.requireNonNull(derive), null, Objects.requireNonNull(completion));
    }
    /** Serialize a dedicated idempotent persistence operation with normal setting transactions. */
    public boolean operation(java.util.function.Supplier<Result> operation, Consumer<Result> completion) {
        return admit(null, Objects.requireNonNull(operation), Objects.requireNonNull(completion));
    }
    private boolean admit(Function<PaymentSettingSnapshot, Map<String,Object>> derive,
                          java.util.function.Supplier<Result> operation, Consumer<Result> completion) {
        AutoCloseable permit;
        try { permit = IN_FLIGHT.reserve("auto_redpacket", 1); }
        catch (java.util.concurrent.RejectedExecutionException full) { return false; }
        Entry entry = new Entry(derive, operation, completion, permit);
        boolean accepted = false;
        try { accepted = enqueue(entry); return accepted; }
        finally { if (!accepted) release(entry); }
    }
    private static void release(Entry entry) {
        try { entry.permit().close(); }
        catch (Exception failure) { throw new IllegalStateException("Payment permit release failed", failure); }
    }
    private boolean enqueue(Entry entry) {
        boolean schedule;
        synchronized (this) {
            if (closed || starting || !active.getAsBoolean() || admitted >= capacity) return false;
            pending.addLast(entry);
            admitted++;
            schedule = !scheduled;
            scheduled = true;
            if (schedule) starting = true;
        }
        if (schedule) {
            try { worker.submit(this::drain);
                synchronized (this) { starting = false; }
            }
            catch (RuntimeException | Error rejected) {
                // No worker accepted this drain. Reject this entry and fail any concurrent admissions.
                Entry[] abandoned;
                synchronized (this) {
                    abandoned = pending.toArray(Entry[]::new);
                    admitted -= pending.size();
                    pending.clear();
                    scheduled = false;
                    starting = false;
                }
                for (Entry other : abandoned) {
                    release(other);
                    if (other != entry) complete(other, Result.REFUSED);
                }
                return false;
            }
        }
        return true;
    }
    private void drain() {
        while (true) {
            Entry entry;
            synchronized (this) {
                if (closed || !active.getAsBoolean() || pending.isEmpty()) {
                    admitted -= pending.size();
                    for (Entry abandoned : pending) release(abandoned);
                    pending.clear();
                    scheduled = false;
                    return;
                }
                entry = pending.removeFirst();
            }
            Result result;
            try {
                try { result = transact(entry); }
                catch (PaymentConfigMutation.ConflictException conflict) { result = Result.CONFLICT; }
                catch (Throwable failure) { report(failure); result = Result.FAILED; }
            } finally {
                synchronized (this) { admitted--; }
                release(entry);
            }
            complete(entry, result);
        }
    }
    private Result transact(Entry entry) {
        if (entry.operation() != null) {
            if (!isActive()) return Result.REFUSED;
            Result result = entry.operation().get();
            if (result == Result.COMMITTED && isActive()) {
                try {
                    PaymentSettingSnapshot committed = transport.read();
                    if (committed != null && isActive()) snapshot = committed;
                } catch (Throwable failure) { report(failure); }
            }
            return result;
        }
        // At most one conflict retry, always reread and rederive; never resend a stale whole table.
        for (int attempt = 0; attempt < 2; attempt++) {
            if (!isActive()) return Result.REFUSED;
            PaymentSettingSnapshot fresh = transport.read();
            if (fresh == null || !isActive()) return Result.REFUSED;
            snapshot = fresh;
            Map<String, Object> changes = Map.copyOf(entry.derive().apply(fresh));
            if (changes.isEmpty()) return Result.UNCHANGED;
            Map<String, Object> expected = new LinkedHashMap<>();
            // The rule may depend on enable/template fields besides its written fields.
            // Capture all active source expectations here on the worker, never in a high-frequency Hook.
            for (String key : AutoRedPacketSettings.BY_SOURCE_KEY.keySet())
                expected.put(key, fresh.explicitValue(key));
            PaymentConfigMutation.validateHost(expected, changes);
            if (!isActive()) return Result.REFUSED;
            Result result = transport.commit(Collections.unmodifiableMap(expected), changes);
            if (result == Result.CONFLICT) continue;
            if (result == Result.COMMITTED && isActive()) {
                try {
                    PaymentSettingSnapshot committed = transport.read();
                    if (committed != null && isActive()) snapshot = committed;
                } catch (Throwable refreshFailure) {
                    // The write committed. Report refresh failure without inviting duplicate writes.
                    report(refreshFailure);
                }
            }
            return result;
        }
        return Result.CONFLICT;
    }
    private synchronized boolean isActive() { return !closed && active.getAsBoolean(); }
    private void complete(Entry entry, Result result) {
        if (!isActive()) return;
        try { entry.completion().accept(result); } catch (Throwable failure) { report(failure); }
    }
    private void report(Throwable failure) {
        if (isActive()) try { errors.accept(failure); } catch (Throwable ignored) { }
    }
    public synchronized int size() { return admitted; }
    @Override public synchronized void close() {
        closed = true;
        admitted -= pending.size();
        for (Entry abandoned : pending) release(abandoned);
        pending.clear();
    }
}
