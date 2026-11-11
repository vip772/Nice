package com.nice.mm.runtime.features.redpacket.detect;
import com.nice.mm.runtime.host.payment.RedPacketParser;

import android.content.ContentValues;
import android.text.TextUtils;

import com.nice.mm.runtime.host.payment.PaymentResources;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.runtime.features.redpacket.core.RedPacketSettings;
import com.nice.mm.runtime.host.payment.PaymentReflection;

import java.lang.reflect.Method;


/**
 * 数据库插入兜底监听。
 * AddMsg Hook 失效或错过时，从 message 表写入的 ContentValues 中再次识别红包。
 */
public class RedPacketDatabaseHook implements com.nice.mm.runtime.host.payment.PaymentGroups {
    private com.nice.mm.runtime.host.payment.PaymentDirectory directory;
    private volatile java.util.function.Consumer<Change> groupListener;
    public void directory(com.nice.mm.runtime.host.payment.PaymentDirectory value) { directory = value; }
    @Override public java.util.List<String> groups() throws Exception { return directory.groups(); }
    @Override public AutoCloseable subscribe(java.util.function.Consumer<Change> listener) {
        java.util.Objects.requireNonNull(listener);
        synchronized (this) {
            if (resources.isClosed()) throw new IllegalStateException("Payment group observer closed");
            if (groupListener != null) throw new IllegalStateException("Payment group listener already installed");
            groupListener = listener;
        }
        return () -> { synchronized (this) { if (groupListener == listener) groupListener = null; } };
    }
    private final PaymentResources resources;
    private final FeatureContext featureContext;
    public void destroy() {
        try { resources.close(); }
        finally { synchronized (this) { groupListener = null; } }
    }
    public interface LoginProvider {
        String getLoginWxid();
    }

    public interface DetectedCallback {
        void onDetected(String source, String xml, String sender, String talker,
                        String nativeUrl, String exclusiveRecvUser);
    }

    public interface Logger {
        void log(String message);
    }

    private final ClassLoader classLoader;
    private final RedPacketSettings settings;
    private final LoginProvider loginProvider;
    private final DetectedCallback callback;
    private final Logger logger;
    private boolean hooked;
    private final com.nice.mm.runtime.host.payment.PaymentCommitBuffer commits =
            new com.nice.mm.runtime.host.payment.PaymentCommitBuffer();
    private static final class TransactionAccess {
        final Class<?> database;
        final Method session;
        final java.lang.reflect.Field stack, parent, marked, failed;
        TransactionAccess(Class<?> database, Method session, java.lang.reflect.Field stack,
                          Class<?> transaction, String prefix) throws Exception {
            this.database = database; this.session = session; this.stack = stack;
            stack.setAccessible(true);
            parent = transaction.getDeclaredField(prefix + (prefix.isEmpty() ? "parent" : "Parent"));
            marked = transaction.getDeclaredField(prefix + (prefix.isEmpty() ? "markedSuccessful" : "MarkedSuccessful"));
            failed = transaction.getDeclaredField(prefix + (prefix.isEmpty() ? "childFailed" : "ChildFailed"));
            parent.setAccessible(true); marked.setAccessible(true); failed.setAccessible(true);
        }
        Object owner(Object receiver) {
            try { return session == null ? receiver : PaymentReflection.invoke(session, receiver); }
            catch (Exception failure) { throw new IllegalStateException("Payment transaction state unavailable", failure); }
        }
        Object topOwner(Object owner) {
            try {
                Object value = stack.get(owner);
                return session == null ? ((ThreadLocal<?>) value).get() : value;
            } catch (Exception failure) { throw new IllegalStateException("Payment transaction state unavailable", failure); }
        }
        Object top(Object receiver) { return topOwner(owner(receiver)); }
        Object root(Object top) {
            try {
                Object root = top;
                for (int depth = 0; root != null && depth < 64; depth++) {
                    Object next = parent.get(root);
                    if (next == null) return root;
                    root = next;
                }
                throw new IllegalStateException("Payment transaction nesting capacity exceeded");
            } catch (IllegalAccessException failure) { throw new IllegalStateException("Payment transaction state unavailable", failure); }
        }
    }
    private TransactionAccess compatTransactions, legacyTransactions, androidTransactions;
    private final com.nice.mm.runtime.host.payment.PaymentSqlTransactions sqlTransactions =
            new com.nice.mm.runtime.host.payment.PaymentSqlTransactions();
    private java.lang.reflect.Field compatCore;
    private final ThreadLocal<Boolean> compatCommit = ThreadLocal.withInitial(() -> false);
    private volatile java.lang.ref.WeakReference<Object> compatWrapper = new java.lang.ref.WeakReference<>(null);
    private boolean javaTransactionActive() {
        Object wrapper = compatWrapper.get();
        return wrapper != null && compatTransactions.top(wrapper) != null;
    }
    private Object sqlDatabase(Object database) {
        try { return compatCore.get(database); }
        catch (IllegalAccessException failure) { throw new IllegalStateException("Payment SQL database unavailable", failure); }
    }
    private void installSqlTransactions(Class<?> database) throws Exception {
        compatCore = database.getDeclaredField("mDB"); compatCore.setAccessible(true);
        Class<?> statement = PaymentReflection.loadClass("com.tencent.wcdb.compat.SQLiteStatement", classLoader);
        Class<?> handle = PaymentReflection.loadClass("com.tencent.wcdb.core.Handle", classLoader);
        java.lang.reflect.Field core = statement.getDeclaredField("mDB"), sql = statement.getDeclaredField("mSql");
        core.setAccessible(true); sql.setAccessible(true);
        Method pointer = handle.getDeclaredMethod("getCppHandle"); pointer.setAccessible(true);
        Method connection = handle.getDeclaredMethod("acquireNativeConnectionHandle"); connection.setAccessible(true);
        Method active = handle.getDeclaredMethod("isInTransaction", long.class); active.setAccessible(true);
        Method owner = handle.getDeclaredMethod("getDatabase"); owner.setAccessible(true);
        // Canonical writes prepare on the actual Handle, not SQLiteStatement.execute.
        for (Class<?> argument : new Class<?>[] { String.class,
                PaymentReflection.loadClass("com.tencent.wcdb.winq.Statement", classLoader) }) {
            Method prepare = handle.getDeclaredMethod("preparedWithMainStatement", argument);
            prepare.setAccessible(true);
            resources.before(prepare, call -> {
                Object key = null;
                try {
                    key = PaymentReflection.invoke(owner, call.receiver());
                    if (directory != null && !directory.observesCore(key)) return;
                    // Control SQL is checked after execution: BEGIN has not entered its
                    // native transaction while preparation runs, and COMMIT has not ended it.
                    if (argument == String.class && call.argument(0) instanceof String text
                            && com.nice.mm.runtime.host.payment.PaymentSqlTransactions.parse(text).kind()
                            != com.nice.mm.runtime.host.payment.PaymentSqlTransactions.Kind.OTHER) return;
                    long address = ((Number) PaymentReflection.invoke(pointer, call.receiver())).longValue();
                    boolean inTransaction = Boolean.TRUE.equals(PaymentReflection.invoke(active, null, address));
                    if (!sqlTransactions.active(key)) {
                        if (!inTransaction) return;
                        if (!javaTransactionActive())
                            throw new IllegalStateException("Payment unobserved native transaction");
                        sqlTransactions.succeeded(key, new com.nice.mm.runtime.host.payment.PaymentSqlTransactions.Control(
                                com.nice.mm.runtime.host.payment.PaymentSqlTransactions.Kind.BEGIN, null));
                    } else if (!inTransaction) {
                        throw new IllegalStateException("Payment transaction ended without observed control");
                    }
                    sqlTransactions.verifyConnection(key,
                            ((Number) PaymentReflection.invoke(connection, call.receiver())).longValue());
                } catch (Exception failure) {
                    if (key != null) sqlTransactions.discard(key);
                    featureContext.requestReinstallation(); resources.report(failure);
                }
            });
        }
        Method execute = statement.getDeclaredMethod("execute", handle,
                PaymentReflection.loadClass("android.os.CancellationSignal", classLoader));
        execute.setAccessible(true);
        resources.after(execute, call -> {
            Object key = null;
            try {
                key = core.get(call.receiver());
                // Ignore foreign databases before parsing SQL or asking the native handle.
                if (directory != null && !directory.observesCore(key)) return;
                var control = com.nice.mm.runtime.host.payment.PaymentSqlTransactions.parse((String) sql.get(call.receiver()));
                if (control.kind() == com.nice.mm.runtime.host.payment.PaymentSqlTransactions.Kind.OTHER) {
                    if (sqlTransactions.active(key)) {
                        sqlTransactions.verifyConnection(key, ((Number) PaymentReflection.invoke(connection, call.argument(0))).longValue());
                        long currentAddress = ((Number) PaymentReflection.invoke(pointer, call.argument(0))).longValue();
                        if (!Boolean.TRUE.equals(PaymentReflection.invoke(active, null, currentAddress)))
                            throw new IllegalStateException("Payment transaction ended without observed control");
                    } else {
                        long currentAddress = ((Number) PaymentReflection.invoke(pointer, call.argument(0))).longValue();
                        if (Boolean.TRUE.equals(PaymentReflection.invoke(active, null, currentAddress))) {
                            if (!javaTransactionActive()) throw new IllegalStateException("Payment unobserved native transaction");
                            sqlTransactions.succeeded(key, new com.nice.mm.runtime.host.payment.PaymentSqlTransactions.Control(
                                    com.nice.mm.runtime.host.payment.PaymentSqlTransactions.Kind.BEGIN, null));
                            sqlTransactions.verifyConnection(key, ((Number) PaymentReflection.invoke(connection, call.argument(0))).longValue());
                        }
                    }
                    return;
                }
                long nativeConnection = ((Number) PaymentReflection.invoke(connection, call.argument(0))).longValue();
                sqlTransactions.verifyConnection(key, nativeConnection);
                long address = ((Number) PaymentReflection.invoke(pointer, call.argument(0))).longValue();
                boolean inTransaction = Boolean.TRUE.equals(PaymentReflection.invoke(active, null, address));
                if ((control.kind() == com.nice.mm.runtime.host.payment.PaymentSqlTransactions.Kind.BEGIN
                        || control.kind() == com.nice.mm.runtime.host.payment.PaymentSqlTransactions.Kind.SAVEPOINT
                        || control.kind() == com.nice.mm.runtime.host.payment.PaymentSqlTransactions.Kind.ROLLBACK_TO) && !inTransaction)
                    throw new IllegalStateException("Payment SQL transaction state mismatch");
                if (control.kind() == com.nice.mm.runtime.host.payment.PaymentSqlTransactions.Kind.SAVEPOINT
                        && !sqlTransactions.active(key) && javaTransactionActive())
                    sqlTransactions.succeeded(key, new com.nice.mm.runtime.host.payment.PaymentSqlTransactions.Control(
                            com.nice.mm.runtime.host.payment.PaymentSqlTransactions.Kind.BEGIN, null));
                if ((control.kind() == com.nice.mm.runtime.host.payment.PaymentSqlTransactions.Kind.COMMIT
                        || control.kind() == com.nice.mm.runtime.host.payment.PaymentSqlTransactions.Kind.ROLLBACK) && inTransaction)
                    throw new IllegalStateException("Payment SQL end state mismatch");
                if (control.kind() == com.nice.mm.runtime.host.payment.PaymentSqlTransactions.Kind.RELEASE
                        && sqlTransactions.releaseEndsTransaction(key, control.name()) && inTransaction)
                    throw new IllegalStateException("Payment SQL release state mismatch");
                sqlTransactions.succeeded(key, control);
                sqlTransactions.verifyConnection(key, nativeConnection);
            } catch (Exception failure) {
                if (key != null) sqlTransactions.discard(key);
                featureContext.requestReinstallation(); resources.report(failure);
            }
        });
        resources.failed(execute, call -> {
            try {
                Object key = core.get(call.receiver());
                if (directory != null && !directory.observesCore(key)) return;
                sqlTransactions.discard(key);
                // A failed statement can trigger SQLite's automatic transaction rollback.
                featureContext.requestReinstallation();
            } catch (IllegalAccessException failure) { featureContext.requestReinstallation(); resources.report(failure); }
        });
    }
    private void afterCommit(Object database, Runnable event) { afterCommit(database, 2048, event); }
    private void afterCommit(Object database, long bytes, Runnable event) {
        Runnable delivery = () -> {
            if (!resources.isClosed() && settings.isEnabled()
                    && (directory == null || directory.observes(database))) event.run();
        };
        TransactionAccess access = database != null && compatTransactions != null && compatTransactions.database.isInstance(database)
                ? compatTransactions : database != null && legacyTransactions != null && legacyTransactions.database.isInstance(database) ? legacyTransactions
                : database != null && androidTransactions != null && androidTransactions.database.isInstance(database) ? androidTransactions : null;
        if (access == compatTransactions && access != null) {
            if (compatWrapper.get() != database) compatWrapper = new java.lang.ref.WeakReference<>(database);
            Object key = sqlDatabase(database);
            if (!sqlTransactions.active(key) && access.top(database) != null)
                sqlTransactions.succeeded(key, new com.nice.mm.runtime.host.payment.PaymentSqlTransactions.Control(
                        com.nice.mm.runtime.host.payment.PaymentSqlTransactions.Kind.BEGIN, null));
            try { if (sqlTransactions.add(key, bytes + 32, delivery)) return; }
            catch (RuntimeException failure) { sqlTransactions.discard(key); featureContext.requestReinstallation(); throw failure; }
        }
        if (access != null) {
            Object top = access.top(database);
            if (top != null) {
                try { commits.add(access.session != null ? access.owner(database) : database, access.root(top), bytes + 32, delivery); }
                catch (RuntimeException failure) { featureContext.requestReinstallation(); throw failure; }
                return;
            }
        }
        delivery.run();
    }
    private void installTransactions(Class<?> database, boolean compat) throws Exception {
        TransactionAccess access;
        if (compat) {
            Class<?> transaction = PaymentReflection.loadClass(database.getName() + "$Transaction", classLoader);
            access = new TransactionAccess(database, null, database.getDeclaredField("mTransactionStack"), transaction, "");
            compatTransactions = access;
            installSqlTransactions(database);
            Method begin = database.getDeclaredMethod("beginTransactionWithListener",
                    PaymentReflection.loadClass("android.database.sqlite.SQLiteTransactionListener", classLoader));
            resources.before(begin, call -> {
                if (directory != null && !directory.observes(call.receiver())) return;
                compatWrapper = new java.lang.ref.WeakReference<>(call.receiver());
                if (access.top(call.receiver()) == null) {
                    Object key = sqlDatabase(call.receiver());
                    if (!sqlTransactions.active(key)) sqlTransactions.succeeded(key,
                            new com.nice.mm.runtime.host.payment.PaymentSqlTransactions.Control(
                                    com.nice.mm.runtime.host.payment.PaymentSqlTransactions.Kind.BEGIN, null));
                }
            });
            resources.failed(begin, call -> {
                if (directory != null && !directory.observes(call.receiver())) return;
                sqlTransactions.discard(sqlDatabase(call.receiver()));
                featureContext.requestReinstallation();
            });
            resources.after(begin, call -> {
                if (directory != null && !directory.observes(call.receiver())) return;
                compatWrapper = new java.lang.ref.WeakReference<>(call.receiver());
                Object top = access.top(call.receiver());
                if (top != null && top == access.root(top)) {
                    Object key = sqlDatabase(call.receiver());
                    if (!sqlTransactions.active(key)) sqlTransactions.succeeded(key,
                            new com.nice.mm.runtime.host.payment.PaymentSqlTransactions.Control(
                                    com.nice.mm.runtime.host.payment.PaymentSqlTransactions.Kind.BEGIN, null));
                }
            });
        } else {
            Method session = database.getDeclaredMethod("getThreadSession"); session.setAccessible(true);
            Class<?> transaction = PaymentReflection.loadClass(session.getReturnType().getName() + "$Transaction", classLoader);
            access = new TransactionAccess(database, session, session.getReturnType().getDeclaredField("mTransactionStack"), transaction, "m");
            if (database.getName().startsWith("android.")) androidTransactions = access;
            else legacyTransactions = access;
        }
        // 3180 WCDB routes API end, SQL COMMIT/ROLLBACK and yield through this one boundary.
        // Observe the actual commit before yield sleeps/reopens and pooled transaction objects recycle.
        boolean sessionBoundary = access.session != null;
        Method end = sessionBoundary ? access.session.getReturnType().getDeclaredMethod("endTransactionUnchecked",
                PaymentReflection.loadClass(database.getName().startsWith("android.") ? "android.os.CancellationSignal" : "com.tencent.wcdb.support.CancellationSignal", classLoader), boolean.class)
                : database.getDeclaredMethod("endTransaction");
        resources.before(end, call -> {
            Object top = sessionBoundary ? access.topOwner(call.receiver()) : access.top(call.receiver());
            if (top == null) return;
            try {
                boolean forced = sessionBoundary && Boolean.TRUE.equals(call.argument(1));
                if (!sessionBoundary && top == access.root(top))
                    compatCommit.set(access.marked.getBoolean(top) && !access.failed.getBoolean(top));
                if (!sessionBoundary && !access.marked.getBoolean(top)) {
                    // Failed inner scopes poison the outer Java transaction as well.
                    sqlTransactions.discard(sqlDatabase(call.receiver()));
                }
                commits.ending(call.receiver(), top, access.root(top),
                        (access.marked.getBoolean(top) || forced) && !access.failed.getBoolean(top));
            } catch (IllegalAccessException failure) {
                commits.failed(call.receiver());
                if (!sessionBoundary) sqlTransactions.discard(sqlDatabase(call.receiver()));
                featureContext.requestReinstallation();
                resources.report(failure);
            }
        });
        resources.failed(end, call -> {
            commits.failed(call.receiver());
            if (!sessionBoundary) { sqlTransactions.discard(sqlDatabase(call.receiver())); compatCommit.remove(); }
            // A failed end leaves native transaction state ambiguous until a fresh generation.
            featureContext.requestReinstallation();
        });
                resources.after(end, call -> {
            Object top = sessionBoundary ? access.topOwner(call.receiver()) : access.top(call.receiver());
            if (top == null) {
                commits.ended(call.receiver());
                if (!sessionBoundary) {
                    Object key = sqlDatabase(call.receiver());
                    // The existing before observer computed Java success before stack recycling.
                    boolean committed = compatCommit.get();
                    compatCommit.remove();
                    sqlTransactions.succeeded(key, new com.nice.mm.runtime.host.payment.PaymentSqlTransactions.Control(
                            committed ? com.nice.mm.runtime.host.payment.PaymentSqlTransactions.Kind.COMMIT
                                    : com.nice.mm.runtime.host.payment.PaymentSqlTransactions.Kind.ROLLBACK, null));
                }
            }
        });
    }


    public RedPacketDatabaseHook(
            FeatureContext featureContext,
            ClassLoader classLoader,
            RedPacketSettings settings,
            LoginProvider loginProvider,
            DetectedCallback callback,
            Logger logger
    ) throws Exception {
        this.featureContext = featureContext;
        this.resources = new PaymentResources(featureContext, settings.getPaymentHooks());
        this.classLoader = classLoader;
        resources.register(commits::close);
        resources.register(sqlTransactions::close);
        resources.register(() -> { synchronized (pendingRows) { pendingRows.clear(); rowWorkerPending = false; } });
        resources.register(() -> compatWrapper.clear());
        this.settings = settings;
        this.loginProvider = loginProvider;
        this.callback = callback;
        this.logger = logger;
    }

    public void install() {
        if (hooked) return;
        int count = 0;
        String selected = directory == null ? null : directory.databaseType();
        for (String candidate : new String[]{"com.tencent.wcdb.database.SQLiteDatabase", "com.tencent.wcdb.compat.SQLiteDatabase", "android.database.sqlite.SQLiteDatabase"}) {
            if (selected == null || selected.equals(candidate)) count += hookOneDatabaseClass(candidate);
        }
        if (count == 0) throw new IllegalStateException("Payment database type unsupported");
        hooked = count > 0;
        if (hooked) {
            log("数据库兜底Hook完成: " + count);
        } else {
            log("数据库兜底: 未找到可Hook的SQLiteDatabase");
        }
    }

    private int hookOneDatabaseClass(String className) {
        try {
            Class<?> dbClass = PaymentReflection.loadClass(className, classLoader);
            if (dbClass == null) return 0;
            if ("com.tencent.wcdb.compat.SQLiteDatabase".equals(className)) installTransactions(dbClass, true);
            else installTransactions(dbClass, false);
            int hookedCount = 0;
            for (Method method : PaymentReflection.declaredMethods(dbClass)) {
                String name = method.getName();
                // Public wrappers delegate here on verified 3180; do not install duplicate hooks.
                boolean deletion = "delete".equals(name);
                if (!("insertWithOnConflict".equals(name) || "updateWithOnConflict".equals(name) || deletion)) continue;
                Class<?>[] types = method.getParameterTypes();
                Class<?>[] expected = deletion ? new Class<?>[]{String.class, String.class, String[].class}
                        : "updateWithOnConflict".equals(name) ? new Class<?>[]{String.class, ContentValues.class, String.class, String[].class, int.class}
                        : new Class<?>[]{String.class, String.class, ContentValues.class, int.class};
                if (!java.util.Arrays.equals(types, expected) || method.getReturnType() != ("insertWithOnConflict".equals(name) ? long.class : int.class)) continue;
                if (compatTransactions != null && compatTransactions.database == dbClass) {
                    resources.before(method, call -> {
                        if (directory != null && !directory.observes(call.receiver())) return;
                        // Capture the wrapper before canonical preparation, including transactions
                        // that began before this feature generation was installed.
                        if (compatWrapper.get() != call.receiver())
                            compatWrapper = new java.lang.ref.WeakReference<>(call.receiver());
                    });
                }
                resources.failed(method, call -> {
                    if (directory != null && !directory.observes(call.receiver())) return;
                    if (compatTransactions != null && compatTransactions.database.isInstance(call.receiver()))
                        sqlTransactions.discard(sqlDatabase(call.receiver()));
                    else {
                        TransactionAccess access = legacyTransactions != null && legacyTransactions.database.isInstance(call.receiver())
                                ? legacyTransactions : androidTransactions;
                        if (access != null) commits.failed(access.owner(call.receiver()));
                    }
                    featureContext.requestReinstallation();
                });
                resources.after(method, call -> {
                    if (resources.isClosed() || !settings.isEnabled()) return;
                    Object result = call.result();
                    if (!(result instanceof Number) || ((Number) result).longValue() < ("insertWithOnConflict".equals(name) ? 0 : 1)) return;
                    String table = (String) call.argument(0);
                    if (directory != null && !directory.observes(call.receiver())) {
                        // A foreign account/database must never mutate the current payment state.
                        if ("userinfo".equalsIgnoreCase(table)) directory.accountChanged();
                        return;
                    }
                    if ("userinfo".equalsIgnoreCase(table)) {
                        ContentValues identity = findContentValuesArg(PaymentResources.arguments(call));
                        String key = identity == null ? null : identity.getAsString("id");
                        if (key == null && (deletion || "updateWithOnConflict".equals(name))) {
                            String where = (String) call.argument(deletion ? 1 : 2);
                            String[] args = (String[]) call.argument(deletion ? 2 : 3);
                            key = com.nice.mm.runtime.host.payment.PaymentWhereIdentity.find(where, args, "id");
                        }
                        if (directory != null && (key == null || "2".equals(key))) afterCommit(call.receiver(), () -> {
                            if (!resources.isClosed() && settings.isEnabled()) directory.accountChanged();
                        });
                        return;
                    }
                    if (!"message".equalsIgnoreCase(table) && !"chatroom".equalsIgnoreCase(table)) return;
                    Object[] arguments = PaymentResources.arguments(call);
                    ContentValues values = findContentValuesArg(arguments);
                    if ("chatroom".equalsIgnoreCase(table)) {
                        String id = values == null ? null : values.getAsString("chatroomname");
                        if (id == null && (deletion || "updateWithOnConflict".equals(name))) {
                            String where = (String) arguments[deletion ? 1 : 2];
                            String[] args = (String[]) arguments[deletion ? 2 : 3];
                            id = com.nice.mm.runtime.host.payment.PaymentWhereIdentity.find(where, args, "chatroomname");
                        }
                        boolean rowResolved = false;
                        if (id == null && "updateWithOnConflict".equals(name)) {
                            String row = com.nice.mm.runtime.host.payment.PaymentWhereIdentity.find((String) arguments[2], (String[]) arguments[3], "rowid");
                            if (row != null && row.matches("[0-9]{1,19}") && directory != null) {
                                rowResolved = true;
                                afterCommit(call.receiver(), () -> resolveGroupRow(row));
                            }
                        }
                        if ((id == null || id.length() > 512 || !RedPacketParser.isGroupTalker(id)) && !rowResolved && directory != null) {
                            afterCommit(call.receiver(), () -> resolveGroupRow(RECONCILE));
                        }
                        if (id != null && id.length() <= 512 && RedPacketParser.isGroupTalker(id)) {
                            Change change = new Change(id, deletion ? "delete" : "insertWithOnConflict".equals(name) ? "insert" : "update", null);
                            afterCommit(call.receiver(), () -> {
                                var listener = groupListener;
                                if (!resources.isClosed() && settings.isEnabled() && listener != null) listener.accept(change);
                            });
                        }
                        return;
                    }
                    if (values != null) handleDatabaseInsert(call.receiver(), table, values);
                });
                hookedCount++;
            }
            if (hookedCount != 3) throw new IllegalStateException("Payment database signature unavailable");
            return hookedCount;
        } catch (Exception failure) {
            throw new IllegalStateException("Payment database observation installation failed", failure);
        }
    }

    private final java.util.LinkedHashSet<String> pendingRows = new java.util.LinkedHashSet<>();
    private boolean rowWorkerPending;
    private static final String RECONCILE = "*";
    private void resolveGroupRow(String row) {
        boolean rejected;
        synchronized (pendingRows) {
            if (resources.isClosed() || !settings.isEnabled()) return;
            rejected = !pendingRows.contains(row) && pendingRows.size() >= 64;
            if (!rejected) {
                pendingRows.add(row);
                if (rowWorkerPending) return;
                rowWorkerPending = true;
            }
        }
        if (rejected) { featureContext.requestReinstallation(); return; }
        try { featureContext.submit(this::drainRows); }
        catch (RuntimeException failure) {
            synchronized (pendingRows) { pendingRows.clear(); rowWorkerPending = false; }
            featureContext.requestReinstallation();
        }
    }
    private void drainRows() {
        while (true) {
            String row;
            synchronized (pendingRows) {
                if (resources.isClosed() || !settings.isEnabled() || pendingRows.isEmpty()) {
                    pendingRows.clear(); rowWorkerPending = false; return;
                }
                var iterator = pendingRows.iterator(); row = iterator.next(); iterator.remove();
            }
            try {
                if (RECONCILE.equals(row)) {
                    var listener = groupListener;
                    if (!resources.isClosed() && settings.isEnabled() && listener != null)
                        listener.accept(new Change(null, "reconcile", null));
                    continue;
                }
                String group = directory.groupForRow(row);
                var listener = groupListener;
                if (!resources.isClosed() && settings.isEnabled() && listener != null) {
                    if (RedPacketParser.isGroupTalker(group)) listener.accept(new Change(group, "update", null));
                    else listener.accept(new Change(null, "reconcile", null));
                }
            } catch (Exception failure) {
                synchronized (pendingRows) { pendingRows.clear(); rowWorkerPending = false; }
                featureContext.requestReinstallation();
                resources.report(failure);
                return;
            }
        }
    }
    private boolean hasContentValuesArg(Method method) {
        try {
            Class<?>[] types = method.getParameterTypes();
            if (types == null || types.length < 2) return false;
            for (Class<?> type : types) {
                if (ContentValues.class.isAssignableFrom(type)) return true;
            }
        } catch (Throwable ignored) {}
        return false;
    }

    private ContentValues findContentValuesArg(Object[] args) {
        if (args == null) return null;
        for (Object arg : args) {
            if (arg instanceof ContentValues) return (ContentValues) arg;
        }
        return null;
    }

    private String findTableNameArg(Object[] args) {
        if (args == null) return null;
        try {
            if (args.length > 0 && args[0] instanceof String) return String.valueOf(args[0]);
            for (Object arg : args) {
                if (!(arg instanceof String)) continue;
                String value = String.valueOf(arg);
                String lower = value.toLowerCase();
                if ("message".equals(lower) || lower.contains("message")) return value;
            }
        } catch (Throwable ignored) {}
        return null;
    }

    private boolean isMessageTable(String table) {
        if (TextUtils.isEmpty(table)) return true;
        String lower = table.toLowerCase();
        return "message".equals(lower) || lower.endsWith("message") || lower.contains("message");
    }

    private void handleDatabaseInsert(Object database, String table, ContentValues values) {
        if (!settings.isEnabled() || values == null || !isMessageTable(table)) return;
        try {
            String content = getContentValueString(values, "content");
            if (TextUtils.isEmpty(content)) content = getContentValueString(values, "msgContent");
            if (TextUtils.isEmpty(content)) return;
            if (content.length() > 262144) throw new java.util.concurrent.RejectedExecutionException("Payment message snapshot capacity exceeded");
            if (!content.contains("<wcpayinfo>")) return;
            if (!RedPacketParser.containsRedBagMarker(content)) return;

            String xml = stripMsgContentPrefix(content);
            String nativeUrl = RedPacketParser.getXmlParamByTag(xml, "nativeurl");
            if (TextUtils.isEmpty(nativeUrl)) nativeUrl = RedPacketParser.getXmlParamByTag(content, "nativeurl");
            if (TextUtils.isEmpty(nativeUrl)) return;

            String talker = getContentValueString(values, "talker");
            if (TextUtils.isEmpty(talker)) talker = getContentValueString(values, "username");

            String sender = getContentValueString(values, "sendTalker");
            if (TextUtils.isEmpty(sender)) {
                int prefixEnd = content.indexOf(":\n");
                if (prefixEnd > 0) sender = content.substring(0, prefixEnd);
            }
            if (TextUtils.isEmpty(sender)) {
                int isSend = getContentValueInt(values, "isSend", 0);
                String my = loginProvider != null ? loginProvider.getLoginWxid() : "";
                sender = isSend == 1 ? my : talker;
            }

            if (RedPacketParser.isGroupTalker(talker)) {
                // keep talker
            } else if (RedPacketParser.isGroupTalker(sender)) {
                talker = sender;
            } else if (TextUtils.isEmpty(talker)) {
                talker = sender;
            }

            String exclusiveRecvUser = RedPacketParser.getXmlParamByTag(xml, "exclusive_recv_username");
            // Only immutable bounded strings escape the synchronous write callback.
            final String messageXml = xml, messageSender = sender, messageTalker = talker, url = nativeUrl;
            long chars = (long) xml.length() + (sender == null ? 0 : sender.length())
                    + (talker == null ? 0 : talker.length()) + nativeUrl.length()
                    + (exclusiveRecvUser == null ? 0 : exclusiveRecvUser.length());
            if (chars > 262144) throw new java.util.concurrent.RejectedExecutionException("Payment message snapshot capacity exceeded");
            afterCommit(database, 256 + chars * 2, () -> {
                if (!resources.isClosed() && settings.isEnabled() && callback != null)
                    callback.onDetected("数据库兜底", messageXml, messageSender, messageTalker, url, exclusiveRecvUser);
            });
        } catch (Throwable e) {
            if (e instanceof java.util.concurrent.RejectedExecutionException) settings.getPaymentHooks().invalidateInstallation();
            resources.reportStage();
        }
    }

    private String getContentValueString(ContentValues values, String key) {
        try {
            Object value = values.get(key);
            if (value == null) return null;
            String text = String.valueOf(value);
            return TextUtils.isEmpty(text) || "null".equalsIgnoreCase(text) ? null : text;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private int getContentValueInt(ContentValues values, String key, int defaultValue) {
        try {
            Object value = values.get(key);
            if (value instanceof Number) return ((Number) value).intValue();
            if (value != null) return RedPacketParser.safeParseInt(String.valueOf(value), defaultValue);
        } catch (Throwable ignored) {}
        return defaultValue;
    }

    private String stripMsgContentPrefix(String content) {
        if (TextUtils.isEmpty(content)) return content;
        int index = content.indexOf(":\n");
        if (index > 0 && content.indexOf("<") > index) return content.substring(index + 2);
        return content;
    }

    private void log(String message) {
        if (logger != null) logger.log(message);
    }
}
