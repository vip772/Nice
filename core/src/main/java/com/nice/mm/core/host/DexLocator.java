package com.nice.mm.core.host;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;
/** No executor or polling. FeatureContext submits work; one scan at a time, no waiting queue. */
@SuppressWarnings("try")
public final class DexLocator implements AutoCloseable {
    public interface Backend extends AutoCloseable {
        List<String> methods(DexQuery query) throws Exception;
        @Override void close() throws Exception;
    }
    @FunctionalInterface public interface Factory { Backend open(HostIdentity.Source source) throws Exception; }
    private final HostIdentity identity;
    private final Factory factory;
    private final Runnable checkWorker;
    private final int capacity;
    private final Map<DexQuery, String> descriptors = new HashMap<>();
    private final Map<DexQuery, Boolean> failures = new HashMap<>();
    private final AtomicBoolean scanning = new AtomicBoolean();
    private volatile boolean closed;
    public DexLocator(HostIdentity identity, Factory factory, Runnable checkWorker, int capacity) {
        if (capacity < 1 || capacity > 256) throw new IllegalArgumentException();
        this.identity = java.util.Objects.requireNonNull(identity);
        this.factory = java.util.Objects.requireNonNull(factory);
        this.checkWorker = java.util.Objects.requireNonNull(checkWorker); this.capacity = capacity;
    }
    public Method locate(DexQuery query, String verifiedFastPath) throws Exception {
        checkWorker.run();
        if (closed) throw new RejectedExecutionException("DEX locator closed");
        if (verifiedFastPath != null) {
            try {
                Method method = MethodDescriptor.resolve(verifiedFastPath, identity.loader());
                if (MethodDescriptor.matches(method, query)) return method;
            } catch (ReflectiveOperationException | IllegalArgumentException ignored) { /* Fall back once. */ }
        }
        synchronized (this) {
            String cached = descriptors.get(query);
            if (cached != null) return MethodDescriptor.resolve(cached, identity.loader());
            if (failures.containsKey(query)) throw new IllegalStateException("DEX query previously failed");
            if (descriptors.size() + failures.size() >= capacity) throw new RejectedExecutionException("DEX cache full");
        }
        if (!scanning.compareAndSet(false, true)) throw new RejectedExecutionException("DEX scan busy");
        try {
            synchronized (this) {
                if (closed) throw new RejectedExecutionException("DEX locator closed");
                String cached = descriptors.get(query);
                if (cached != null) return MethodDescriptor.resolve(cached, identity.loader());
                if (failures.containsKey(query)) throw new IllegalStateException("DEX query previously failed");
                if (descriptors.size() + failures.size() >= capacity)
                    throw new RejectedExecutionException("DEX cache full");
            }
            LinkedHashSet<String> candidates = new LinkedHashSet<>();
            for (HostIdentity.Source source : identity.sources()) {
                if (closed || Thread.currentThread().isInterrupted()) throw new InterruptedException("DEX scan cancelled");
                try (Backend backend = factory.open(source)) {
                    List<String> found = backend.methods(query);
                    if (found.size() > 16) throw new IllegalStateException("DEX candidate budget");
                    for (String candidate : found) {
                        if (candidate == null || candidate.length() > 4096) throw new IllegalArgumentException("Candidate budget");
                        try {
                            Method method = MethodDescriptor.resolve(candidate, identity.loader());
                            if (MethodDescriptor.matches(method, query)) candidates.add(candidate);
                        } catch (ReflectiveOperationException ignored) { /* Stale APK candidate absent from patched loader. */ }
                        if (candidates.size() > 1) throw new IllegalStateException("Ambiguous DEX query");
                    }
                }
            }
            if (candidates.size() != 1) throw new NoSuchMethodException("DEX query unmatched");
            String descriptor = candidates.iterator().next();
            synchronized (this) {
                if (closed) throw new RejectedExecutionException("DEX locator closed");
                descriptors.put(query, descriptor);
            }
            return MethodDescriptor.resolve(descriptor, identity.loader());
        } catch (InterruptedException failure) { Thread.currentThread().interrupt(); throw failure; }
        catch (Exception | LinkageError failure) {
            synchronized (this) { if (!closed && descriptors.size() + failures.size() < capacity) failures.put(query, Boolean.TRUE); }
            throw failure;
        } finally { scanning.set(false); }
    }
    @Override public synchronized void close() { closed = true; descriptors.clear(); failures.clear(); }
}
