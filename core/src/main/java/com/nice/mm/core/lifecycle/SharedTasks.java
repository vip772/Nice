package com.nice.mm.core.lifecycle;

import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;

/** Runtime-owned pool; feature IDs cannot evade limits by reopening while work is still running. */
public final class SharedTasks implements AutoCloseable {
    private final ThreadPoolExecutor executor;
    private final Map<String, TaskOwner> owners = new HashMap<>();
    private final int featureLimit;
    private Map<String, Long> partitions;
    private boolean closed;
    public SharedTasks(int threads, int queue, int featureLimit) {
        if (threads < 1 || queue < 1 || featureLimit < 1) throw new IllegalArgumentException();
        this.featureLimit = featureLimit;
        executor = new ThreadPoolExecutor(threads, threads, 15, TimeUnit.SECONDS,
                new ArrayBlockingQueue<>(queue), work -> {
                    Thread thread = new Thread(work, "Nice-work"); thread.setDaemon(true); return thread;
                }, new ThreadPoolExecutor.AbortPolicy());
        executor.allowCoreThreadTimeOut(true);
    }
    public SharedTasks(int threads, Map<String, Long> partitions) {
        this(threads, Math.max(1, Math.toIntExact(partitions.values().stream().mapToLong(Long::longValue).sum())),
                Math.max(1, partitions.size()));
        this.partitions = Map.copyOf(partitions);
    }
    public synchronized TaskOwner open(String id, int tasks, Consumer<Throwable> errors) {
        Objects.requireNonNull(id);
        if (partitions != null && (tasks < 1 || tasks > partitions.getOrDefault(id, 0L)))
            throw new RejectedExecutionException("Undeclared task capacity");
        if (closed) throw new RejectedExecutionException("Pool closed");
        TaskOwner previous = owners.get(id);
        if (previous != null) {
            if (!previous.isClosed() || previous.size() != 0)
                throw new RejectedExecutionException("Previous feature session still owns work");
            owners.remove(id);
        }
        owners.entrySet().removeIf(entry -> entry.getValue().isClosed() && entry.getValue().size() == 0);
        if (owners.size() >= featureLimit) throw new RejectedExecutionException("Feature budget exceeded");
        TaskOwner owner = new TaskOwner(executor, tasks, errors);
        owners.put(id, owner);
        return owner;
    }
    @Override public void close() {
        List<TaskOwner> pending;
        synchronized (this) {
            if (closed) return;
            closed = true;
            pending = new ArrayList<>(owners.values());
        }
        for (TaskOwner owner : pending) owner.close();
        executor.shutdownNow();
    }
    public int queued() { return executor.getQueue().size(); }
    public boolean awaitTermination(long timeout, TimeUnit unit) throws InterruptedException {
        return executor.awaitTermination(timeout, unit);
    }
}