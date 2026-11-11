package com.nice.mm.core;

import com.nice.mm.core.config.ConfigSchema;
import com.nice.mm.core.feature.*;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;

public final class PaymentTransactionChecks {
    private static void check(boolean value) { if (!value) throw new AssertionError(); }
    private static final class Disk implements PaymentTransactions.Transport {
        Map<String, Object> values = new HashMap<>(new ConfigSchema(AutoRedPacketSettings.ALL_SETTINGS).defaults());
        int commits;
        int conflicts;
        Runnable duringCommit = () -> { };
        @Override public PaymentSettingSnapshot read() { return AutoRedPacketSettings.snapshot(values); }
        @Override public PaymentTransactions.Result commit(Map<String, Object> expected, Map<String, Object> changes) {
            commits++;
            duringCommit.run();
            if (conflicts-- > 0) {
                values.putAll(AutoRedPacketSettings.patch(values, Map.of("hb_stats_count", 10)));
                return PaymentTransactions.Result.CONFLICT;
            }
            values = new HashMap<>(PaymentConfigMutation.apply(values, expected, changes));
            return PaymentTransactions.Result.COMMITTED;
        }
    }
    public static void main(String[] args) {
        Disk disk = new Disk();
        ArrayDeque<Runnable> work = new ArrayDeque<>();
        var results = new ArrayList<PaymentTransactions.Result>();
        AtomicBoolean active = new AtomicBoolean(true);
        var transactions = new PaymentTransactions(2, work::add, disk, active::get,
                failure -> { throw new AssertionError(failure); }, disk.read());
        java.util.function.Function<PaymentSettingSnapshot, Map<String, Object>> increment =
                fresh -> Map.of("hb_stats_count", fresh.getInt("hb_stats_count", 0) + 1);
        check(transactions.submit(increment, results::add));
        check(transactions.submit(increment, results::add));
        check(!transactions.submit(increment, results::add));
        check(work.size() == 1 && transactions.size() == 2 && disk.commits == 0);
        work.remove().run();
        check(disk.read().getInt("hb_stats_count", -1) == 2 && results.size() == 2 && transactions.size() == 0);
        disk.conflicts = 1;
        check(transactions.submit(increment, results::add));
        work.remove().run();
        check(disk.read().getInt("hb_stats_count", -1) == 11);
        check(transactions.snapshot().getInt("hb_stats_count", -1) == 11);
        disk.conflicts = 10;
        int before = disk.commits;
        check(transactions.submit(increment, results::add));
        work.remove().run();
        check(disk.commits == before + 2 && results.get(results.size() - 1) == PaymentTransactions.Result.CONFLICT);
        disk.conflicts = 0;
        check(transactions.submit(fresh -> Map.of(), results::add));
        work.remove().run();
        check(results.get(results.size() - 1) == PaymentTransactions.Result.UNCHANGED);
        int callbacks = results.size();
        check(transactions.submit(increment, results::add));
        transactions.close();
        work.remove().run();
        check(results.size() == callbacks && transactions.size() == 0);
        check(!transactions.submit(increment, results::add));
        var errorTransactions = new PaymentTransactions(2, work::add, disk, active::get,
                failure -> { throw new LinkageError(); }, disk.read());
        check(errorTransactions.operation(() -> { throw new LinkageError(); }, result -> {
            check(result == PaymentTransactions.Result.FAILED);
            throw new AssertionError("completion error");
        }));
        check(errorTransactions.operation(() -> PaymentTransactions.Result.UNCHANGED, results::add));
        work.remove().run();
        check(errorTransactions.size() == 0 && results.get(results.size()-1) == PaymentTransactions.Result.UNCHANGED);
        callbacks = results.size();
        var errorWorker = new PaymentTransactions(1, ignored -> { throw new LinkageError(); }, disk, active::get, ignored -> {}, disk.read());
        check(!errorWorker.submit(increment, results::add) && errorWorker.size() == 0);
        var rejected = new PaymentTransactions(1, ignored -> { throw new RejectedExecutionException(); },
                disk, active::get, ignored -> { }, disk.read());
        check(!rejected.submit(increment, results::add) && rejected.size() == 0);
        var inFlight = new PaymentTransactions(2, work::add, disk, active::get, ignored -> { }, disk.read());
        disk.duringCommit = () -> {
            check(inFlight.size() == 2);
            inFlight.close();
            check(inFlight.size() == 1); // Running IPC remains counted until it exits.
        };
        check(inFlight.submit(increment, results::add));
        check(inFlight.submit(increment, results::add));
        work.remove().run();
        check(inFlight.size() == 0 && results.size() == callbacks);
        disk.duringCommit = () -> { };
        var inactive = new PaymentTransactions(1, work::add, disk, active::get, ignored -> { }, disk.read());
        check(inactive.submit(increment, results::add));
        active.set(false);
        before = disk.commits;
        work.remove().run();
        check(disk.commits == before && inactive.size() == 0 && results.size() == callbacks);
        active.set(true);
        int[] reads = {0};
        var refreshErrors = new ArrayList<Throwable>();
        var refreshFailure = new PaymentTransactions(1, work::add, new PaymentTransactions.Transport() {
            @Override public PaymentSettingSnapshot read() {
                if (++reads[0] == 2) throw new IllegalStateException("Refresh unavailable");
                return disk.read();
            }
            @Override public PaymentTransactions.Result commit(Map<String, Object> expected, Map<String, Object> changes) {
                return disk.commit(expected, changes);
            }
        }, active::get, refreshErrors::add, disk.read());
        check(refreshFailure.submit(increment, results::add));
        work.remove().run();
        check(results.get(results.size() - 1) == PaymentTransactions.Result.COMMITTED);
        check(refreshErrors.size() == 1 && refreshFailure.size() == 0);
        var operations = new PaymentTransactions(2, work::add, disk, active::get, ignored -> {}, disk.read());
        var order = new ArrayList<String>();
        check(operations.operation(() -> { order.add("amount"); return PaymentTransactions.Result.COMMITTED; },
                result -> { check(result == PaymentTransactions.Result.COMMITTED); order.add("receipt"); }));
        check(operations.submit(fresh -> { order.add("derive"); return increment.apply(fresh); }, ignored -> {}));
        check(!operations.operation(() -> { throw new AssertionError("Rejected operation ran"); }, ignored -> {}));
        work.remove().run();
        check(order.equals(java.util.List.of("amount", "receipt", "derive")) && operations.size() == 0);
        var opClose = new PaymentTransactions(2, work::add, disk, active::get, ignored -> {}, disk.read());
        int oldResults = results.size();
        check(opClose.operation(() -> {
            check(opClose.size() == 2);
            opClose.close();
            check(opClose.size() == 1);
            return PaymentTransactions.Result.COMMITTED;
        }, results::add));
        check(opClose.operation(() -> { throw new AssertionError("Closed pending operation ran"); }, results::add));
        work.remove().run();
        check(opClose.size() == 0 && results.size() == oldResults);
        var opErrors = new ArrayList<Throwable>();
        var opRefresh = new PaymentTransactions(1, work::add, new PaymentTransactions.Transport() {
            public PaymentSettingSnapshot read() { throw new IllegalStateException("Refresh unavailable"); }
            public PaymentTransactions.Result commit(Map<String,Object> expected, Map<String,Object> changes) {
                throw new AssertionError("Operation used generic commit");
            }
        }, active::get, opErrors::add, disk.read());
        check(opRefresh.operation(() -> PaymentTransactions.Result.COMMITTED, results::add));
        work.remove().run();
        check(results.get(results.size() - 1) == PaymentTransactions.Result.COMMITTED);
        check(opErrors.size() == 1 && opRefresh.size() == 0);
        check(!rejected.operation(() -> PaymentTransactions.Result.COMMITTED, results::add));
        check(rejected.size() == 0);
        // Old generation's running commit remains charged while a new generation fills the budget.
        var older = new PaymentTransactions(32, work::add, disk, active::get, ignored -> {}, disk.read());
        var newer = new PaymentTransactions(32, work::add, disk, active::get, ignored -> {}, disk.read());
        disk.duringCommit = () -> {
            older.close();
            for (int i=0;i<31;i++) check(newer.submit(fresh -> Map.of(), ignored -> {}));
            check(!newer.submit(fresh -> Map.of(), ignored -> {}));
        };
        check(older.submit(increment, ignored -> {}));
        work.remove().run();
        disk.duringCommit = () -> {};
        check(newer.submit(fresh -> Map.of(), ignored -> {}));
        work.remove().run();
        check(older.size()==0 && newer.size()==0);
        newer.close();
        System.out.println("PASS: payment serial commits, bounded admission, conflict rederive, rejection, post-commit refresh and close/in-flight isolation");
    }
}