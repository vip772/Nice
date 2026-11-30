package com.nice.mm.runtime.host.homebar;

import android.app.Application;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import com.nice.mm.core.lifecycle.DeferredCleanup;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.feature.FloatingHomeBarSettings;
import com.nice.mm.runtime.config.PaymentMediaStore;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;

/** Bounded worker decoder for home-bar PNGs; cancellation and cleanup follow actual task exit. */
public final class HomeBarIconLoader implements DeferredCleanup {
    @FunctionalInterface public interface Delivery {
        void deliver(Object owner, long generation, Map<String, HomeBarUi.IconBitmap> icons);
    }

    private final FeatureContext feature;
    private final Application application;
    private final HomeBarRenderResources resources;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Delivery deliver;
    private final Runnable cleanupReady;
    private final Map<Object, Request> requests = new LinkedHashMap<>();
    private final ArrayList<AutoCloseable> pendingDisposals = new ArrayList<>();
    private TaskTicket activeTicket;
    private Request activeRequest;
    private int pendingCallbacks;
    private boolean closed;

    public HomeBarIconLoader(FeatureContext feature, Application application,
                             HomeBarRenderResources resources, Delivery deliver, Runnable cleanupReady) {
        this.feature = Objects.requireNonNull(feature);
        this.application = Objects.requireNonNull(application);
        this.resources = Objects.requireNonNull(resources);
        this.deliver = Objects.requireNonNull(deliver);
        this.cleanupReady = Objects.requireNonNull(cleanupReady);
    }

    /** Main-thread entry point. Each window keeps only its latest pending request. */
    public synchronized void request(Object owner, List<String> references) {
        if (closed) return;
        Request request = requests.computeIfAbsent(Objects.requireNonNull(owner), Request::new);
        request.generation++;
        request.references = canonicalReferences(references);
        request.pending = true;
        if (request == activeRequest && activeTicket != null && activeTicket.future != null)
            activeTicket.future.cancel(true);
        pumpLocked();
    }

    /** Retired requests remain registered until their admitted worker really exits. */
    public synchronized void remove(Object owner) {
        Request request = requests.get(owner);
        if (request == null) return;
        request.retired = true;
        request.pending = false;
        request.generation++;
        if (request == activeRequest && activeTicket != null && activeTicket.future != null)
            activeTicket.future.cancel(true);
        else requests.remove(owner, request);
        pumpLocked();
    }

    private void pumpLocked() {
        if (closed || activeTicket != null) return;
        Request next = requests.values().stream().filter(item -> !item.retired && item.pending).findFirst().orElse(null);
        if (next == null) return;
        next.pending = false;
        if (next.references.isEmpty()) {
            long generation = next.generation;
            if (!postMain(() -> finishWithoutTask(next, generation))) pumpLocked();
            return;
        }
        TaskTicket ticket = new TaskTicket();
        activeTicket = ticket;
        activeRequest = next;
        ticket.owner = next;
        ticket.generation = next.generation;
        List<String> references = next.references;
        try {
            // Ticket is installed before submit: cancellation/close may race an immediate worker start.
            ticket.future = feature.submit(() -> {
                ticket.started = true;
                Map<String, HomeBarUi.IconBitmap> icons = decode(references);
                if (!postMain(() -> finish(next, ticket, ticket.generation, icons))) {
                    synchronized (HomeBarIconLoader.this) { retireIconsLocked(icons); }
                    deliveryFinished(next, ticket);
                }
            }, () -> {
                taskExited(next, ticket);
                cleanupReady.run();
            });
        } catch (RejectedExecutionException refused) {
            activeTicket = null;
            activeRequest = null;
            ticket.exited = true;
            // Capacity/refusal is a local icon fallback. Keep no stale pending flag or loop.
            pumpLocked();
        }
    }

    private boolean postMain(Runnable action) {
        synchronized (this) { pendingCallbacks++; }
        boolean posted;
        try {
            posted = main.post(() -> {
                try { action.run(); }
                finally { callbackFinished(); }
            });
        } catch (Throwable failure) {
            feature.report(failure);
            posted = false;
        }
        if (posted) return true;
        callbackFinished();
        return false;
    }

    private void callbackFinished() {
        boolean wake;
        synchronized (this) {
            if (pendingCallbacks <= 0) throw new IllegalStateException("Home bar callback accounting underflow");
            pendingCallbacks--;
            retryDisposalsLocked();
            wake = closed;
        }
        if (wake) cleanupReady.run();
    }

    private void finishWithoutTask(Request request, long generation) {
        boolean current;
        synchronized (this) {
            current = !closed && !request.retired && requests.get(request.owner) == request
                    && request.generation == generation;
        }
        try {
            if (current) deliver.deliver(request.owner, generation, Map.of());
        } catch (Throwable ignored) {
        } finally {
            synchronized (this) { pumpLocked(); }
        }
    }

    private void finish(Request request, TaskTicket ticket, long generation,
                        Map<String, HomeBarUi.IconBitmap> icons) {
        try {
            synchronized (this) {
                boolean current = !closed && !request.retired && requests.get(request.owner) == request
                        && request.generation == generation;
                if (!current) { retireIconsLocked(icons); return; }
            }
            try { deliver.deliver(request.owner, generation, icons); }
            catch (Throwable failure) { synchronized (this) { retireIconsLocked(icons); } }
        } finally { deliveryFinished(request, ticket); }
    }

    private synchronized void deliveryFinished(Request request, TaskTicket ticket) {
        ticket.delivered = true;
        advanceLocked(request, ticket);
    }

    private synchronized void taskExited(Request request, TaskTicket ticket) {
        ticket.exited = true;
        if (!ticket.started) ticket.delivered = true;
        advanceLocked(request, ticket);
    }

    private void advanceLocked(Request request, TaskTicket ticket) {
        // Keep only one candidate map feature-wide, including results waiting on main.
        // Actual worker exit alone is insufficient: posted bitmaps still consume quota.
        if (activeTicket != ticket || !ticket.exited || !ticket.delivered) return;
        activeTicket = null;
        activeRequest = null;
        if (request.retired || closed) requests.remove(request.owner, request);
        retryDisposalsLocked();
        pumpLocked();
    }

    private Map<String, HomeBarUi.IconBitmap> decode(List<String> references) {
        Map<String, HomeBarUi.IconBitmap> result = new LinkedHashMap<>();
        try {
            for (String reference : references) {
                if (Thread.currentThread().isInterrupted() || !feature.isActive()) break;
                try {
                    HomeBarUi.IconBitmap icon = decodeOne(reference);
                    if (icon != null) result.put(reference, icon);
                } catch (Exception ignored) {
                    // A bad or unavailable slot falls back locally; other PNG slots remain usable.
                }
            }
            return result;
        } catch (Throwable failure) {
            synchronized (this) { retireIconsLocked(result); }
            return Map.of();
        }
    }

    private HomeBarUi.IconBitmap decodeOne(String reference) throws IOException {
        Uri uri = PaymentMediaStore.uriForReference(reference);
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        try (ParcelFileDescriptor descriptor = application.getContentResolver().openFileDescriptor(uri, "r")) {
            if (descriptor == null) throw new IOException("Home bar icon unavailable");
            BitmapFactory.decodeFileDescriptor(descriptor.getFileDescriptor(), null, bounds);
        }
        if (!"image/png".equals(bounds.outMimeType) || bounds.outWidth < 1 || bounds.outHeight < 1
                || bounds.outWidth > FloatingHomeBarSettings.MAX_ICON_DIMENSION
                || bounds.outHeight > FloatingHomeBarSettings.MAX_ICON_DIMENSION)
            throw new IOException("Invalid home bar icon");
        long weight = (long) bounds.outWidth * bounds.outHeight * 4L;
        final AutoCloseable reservation;
        try { reservation = resources.reserve(weight); }
        catch (Exception failure) { throw new IOException("Home bar icon reservation failed", failure); }
        Bitmap bitmap = null;
        try {
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inPreferredConfig = Bitmap.Config.ARGB_8888;
            options.inScaled = false;
            try (ParcelFileDescriptor descriptor = application.getContentResolver().openFileDescriptor(uri, "r")) {
                if (descriptor == null) throw new IOException("Home bar icon unavailable");
                bitmap = BitmapFactory.decodeFileDescriptor(descriptor.getFileDescriptor(), null, options);
            }
            if (bitmap == null || bitmap.isRecycled() || bitmap.getWidth() != bounds.outWidth
                    || bitmap.getHeight() != bounds.outHeight
                    || bitmap.getAllocationByteCount() > 4L * FloatingHomeBarSettings.MAX_ICON_DIMENSION
                            * FloatingHomeBarSettings.MAX_ICON_DIMENSION)
                throw new IOException("Invalid home bar icon bitmap");
            if (Thread.currentThread().isInterrupted() || !feature.isActive())
                throw new IOException("Home bar icon load cancelled");
            return new HomeBarUi.IconBitmap(bitmap, reservation);
        } catch (Throwable failure) {
            // A failed decode still owns its allocation. Reuse the same retryable disposal
            // path as stale deliveries, keeping the lease until recycle and close both succeed.
            synchronized (this) {
                pendingDisposals.add(bitmap == null ? reservation : new HomeBarUi.IconBitmap(bitmap, reservation));
                retryDisposalsLocked();
            }
            if (failure instanceof IOException io) throw io;
            if (failure instanceof RuntimeException runtime) throw runtime;
            if (failure instanceof Error error) throw error;
            throw new IOException("Home bar icon decode failed", failure);
        }
    }

    private void retireIconsLocked(Map<String, HomeBarUi.IconBitmap> icons) {
        for (HomeBarUi.IconBitmap icon : icons.values()) {
            if (pendingDisposals.stream().noneMatch(existing -> existing == icon)) pendingDisposals.add(icon);
        }
        retryDisposalsLocked();
    }

    private void retryDisposalsLocked() {
        var iterator = pendingDisposals.iterator();
        while (iterator.hasNext()) {
            try { iterator.next().close(); iterator.remove(); }
            catch (Throwable ignored) { /* Failed close remains charged and retryable. */ }
        }
    }

    private static List<String> canonicalReferences(List<String> references) {
        if (references == null || references.isEmpty()) return List.of();
        LinkedHashSet<String> unique = new LinkedHashSet<>();
        for (String reference : references) {
            if (reference != null && !reference.isEmpty() && FloatingHomeBarSettings.validIconReference(reference))
                unique.add(reference);
        }
        if (unique.size() > FloatingHomeBarSettings.SLOTS.size()) throw new IllegalArgumentException("Home bar icon capacity");
        return List.copyOf(unique);
    }

    @Override public synchronized void close() {
        closed = true;
        var iterator = requests.values().iterator();
        while (iterator.hasNext()) {
            Request request = iterator.next();
            request.retired = true;
            request.pending = false;
            request.generation++;
            if (request != activeRequest) iterator.remove();
        }
        if (activeTicket != null && activeTicket.future != null) activeTicket.future.cancel(true);
        retryDisposalsLocked();
    }

    /** True only after every accepted task has exited, callback is delivered, and disposal debt is empty. */
    public synchronized boolean cleanupComplete() {
        retryDisposalsLocked();
        return closed && activeTicket == null && requests.isEmpty()
                && pendingCallbacks == 0 && pendingDisposals.isEmpty();
    }

    private static final class TaskTicket {
        volatile Future<?> future;
        volatile boolean started;
        boolean exited;
        boolean delivered;
        Request owner;
        long generation;
    }
    private static final class Request {
        final Object owner;
        long generation;
        List<String> references = List.of();
        boolean pending;
        boolean retired;
        Request(Object owner) { this.owner = owner; }
    }
}
