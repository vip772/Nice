package com.nice.mm.core;

import com.nice.mm.core.lifecycle.*;
import java.io.IOException;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import java.util.function.Consumer;

public final class SharedChecks {
    private static void check(boolean value) { if (!value) throw new AssertionError(); }
    @FunctionalInterface private interface Action { void run() throws Exception; }
    private static void rejects(Action action) throws Exception {
        boolean rejected = false;
        try { action.run(); } catch (RejectedExecutionException expected) { rejected = true; }
        check(rejected);
    }
    public static void main(String[] args) throws Exception {
        ResourceBudget bytes = new ResourceBudget(10, 6, 2);
        BudgetCache<String,String> first = new BudgetCache<>(bytes,"a",2);
        BudgetCache<String,String> second = new BudgetCache<>(bytes,"b",2);
        first.put("a","a",6); second.put("b","b",4);
        rejects(() -> first.put("x","x",1)); rejects(() -> second.put("x","x",1));
        check("a".equals(first.get("a")) && "b".equals(second.get("b")) && bytes.used()==10);
        first.close(); first.close(); check(bytes.used()==4);
        second.remove("b"); second.close(); check(bytes.used()==0);
        rejects(() -> first.put("a","a",1));
        AtomicInteger installs = new AtomicInteger(), unhooks = new AtomicInteger(), callbacks = new AtomicInteger();
        AtomicReference<Consumer<String>> dispatch = new AtomicReference<>();
        SharedHooks<String,String> hooks = new SharedHooks<>(1,3,2,2,(key,callback) -> {
            installs.incrementAndGet(); dispatch.set(callback); return unhooks::incrementAndGet;
        }, failure -> {});
        AutoCloseable a = hooks.subscribe("point","a", event -> { throw new IllegalStateException(); });
        AutoCloseable b = hooks.subscribe("point","b", event -> callbacks.incrementAndGet());
        check(installs.get()==1 && hooks.subscriptionCount()==2);
        rejects(() -> hooks.subscribe("other","b",event -> {}));
        dispatch.get().accept("event"); check(callbacks.get()==1);
        a.close(); a.close(); check(unhooks.get()==0);
        b.close(); check(unhooks.get()==1 && hooks.pointCount()==0 && hooks.subscriptionCount()==0);
        dispatch.get().accept("late"); check(callbacks.get()==1);
        hooks.close(); rejects(() -> hooks.subscribe("point","a",event -> {}));
        SharedHooks<String,String> broken = new SharedHooks<>(1,2,1,2,(key,callback) -> () -> {
            throw new IOException();
        }, failure -> {});
        AutoCloseable bad = broken.subscribe("point","a",event -> {});
        try { bad.close(); throw new AssertionError(); } catch (IOException expected) { }
        check(broken.pointCount()==1 && broken.subscriptionCount()==1); // Failed unhook retains the subscription reservation until cleanup succeeds.
        rejects(() -> broken.subscribe("point","a",event -> {})); broken.close();
        SharedHooks<String,String> failed = new SharedHooks<>(1,1,1,1,(key,callback) -> {
            throw new IOException();
        }, failure -> {});
        try { failed.subscribe("point","a",event -> {}); throw new AssertionError(); }
        catch (IOException expected) { }
        check(failed.pointCount()==0 && failed.subscriptionCount()==0); failed.close();
        SharedTasks pool = new SharedTasks(1,1,2);
        CountDownLatch entered = new CountDownLatch(1), release = new CountDownLatch(1);
        try {
            TaskOwner owner = pool.open("a",2,failure -> {});
            owner.submit(() -> {
                entered.countDown();
                boolean done = false;
                while (!done) {
                    try { done=release.await(3,TimeUnit.SECONDS); }
                    catch (InterruptedException expected) { }
                }
            });
            check(entered.await(3,TimeUnit.SECONDS));
            TaskOwner other = pool.open("b",2,failure -> {});
            other.submit(() -> {}); rejects(() -> other.submit(() -> {}));
            owner.close(); rejects(() -> pool.open("a",2,failure -> {}));
            rejects(() -> pool.open("c",2,failure -> {}));
            check(owner.size()==1 && other.size()==1 && pool.queued()==1);
            release.countDown();
            long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(3);
            while ((owner.size()!=0 || other.size()!=0) && System.nanoTime()<deadline) Thread.yield();
            check(owner.size()==0 && other.size()==0);
            TaskOwner reopened=pool.open("a",1,failure -> {}); reopened.close(); other.close();
        } finally { release.countDown(); pool.close(); }
        check(pool.awaitTermination(3,TimeUnit.SECONDS));
        rejects(() -> pool.open("a",1,failure -> {}));
        System.out.println("PASS: shared task saturation/cancel/reopen, hook dedup/isolation/late callback/unhook poison/install rollback, weighted cache isolation/release");
    }
}