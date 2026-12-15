package com.nice.mm.runtime.host.snsfake;

import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

/** The local writer owns one live, immutable ID snapshot per process. No database access here. */
public final class LocalPostIds implements AutoCloseable {
    private static final AtomicReference<LocalPostIds> CURRENT = new AtomicReference<>();
    private final String account;
    private final Supplier<Set<Long>> ids;

    private LocalPostIds(String account, Supplier<Set<Long>> ids) {
        this.account = account;
        this.ids = ids;
    }

    public static LocalPostIds register(String account, Supplier<Set<Long>> ids) {
        var owner = new LocalPostIds(account, ids);
        if (!CURRENT.compareAndSet(null, owner)) throw new IllegalStateException("Local SNS owner active");
        return owner;
    }

    public static boolean contains(String account, long id) {
        var owner = CURRENT.get();
        return owner != null && owner.account.equals(account) && owner.ids.get().contains(id);
    }

    @Override public void close() { CURRENT.compareAndSet(this, null); }
}
