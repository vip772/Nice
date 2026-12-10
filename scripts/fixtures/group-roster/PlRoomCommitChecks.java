package com.nice.mm.runtime;

import android.content.ContentValues;
import android.database.sqlite.SQLiteTransactionListener;
import android.os.CancellationSignal;
import com.nice.mm.core.feature.FeatureController;
import com.nice.mm.core.feature.FeatureDefinitions;
import com.nice.mm.core.feature.FeatureInterceptor;
import com.nice.mm.core.feature.FeatureInvocation;
import com.nice.mm.core.feature.FeatureRegistry;
import com.nice.mm.core.feature.FeatureResources;
import com.nice.mm.core.feature.ScriptPluginSettings;
import com.nice.mm.core.lifecycle.BudgetCache;
import com.nice.mm.core.lifecycle.ResourceBudget;
import com.nice.mm.core.lifecycle.TaskOwner;
import com.nice.mm.runtime.host.HostDirectory;
import com.nice.mm.runtime.host.groupleave.GroupLeaveDatabaseObserver;
import com.nice.mm.runtime.host.payment.PaymentTransactionCapacity;
import com.tencent.wcdb.compat.SQLiteDatabase;
import com.tencent.wcdb.compat.SQLiteStatement;
import com.tencent.wcdb.core.Handle;
import java.lang.reflect.Executable;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;

/** Real observers, resource scopes and shared adapters on explicit database/transaction ABIs. */
public final class PlRoomCommitChecks {
    private static final String SCRIPT = ScriptPluginSettings.ID, GROUP = "group_leave_monitor";
    private static final String A = "a@chatroom", B = "b@chatroom", C = "c@im.chatroom";
    private static final String PROCESS = "com.tencent.mm";
    private static final Method RAW = target(SQLiteStatement.class, "execute", Handle.class, CancellationSignal.class);
    private static final Method PREPARE = target(Handle.class, "preparedWithMainStatement", String.class);
    private static final Method BEGIN = target(SQLiteDatabase.class, "beginTransactionWithListener", SQLiteTransactionListener.class);
    private static final Method END = target(SQLiteDatabase.class, "endTransaction");
    private static int assertions;

    private static void check(boolean ok, String description) {
        assertions++;
        if (!ok) throw new AssertionError(description);
    }

    private static Method target(Class<?> owner, String name, Class<?>... args) {
        try { return owner.getDeclaredMethod(name, args); }
        catch (ReflectiveOperationException e) { throw new AssertionError(e); }
    }

    @FunctionalInterface private interface HostCall { Object run() throws Throwable; }

    private static final class Fixture implements FeatureResources, AutoCloseable {
        private final Map<Executable, FeatureInterceptor> nativeHooks = new HashMap<>();
        private final ResourceBudget handles = new ResourceBudget(128, 32, 8);
        private final List<Throwable> sharedErrors = new ArrayList<>();
        private final List<Throwable> scriptErrors = new ArrayList<>();
        private final List<Throwable> groupErrors = new ArrayList<>();
        private final SharedDatabaseWrites writes = new SharedDatabaseWrites(this::installNative, handles,
                new ResourceBudget(64, 32, 8), sharedErrors::add);
        private final SharedChatBindings transactions = new SharedChatBindings(this::installNative, handles,
                sharedErrors::add, SharedGroupTransactionTargets::acceptsManaged,
                SharedGroupTransactionTargets.CAPACITY, SharedGroupTransactionTargets::order);
        private final FeatureRegistry registry;
        private final Object database;
        private final Class<?> type;
        private final Method insert, update, delete;
        private final Handle handle;
        private final List<String> rosterRooms = new ArrayList<>();
        private final List<GroupLeaveDatabaseObserver.Change> groupChanges = new ArrayList<>();
        private GroupLeaveDatabaseObserver roster;
        private GroupLeaveDatabaseObserver group;
        private Runnable duringDelivery;
        private Executable failUnhook;
        private int attempts, failInstall;
        private int recoveryRequests;

        Fixture(boolean scriptFirst, Object database) {
            this.database = database;
            this.type = database.getClass();
            insert = target(type, "insertWithOnConflict", String.class, String.class, ContentValues.class, int.class);
            update = target(type, "updateWithOnConflict", String.class, ContentValues.class, String.class, String[].class, int.class);
            delete = target(type, "delete", String.class, String.class, String[].class);
            handle = database instanceof SQLiteDatabase db ? new Handle(db.nativeDb()) : null;
            Handle.nativeActive = false;
            var definitions = FeatureDefinitions.all().stream().filter(d -> d.id().equals(SCRIPT) || d.id().equals(GROUP))
                    .sorted(Comparator.comparingInt(d -> d.id().equals(scriptFirst ? SCRIPT : GROUP) ? 0 : 1)).toList();
            registry = FeatureRegistry.withFeatureErrors(FeatureDefinitions.schema(definitions), this, PROCESS,
                    (id, failure) -> (id.equals(SCRIPT) ? scriptErrors : groupErrors).add(failure));
            var directory = new HostDirectory(database);
            for (var definition : definitions) registry.register(definition, feature -> {
                var loader = getClass().getClassLoader();
                if (definition.id().equals(SCRIPT)) {
                    roster = GroupLeaveDatabaseObserver.forScriptRoster(feature, directory, loader, room -> {
                        rosterRooms.add(room);
                        if (duringDelivery != null) duringDelivery.run();
                    });
                    feature.own(roster);
                    roster.install();
                } else {
                    group = new GroupLeaveDatabaseObserver(feature, directory, loader, groupChanges::add);
                    group.install();
                }
            });
        }

        void configure(boolean script, boolean group) {
            var config = new HashMap<String, Object>();
            for (var d : FeatureDefinitions.all()) {
                if (d.id().equals(SCRIPT) || d.id().equals(GROUP)) config.put(d.enabled().id(), d.id().equals(SCRIPT) ? script : group);
            }
            registry.apply(config, 3180);
        }
        boolean enabled(String id) { return FeatureController.State.ENABLED.name().equals(registry.states().get(id)); }

        private AutoCloseable installNative(Executable m, FeatureInterceptor action) {
            if (++attempts == failInstall) throw new IllegalStateException("fixture install failure");
            check(nativeHooks.putIfAbsent(m, action) == null, "duplicate physical hook");
            return () -> {
                if (Objects.equals(m, failUnhook)) throw new IllegalStateException("fixture unhook failure");
                check(nativeHooks.remove(m, action), "release physical hook once");
            };
        }
        @Override public AutoCloseable plRoomCommitObservation(Executable m, String id, FeatureInterceptor callback) throws Exception {
            if (SharedDatabaseWrites.acceptsScriptRoster(m, id)) return writes.subscribeScriptRoster(m, id, callback);
            if (SharedGroupTransactionTargets.acceptsScriptRoster(m, id)) return transactions.subscribe(m, id, callback);
            throw new IllegalArgumentException("unreviewed fixture target");
        }
        @Override public AutoCloseable modify(Executable m, String id, FeatureInterceptor callback) throws Exception {
            if (SharedDatabaseWrites.accepts(m, id)) return writes.subscribe(m, id, callback);
            if (SharedGroupTransactionTargets.accepts(m, id)) return transactions.subscribe(m, id, callback);
            throw new IllegalArgumentException("unreviewed fixture target");
        }
        @Override public void requestReinstallation(String id) { recoveryRequests++; }
        @Override public AutoCloseable own(String id, AutoCloseable handle) { return handle; }
        @Override public AutoCloseable observe(Executable m, String id, Consumer<Executable> action) { throw new AssertionError(); }
        @Override public TaskOwner tasks(String id, Consumer<Throwable> errors) { throw new AssertionError(); }
        @Override public <K,V> BudgetCache<K,V> cache(String id) { throw new AssertionError(); }
        @Override public void close() {
            registry.close();
            check(nativeHooks.isEmpty() && handles.used() == 0 && sharedErrors.isEmpty(), "adapter cleanup");
        }

        Object invoke(Method target, Object receiver, HostCall host, Object... args) throws Throwable {
            int[] proceeds = {0};
            var call = new FeatureInvocation() {
                @Override public Object receiver() { return receiver; }
                @Override public int argumentCount() { return args.length; }
                @Override public Object argument(int i) { return args[i]; }
                @Override public void argument(int i, Object ignored) { throw new AssertionError("database parameter changed"); }
                @Override public Object proceed() throws Throwable { proceeds[0]++; return host.run(); }
                @Override public Object proceedWith(Object next, Object[] supplied) throws Throwable {
                    check(next == receiver, "host receiver preserved");
                    return proceed();
                }
            };
            var hook = nativeHooks.get(target);
            try { return hook == null ? call.proceed() : hook.invoke(call); }
            finally { check(proceeds[0] == 1, "host must execute once: " + target.getName()); }
        }

        Object change(String room, int affected, boolean memberList, HostCall work) throws Throwable {
            ContentValues values = new ContentValues();
            values.put(memberList ? "memberlist" : "roomdata", "fixture");
            HostCall host = work != null ? work : () -> {
                if (handle != null) invoke(PREPARE, handle, () -> null, "UPDATE chatroom SET memberlist = ?");
                return affected;
            };
            return invoke(update, database, host, "chatroom", values, "chatroomname = ?", new String[]{room}, 0);
        }

        void raw(String sql, boolean activeAfter) throws Throwable {
            raw(new SQLiteStatement(handle.getDatabase(), sql), () -> { Handle.nativeActive = activeAfter; return null; });
        }
        void raw(SQLiteStatement statement, HostCall host) throws Throwable {
            invoke(RAW, statement, host, handle, null);
        }
        SQLiteDatabase.Transaction begin(SQLiteDatabase.Transaction parent) throws Throwable {
            var tx = new SQLiteDatabase.Transaction(parent);
            invoke(BEGIN, database, () -> {
                if (parent == null) raw("BEGIN IMMEDIATE", true);
                ((SQLiteDatabase) database).state(tx);
                return null;
            }, (Object) null);
            return tx;
        }
        void end(SQLiteDatabase.Transaction tx, boolean commit, HostCall lastStep) throws Throwable {
            tx.markedSuccessful = commit;
            invoke(END, database, () -> {
                if (tx.parent == null) raw(commit && !tx.childFailed ? "COMMIT" : "ROLLBACK", false);
                else if (!commit || tx.childFailed) tx.parent.childFailed = true;
                if (lastStep != null) lastStep.run();
                ((SQLiteDatabase) database).state(tx.parent);
                return null;
            });
        }
        void clear() { rosterRooms.clear(); groupChanges.clear(); }
        void seen(List<String> roster, List<String> group) {
            check(rosterRooms.equals(roster), "script rooms " + rosterRooms + " != " + roster);
            check(groupChanges.stream().map(GroupLeaveDatabaseObserver.Change::roomId).toList().equals(group), "group change delivery " + group);
        }
    }

    private static void compatCoexistence() throws Throwable {
        for (boolean scriptFirst : new boolean[]{false, true}) for (int round = 0; round < 20; round++) {
            try (var f = new Fixture(scriptFirst, new SQLiteDatabase())) {
                f.configure(scriptFirst, !scriptFirst);
                check(f.enabled(scriptFirst ? SCRIPT : GROUP), "single owner");
                f.configure(true, true);
                check(f.enabled(SCRIPT) && f.enabled(GROUP) && f.roster.isAvailable() && f.group.isAvailable(), "both observers available");
                check(f.nativeHooks.size() == 8 && f.handles.used() == 15, "two consumers share seven targets");
                var tx = f.begin(null);
                f.change(A, 1, true, null);
                var child = f.begin(tx);
                f.change(B, 1, true, null);
                f.seen(List.of(), List.of());
                f.end(child, true, null);
                f.seen(List.of(), List.of());
                f.end(tx, true, null);
                f.seen(List.of(A, B), List.of(A, B));
                f.clear();
                tx = f.begin(null);
                child = f.begin(tx);
                f.change(A, 1, true, null);
                f.end(child, false, null);
                f.end(tx, true, null);
                f.seen(List.of(), List.of());
                boolean keepScript = (round & 1) == 0;
                f.configure(keepScript, !keepScript);
                check(f.nativeHooks.size() == (keepScript ? 7 : 8), "one owner retains exact targets");
                f.change(C, 1, true, null);
                f.seen(keepScript ? List.of(C) : List.of(), keepScript ? List.of() : List.of(C));
                check(f.scriptErrors.isEmpty() && f.groupErrors.isEmpty() && f.recoveryRequests == 0, "no incidental failure or reinstall");
            }
            freeJournal();
        }
    }

    private static void scopeAndSql() throws Throwable {
        try (var f = new Fixture(true, new SQLiteDatabase())) {
            f.configure(true, false);
            ContentValues values = new ContentValues();
            values.put("chatroomname", A);
            values.put("memberlist", "fixture");
            f.invoke(f.insert, f.database, () -> 19L, "chatroom", null, values, 0);
            f.invoke(f.insert, f.database, () -> -1L, "chatroom", null, values, 0);
            f.invoke(f.insert, new SQLiteDatabase(), () -> 19L, "chatroom", null, values, 0);
            f.invoke(f.delete, f.database, () -> 1, "chatroom", "chatroomname=?", new String[]{A});
            f.change(B, 0, true, null);
            f.change(B, 1, false, null);
            f.change("not-a-room", 1, true, null);
            f.seen(List.of(A), List.of());
            f.clear();
            f.raw("SAVEPOINT s", true);
            f.change(A, 1, true, null);
            f.raw("SAVEPOINT nested", true);
            f.change(B, 1, true, null);
            f.raw("ROLLBACK TO nested", true);
            f.change(C, 1, true, null);
            f.raw("RELEASE nested", true);
            f.seen(List.of(), List.of());
            f.raw("RELEASE s", false);
            f.seen(List.of(A, C), List.of());
            f.clear();
            f.raw("BEGIN", true);
            f.change(A, 1, true, null);
            f.raw("ROLLBACK", false);
            f.seen(List.of(), List.of());
            var hostError = new IllegalStateException("native sentinel");
            try {
                var foreignStatement = new SQLiteStatement(new com.tencent.wcdb.core.Database(), "SELECT 1");
                f.raw(foreignStatement, () -> { throw hostError; });
                throw new AssertionError("host exception lost");
            } catch (IllegalStateException got) { check(got == hostError, "ignored receiver propagates host failure"); }
            try {
                f.raw(new SQLiteStatement(f.handle.getDatabase(), "UPDATE unrelated SET a=1"), () -> { throw hostError; });
                throw new AssertionError("host exception lost");
            } catch (IllegalStateException got) { check(got == hostError && f.roster.isAvailable(), "unrelated SQL does not fault script"); }
        }
        freeJournal();
    }

    private static void lateAndFaults() throws Throwable {
        try (var f = new Fixture(true, new SQLiteDatabase())) {
            // Cold attachment into a still-open wrapper can recover on the relevant native prepare.
            var db = (SQLiteDatabase) f.database;
            var top = new SQLiteDatabase.Transaction(null);
            db.state(top);
            Handle.nativeActive = true;
            f.configure(true, false);
            f.change(A, 1, true, null);
            f.seen(List.of(), List.of());
            f.end(top, true, null);
            f.seen(List.of(A), List.of());
            f.clear();
            var tx = f.begin(null);
            f.change(B, 1, true, null);
            f.end(tx, true, () -> { f.configure(false, false); return null; });
            f.seen(List.of(), List.of());
            check(f.roster.cleanupComplete(), "closed inside native outer end");
            f.configure(true, false);
            f.change(C, 1, true, null);
            f.seen(List.of(C), List.of());
            f.clear();
            tx = f.begin(null);
            f.change(A, 1, true, null);
            f.change(B, 1, true, null);
            f.duringDelivery = () -> {
                f.configure(false, false);
                check(!f.roster.cleanupComplete() && PaymentTransactionCapacity.scriptRoster().events().used() == 2,
                        "entered delivery retains charges until it actually exits");
            };
            f.end(tx, true, null);
            f.seen(List.of(A), List.of());
            f.configure(false, false);
            check(f.roster.cleanupComplete(), "retry observes actual delivery exit");
        }
        freeJournal();
        for (boolean switched : new boolean[]{false, true}) try (var f = new Fixture(true, new SQLiteDatabase())) {
            f.configure(true, false);
            if (switched) {
                f.raw("BEGIN", true);
                f.change(B, 1, true, null);
                f.handle.connection = 2;
            } else Handle.nativeActive = true; // Native-only transaction with no observed begin.
            check(f.change(A, 1, true, null).equals(1), "observer fault never changes native write result");
            f.raw("COMMIT", false);
            f.seen(List.of(), List.of());
            check(!f.roster.isAvailable() && f.scriptErrors.size() == 1 && f.recoveryRequests == 0,
                    "loss of continuity faults script only once, without forced reinstall");
            freeJournal();
        }
    }

    private static void failedWriteCannotHideJournalLoss() throws Throwable {
        try (var f = new Fixture(true, new SQLiteDatabase())) {
            f.configure(true, false);
            var host = new IllegalStateException("write failed");
            try {
                f.change(A, 1, true, () -> { throw host; });
                throw new AssertionError("host exception lost");
            } catch (IllegalStateException got) { check(got == host && f.roster.isAvailable(), "no queued event lost"); }
            var tx = f.begin(null);
            f.change(A, 1, true, null);
            try {
                f.change(B, 1, true, () -> { throw host; });
                throw new AssertionError("host exception lost");
            } catch (IllegalStateException got) { check(got == host && !f.roster.isAvailable(), "discarded event invalidates history"); }
            freeJournal();
            f.end(tx, true, null);
            f.seen(List.of(), List.of());
        }
    }

    private static void legacy() throws Throwable {
        for (Object db : List.of(new android.database.sqlite.SQLiteDatabase(), new com.tencent.wcdb.database.SQLiteDatabase())) {
            try (var f = new Fixture(false, db)) {
                f.configure(true, true);
                check(f.enabled(SCRIPT) && f.enabled(GROUP) && f.nativeHooks.size() == 4, "legacy exact targets");
                Object session = db.getClass().getMethod("getThreadSession").invoke(db);
                Class<?> sessionClass = session.getClass();
                var transaction = Class.forName(sessionClass.getName() + "$Transaction");
                var state = target(sessionClass, "state", transaction);
                boolean android = sessionClass.getName().startsWith("android.");
                var end = target(sessionClass, "endTransactionUnchecked", android ? CancellationSignal.class
                        : com.tencent.wcdb.support.CancellationSignal.class, boolean.class);
                for (boolean commit : new boolean[]{false, true}) {
                    Object tx = transaction.getConstructor(transaction).newInstance((Object)null);
                    state.invoke(session, tx);
                    f.change(A, 1, true, null);
                    f.seen(List.of(), List.of());
                    f.invoke(end, session, () -> { state.invoke(session, (Object)null); return null; }, null, commit);
                    f.seen(commit ? List.of(A) : List.of(), commit ? List.of(A) : List.of());
                }
                f.clear();
                var hostError = new IllegalStateException("legacy empty end");
                try {
                    f.invoke(end, session, () -> { throw hostError; }, null, false);
                    throw new AssertionError("host exception lost");
                } catch (IllegalStateException got) { check(got == hostError, "no-current-transaction host failure is not retried"); }
            }
            freeJournal();
        }
    }

    private static void failuresAndCapacity() throws Throwable {
        for (int location = 1; location <= ScriptPluginSettings.PL_ROOM_JOURNAL_HOOKS; location++) {
            try (var f = new Fixture(true, new SQLiteDatabase())) {
                f.failInstall = location;
                f.configure(true, false);
                check(!f.enabled(SCRIPT) && f.roster.cleanupComplete() && f.nativeHooks.isEmpty()
                        && f.handles.used() == 0, "partial install rolled back at slot " + location);
                f.configure(true, true);
                check(f.enabled(SCRIPT) && f.enabled(GROUP), "reopen after failed install");
            }
        }
        try (var f = new Fixture(true, new SQLiteDatabase())) {
            f.configure(true, true);
            f.configure(true, false);
            f.failUnhook = END;
            f.configure(false, false);
            check(!f.enabled(SCRIPT) && !f.roster.cleanupComplete() && f.nativeHooks.size() == 1
                    && f.handles.used() == 1, "failed unhook retains ownership and capacity");
            f.invoke(END, f.database, () -> null);
            f.configure(true, false);
            check(!f.enabled(SCRIPT) && f.nativeHooks.size() == 1, "reopen cannot overwrite retiring hook");
            f.failUnhook = null;
            f.configure(false, false);
            check(f.roster.cleanupComplete() && f.nativeHooks.isEmpty(), "retry actually releases hook");
        }
        try (var f = new Fixture(false, new SQLiteDatabase())) {
            f.configure(true, true);
            var tx = f.begin(null);
            for (int i = 0; i < ScriptPluginSettings.PL_ROOM_JOURNAL_EVENTS; i++) f.change(A, 1, true, null);
            var domain = PaymentTransactionCapacity.scriptRoster();
            check(domain.events().used() == ScriptPluginSettings.PL_ROOM_JOURNAL_EVENTS && f.roster.isAvailable(), "full script event allotment admitted");
            f.change(B, 1, true, null);
            check(!f.roster.isAvailable() && domain.events().used() == 0 && f.group.isAvailable(), "overflow invalidates script, not group domain");
            f.end(tx, true, null);
            check(f.rosterRooms.isEmpty() && f.groupChanges.size() == ScriptPluginSettings.PL_ROOM_JOURNAL_EVENTS + 1,
                    "no false commit after overflow, unrelated journal continues");
        }
        freeJournal();
    }

    private static void freeJournal() {
        var domain = PaymentTransactionCapacity.scriptRoster();
        check(domain.events().used() == 0 && domain.transactions().used() == 0 && domain.bytes().used() == 0,
                "script domain reservations returned");
    }

    public static void main(String[] args) throws Throwable {
        compatCoexistence();
        scopeAndSql();
        lateAndFaults();
        failedWriteCannotHideJournalLoss();
        legacy();
        failuresAndCapacity();
        System.out.println("PASS PL room commit observation: " + assertions + " assertions; both observers, owner-local capacity, 40 lifecycles, three backends, commit/rollback/savepoint, host-once, rollback/unhook retry; host ABIs are JVM replacements");
    }
}
