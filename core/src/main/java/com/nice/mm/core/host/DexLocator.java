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
    public static final int MAX_CANDIDATES = 16;
    public interface Backend extends AutoCloseable {
        List<String> methods(DexQuery query) throws Exception;
        @Override void close() throws Exception;
    }
    @FunctionalInterface public interface Factory { Backend open(HostIdentity.Source source) throws Exception; }
    private final HostIdentity identity;
    private final Factory factory;
    private final boolean overlay;
    private final Runnable checkWorker;
    private final int capacity;
    private final Map<DexQuery, List<String>> descriptors = new HashMap<>();
    private int descriptorCount;
    private final Map<DexQuery, Boolean> failures = new HashMap<>();
    private final AtomicBoolean scanning = new AtomicBoolean();
    private volatile boolean closed;
    private final Runnable checkCurrent;
    public DexLocator(HostIdentity identity, Factory factory, Runnable checkWorker, int capacity) {
        this(identity, factory, checkWorker, capacity, () -> { });
    }
    public DexLocator(HostIdentity identity, Factory factory, Runnable checkWorker, int capacity, Runnable checkCurrent) {
        if (capacity < 1 || capacity > 256) throw new IllegalArgumentException();
        this.identity = java.util.Objects.requireNonNull(identity);
        this.factory = java.util.Objects.requireNonNull(factory);
        overlay = identity.hasCodeOverlay();
        this.checkCurrent = java.util.Objects.requireNonNull(checkCurrent);
        this.checkWorker = java.util.Objects.requireNonNull(checkWorker); this.capacity = capacity;
    }
    private void requireCurrent() {
        if (closed) throw new RejectedExecutionException("DEX locator closed");
        try { checkCurrent.run(); }
        catch (RuntimeException failure) {
            close();
            throw new RejectedExecutionException("Host identity changed or unavailable", failure);
        }
        if (closed) throw new RejectedExecutionException("DEX locator closed");
    }
    public Method locate(DexQuery query, String verifiedFastPath) throws Exception {
        checkWorker.run();
        requireCurrent();
        if (verifiedFastPath != null) {
            try {
                Method method = MethodDescriptor.resolve(verifiedFastPath, identity.loader());
                // A descriptor verified on the APK is not evidence for a patched implementation.
                if ((!overlay || method.getDeclaringClass().getClassLoader() == identity.loader().getParent())
                        && MethodDescriptor.matches(method, query)) { requireCurrent(); return method; }
            } catch (ReflectiveOperationException | IllegalArgumentException ignored) { /* Fall back once. */ }
        }
        return locateCandidates(query, false).get(0);
    }
    /** Bounded exact-string discovery without weakening locate() ambiguity rejection. */
    public List<Method> locateAll(DexQuery query) throws Exception {
        checkWorker.run();
        if (!query.exactAnchors()) throw new IllegalArgumentException("Multiple targets require exact anchors");
        return locateCandidates(query, true);
    }
    /** Optional source queries: no matches is an empty, bounded negative-cache entry; errors still fail. */
    public List<Method> findAll(DexQuery query) throws Exception {
        checkWorker.run();
        if (!query.exactAnchors() && !(query.anyParameters() && query.anchors().size() >= 2))
            throw new IllegalArgumentException("Multiple targets require bounded string anchors");
        return locateCandidates(query, true, true);
    }
    private List<Method> resolve(List<String> candidates, boolean multiple) throws Exception {
        if (!multiple && candidates.size() != 1) throw new IllegalStateException("Ambiguous DEX query");
        var methods = new java.util.ArrayList<Method>(candidates.size());
        for (String candidate : candidates) methods.add(MethodDescriptor.resolve(candidate, identity.loader()));
        return List.copyOf(methods);
    }
    private List<Method> locateCandidates(DexQuery query, boolean multiple) throws Exception {
        return locateCandidates(query, multiple, false);
    }
    private List<Method> locateCandidates(DexQuery query, boolean multiple, boolean optional) throws Exception {
        requireCurrent();
        synchronized (this) {
            List<String> cached = descriptors.get(query);
            if (cached != null) return resolve(cached, multiple);
            if (failures.containsKey(query)) {
                if (optional && !failures.get(query)) return List.of();
                throw new IllegalStateException("DEX query previously failed");
            }
            if (descriptorCount + failures.size() >= capacity) throw new RejectedExecutionException("DEX cache full");
        }
        if (!scanning.compareAndSet(false, true)) throw new RejectedExecutionException("DEX scan busy");
        try {
            synchronized (this) {
                if (closed) throw new RejectedExecutionException("DEX locator closed");
                List<String> cached = descriptors.get(query);
                if (cached != null) return resolve(cached, multiple);
                if (failures.containsKey(query)) {
                    if (optional && !failures.get(query)) return List.of();
                    throw new IllegalStateException("DEX query previously failed");
                }
                if (descriptorCount + failures.size() >= capacity)
                    throw new RejectedExecutionException("DEX cache full");
            }
            LinkedHashSet<String> candidates = new LinkedHashSet<>();
            for (HostIdentity.Source source : identity.dexSources()) {
                if (closed || Thread.currentThread().isInterrupted()) throw new InterruptedException("DEX scan cancelled");
                try (Backend backend = factory.open(source)) {
                    List<String> found = backend.methods(query);
                    if (found.size() > MAX_CANDIDATES) throw new IllegalStateException("DEX candidate budget");
                    for (String candidate : found) {
                        if (candidate == null || candidate.length() > 4096) throw new IllegalArgumentException("Candidate budget");
                        try {
                            Method method = MethodDescriptor.resolve(candidate, identity.loader());
                            // A shadowed base method may have the same signature but different anchors.
                            if (overlay && !definedBy(source, method.getDeclaringClass().getClassLoader())) continue;
                            if (MethodDescriptor.matches(method, query)) candidates.add(candidate);
                        } catch (ReflectiveOperationException ignored) { /* Stale APK candidate absent from patched loader. */ }
                        if (!multiple && candidates.size() > 1) throw new IllegalStateException("Ambiguous DEX query");
                        if (candidates.size() > MAX_CANDIDATES) throw new IllegalStateException("DEX candidate budget");
                    }
                }
            }
            requireCurrent();
            if (candidates.isEmpty()) {
                synchronized (this) {
                    if (closed) throw new RejectedExecutionException("DEX locator closed");
                    if (descriptorCount + failures.size() >= capacity) throw new RejectedExecutionException("DEX cache full");
                    failures.put(query, Boolean.FALSE);
                }
                if (optional) return List.of();
                throw new NoSuchMethodException("DEX query unmatched");
            }
            List<String> found = List.copyOf(candidates);
            synchronized (this) {
                if (closed) throw new RejectedExecutionException("DEX locator closed");
                if (descriptorCount + failures.size() + found.size() > capacity)
                    throw new RejectedExecutionException("DEX cache full");
                descriptors.put(query, found);
                descriptorCount += found.size();
            }
            return resolve(found, multiple);
        } catch (InterruptedException failure) { Thread.currentThread().interrupt(); throw failure; }
        catch (Exception | LinkageError failure) {
            synchronized (this) { if (!closed && descriptorCount + failures.size() < capacity) failures.putIfAbsent(query, Boolean.TRUE); }
            throw failure;
        } finally { scanning.set(false); }
    }
    private boolean definedBy(HostIdentity.Source source, ClassLoader owner) {
        for (var element : identity.loaderSources())
            if (element.loader() == owner && element.source().equals(source)) return true;
        return false;
    }
    @Override public synchronized void close() { closed = true; descriptors.clear(); descriptorCount = 0; failures.clear(); }
}
