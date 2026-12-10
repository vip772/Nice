package com.nice.mm.runtime.host.groupleave;

import android.content.ContentValues;
import android.database.sqlite.SQLiteTransactionListener;
import android.os.CancellationSignal;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.feature.FeatureInterceptor;
import com.nice.mm.core.feature.ScriptPluginSettings;
import com.nice.mm.core.lifecycle.DeferredCleanup;
import com.nice.mm.core.host.HostReflection;
import com.nice.mm.runtime.host.HostDirectory;
import com.nice.mm.runtime.host.payment.PaymentCommitBuffer;
import com.nice.mm.runtime.host.payment.PaymentSqlTransactions;
import com.nice.mm.runtime.host.payment.PaymentWhereIdentity;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.Objects;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/**
 * Generation-owned chatroom write journal. Wrapper writes and raw SQL statements are copied as
 * detached identifiers and delivered only after the matching successful commit. Unknown raw SQL
 * row identities request a bounded coordinator reconciliation instead of guessing a room.
 */
public final class GroupLeaveDatabaseObserver implements DeferredCleanup {
    public record Change(String roomId, String rowId, boolean memberListChanged,
                         boolean roomDataChanged, boolean deleted) { }

    private static final String COMPAT = "com.tencent.wcdb.compat.SQLiteDatabase";
    private static final String WCDB = "com.tencent.wcdb.database.SQLiteDatabase";
    private static final String ANDROID = "android.database.sqlite.SQLiteDatabase";
    private static final long MAX_EVENT_BYTES = 1254L;

    private final FeatureContext feature;
    private final boolean scriptRoster;
    private final AutoCloseable[] scriptLeases;
    private int scriptLeaseCount;
    private volatile boolean installed;
    private final AtomicBoolean observerFault = new AtomicBoolean();
    private boolean journalsClosed;
    private final HostDirectory directory;
    private final ClassLoader loader;
    private final Consumer<Change> listener;
    private final Object writeDatabase;
    private final Object canonicalDatabase;
    private final Method getThreadSession;
    private final Method getHandleDatabase;
    private final Method getNativeConnection;
    private final Method getCppHandle;
    private final Method isInTransaction;
    private final Field compatTransactionStack;
    private final Field sessionTransactionStack;
    private final Field transactionParent;
    private final Field transactionMarked;
    private final Field transactionFailed;
    private final PaymentCommitBuffer wrapperCommits;
    private final PaymentSqlTransactions sqlTransactions;
    private final ThreadLocal<Integer> writeDepth = ThreadLocal.withInitial(() -> 0);
    private final ThreadLocal<Integer> wrapperEndDepth = ThreadLocal.withInitial(() -> 0);
    private final ThreadLocal<Boolean> outerCompatEnd = ThreadLocal.withInitial(() -> false);
    private volatile boolean closed;
    private final Runnable onRosterDiscontinuity;

    public GroupLeaveDatabaseObserver(FeatureContext feature, HostDirectory directory,
                                      ClassLoader loader, Consumer<Change> listener) throws Exception {
        this(feature, directory, loader, listener, null);
    }

    /** Internal PL consumer: only a committed, detached room ID; never a database/statement handle. */
    public static GroupLeaveDatabaseObserver forScriptRoster(FeatureContext feature, HostDirectory directory,
            ClassLoader loader, Consumer<String> listener) throws Exception {
        return forScriptRoster(feature, directory, loader, listener, () -> {});
    }

    public static GroupLeaveDatabaseObserver forScriptRoster(FeatureContext feature, HostDirectory directory,
             ClassLoader loader, Consumer<String> listener, Runnable onDiscontinuity) throws Exception {
        if (!ScriptPluginSettings.ID.equals(feature.id())) throw new IllegalArgumentException("Wrong roster owner");
        Objects.requireNonNull(listener);
        return new GroupLeaveDatabaseObserver(feature, directory, loader, change -> listener.accept(change.roomId()),
                Objects.requireNonNull(onDiscontinuity));
    }

    private GroupLeaveDatabaseObserver(FeatureContext feature, HostDirectory directory,
            ClassLoader loader, Consumer<Change> listener, Runnable onRosterDiscontinuity) throws Exception {
        com.nice.mm.runtime.host.HostEnvironment.requireWorker();
        this.feature = Objects.requireNonNull(feature);
        this.onRosterDiscontinuity = onRosterDiscontinuity;
        scriptRoster = onRosterDiscontinuity != null;
        scriptLeases = scriptRoster ? new AutoCloseable[ScriptPluginSettings.PL_ROOM_JOURNAL_HOOKS] : null;
        this.directory = Objects.requireNonNull(directory);
        this.loader = Objects.requireNonNull(loader);
        this.listener = Objects.requireNonNull(listener);
        var journalDomain = scriptRoster ? com.nice.mm.runtime.host.payment.PaymentTransactionCapacity.scriptRoster()
                : com.nice.mm.runtime.host.payment.PaymentTransactionCapacity.groupLeaveMonitor();
        wrapperCommits = new PaymentCommitBuffer(journalDomain);
        sqlTransactions = new PaymentSqlTransactions(journalDomain);
        writeDatabase = directory.writeDatabaseIdentity();
        if (writeDatabase == null) throw new IllegalStateException("Group database identity unavailable");
        String databaseType = writeDatabase.getClass().getName();
        if (!(databaseType.equals(COMPAT) || databaseType.equals(WCDB) || databaseType.equals(ANDROID)))
            throw new IllegalStateException("Unsupported group database backend");

        if (databaseType.equals(COMPAT)) {
            compatTransactionStack = field(writeDatabase.getClass(), "mTransactionStack");
            canonicalDatabase = field(writeDatabase.getClass(), "mDB").get(writeDatabase);
            sessionTransactionStack = null;
            getThreadSession = null;
            Class<?> transaction = Class.forName(COMPAT + "$Transaction", false, loader);
            transactionParent = field(transaction, "parent");
            transactionMarked = field(transaction, "markedSuccessful");
            transactionFailed = field(transaction, "childFailed");
        } else {
            compatTransactionStack = null;
            Method session = HostReflection.findMethod(writeDatabase.getClass(), "getThreadSession");
            if (Modifier.isStatic(session.getModifiers())) throw new NoSuchMethodException("Group session getter must be instance");
            getThreadSession = session;
            Class<?> sessionType = session.getReturnType();
            sessionTransactionStack = field(sessionType, "mTransactionStack");
            Class<?> transaction = Class.forName(sessionType.getName() + "$Transaction", false, loader);
            transactionParent = field(transaction, "mParent");
            transactionMarked = field(transaction, "mMarkedSuccessful");
            transactionFailed = field(transaction, "mChildFailed");
            canonicalDatabase = writeDatabase;
        }
        Class<?> handle = Class.forName("com.tencent.wcdb.core.Handle", false, loader);
        getHandleDatabase = HostReflection.findMethod(handle, "getDatabase");
        getNativeConnection = handle.getDeclaredMethod("acquireNativeConnectionHandle");
        getCppHandle = handle.getDeclaredMethod("getCppHandle");
        isInTransaction = handle.getDeclaredMethod("isInTransaction", long.class);
        getNativeConnection.setAccessible(true);
        getCppHandle.setAccessible(true);
        isInTransaction.setAccessible(true);
        if (Modifier.isStatic(getHandleDatabase.getModifiers()) || getHandleDatabase.getParameterCount() != 0
                || getNativeConnection.getReturnType() != long.class || getCppHandle.getReturnType() != long.class
                || isInTransaction.getReturnType() != boolean.class || !Modifier.isStatic(isInTransaction.getModifiers()))
            throw new NoSuchMethodException("Group native transaction contract");
        // The original group monitor uses whole-generation ownership; the script owner must
        // retain its instance until individually releasable leases have really finished.
        if (!scriptRoster) feature.own(this);
    }

    public synchronized void install() throws Exception {
        if (closed || observerFault.get() || !feature.isActive() || installed)
            throw new RejectedExecutionException("Group database observer unavailable");
        try {
            installDatabaseWrites();
            installTransactionEnd();
            if (writeDatabase.getClass().getName().equals(COMPAT)) installRawSql();
            installed = true;
        } catch (Exception | Error failure) {
            if (scriptRoster) close();
            throw failure;
        }
    }

    private void attach(Method target, FeatureInterceptor callback) throws Exception {
        if (!scriptRoster) feature.modify(target, callback);
        else {
            if (scriptLeaseCount == scriptLeases.length) throw new RejectedExecutionException("PL roster lease capacity");
            AutoCloseable lease = feature.plRoomCommitObservation(target, callback);
            scriptLeases[scriptLeaseCount++] = lease;
        }
    }

    private void installDatabaseWrites() throws Exception {
        Class<?> owner = writeDatabase.getClass();
        Method insert = HostReflection.findMethod(owner, "insertWithOnConflict",
                String.class, String.class, ContentValues.class, int.class);
        Method update = HostReflection.findMethod(owner, "updateWithOnConflict",
                String.class, ContentValues.class, String.class, String[].class, int.class);
        Method delete = scriptRoster ? null : HostReflection.findMethod(owner, "delete", String.class, String.class, String[].class);
        if (insert.getReturnType() != long.class || update.getReturnType() != int.class
                || delete != null && delete.getReturnType() != int.class)
            throw new NoSuchMethodException("Group database write signatures");
        attach(insert, call -> observeWrite(call, "insert"));
        attach(update, call -> observeWrite(call, "update"));
        if (delete != null) attach(delete, call -> observeWrite(call, "delete"));
    }

    private Object observeWrite(com.nice.mm.core.feature.FeatureInvocation call, String operation) throws Throwable {
        if (!active() || !directoryIdentity(call.receiver())) return call.proceed();
        // ContentValues and WHERE arguments may be reused or mutated by the caller/host after this
        // point. Detach all identifiers synchronously, before the native write runs.
        Change captured;
        try { captured = wrapperChange(call, operation); }
        catch (RuntimeException failure) {
            invalidateObserver();
            reportObserverFailure(failure);
            captured = null;
        }
        if (scriptRoster && captured == null) return call.proceed();
        int depth = writeDepth.get();
        writeDepth.set(depth + 1);
        final Object result;
        try { result = call.proceed(); }
        catch (Throwable hostFailure) {
            if (depth == 0) discardCurrent(call.receiver(), true);
            throw hostFailure;
        } finally {
            if (depth == 0) writeDepth.remove(); else writeDepth.set(depth);
        }
        if (!active() || !(result instanceof Number number) || !successful(operation, number.longValue())) return result;
        if (captured != null) {
            try { record(call.receiver(), captured); }
            catch (RuntimeException | Error failure) {
                invalidateObserver();
                discardCurrent(call.receiver(), false);
                reportObserverFailure(failure);
            }
        }
        return result;
    }

    private static boolean successful(String operation, long result) {
        return "insert".equals(operation) ? result >= 0 : result > 0;
    }

    private Change wrapperChange(com.nice.mm.core.feature.FeatureInvocation call, String operation) {
        String table = text(call.argument(0), 256);
        if (!"chatroom".equalsIgnoreCase(table)) return null;
        ContentValues values = null;
        String where = null;
        String[] args = null;
        if ("insert".equals(operation)) values = call.argument(2) instanceof ContentValues found ? found : null;
        else if ("update".equals(operation)) {
            values = call.argument(1) instanceof ContentValues found ? found : null;
            where = call.argument(2) instanceof String found ? found : null;
            args = call.argument(3) instanceof String[] found && found.length <= 32 ? found.clone() : null;
        } else {
            where = call.argument(1) instanceof String found ? found : null;
            args = call.argument(2) instanceof String[] found && found.length <= 32 ? found.clone() : null;
        }
        if (scriptRoster && (values == null || !values.containsKey("memberlist"))) return null;
        boolean inserted = "insert".equals(operation), deleted = "delete".equals(operation);
        boolean members = inserted || deleted || values != null && values.containsKey("memberlist");
        boolean roomData = inserted || deleted || values != null && values.containsKey("roomdata");
        if (!members && !roomData) return null;
        String room = value(values, "chatroomname");
        if (room.isBlank() && where != null) room = PaymentWhereIdentity.find(where, args, "chatroomname");
        if (scriptRoster) return validRoom(room) ? new Change(room, null, true, false, false) : null;
        String row = where == null ? null : PaymentWhereIdentity.find(where, args, "rowid");
        if (!validRoom(room)) room = null;
        if (!validRow(row)) row = null;
        return new Change(room, row, members, roomData, deleted);
    }

    private void installTransactionEnd() throws Exception {
        if (writeDatabase.getClass().getName().equals(COMPAT)) {
            Method begin = writeDatabase.getClass().getDeclaredMethod("beginTransactionWithListener", SQLiteTransactionListener.class);
            if (begin.getReturnType() != void.class || Modifier.isStatic(begin.getModifiers()))
                throw new NoSuchMethodException("Group wrapper begin signature");
            attach(begin, call -> observeWrapperBegin(call));
            Method end = writeDatabase.getClass().getDeclaredMethod("endTransaction");
            if (end.getReturnType() != void.class || Modifier.isStatic(end.getModifiers()))
                throw new NoSuchMethodException("Group wrapper transaction signature");
            attach(end, call -> observeWrapperEnd(call));
            return;
        }
        Class<?> sessionType = getThreadSession.getReturnType();
        String signalName = sessionType.getName().startsWith("android.")
                ? "android.os.CancellationSignal" : "com.tencent.wcdb.support.CancellationSignal";
        Class<?> signal = Class.forName(signalName, false, loader);
        Method end = sessionType.getDeclaredMethod("endTransactionUnchecked", signal, boolean.class);
        if (end.getReturnType() != void.class || Modifier.isStatic(end.getModifiers()))
            throw new NoSuchMethodException("Group low-level transaction signature");
        attach(end, call -> observeSessionEnd(call));
    }

    private Object observeWrapperBegin(com.nice.mm.core.feature.FeatureInvocation call) throws Throwable {
        if (!active() || !directoryIdentity(call.receiver())) return call.proceed();
        final Object result;
        try { result = call.proceed(); }
        catch (Throwable failure) {
            sqlTransactions.discard(canonicalDatabase);
            invalidateObserver();
            throw failure;
        }
        try {
            if (topTransaction(call.receiver()) != null && !sqlTransactions.active(canonicalDatabase))
                sqlTransactions.succeeded(canonicalDatabase,
                        new PaymentSqlTransactions.Control(PaymentSqlTransactions.Kind.BEGIN, null));
        } catch (Exception | Error failure) {
            sqlTransactions.discard(canonicalDatabase);
            invalidateObserver();
            reportObserverFailure(failure);
        }
        return result;
    }

    private Object observeWrapperEnd(com.nice.mm.core.feature.FeatureInvocation call) throws Throwable {
        if (!active() || !directoryIdentity(call.receiver())) return call.proceed();
        Object top;
        Object root;
        boolean commit;
        try {
            top = topTransaction(call.receiver());
            root = top == null ? null : root(top);
            commit = top != null && transactionMarked.getBoolean(top) && !transactionFailed.getBoolean(top);
        } catch (Exception | Error failure) {
            sqlTransactions.discard(canonicalDatabase);
            invalidateObserver();
            reportObserverFailure(failure);
            return call.proceed();
        }
        if (top == null) return call.proceed();
        boolean outer = top == root;
        int depth = wrapperEndDepth.get();
        wrapperEndDepth.set(depth + 1);
        outerCompatEnd.set(outerCompatEnd.get() || outer);
        try {
            final Object result;
            try { result = call.proceed(); }
            catch (Throwable failure) {
                sqlTransactions.discard(canonicalDatabase);
                invalidateObserver();
                throw failure;
            }
            if (outer) {
                try {
                    sqlTransactions.succeeded(canonicalDatabase, new PaymentSqlTransactions.Control(
                            commit ? PaymentSqlTransactions.Kind.COMMIT : PaymentSqlTransactions.Kind.ROLLBACK, null));
                } catch (RuntimeException | Error failure) {
                    sqlTransactions.discard(canonicalDatabase);
                    invalidateObserver();
                    reportObserverFailure(failure);
                }
            }
            return result;
        } finally {
            int next = wrapperEndDepth.get() - 1;
            if (next == 0) {
                wrapperEndDepth.remove();
                outerCompatEnd.remove();
            } else wrapperEndDepth.set(next);
        }
    }

    private Object observeSessionEnd(com.nice.mm.core.feature.FeatureInvocation call) throws Throwable {
        if (!active() || wrapperEndDepth.get() != 0 || !directoryIdentity(call.receiver())) return call.proceed();
        Object session = call.receiver();
        Object top;
        Object root;
        boolean commit;
        try {
            top = topOwner(session);
            root = top == null ? null : root(top);
            boolean forced = call.argumentCount() > 1 && Boolean.TRUE.equals(call.argument(1));
            commit = top != null && (transactionMarked.getBoolean(top) || forced) && !transactionFailed.getBoolean(top);
        } catch (Exception | Error failure) {
            wrapperCommits.failed(session);
            invalidateObserver();
            reportObserverFailure(failure);
            return call.proceed();
        }
        if (top == null) return call.proceed();
        wrapperCommits.ending(session, top, root, commit);
        final Object result;
        try { result = call.proceed(); }
        catch (Throwable failure) {
            wrapperCommits.failed(session);
            invalidateObserver();
            throw failure;
        }
        try { wrapperCommits.ended(session); }
        catch (RuntimeException | Error failure) {
            invalidateObserver();
            reportObserverFailure(failure);
        }
        return result;
    }

    private void installRawSql() throws Exception {
        Class<?> statement = Class.forName("com.tencent.wcdb.compat.SQLiteStatement", false, loader);
        Class<?> handle = Class.forName("com.tencent.wcdb.core.Handle", false, loader);
        Class<?> database = Class.forName("com.tencent.wcdb.core.Database", false, loader);
        Method execute = statement.getDeclaredMethod("execute", handle, CancellationSignal.class);
        Field statementDatabase = HostReflection.findField(statement, "mDB");
        Field sql = HostReflection.findField(statement, "mSql");
        if (execute.getReturnType() != void.class || statementDatabase.getType() != database
                || sql.getType() != String.class)
            throw new NoSuchMethodException("Group raw statement signature");
        execute.setAccessible(true); statementDatabase.setAccessible(true); sql.setAccessible(true);
        Method prepareString = handle.getDeclaredMethod("preparedWithMainStatement", String.class);
        Method prepareStatement = handle.getDeclaredMethod("preparedWithMainStatement",
                Class.forName("com.tencent.wcdb.winq.Statement", false, loader));
        for (Method prepare : new Method[]{prepareString, prepareStatement}) {
            if (!Modifier.isPublic(prepare.getModifiers())
                    || prepare.getReturnType() != Class.forName("com.tencent.wcdb.core.PreparedStatement", false, loader))
                throw new NoSuchMethodException("Group canonical prepare signature");
            attach(prepare, call -> observePrepare(call));
        }
        attach(execute, call -> observeRawSql(call, statementDatabase, sql));
    }

    private Object observePrepare(com.nice.mm.core.feature.FeatureInvocation call) throws Throwable {
        if (!active() || !writeDatabase.getClass().getName().equals(COMPAT)
                || scriptRoster && writeDepth.get() == 0) return call.proceed();
        Object handle = call.receiver();
        try {
            if (HostReflection.invoke(getHandleDatabase, handle) == canonicalDatabase && directoryIdentity(writeDatabase)) {
                String sql = call.argumentCount() > 0 && call.argument(0) instanceof String text ? text : null;
                PaymentSqlTransactions.Control control = sql == null ? null : PaymentSqlTransactions.parse(sql);
                long connection = ((Number) HostReflection.invoke(getNativeConnection, handle)).longValue();
                boolean inTransaction = nativeInTransaction(handle);
                Object javaTop = topTransaction(writeDatabase);
                if (sqlTransactions.active(canonicalDatabase)) {
                    if (!inTransaction) throw new IllegalStateException("Group native transaction ended without observed control");
                    sqlTransactions.verifyConnection(canonicalDatabase, connection);
                } else if (inTransaction && javaTop != null) {
                    // Recover a wrapper transaction already open when this generation attached.
                    sqlTransactions.succeeded(canonicalDatabase,
                            new PaymentSqlTransactions.Control(PaymentSqlTransactions.Kind.BEGIN, null));
                    sqlTransactions.verifyConnection(canonicalDatabase, connection);
                } else if (scriptRoster && inTransaction) {
                    throw new IllegalStateException("Unobserved roster transaction");
                } else if (javaTop != null && (control == null || control.kind() != PaymentSqlTransactions.Kind.BEGIN)) {
                    throw new IllegalStateException("Group wrapper transaction is not native-active");
                } else if (control != null && control.kind() == PaymentSqlTransactions.Kind.UNSUPPORTED) {
                    invalidateObserver();
                }
            }
        } catch (Exception | Error failure) {
            sqlTransactions.discard(canonicalDatabase);
            invalidateObserver();
            reportObserverFailure(failure);
        }
        return call.proceed();
    }

    private Object observeRawSql(com.nice.mm.core.feature.FeatureInvocation call, Field statementDatabase,
                                 Field statementSql) throws Throwable {
        if (!active() || call.argumentCount() < 1) return call.proceed();
        boolean wrapperWrite = writeDepth.get() != 0;
        Object handle = call.argument(0);
        RawPhase phase;
        try { phase = validateRawPhase(call, statementDatabase, statementSql, handle, wrapperWrite); }
        catch (Exception | Error invalid) {
            sqlTransactions.discard(canonicalDatabase);
            wrapperCommits.failed(eventKey(writeDatabase));
            invalidateObserver();
            reportObserverFailure(invalid);
            return call.proceed();
        }
        if (phase == null) return call.proceed();
        Object database = canonicalDatabase;
        PaymentSqlTransactions.Control control = phase.control();
        Change change = !scriptRoster && !wrapperWrite && control.kind() == PaymentSqlTransactions.Kind.OTHER
                ? rawSqlChange(phase.sql()) : null;
        final Object result;
        try { result = call.proceed(); }
        catch (Throwable hostFailure) {
            sqlTransactions.discard(database);
            wrapperCommits.failed(eventKey(writeDatabase));
            invalidateObserver();
            throw hostFailure;
        }
        if (!active()) return result;
        try {
            if (control.kind() == PaymentSqlTransactions.Kind.OTHER) {
                boolean nowInTransaction = nativeInTransaction(handle);
                if (sqlTransactions.active(database)) {
                    if (!nowInTransaction) throw new IllegalStateException("Group native transaction ended without observed control");
                    sqlTransactions.verifyConnection(database,
                            ((Number) HostReflection.invoke(getNativeConnection, handle)).longValue());
                } else if (nowInTransaction) {
                    throw new IllegalStateException("Group native transaction control was not observed");
                }
            }
            boolean outerEnd = outerCompatEnd.get();
            boolean deferEnd = outerEnd && (control.kind() == PaymentSqlTransactions.Kind.COMMIT
                    || control.kind() == PaymentSqlTransactions.Kind.ROLLBACK);
            if (deferEnd && nativeInTransaction(handle))
                throw new IllegalStateException("Group wrapper end left native transaction active");
            if (control.kind() != PaymentSqlTransactions.Kind.OTHER && !deferEnd) {
                boolean nowInTransaction = nativeInTransaction(handle);
                if ((control.kind() == PaymentSqlTransactions.Kind.BEGIN
                        || control.kind() == PaymentSqlTransactions.Kind.SAVEPOINT
                        || control.kind() == PaymentSqlTransactions.Kind.ROLLBACK_TO) && !nowInTransaction)
                    throw new IllegalStateException("Group SQL transaction state mismatch");
                if ((control.kind() == PaymentSqlTransactions.Kind.COMMIT
                        || control.kind() == PaymentSqlTransactions.Kind.ROLLBACK) && nowInTransaction)
                    throw new IllegalStateException("Group SQL end state mismatch");
                if (control.kind() == PaymentSqlTransactions.Kind.RELEASE
                        && sqlTransactions.releaseEndsTransaction(database, control.name()) == nowInTransaction)
                    throw new IllegalStateException("Group SQL release state mismatch");
                sqlTransactions.succeeded(database, control);
                if (control.kind() == PaymentSqlTransactions.Kind.BEGIN
                        || control.kind() == PaymentSqlTransactions.Kind.SAVEPOINT
                        || control.kind() == PaymentSqlTransactions.Kind.ROLLBACK_TO)
                    sqlTransactions.verifyConnection(database,
                            ((Number) HostReflection.invoke(getNativeConnection, handle)).longValue());
            } else if (change != null) record(database, change);
        } catch (Exception | Error failure) {
            sqlTransactions.discard(database);
            wrapperCommits.failed(eventKey(writeDatabase));
            invalidateObserver();
            reportObserverFailure(failure);
        }
        return result;
    }

    private record RawPhase(String sql, PaymentSqlTransactions.Control control) { }

    /** Check the transaction without invoking the host; skipped calls are passed through exactly once. */
    private RawPhase validateRawPhase(com.nice.mm.core.feature.FeatureInvocation call, Field statementDatabase,
                                      Field statementSql, Object handle, boolean wrapperWrite) throws Exception {
        Object database = statementDatabase.get(call.receiver());
        if (database != canonicalDatabase) return null;
        Object raw = statementSql.get(call.receiver());
        if (!(raw instanceof String sql) || sql.length() > 4096) {
            if (scriptRoster && wrapperWrite) invalidateObserver();
            return null;
        }
        PaymentSqlTransactions.Control control = PaymentSqlTransactions.parse(sql);
        if (scriptRoster && !wrapperWrite && control.kind() == PaymentSqlTransactions.Kind.OTHER) return null;
        if (HostReflection.invoke(getHandleDatabase, handle) != database || !directoryIdentity(writeDatabase)) return null;
        long connection = ((Number) HostReflection.invoke(getNativeConnection, handle)).longValue();
        boolean inTransaction = nativeInTransaction(handle);
        Object javaTop = topTransaction(writeDatabase);
        if (sqlTransactions.active(database)) {
            if (!inTransaction && control.kind() != PaymentSqlTransactions.Kind.COMMIT
                    && control.kind() != PaymentSqlTransactions.Kind.ROLLBACK
                    && !(control.kind() == PaymentSqlTransactions.Kind.RELEASE
                    && sqlTransactions.releaseEndsTransaction(database, control.name())))
                throw new IllegalStateException("Group native transaction ended without observed control");
            sqlTransactions.verifyConnection(database, connection);
        } else if (inTransaction && javaTop != null) {
            sqlTransactions.succeeded(database, new PaymentSqlTransactions.Control(PaymentSqlTransactions.Kind.BEGIN, null));
            sqlTransactions.verifyConnection(database, connection);
        } else if (scriptRoster && wrapperWrite && inTransaction) {
            throw new IllegalStateException("Unobserved roster transaction");
        } else if (javaTop != null && !inTransaction && control.kind() != PaymentSqlTransactions.Kind.BEGIN) {
            throw new IllegalStateException("Group wrapper transaction is not native-active");
        }
        return new RawPhase(sql, control);
    }

    private boolean nativeInTransaction(Object handle) throws Exception {
        long pointer = ((Number) HostReflection.invoke(getCppHandle, handle)).longValue();
        return Boolean.TRUE.equals(HostReflection.invoke(isInTransaction, null, pointer));
    }

    private Change rawSqlChange(String sql) {
        String lower = sql.toLowerCase(java.util.Locale.ROOT).stripLeading();
        boolean deleted = lower.startsWith("delete ") && lower.contains("chatroom");
        boolean inserted = (lower.startsWith("insert ") || lower.startsWith("replace "))
                && lower.contains("chatroom");
        boolean updated = lower.startsWith("update ") && lower.contains("chatroom");
        if (!deleted && !inserted && !updated) return null;
        boolean members = inserted || deleted || updated && lower.contains("memberlist");
        boolean roomData = inserted || deleted || updated && lower.contains("roomdata");
        if (!members && !roomData) return null;
        // Raw SQL bind values are deliberately not retained. The worker performs a bounded group reconciliation.
        return new Change(null, null, members, roomData, deleted);
    }

    private void record(Object database, Change change) {
        if (!active() || change == null) return;
        Runnable delivery = () -> {
            if (active()) listener.accept(change);
        };
        long estimate = 192L + 2L * ((change.roomId() == null ? 0 : change.roomId().length())
                + (change.rowId() == null ? 0 : change.rowId().length()));
        if (estimate > MAX_EVENT_BYTES) throw new RejectedExecutionException("Group database event capacity");
        if (writeDatabase.getClass().getName().equals(COMPAT)) {
            if (sqlTransactions.active(canonicalDatabase)) {
                if (!sqlTransactions.add(canonicalDatabase, estimate, delivery))
                    throw new RejectedExecutionException("Group SQL transaction unavailable");
            } else if (topTransaction(writeDatabase) != null) {
                // Never turn an unobserved wrapper transaction into an immediate or synthetic commit.
                throw new RejectedExecutionException("Group wrapper transaction journal unavailable");
            } else delivery.run();
            return;
        }
        Object root = transactionRoot(database);
        if (root != null) {
            Object session = eventKey(database);
            wrapperCommits.add(session, root, estimate, delivery);
        } else delivery.run();
    }

    private void discardCurrent(Object database, boolean hostFailed) {
        try {
            if (writeDatabase.getClass().getName().equals(COMPAT)) {
                if (scriptRoster && hostFailed && sqlTransactions.hasPendingEvents(canonicalDatabase)) invalidateObserver();
                sqlTransactions.discard(canonicalDatabase);
            } else {
                if (scriptRoster && hostFailed && wrapperCommits.hasPendingEvents(transactionRoot(database))) invalidateObserver();
                wrapperCommits.failed(eventKey(database));
            }
        } catch (Throwable failure) {
            invalidateObserver();
            reportObserverFailure(failure);
        }
    }

    private Object eventKey(Object database) {
        if (database == null || database == writeDatabase) {
            if (getThreadSession == null) return writeDatabase;
            try { return HostReflection.invoke(getThreadSession, writeDatabase); }
            catch (Exception failure) { throw new IllegalStateException("Group session identity unavailable", failure); }
        }
        if (getThreadSession != null && database.getClass().getName().endsWith("SQLiteSession")) {
            try {
                if (HostReflection.invoke(getThreadSession, writeDatabase) == database) return database;
            } catch (Exception failure) { throw new IllegalStateException("Group session identity unavailable", failure); }
        }
        throw new IllegalStateException("Group event database identity mismatch");
    }

    private Object transactionRoot(Object database) {
        Object actual = database == null ? writeDatabase : database;
        if (actual != writeDatabase && actual != canonicalDatabase)
            throw new IllegalStateException("Group transaction database identity mismatch");
        Object top = topTransaction(writeDatabase);
        return top == null ? null : root(top);
    }

    private Object topTransaction(Object database) {
        if (compatTransactionStack != null) {
            try {
                Object value = compatTransactionStack.get(database);
                return value instanceof ThreadLocal<?> local ? local.get() : value;
            } catch (IllegalAccessException failure) {
                throw new IllegalStateException("Group transaction stack unavailable", failure);
            }
        }
        if (getThreadSession == null) return null;
        try { return topOwner(HostReflection.invoke(getThreadSession, database)); }
        catch (Exception failure) { throw new IllegalStateException("Group session unavailable", failure); }
    }

    private Object topOwner(Object session) {
        if (session == null || sessionTransactionStack == null) return null;
        try {
            Object stack = sessionTransactionStack.get(session);
            return stack instanceof ThreadLocal<?> local ? local.get() : stack;
        } catch (IllegalAccessException failure) { throw new IllegalStateException("Group transaction stack unavailable", failure); }
    }

    private Object root(Object top) {
        try {
            Object current = top;
            for (int depth = 0; current != null && depth < 64; depth++) {
                Object parent = transactionParent.get(current);
                if (parent == null) return current;
                current = parent;
            }
            throw new IllegalStateException("Group transaction nesting capacity exceeded");
        } catch (IllegalAccessException failure) { throw new IllegalStateException("Group transaction identity unavailable", failure); }
    }

    private boolean directoryIdentity(Object receiver) {
        if (!active() || receiver == null) return false;
        if (receiver == writeDatabase) return true;
        if (receiver.getClass().getName().endsWith("SQLiteSession") && getThreadSession != null) {
            try { return HostReflection.invoke(getThreadSession, writeDatabase) == receiver; }
            catch (Exception failure) {
                if (scriptRoster) invalidateObserver();
                reportObserverFailure(failure);
                return false;
            }
        }
        return false;
    }

    public boolean isAvailable() { return active() && installed; }
    public boolean observesWriteDatabase(Object identity) { return writeDatabase == identity; }

    private boolean active() {
        return !closed && feature.isActive() && (!scriptRoster || installed && !observerFault.get());
    }

    private void invalidateObserver() {
        if (!scriptRoster) feature.requestReinstallation();
        else if (observerFault.compareAndSet(false, true)) {
            // A discontinuous history cannot resume. Drain pending journals on every thread now;
            // an entered delivery keeps its own reservations until it actually returns.
            closeJournals();
            try { feature.report(new IllegalStateException("PL roster continuity unavailable")); }
            finally { onRosterDiscontinuity.run(); }
        }
    }

    private void reportObserverFailure(Throwable failure) {
        if (!scriptRoster) feature.report(failure);
    }

    private static String value(ContentValues values, String field) {
        if (values == null || !values.containsKey(field)) return "";
        Object raw = values.get(field);
        return raw instanceof String text ? text : "";
    }
    private static String text(Object value, int max) {
        return value instanceof String text && text.length() <= max ? text : "";
    }
    private static boolean validRoom(String value) {
        return value != null && value.length() <= 512
                && (value.endsWith("@chatroom") || value.endsWith("@im.chatroom"));
    }
    private static boolean validRow(String value) { return value != null && value.matches("[0-9]{1,19}"); }
    private static Field field(Class<?> owner, String name) throws Exception {
        Field field = HostReflection.findField(owner, name);
        field.setAccessible(true);
        return field;
    }

    @Override public synchronized void close() {
        closed = true;
        if (!journalsClosed) {
            closeJournals();
            journalsClosed = true;
        }
        for (int i = scriptLeaseCount - 1; i >= 0; i--) {
            AutoCloseable lease = scriptLeases[i];
            if (lease == null) continue;
            try {
                lease.close();
                if (!(lease instanceof DeferredCleanup pending) || pending.cleanupComplete()) scriptLeases[i] = null;
            } catch (Exception | LinkageError failure) {
                feature.reportCleanup(new IllegalStateException("PL roster subscription release failed"));
            }
        }
    }

    private void closeJournals() {
        try { wrapperCommits.close(); }
        finally { sqlTransactions.close(); }
    }

    @Override public synchronized boolean cleanupComplete() {
        if (!closed || !journalsClosed || scriptRoster && (!wrapperCommits.isDrained() || !sqlTransactions.isDrained()))
            return false;
        for (int i = 0; i < scriptLeaseCount; i++) if (scriptLeases[i] != null) return false;
        return true;
    }
}
