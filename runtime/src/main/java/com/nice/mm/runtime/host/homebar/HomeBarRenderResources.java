package com.nice.mm.runtime.host.homebar;

import com.nice.mm.core.lifecycle.DeferredCleanup;
import com.nice.mm.core.lifecycle.ResourceBudget;
import java.util.concurrent.RejectedExecutionException;

/** Explicit accounting for graphics layers, native icon snapshots and their temporary overlap. */
public final class HomeBarRenderResources implements DeferredCleanup {
    private static final String OWNER = "floating_home_bar";
    private final ResourceBudget bytes;
    private final ResourceBudget entries;
    private boolean closed;
    private int outstanding;

    public HomeBarRenderResources(ResourceBudget bytes, ResourceBudget entries) {
        this.bytes = java.util.Objects.requireNonNull(bytes);
        this.entries = java.util.Objects.requireNonNull(entries);
    }

    /** Reserve before allocation. Refusal never accepts or releases somebody else's resource. */
    public synchronized AutoCloseable reserve(long weight) throws Exception {
        if (closed || weight <= 0) throw new RejectedExecutionException("Home bar render resource unavailable");
        AutoCloseable entry = entries.reserve(OWNER, 1);
        final AutoCloseable allocation;
        try { allocation = bytes.reserve(OWNER, weight); }
        catch (Exception | Error failure) { entry.close(); throw failure; }
        outstanding++;
        return new AutoCloseable() {
            private boolean released;
            @Override public void close() throws Exception {
                synchronized (HomeBarRenderResources.this) {
                    if (released) return;
                    allocation.close();
                    entry.close();
                    outstanding--;
                    released = true;
                }
            }
        };
    }

    /** Deferred renderer disposal retains both its reservations and its owning session. */
    @Override public synchronized void close() { closed = true; }

    @Override public synchronized boolean cleanupComplete() { return closed && outstanding == 0; }

    public synchronized int outstanding() { return outstanding; }
}
