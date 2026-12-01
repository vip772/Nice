package com.nice.mm.runtime;

import com.nice.mm.core.lifecycle.DeferredCleanup;
import com.nice.mm.core.lifecycle.ResourceBudget;
import com.nice.mm.core.lifecycle.ResourceScope;
import java.util.ArrayList;
import com.nice.mm.runtime.host.homebar.HomeBarRenderResources;
import java.util.Map;
import java.util.concurrent.RejectedExecutionException;

/** Actual production byte/entry reservations; no substitute accounting or renderer implementation. */
public final class HomeBarRenderResourceChecks {
    private static final String OWNER = "floating_home_bar";
    private static final String OTHER = "unrelated_feature";
    @FunctionalInterface private interface Action { void run() throws Exception; }

    public static void main(String[] args) throws Exception {
        exactBytesAndRefusedAllocation();
        exactEntriesAndOtherOwner();
        pendingDisposalAndRetry();
        actualCloseFailureReported();
        invalidWeightsAndIdempotentRelease();
        for (int round = 0; round < 20; round++) repeatedReservation(round);
        System.out.println("PASS real HomeBarRenderResources/ResourceBudget: exact byte/entry limits, byte-refusal entry rollback, "
                + "other-owner isolation, zero/negative/overflow refusal, pending disposal keeps all charge, retry/closed admission, "
                + "idempotent release and 20 zero-residue generations");
    }

    private static void exactBytesAndRefusedAllocation() throws Exception {
        ResourceBudget bytes = new ResourceBudget(Map.of(OWNER, 128L, OTHER, 32L));
        ResourceBudget entries = new ResourceBudget(Map.of(OWNER, 3L, OTHER, 1L));
        var resources = new HomeBarRenderResources(bytes, entries);
        AutoCloseable otherBytes = bytes.reserve(OTHER, 32);
        AutoCloseable otherEntry = entries.reserve(OTHER, 1);
        AutoCloseable first = resources.reserve(80);
        AutoCloseable second = resources.reserve(48);
        check(bytes.used(OWNER) == 128 && entries.used(OWNER) == 2 && resources.outstanding() == 2,
                "exact byte limit accepted before allocation");
        rejected(() -> resources.reserve(1));
        check(bytes.used(OWNER) == 128 && entries.used(OWNER) == 2 && resources.outstanding() == 2,
                "byte refusal returns just-reserved entry and never accepts graphics");
        check(bytes.used(OTHER) == 32 && entries.used(OTHER) == 1, "refusal cannot evict another owner");
        first.close(); second.close(); resources.close(); otherBytes.close(); otherEntry.close();
        check(bytes.used() == 0 && entries.used() == 0 && resources.outstanding() == 0, "all actual permits released");
    }

    private static void exactEntriesAndOtherOwner() throws Exception {
        ResourceBudget bytes = new ResourceBudget(Map.of(OWNER, 128L));
        ResourceBudget entries = new ResourceBudget(Map.of(OWNER, 2L));
        var resources = new HomeBarRenderResources(bytes, entries);
        AutoCloseable first = resources.reserve(1);
        AutoCloseable second = resources.reserve(1);
        rejected(() -> resources.reserve(1));
        check(bytes.used() == 2 && entries.used() == 2 && resources.outstanding() == 2,
                "entry refusal never reserves bytes or increments outstanding");
        second.close(); first.close(); resources.close();
        check(bytes.used() == 0 && entries.used() == 0, "entry-limit case fully returned");
    }

    private static void pendingDisposalAndRetry() throws Exception {
        ResourceBudget bytes = new ResourceBudget(Map.of(OWNER, 64L));
        ResourceBudget entries = new ResourceBudget(Map.of(OWNER, 2L));
        var resources = new HomeBarRenderResources(bytes, entries);
        AutoCloseable graphics = resources.reserve(64);
        var errors = new ArrayList<Throwable>();
        ResourceScope scope = new ResourceScope(1, errors::add, true);
        check(scope.own(resources), "renderer owned before closing admission");
        scope.close();
        check(errors.isEmpty(), "normal pending renderer cleanup must not be reported as an error");
        DeferredCleanup deferred = (DeferredCleanup) (Object) resources;
        check(!deferred.cleanupComplete() && scope.size() == 1 && resources.outstanding() == 1
                        && bytes.used() == 64 && entries.used() == 1,
                "deferred renderer disposal retains scope, byte and entry reservations");
        rejected(() -> resources.reserve(1));
        scope.close();
        check(errors.isEmpty() && scope.size() == 1 && !deferred.cleanupComplete(), "retrying normal pending cleanup remains silent and owned");
        graphics.close();
        scope.close(); scope.close();
        check(deferred.cleanupComplete() && scope.size() == 0 && errors.isEmpty()
                        && resources.outstanding() == 0 && bytes.used() == 0 && entries.used() == 0,
                "graphics release completes deferred cleanup without error or residual charge");
        rejected(() -> resources.reserve(1));
    }

    private static void actualCloseFailureReported() {
        var errors = new ArrayList<Throwable>();
        var failure = new IllegalStateException("actual renderer disposal failure");
        final class Disposal implements DeferredCleanup {
            boolean broken = true, complete;
            @Override public void close() { if (broken) throw failure; complete = true; }
            @Override public boolean cleanupComplete() { return complete; }
        }
        Disposal disposal = new Disposal();
        ResourceScope scope = new ResourceScope(1, errors::add, true);
        check(scope.own(disposal), "disposal owned before real failure");
        scope.close();
        check(scope.size() == 1 && !disposal.cleanupComplete() && errors.equals(java.util.List.of(failure)),
                "real disposal exception is reported and retained for retry");
        disposal.broken = false; scope.close();
        check(scope.size() == 0 && disposal.cleanupComplete() && errors.equals(java.util.List.of(failure)),
                "successful retry releases retained failure without suppressing its original report");
    }

    private static void invalidWeightsAndIdempotentRelease() throws Exception {
        ResourceBudget bytes = new ResourceBudget(Map.of(OWNER, 16L));
        ResourceBudget entries = new ResourceBudget(Map.of(OWNER, 2L));
        var resources = new HomeBarRenderResources(bytes, entries);
        rejected(() -> resources.reserve(0));
        rejected(() -> resources.reserve(-1));
        rejected(() -> resources.reserve(Long.MAX_VALUE));
        check(bytes.used() == 0 && entries.used() == 0 && resources.outstanding() == 0,
                "invalid/unrepresentable weight leaves no charge");
        AutoCloseable graphics = resources.reserve(16);
        graphics.close(); graphics.close();
        resources.close();
        check(bytes.used() == 0 && entries.used() == 0 && resources.outstanding() == 0,
                "double release never undercounts the production budget");
    }

    private static void repeatedReservation(int round) throws Exception {
        ResourceBudget bytes = new ResourceBudget(Map.of(OWNER, 128L));
        ResourceBudget entries = new ResourceBudget(Map.of(OWNER, 4L));
        var resources = new HomeBarRenderResources(bytes, entries);
        AutoCloseable a = resources.reserve(32), b = resources.reserve(64), c = resources.reserve(32);
        b.close();
        AutoCloseable replacement = resources.reserve(64);
        rejected(() -> resources.reserve(1));
        a.close(); c.close(); replacement.close(); resources.close();
        check(bytes.used() == 0 && entries.used() == 0 && resources.outstanding() == 0,
                "repeated replacement generation releases actual resources " + round);
    }

    private static void rejected(Action action) throws Exception {
        try {
            action.run();
            throw new AssertionError("resource reservation unexpectedly accepted");
        } catch (RejectedExecutionException expected) { }
    }

    private static void check(boolean condition, String reason) {
        if (!condition) throw new AssertionError(reason);
    }

    private HomeBarRenderResourceChecks() { }
}
