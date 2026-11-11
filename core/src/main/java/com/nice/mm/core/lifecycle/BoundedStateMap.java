package com.nice.mm.core.lifecycle;

import java.util.AbstractMap;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.RejectedExecutionException;

/** Small synchronized runtime table; never evicts in-flight state or deduplication markers.
 * Overflow is explicit. Snapshots do not expose mutable entries. Close releases captured objects
 * and makes late mutation fail instead of recreating state after generation teardown.
 */
public final class BoundedStateMap<K, V> extends AbstractMap<K, V> implements AutoCloseable {
    private final Map<K, V> values = new LinkedHashMap<>();
    private final Map<K,Long> weights = new LinkedHashMap<>();
    private final int capacity;
    private boolean closed;
    private final Object lock;
    private final StateCapacity bytes;
    private final java.util.function.ToLongBiFunction<K,V> weigh;
    public BoundedStateMap(int capacity) {
        if (capacity < 1 || capacity > 4096) throw new IllegalArgumentException("Invalid state capacity");
        this.capacity = capacity;
        this.bytes = null; this.weigh = null; this.lock = this;
    }
    public BoundedStateMap(int capacity, StateCapacity bytes, java.util.function.ToLongBiFunction<K,V> weigh) {
        this(capacity, bytes, weigh, null);
    }
    /** Share the owner monitor to isolate multi-table admission from direct writes. */
    public BoundedStateMap(int capacity, StateCapacity bytes, java.util.function.ToLongBiFunction<K,V> weigh, Object lock) {
        if(capacity<1 || capacity>4096)throw new IllegalArgumentException("Invalid state capacity");
        this.capacity=capacity;this.bytes=Objects.requireNonNull(bytes);this.weigh=Objects.requireNonNull(weigh);
        this.lock=lock == null ? this : lock;
    }
    private long weight(K key,V value){return value==null?0:weigh.applyAsLong(key,value);}
    @Override public V put(K key, V value) { synchronized (lock) {
        Objects.requireNonNull(key);
        Objects.requireNonNull(value);
        if (closed || (!values.containsKey(key) && values.size() >= capacity))
            throw new RejectedExecutionException("Runtime state capacity unavailable");
        if(bytes!=null){long next=weight(key,value);bytes.replace(weights.getOrDefault(key,0L),next);weights.put(key,next);}
        return values.put(key, value);
    } }
    @Override public V putIfAbsent(K key, V value) { synchronized (lock) {
        V previous = values.get(key);
        if (previous != null) return previous;
        return put(key, value);
    } }
    @Override public V get(Object key) { synchronized (lock) { return values.get(key); } }
    @Override public boolean containsKey(Object key) { synchronized (lock) { return values.containsKey(key); } }
    @Override public V remove(Object key) { synchronized (lock) {
        V previous=values.get(key);
        if(previous==null)return null;
        if(bytes!=null)bytes.replace(weights.remove(key),0);
        return values.remove(key);
    } }
    @Override public int size() { synchronized (lock) { return values.size(); } }
    @Override public void clear() { synchronized (lock) {
        if(bytes!=null){long total=0;for(long weight:weights.values())total+=weight;bytes.replace(total,0);weights.clear();}
        values.clear();
    } }
    @Override public Set<Entry<K, V>> entrySet() { synchronized (lock) {
        Set<Entry<K, V>> snapshot = new LinkedHashSet<>();
        values.forEach((key, value) -> snapshot.add(new SimpleImmutableEntry<>(key, value)));
        return Collections.unmodifiableSet(snapshot);
    } }
    @Override public void close() { synchronized (lock) { closed = true; clear(); } }
}