package com.nice.mm.runtime.host.payment;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.host.CapabilityLease;
import com.nice.mm.runtime.host.HostDirectory;
import com.nice.mm.runtime.host.HostDomains;
import com.nice.mm.runtime.host.HostEnvironment;
import java.util.List;
/** Feature-owned directory lease. No disk/IPC or reflection from message callbacks. */
public final class PaymentDirectory implements AutoCloseable {
    private final FeatureContext context;
    private final CapabilityLease<HostDirectory> lease;
    private final String initialAccount;
    private final java.lang.ref.WeakReference<Object> databaseIdentity;
    private final java.lang.ref.WeakReference<Object> writeDatabaseIdentity;
    private final java.lang.ref.WeakReference<Object> coreDatabaseIdentity;
    private volatile String account;
    private volatile boolean closed;
    private boolean refreshPending;
    private long refreshRevision;
    public PaymentDirectory(FeatureContext context) throws Exception {
        this.context = context;
        lease = context.capability(HostDomains.DIRECTORY);
        account = lease.get().account();
        if (account == null || account.isEmpty()) throw new IllegalStateException("Payment account unavailable");
        initialAccount = account;
        databaseIdentity = new java.lang.ref.WeakReference<>(lease.get().databaseIdentity());
        Object writeDatabase = lease.get().writeDatabaseIdentity();
        if (writeDatabase == null) throw new IllegalStateException("Payment write database unavailable");
        writeDatabaseIdentity = new java.lang.ref.WeakReference<>(writeDatabase);
        Object coreDatabase = writeDatabase;
        if (writeDatabase.getClass().getName().equals("com.tencent.wcdb.compat.SQLiteDatabase")) {
            var field = writeDatabase.getClass().getDeclaredField("mDB"); field.setAccessible(true);
            coreDatabase = field.get(writeDatabase);
        }
        coreDatabaseIdentity = new java.lang.ref.WeakReference<>(coreDatabase);
        if (databaseIdentity.get() != lease.get().databaseIdentity()
                || writeDatabase != lease.get().writeDatabaseIdentity()
                || !initialAccount.equals(lease.get().account()))
            throw new IllegalStateException("Payment database replaced during installation");
        context.own(this);
    }
    /** Constant-time receiver filtering; no host query/reflection from write callbacks. */
    public boolean observes(Object receiver) {
        return !closed && context.isActive() && receiver != null && writeDatabaseIdentity.get() == receiver;
    }
    public boolean observesCore(Object receiver) {
        return !closed && context.isActive() && receiver != null && coreDatabaseIdentity.get() == receiver;
    }
    public String databaseType() {
        Object identity = writeDatabaseIdentity.get();
        if (closed || !context.isActive() || identity == null) throw new IllegalStateException("Payment database unavailable");
        return identity.getClass().getName();
    }
    public String account() { return closed || !context.isActive() ? "" : account; }
    public List<String> groups() throws Exception {
        HostEnvironment.requireWorker();
        verifyAccount();
        List<String> result = lease.get().groups();
        verifyAccount();
        return result;
    }
    public String groupForRow(String row) throws Exception {
        HostEnvironment.requireWorker(); verifyAccount();
        String result = lease.get().groupForRow(row);
        verifyAccount(); return result;
    }
    public String avatarUrl(String id) throws Exception {
        HostEnvironment.requireWorker(); verifyAccount();
        String result = lease.get().avatarUrl(id);
        verifyAccount(); return result;
    }
    public String displayName(String id) throws Exception {
        HostEnvironment.requireWorker();
        verifyAccount();
        String result = lease.get().displayName(id);
        verifyAccount();
        return result;
    }
    public String memberDisplayName(String group, String member) throws Exception {
        HostEnvironment.requireWorker();
        verifyAccount();
        String result = lease.get().memberDisplayName(group, member);
        verifyAccount();
        return result;
    }
    /** Account changes invalidate the complete old feature generation; never reuse payment state. */
    public void verifyAccount() throws Exception {
        HostEnvironment.requireWorker();
        if (closed || !context.isActive()) throw new IllegalStateException("Payment directory closed");
        boolean changed;
        try {
            changed = databaseIdentity.get() != lease.get().databaseIdentity()
                    || writeDatabaseIdentity.get() != lease.get().writeDatabaseIdentity()
                    || !initialAccount.equals(lease.get().account());
        } catch (Exception failure) {
            // Unavailable host identity must not leave the previous account's business active.
            account = "";
            context.requestReinstallation();
            throw failure;
        }
        if (changed) {
            account = "";
            context.requestReinstallation();
            throw new IllegalStateException("Payment account changed");
        }
    }
    /** Coalesce database identity signals, without polling or retaining host receivers. */
    public void accountChanged() {
        synchronized (this) {
            if (closed || !context.isActive()) return;
            refreshRevision++;
            if (refreshPending) return;
            refreshPending = true;
        }
        try { context.submit(() -> {
            long observed;
            synchronized (this) { observed = refreshRevision; }
            try {
                verifyAccount();
                if (!closed && context.isActive()) account = initialAccount;
            } catch (Exception failure) {
                context.report(failure);
            } finally {
                boolean changedDuringRead;
                synchronized (this) {
                    refreshPending = false;
                    changedDuringRead = refreshRevision != observed && !closed && context.isActive();
                }
                // One follow-up at most; a signal arriving during host lookup must not be lost.
                if (changedDuringRead) accountChanged();
            }
        }); } catch (RuntimeException failure) {
            synchronized (this) { refreshPending = false; }
            context.requestReinstallation();
            context.report(failure);
        }
    }
    @Override public void close() { closed = true; account = ""; databaseIdentity.clear(); writeDatabaseIdentity.clear(); coreDatabaseIdentity.clear(); }
}
