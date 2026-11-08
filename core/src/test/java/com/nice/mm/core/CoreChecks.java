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
        SettingKey<Integer> key=new SettingKey<>("test.level","test",Integer.class,1,1,BackupPolicy.INCLUDE,v -> v>=0 && v<=5);
        check(key.accepts(5) && !key.accepts(6) && !key.accepts("1") && !key.accepts(null));
        boolean rejected=false;
        try { new SettingKey<>("bad","test",Integer.class,-1,1,BackupPolicy.INCLUDE,v -> v>=0); }
        catch(IllegalArgumentException expected) { rejected=true; }
        check(rejected);
        System.out.println("PASS: cleanup order, failure isolation, idempotence, late handles, capacity, 100 ownership/close races, config validation");
    }
}
