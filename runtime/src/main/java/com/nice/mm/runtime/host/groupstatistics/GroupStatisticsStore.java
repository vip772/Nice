package com.nice.mm.runtime.host.groupstatistics;

import android.database.Cursor;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.host.HostNotReadyException;
import com.nice.mm.core.host.HostReflection;
import com.nice.mm.runtime.host.HostDirectory;
import com.nice.mm.runtime.host.HostDomains;
import com.nice.mm.runtime.host.HostEnvironment;
import java.lang.ref.WeakReference;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;

/** Generation-bound read-only access; the FeatureContext owns the shared directory lease. */
public final class GroupStatisticsStore implements AutoCloseable {
    private final FeatureContext feature;
    private final HostDirectory directory;
    private final String account;
    private final WeakReference<Object> database;
    private final Method query, self, ready, storage;
    private final java.lang.reflect.Field storageDatabase;
    private final AtomicBoolean invalidated = new AtomicBoolean();
    private volatile boolean closed;

    /** Resolve cold dependencies on the installer worker before any UI cleanup debt is acquired. */
    public GroupStatisticsStore(FeatureContext feature, ClassLoader loader) throws Exception {
        HostEnvironment.requireWorker();
        this.feature = feature;
        feature.requireHostCapability(com.nice.mm.core.host.HostCapability.FLOATING_GROUP_STATISTICS);
        String kernel, accountOwner;
        switch (feature.hostProfile()) {
            case V8078_3180 -> { kernel = "gp0.j1"; accountOwner = "b41.y1"; }
            case V8080_3220 -> { kernel = "zp0.j1"; accountOwner = "w41.z1"; }
            default -> throw new UnsupportedOperationException("Group statistics profile unsupported");
        }
        ready = exact(loader, kernel, "a", boolean.class);
        self = exact(loader, accountOwner, "u", String.class);
        storage = HostReflection.findMethod(Class.forName(kernel, false, loader), "x");
        if (!Modifier.isStatic(storage.getModifiers())) throw new NoSuchMethodException("Group statistics storage signature");
        storageDatabase = HostReflection.findField(storage.getReturnType(), "f");
        if (Modifier.isStatic(storageDatabase.getModifiers())) throw new NoSuchFieldException("Group statistics database identity");
        if (!Boolean.TRUE.equals(HostReflection.invoke(ready, null))) throw new HostNotReadyException();
        directory = feature.capability(HostDomains.DIRECTORY).get();
        Object identity = directory.databaseIdentity();
        account = directory.account();
        if (account == null || account.isBlank()) throw new HostNotReadyException();
        database = new WeakReference<>(identity);
        query = HostReflection.findMethod(identity.getClass(), "B", String.class, String[].class);
        if (query.getReturnType() != Cursor.class || Modifier.isStatic(query.getModifiers()))
            throw new NoSuchMethodException("Group statistics query signature");
        requireCurrent();
    }

    public String account() { return account; }

    /** Constant-work native identity getters only; no SQL, metadata lookup or main-thread waiting. */
    public boolean currentIdentity() {
        if (closed || invalidated.get() || !feature.isActive()) return false;
        try {
            Object identity = database.get();
            if (identity != null && Boolean.TRUE.equals(HostReflection.invoke(ready, null)) &&
                    account.equals(HostReflection.invoke(self, null))) {
                Object currentStorage = HostReflection.invoke(storage, null);
                if (currentStorage != null && storageDatabase.get(currentStorage) == identity)
                    return !invalidated.get() && !closed;
            }
        } catch (Exception unavailable) { /* Retire identity loss even if the original account later returns. */ }
        invalidate();
        return false;
    }

    /** Caller owns a single-serial-read scratch permit and guards its current window/group ticket. */
    public GroupStatisticsQuery.Counts read(String group, BooleanSupplier current) {
        HostEnvironment.requireWorker();
        if (!current.getAsBoolean() || !currentIdentity()) return null;
        try {
            GroupStatisticsQuery.Counts result = GroupStatisticsQuery.read(new GroupStatisticsQuery.Database() {
                @Override public void requireCurrent() throws Exception { GroupStatisticsStore.this.requireCurrent(); }
                @Override public Cursor query(String sql, String[] arguments) throws Exception {
                    GroupStatisticsStore.this.requireCurrent();
                    Object identity = database.get();
                    if (identity == null) throw new HostNotReadyException();
                    return (Cursor) HostReflection.invoke(query, identity, sql, arguments);
                }
            }, group, () -> !closed && feature.isActive() && !invalidated.get() && current.getAsBoolean());
            requireCurrent();
            return current.getAsBoolean() ? result : null;
        } catch (Exception unavailable) {
            // Read failure is the source's unavailable label, never fabricated zero counts or raw host text.
            return null;
        }
    }

    private void requireCurrent() throws Exception {
        HostEnvironment.requireWorker();
        if (closed || !feature.isActive() || Thread.currentThread().isInterrupted())
            throw new java.util.concurrent.RejectedExecutionException("Group statistics generation inactive");
        try {
            if (currentIdentity() && database.get() == directory.databaseIdentity()) return;
        } catch (Exception unavailable) { invalidate(); throw unavailable; }
        invalidate();
        throw new HostNotReadyException();
    }

    private void invalidate() {
        if (invalidated.compareAndSet(false, true) && feature.isActive()) feature.requestReinstallation();
    }

    private static Method exact(ClassLoader loader, String owner, String name, Class<?> result) throws Exception {
        Method method = HostReflection.findMethod(Class.forName(owner, false, loader), name);
        if (method.getReturnType() != result || !Modifier.isStatic(method.getModifiers()))
            throw new NoSuchMethodException("Group statistics identity signature");
        return method;
    }

    @Override public void close() { closed = true; database.clear(); }
}
