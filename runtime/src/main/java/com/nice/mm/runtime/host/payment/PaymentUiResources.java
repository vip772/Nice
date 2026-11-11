package com.nice.mm.runtime.host.payment;

import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewTreeObserver;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.lifecycle.ResourceBudget;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.RejectedExecutionException;
/** Main-thread UI ownership. Cleanup has a reserved message, independent of the business queue.
 * A lease stays charged across closed generations until the main thread actually detaches listeners.
 * Failure to detach quarantines the lease; it never reports a successful release.
 */
public final class PaymentUiResources implements com.nice.mm.core.lifecycle.DeferredCleanup {
    private static final ResourceBudget OWNERS = new ResourceBudget(8, 2, 8);
    private record Layout(View view, ViewTreeObserver observer, ViewTreeObserver.OnGlobalLayoutListener listener,
                          View.OnAttachStateChangeListener attachment) { }
    private final FeatureContext context;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final AutoCloseable permit;
    private final List<Layout> layouts = new ArrayList<>();
    private final List<WeakReference<Object>> clicked = new ArrayList<>();
    private volatile boolean closed;
    private volatile boolean released;
    private boolean cleanupQueued;
    private int registrations; // Main thread only; defer reentrant close until platform registration exits.
    public PaymentUiResources(FeatureContext context) throws Exception {
        this.context = context;
        permit = OWNERS.reserve(context.id(), 1);
        context.own(this);
    }
    private void requireMain() {
        if (Looper.myLooper() != Looper.getMainLooper()) throw new IllegalStateException("Payment UI requires main thread");
    }
    public boolean wasClicked(Object target) {
        requireMain();
        for (int i = clicked.size() - 1; i >= 0; i--) {
            Object value = clicked.get(i).get();
            if (value == null) clicked.remove(i);
            else if (value == target) return true;
        }
        return false;
    }
    public void markClicked(Object target) {
        requireMain();
        if (closed || !context.isActive() || target == null || wasClicked(target)) return;
        // Exhaustion is visible; do not silently evict live click deduplication.
        if (clicked.size() >= 128) throw new RejectedExecutionException("Payment UI click capacity");
        clicked.add(new WeakReference<>(target));
    }
    public void forgetClicked(Object target) {
        requireMain();
        clicked.removeIf(reference -> reference.get() == null || reference.get() == target);
    }
    public boolean listen(View view, ViewTreeObserver.OnGlobalLayoutListener listener) {
        requireMain();
        if (closed || !context.isActive()) return false;
        remove(view);
        if (layouts.size() >= 32) throw new RejectedExecutionException("Payment UI listener capacity");
        ViewTreeObserver observer = view.getViewTreeObserver();
        View.OnAttachStateChangeListener attachment = new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View target) { }
            @Override public void onViewDetachedFromWindow(View target) { remove(target); forgetClicked(target); }
        };
        ViewTreeObserver.OnGlobalLayoutListener guarded = () -> {
            if (!closed && context.isActive()) listener.onGlobalLayout();
        };
        Layout layout = new Layout(view, observer, guarded, attachment);
        // Record ownership before platform registration: a platform call can throw after
        // attaching. Failed rollback must remain tracked for the close pass.
        layouts.add(layout);
        registrations++;
        try {
            observer.addOnGlobalLayoutListener(guarded);
            view.addOnAttachStateChangeListener(attachment);
        } catch (RuntimeException failure) {
            try { detach(layout); layouts.remove(layout); }
            catch (RuntimeException cleanup) { failure.addSuppressed(cleanup); }
            throw failure;
        } finally {
            registrations--;
            if (closed && registrations == 0) close();
        }
        // close() may have been called on a worker during registration.
        if (closed || !context.isActive()) { remove(view); return false; }
        return true;
    }
    public void remove(View view) {
        requireMain();
        for (int i = layouts.size() - 1; i >= 0; i--) {
            Layout layout = layouts.get(i);
            if (layout.view() != view) continue;
            detach(layout);
            layouts.remove(i);
        }
    }
    private void detach(Layout layout) {
        RuntimeException failure = null;
        try {
            if (layout.observer().isAlive()) layout.observer().removeOnGlobalLayoutListener(layout.listener());
        } catch (RuntimeException error) { failure = error; }
        try {
            ViewTreeObserver current = layout.view().getViewTreeObserver();
            if (current != layout.observer() && current.isAlive()) current.removeOnGlobalLayoutListener(layout.listener());
        } catch (RuntimeException error) {
            if (failure == null) failure = error; else failure.addSuppressed(error);
        }
        try { layout.view().removeOnAttachStateChangeListener(layout.attachment()); }
        catch (RuntimeException error) {
            if (failure == null) failure = error; else failure.addSuppressed(error);
        }
        if (failure != null) throw failure;
    }
    @Override public synchronized boolean cleanupComplete() { return released; }
    @Override public void close() {
        synchronized (this) {
            closed = true;
            if (released || cleanupQueued) return;
            if (Looper.myLooper() == Looper.getMainLooper() && registrations != 0) return;
            cleanupQueued = true;
        }
        if (Looper.myLooper() == Looper.getMainLooper()) releaseOnMain();
        else {
            boolean posted;
            try { posted = main.post(this::releaseOnMain); }
            catch (RuntimeException failure) {
                synchronized (this) { cleanupQueued = false; }
                context.report(failure);
                return;
            }
            if (!posted) {
                synchronized (this) { cleanupQueued = false; }
                // Preserve ownership budget. A later explicit close can retry without polling.
                context.report(new RejectedExecutionException("Payment UI cleanup rejected"));
            }
        }
    }
    private void releaseOnMain() {
        requireMain();
        if (released) return;
        boolean failed = false;
        for (int i = layouts.size() - 1; i >= 0; i--) {
            try { detach(layouts.get(i)); layouts.remove(i); }
            catch (RuntimeException error) { failed = true; context.report(error); }
        }
        clicked.clear();
        if (!failed) {
            try { permit.close(); released = true; }
            catch (Exception failure) { context.report(failure); }
        }
        synchronized (this) { cleanupQueued = false; }
    }
}