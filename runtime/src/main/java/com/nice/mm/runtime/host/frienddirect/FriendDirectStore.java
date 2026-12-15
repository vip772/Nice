package com.nice.mm.runtime.host.frienddirect;

import android.database.Cursor;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.host.HostCapability;
import com.nice.mm.core.host.HostProfile;
import com.nice.mm.core.host.HostNotReadyException;
import com.nice.mm.core.host.HostReflection;
import com.nice.mm.runtime.host.HostDirectory;
import com.nice.mm.runtime.host.HostDomains;
import com.nice.mm.runtime.host.HostEnvironment;
import com.nice.mm.runtime.host.groupstatistics.GroupStatisticsQuery;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.concurrent.atomic.AtomicBoolean;

/** One read-only directory lease; account and physical database identity never cross generations. */
final class FriendDirectStore implements AutoCloseable {
    private final FeatureContext feature;
    private final HostDirectory directory;
    private final String account;
    private final WeakReference<Object> database;
    private final Method query, self, ready, storage;
    private final Field storageDatabase;
    private final AtomicBoolean invalidated = new AtomicBoolean();
    private volatile boolean closed;
    private final GroupStatisticsQuery.Database reads = new GroupStatisticsQuery.Database() {
        @Override public void requireCurrent() throws Exception { FriendDirectStore.this.requireCurrent(); }
        @Override public Cursor query(String sql, String[] arguments) throws Exception {
            FriendDirectStore.this.requireCurrent();
            Object identity = database.get();
            if (identity == null) throw new HostNotReadyException();
            return (Cursor) HostReflection.invoke(query, identity, sql, arguments);
        }
    };

    FriendDirectStore(FeatureContext feature, ClassLoader loader) throws Exception {
        HostEnvironment.requireWorker();
        this.feature = feature;
        boolean modern = feature.requireHostCapability(HostCapability.FRIEND_DIRECT) == HostProfile.V8080_3220;
        feature.requireHostCapability(HostCapability.DIRECTORY);
        String kernel = modern ? "zp0.j1" : "gp0.j1";
        ready = exact(loader, kernel, "a", boolean.class);
        self = exact(loader, modern ? "w41.z1" : "b41.y1", "u", String.class);
        storage = HostReflection.findMethod(Class.forName(kernel, false, loader), "x");
        if (!Modifier.isStatic(storage.getModifiers())) throw new NoSuchMethodException("Friend direct storage signature");
        storageDatabase = HostReflection.findField(storage.getReturnType(), "f");
        if (Modifier.isStatic(storageDatabase.getModifiers())) throw new NoSuchFieldException("Friend direct storage identity");
        if (!Boolean.TRUE.equals(HostReflection.invoke(ready, null))) throw new HostNotReadyException();
        directory = feature.capability(HostDomains.DIRECTORY).get();
        Object identity = directory.databaseIdentity();
        account = directory.account();
        if (account == null || account.isBlank()) throw new HostNotReadyException();
        database = new WeakReference<>(identity);
        query = HostReflection.findMethod(identity.getClass(), "B", String.class, String[].class);
        if (query.getReturnType() != Cursor.class || Modifier.isStatic(query.getModifiers()))
            throw new NoSuchMethodException("Friend direct query signature");
        requireCurrent();
    }

    String account() { return account; }
    GroupStatisticsQuery.Database reads() { return reads; }
    String avatar(String id) throws Exception {
        requireCurrent();
        String[] result = directory.specifiedMemberAvatars(database.get(), java.util.List.of(id), () -> {
            if (!currentIdentity()) throw new IllegalStateException("Friend direct avatar identity changed");
        });
        requireCurrent();
        return result[0];
    }

    /** Same constant-work getters as statistics. No SQL or reflection lookup on UI. */
    boolean currentIdentity() {
        if (closed || invalidated.get() || !feature.isActive()) return false;
        try {
            Object identity = database.get();
            if (identity != null && Boolean.TRUE.equals(HostReflection.invoke(ready, null)) &&
                    account.equals(HostReflection.invoke(self, null))) {
                Object currentStorage = HostReflection.invoke(storage, null);
                if (currentStorage != null && storageDatabase.get(currentStorage) == identity)
                    return !invalidated.get() && !closed;
            }
        } catch (Exception unavailable) { /* Retire this account generation permanently. */ }
        invalidate();
        return false;
    }

    void requireCurrent() throws Exception {
        HostEnvironment.requireWorker();
        if (closed || !feature.isActive() || Thread.currentThread().isInterrupted())
            throw new java.util.concurrent.RejectedExecutionException("Friend direct generation inactive");
        if (currentIdentity() && database.get() == directory.databaseIdentity()) return;
        invalidate();
        throw new HostNotReadyException();
    }
    private void invalidate() {
        if (invalidated.compareAndSet(false, true) && feature.isActive()) feature.requestReinstallation();
    }
    private static Method exact(ClassLoader loader, String owner, String name, Class<?> result) throws Exception {
        Method method = HostReflection.findMethod(Class.forName(owner, false, loader), name);
        if (method.getReturnType() != result || !Modifier.isStatic(method.getModifiers()))
            throw new NoSuchMethodException("Friend direct account signature");
        return method;
    }
    @Override public void close() { closed = true; database.clear(); }
}
