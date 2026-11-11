package com.nice.mm.core;

import com.nice.mm.core.lifecycle.ResourceScope;
import com.nice.mm.core.config.*;
import java.util.*;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;

public final class CoreChecks {
    private static void check(boolean value) { if (!value) throw new AssertionError(); }
    public static void main(String[] args) throws Exception {
        List<Integer> order = new ArrayList<>();
        ResourceScope scope = new ResourceScope(3, error -> { throw new IllegalStateException(); });
        check(scope.own(() -> order.add(1)));
        check(scope.own(() -> { order.add(2); throw new Exception("injected"); }));
        scope.close(); scope.close();
        check(order.equals(Arrays.asList(2,1)));
        check(scope.isClosed() && scope.size()==0);
        check(!scope.own(() -> order.add(3)));
        check(order.equals(Arrays.asList(2,1,3)));
        ResourceScope errorScope = new ResourceScope(2, error -> { throw new LinkageError(); });
        check(errorScope.own(() -> order.add(4)));
        check(errorScope.own(() -> { throw new LinkageError(); }));
        errorScope.close();
        check(order.equals(Arrays.asList(2,1,3,4)));
        AtomicInteger count = new AtomicInteger();
        ResourceScope bounded = new ResourceScope(1, error -> {});
        check(bounded.own(count::incrementAndGet));
        check(!bounded.own(count::incrementAndGet));
        check(count.get()==1); bounded.close(); check(count.get()==2);
        for(int round=0;round<100;round++) {
            AtomicInteger released=new AtomicInteger();
            ResourceScope racing=new ResourceScope(256,error -> { throw new AssertionError(error); });
            CountDownLatch start=new CountDownLatch(1);
            Thread producer=new Thread(() -> {
                try { start.await(); } catch(InterruptedException e) { throw new AssertionError(e); }
                for(int i=0;i<200;i++) racing.own(released::incrementAndGet);
            });
            producer.start(); start.countDown(); racing.close(); producer.join();
            check(released.get()==200 && racing.size()==0);
        }
        ResourceScope retry = new ResourceScope(2, failure -> {}, true);
        AtomicInteger attempts = new AtomicInteger();
        retry.own(() -> { if (attempts.incrementAndGet() == 1) throw new LinkageError(); });
        retry.close(); check(retry.size() == 1);
        retry.close(); check(retry.size() == 0 && attempts.get() == 2);
        ResourceScope deferred = new ResourceScope(1, failure -> {}, true);
        AtomicInteger closes = new AtomicInteger();
        deferred.own(new com.nice.mm.core.lifecycle.DeferredCleanup() {
            public void close() { closes.incrementAndGet(); }
            public boolean cleanupComplete() { return closes.get() >= 2; }
        });
        deferred.close(); check(deferred.size() == 1);
        deferred.close(); check(deferred.size() == 0);
        var controller = new com.nice.mm.core.feature.FeatureController("auto_redpacket", 8, failure -> {});
        java.util.concurrent.atomic.AtomicBoolean broken = new java.util.concurrent.atomic.AtomicBoolean(true);
        check(controller.enable(session -> session.own(() -> { if (broken.get()) throw new LinkageError(); })));
        controller.close(); check(controller.state() == com.nice.mm.core.feature.FeatureController.State.FAILED);
        check(!controller.enable(session -> { throw new AssertionError("Must not reopen over failed cleanup"); }));
        broken.set(false); check(controller.enable(session -> {})); controller.close();
        ResourceScope preallocated = new ResourceScope(1, failure -> {}, true);
        AtomicInteger acquired = new AtomicInteger();
        AtomicInteger reservedCloses = new AtomicInteger();
        preallocated.acquire(() -> { acquired.incrementAndGet(); return (AutoCloseable) () -> {
            if (reservedCloses.incrementAndGet() == 1) throw new IllegalStateException();
        }; });
        for (int i = 0; i < 100; i++) {
            try {
                preallocated.acquire(() -> { acquired.incrementAndGet(); return () -> {}; });
                throw new AssertionError("Capacity refusal expected");
            } catch (java.util.concurrent.RejectedExecutionException expected) { }
        }
        check(acquired.get() == 1 && preallocated.size() == 1);
        preallocated.close(); check(preallocated.size() == 1);
        preallocated.close(); check(preallocated.size() == 0 && reservedCloses.get() == 2);
        ResourceScope duringAcquire = new ResourceScope(1, failure -> {}, true);
        CountDownLatch acquiring = new CountDownLatch(1), resumeAcquire = new CountDownLatch(1);
        AtomicInteger lateReleased = new AtomicInteger();
        java.util.concurrent.atomic.AtomicReference<Throwable> threadFailure = new java.util.concurrent.atomic.AtomicReference<>();
        Thread acquireThread = new Thread(() -> {
            try {
                duringAcquire.acquire(() -> {
                    acquiring.countDown();
                    if (!resumeAcquire.await(2, java.util.concurrent.TimeUnit.SECONDS)) throw new AssertionError();
                    return (AutoCloseable) lateReleased::incrementAndGet;
                });
                threadFailure.set(new AssertionError("Closed acquisition escaped"));
            } catch (java.util.concurrent.RejectedExecutionException expected) { }
            catch (Throwable failure) { threadFailure.set(failure); }
        });
        acquireThread.start();
        check(acquiring.await(2, java.util.concurrent.TimeUnit.SECONDS));
        duringAcquire.close(); check(duringAcquire.size() == 1);
        resumeAcquire.countDown(); acquireThread.join(3000);
        check(!acquireThread.isAlive() && threadFailure.get() == null);
        duringAcquire.close(); check(lateReleased.get() == 1 && duringAcquire.size() == 0);
        ResourceScope blockedCleanup = new ResourceScope(1, failure -> {}, true);
        CountDownLatch enteredCleanup = new CountDownLatch(1), finishCleanup = new CountDownLatch(1);
        blockedCleanup.own(() -> { enteredCleanup.countDown(); finishCleanup.await(); });
        Thread cleanupThread = new Thread(blockedCleanup::close);
        cleanupThread.start();
        check(enteredCleanup.await(2, java.util.concurrent.TimeUnit.SECONDS));
        try { check(blockedCleanup.size() == 1); blockedCleanup.close(); check(blockedCleanup.size() == 1); }
        finally { finishCleanup.countDown(); cleanupThread.join(2000); }
        check(!cleanupThread.isAlive() && blockedCleanup.size() == 0);
        SettingKey<Integer> key=new SettingKey<>("test.level","test",Integer.class,1,1,BackupPolicy.INCLUDE,v -> v>=0 && v<=5);
        check(key.accepts(5) && !key.accepts(6) && !key.accepts("1") && !key.accepts(null));
        boolean rejected=false;
        try { new SettingKey<>("bad","test",Integer.class,-1,1,BackupPolicy.INCLUDE,v -> v>=0); }
        catch(IllegalArgumentException expected) { rejected=true; }
        check(rejected);
        System.out.println("PASS: cleanup order, failure isolation, idempotence, late handles, capacity, 100 ownership/close races, config validation");
    }
}
