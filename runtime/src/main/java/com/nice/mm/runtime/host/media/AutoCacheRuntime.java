package com.nice.mm.runtime.host.media;

import android.app.Application;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import com.nice.mm.core.feature.AutoCacheSettings;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.lifecycle.DeferredCleanup;
import com.nice.mm.core.lifecycle.KeyedCallbacks;
import com.nice.mm.core.lifecycle.ResourceBudget;
import com.nice.mm.runtime.host.HostEnvironment;
import com.nice.mm.runtime.host.payment.PaymentMessagePayload;
import java.lang.reflect.Field;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

/** Metadata-only AddMsg observation, one coalesced timer and one shared worker task. */
public final class AutoCacheRuntime implements DeferredCleanup {
    private static final int CAPACITY = 128, BATCH = 8;
    private static final ResourceBudget TIMERS = new ResourceBudget(Map.of(AutoCacheSettings.ID, 2L));
    private static final long STATE_BYTES = 512L * 1024;
    private static final ResourceBudget STATE = new ResourceBudget(Map.of(AutoCacheSettings.ID, STATE_BYTES));
    private final FeatureContext context;
    private final CacheStore store;
    private final NativeMediaCache nativeCache;
    private final PaymentMessagePayload payload;
    private final Field messageType, messageId;
    private final Set<String> chats;
    private final String mode;
    private final KeyedCallbacks timer;
    private final Object scheduling = new Object();
    private final Map<Key, Pending> pending = new LinkedHashMap<>();
    private final AtomicBoolean reported = new AtomicBoolean();
    private volatile boolean closed;
    private boolean queued, working;
    private long retryNotBefore;
    private long timerDue = Long.MAX_VALUE; // guarded by scheduling
    private final AutoCloseable statePermit;
    private boolean released;
    private record Key(String talker, long id, boolean local) { }
    private static final class Pending {
        final Key key;
        final long expires;
        long localId, serverId;
        long due, submitted = -1;
        int attempts;
        Pending(Key key, long local, long server, long now) {
            this.key = key; localId = local; serverId = server; due = now + 500; expires = now + 3_600_500;
        }
    }
    private AutoCacheRuntime(FeatureContext context, ClassLoader loader) throws Exception {
        this.context = context;
        mode = context.setting(AutoCacheSettings.TYPE);
        String selected = context.setting(AutoCacheSettings.CHATS);
        chats = selected.isEmpty() ? Set.of() : Set.copyOf(java.util.Arrays.asList(selected.split("\\|")));
        store = new CacheStore(context, loader);
        nativeCache = new NativeMediaCache(store, loader, context.hostProfile());
        payload = new PaymentMessagePayload(context.requireHostCapability(com.nice.mm.core.host.HostCapability.AUTO_CACHE).versionCode(), loader);
        Class<?> raw = Class.forName(context.hostProfile() == com.nice.mm.core.host.HostProfile.V8080_3220 ? "gd5.k4" : "pc5.k4", false, loader);
        messageType = CacheStore.field(raw, "g", int.class);
        messageId = CacheStore.field(raw, "r", long.class);
        Handler handler = new Handler(Looper.getMainLooper());
        timer = new KeyedCallbacks(new KeyedCallbacks.Dispatcher() {
            public boolean enqueue(Runnable callback, long delay) { return handler.postDelayed(callback, delay); }
            public void remove(Runnable callback) { handler.removeCallbacks(callback); }
        }, TIMERS, context.id(), 1, this::active, this::report);
        // Cross-generation reservation outlives the ordinary cache when a worker is still inside host code.
        // Includes 128 bounded talkers, keys, retry metadata and the selected-chat set; no XML retained.
        statePermit = STATE.reserve(context.id(), STATE_BYTES);
    }
    public static void install(FeatureContext context, Application application) throws Exception {
        HostEnvironment.requireWorker();
        MediaBindings.requireHost(context, com.nice.mm.core.host.HostCapability.AUTO_CACHE);
        context.requireHostCapability(com.nice.mm.core.host.HostCapability.DIRECTORY);
        switch (context.hostProfile()) {
            case V8078_3180, V8080_3220 -> { }
            default -> throw new UnsupportedOperationException("Cache host profile unsupported");
        }
        AutoCacheRuntime runtime = new AutoCacheRuntime(context, application.getClassLoader());
        context.own(runtime);
        context.modify(runtime.payload.resultEntryPoint(), call -> {
            Object result = call.proceed();
            try { runtime.receive(call.argument(0), result); }
            catch (Exception failure) { runtime.report(failure); }
            return result;
        });
    }
    private boolean active() { return !closed && context.isActive(); }
    private void report(Throwable failure) { if (reported.compareAndSet(false, true)) context.report(failure); }
    private void receive(Object value, Object result) throws Exception {
        if (!active()) return;
        Object raw = payload.unwrap(value);
        if (raw == null) return;
        int kind = CacheMessage.normalize(messageType.getInt(raw));
        if (kind != 3 && kind != 43 && (kind != 49 || AutoCacheSettings.TYPE_MEDIA.equals(mode))) return;
        long server = messageId.getLong(raw);
        String sender = payload.from(raw), recipient = payload.to(raw);
        // Account direction is available in the AddMsg payload; the conversation is taken from q0.a.
        if (sender == null || sender.isBlank() || sender.length() > 512 || recipient == null
                || !store.account().equals(recipient)) return;
        CacheStore.MessageIdentity identity = store.identity(result, server);
        if (identity == null || identity.localId() <= 0 || identity.isSend() != 0
                || sender.equals(store.account())) return;
        String chat = identity.talker();
        if (!chats.isEmpty() && !chats.contains(chat)) return;
        long local = identity.localId();
        Key key = new Key(chat, server > 0 ? server : local, server <= 0);
        boolean full;
        synchronized (this) {
            if (!active()) return;
            Pending previous = pending.get(key);
            if (previous != null) { if (local > 0) previous.localId = local; return; }
            full = pending.size() >= CAPACITY;
            if (!full) pending.put(key, new Pending(key, local, server, SystemClock.elapsedRealtime()));
        }
        if (full) report(new IllegalStateException("Auto cache pending capacity"));
        else arm();
    }
    /** Serialize timer replacement without holding the metadata lock during platform calls. */
    private void arm() {
        synchronized (scheduling) {
            long next = Long.MAX_VALUE;
            synchronized (this) {
                if (!active() || queued || working || pending.isEmpty()) return;
                for (Pending item : pending.values()) next = Math.min(next, item.due);
                next = Math.max(next, retryNotBefore);
            }
            if (next >= timerDue) return;
            timerDue = next;
            if (!timer.post("cache-due", Math.max(0, next - SystemClock.elapsedRealtime()), this::dispatch)) {
                timerDue = Long.MAX_VALUE;
                report(new IllegalStateException("Auto cache timer rejected"));
            }
        }
    }
    private void dispatch() {
        synchronized (scheduling) { timerDue = Long.MAX_VALUE; }
        synchronized (this) {
            if (!active() || queued || working || pending.isEmpty()) return;
            queued = true;
        }
        try { context.submit(this::drain); }
        catch (RuntimeException failure) {
            synchronized (this) {
                queued = false;
                retryNotBefore = SystemClock.elapsedRealtime() + 1000;
            }
            report(failure);
            releaseIfClosed();
            arm();
        }
    }
    private void drain() {
        synchronized (this) {
            queued = false;
            if (!active()) return;
            working = true;
        }
        try {
            for (int count = 0; count < BATCH && active(); count++) {
                Pending item = null;
                long now = SystemClock.elapsedRealtime();
                synchronized (this) {
                    for (Pending candidate : pending.values())
                        if (candidate.due <= now && (item == null || candidate.due < item.due)) item = candidate;
                }
                if (item == null) break;
                boolean done = now >= item.expires || item.attempts >= 721;
                try {
                    if (!done && active()) {
                        long local;
                        synchronized (this) { local = item.localId; }
                        CacheMessage message = store.read(item.key.talker(), local, item.serverId);
                        if (message != null) {
                            if (!message.accepts(mode)) done = true;
                            else if (nativeCache.complete(message)) done = true;
                            else if (item.submitted < 0 || now - item.submitted >= 60_000) {
                                if (active() && nativeCache.check(message, true)) item.submitted = now;
                            }
                        }
                    }
                } catch (Exception failure) { report(failure); }
                synchronized (this) {
                    if (done || !active()) pending.remove(item.key);
                    else { item.attempts++; item.due = SystemClock.elapsedRealtime() + 5000; }
                }
            }
        } finally {
            synchronized (this) { working = false; }
            releaseIfClosed();
            arm();
        }
    }
    private void releaseIfClosed() {
        Exception error = null;
        synchronized (this) {
            if (!closed || working || released) return;
            try { statePermit.close(); released = true; }
            catch (Exception failure) { error = failure; }
        }
        if (error != null) report(error);
    }
    @Override public void close() {
        synchronized (this) { closed = true; queued = false; pending.clear(); }
        timer.close();
        releaseIfClosed();
    }
    @Override public boolean cleanupComplete() {
        synchronized (this) { if (!released) return false; }
        return timer.outstandingCount() == 0;
    }
}
