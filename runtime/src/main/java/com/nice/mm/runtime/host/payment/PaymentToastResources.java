package com.nice.mm.runtime.host.payment;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.lifecycle.ResourceBudget;
import java.util.ArrayList;
import java.util.List;

/** Owns pending and visible toasts until cancellation succeeds, including across generations. */
public final class PaymentToastResources implements com.nice.mm.core.lifecycle.DeferredCleanup {
    private static final ResourceBudget BUDGET = new ResourceBudget(32, 4, 8);
    private final FeatureContext context;
    private final Context host;
    private final PaymentMainQueue queue;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final List<Entry> entries = new ArrayList<>(4);
    private volatile boolean closed;
    private boolean cleanupQueued;
    private long sequence;

    private static final class Entry {
        final AutoCloseable permit;
        final long sequence;
        Toast toast; // Main-thread access only.
        boolean released;
        java.util.function.Consumer<Boolean> completion;
        java.util.function.BooleanSupplier active = () -> true;
        Entry(AutoCloseable permit, long sequence) { this.permit = permit; this.sequence = sequence; }
    }

    public PaymentToastResources(FeatureContext context, Context host) throws Exception {
        this.context = context;
        this.host = host;
        queue = PaymentMainQueue.open(context);
        context.own(this);
    }

    public boolean show(String text) { return show(text, null); }
    public boolean show(String text, java.util.function.Consumer<Boolean> completion) {
        return show(text, completion, () -> true);
    }
    public boolean show(String text, java.util.function.Consumer<Boolean> completion,
                        java.util.function.BooleanSupplier active) {
        if (text == null || text.isEmpty()) return false;
        if (text.length() > 8192) { report(); return false; }
        Entry entry;
        synchronized (this) {
            if (closed || !context.isActive()) return false;
            entry = new Entry(BUDGET.reserve(context.id(), 1), ++sequence);
            entry.completion = completion;
            entry.active = active;
            entries.add(entry);
        }
        try {
            if (queue.post("toast:" + entry.sequence, 0, () -> showOnMain(entry, text))) return true;
        } catch (RuntimeException failure) { report(); }
        // A rejected post never invokes showOnMain, so no platform Toast exists.
        release(entry);
        return false;
    }

    private void showOnMain(Entry entry, String text) {
        synchronized (this) { if (entry.released) return; }
        if (closed || !context.isActive() || !entry.active.getAsBoolean()) { cancelOnMain(entry); return; }
        try {
            entry.toast = Toast.makeText(host, text, Toast.LENGTH_SHORT);
            if (closed || !context.isActive() || !entry.active.getAsBoolean()) { cancelOnMain(entry); return; }
            entry.toast.show();
            complete(entry, true);
            if (closed || !context.isActive() || !entry.active.getAsBoolean()) { cancelOnMain(entry); return; }
            // Android does not expose a pre-30 hidden callback. A bounded cleanup task cancels
            // a short toast after its normal visible interval; no polling or recurring work.
            if (!queue.post("toast-stop:" + entry.sequence, 3500, () -> cancelOnMain(entry)))
                cancelOnMain(entry);
        } catch (Throwable failure) { complete(entry, false); report(); cancelOnMain(entry); }
    }

    private void cancelOnMain(Entry entry) {
        synchronized (this) { if (entry.released) return; }
        try {
            if (entry.toast != null) entry.toast.cancel();
            release(entry);
        } catch (Throwable failure) { report(); }
    }

    private void complete(Entry entry, boolean success) {
        java.util.function.Consumer<Boolean> completion;
        synchronized (this) { completion=entry.completion; entry.completion=null; }
        if (completion != null) { try { completion.accept(success); } catch (RuntimeException failure) { report(); } }
    }
    private void release(Entry entry) {
        complete(entry, false);
        synchronized (this) {
            if (entry.released) return;
            entry.released = true;
            entries.remove(entry);
        }
        try { entry.permit.close(); } catch (Exception failure) { report(); }
    }

    @Override public synchronized boolean cleanupComplete() { return entries.isEmpty(); }
    @Override public void close() {
        closed = true;
        queue.close();
        synchronized (this) {
            if (cleanupQueued || entries.isEmpty()) return;
            cleanupQueued = true;
        }
        boolean posted;
        try { posted = main.post(this::cleanupOnMain); }
        catch (RuntimeException failure) { posted = false; }
        if (!posted) {
            synchronized (this) { cleanupQueued = false; }
            report();
        }
    }

    private void cleanupOnMain() {
        List<Entry> snapshot;
        synchronized (this) { cleanupQueued = false; snapshot = new ArrayList<>(entries); }
        for (Entry entry : snapshot) { complete(entry, false); cancelOnMain(entry); }
    }

    private void report() { context.report(new IllegalStateException("Payment toast operation failed")); }
}
