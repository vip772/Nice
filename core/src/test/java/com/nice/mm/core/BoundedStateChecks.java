package com.nice.mm.core;

import com.nice.mm.core.lifecycle.BoundedStateMap;
import java.util.Collections;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicInteger;

public final class BoundedStateChecks {
    private static void check(boolean ok) { if (!ok) throw new AssertionError(); }
    public static void main(String[] args) throws Exception {
        var table = new BoundedStateMap<String, String>(2);
        check(table.putIfAbsent("one", "first") == null);
        check(table.putIfAbsent("one", "second").equals("first"));
        table.put("two", "value");
        try { table.put("three", "overflow"); throw new AssertionError(); }
        catch (RejectedExecutionException expected) { }
        check(table.size() == 2 && table.get("one").equals("first"));
        var snapshot = table.entrySet();
        try { snapshot.iterator().next().setValue("changed"); throw new AssertionError(); }
        catch (UnsupportedOperationException expected) { }
        table.remove("two");
        table.put("three", "accepted");
        check(snapshot.size() == 2);
        var concurrent = new BoundedStateMap<Integer, Boolean>(32);
        var keys = Collections.newSetFromMap(concurrent);
        var start = new CountDownLatch(1);
        var rejected = new AtomicInteger();
        Thread[] threads = new Thread[64];
        for (int i = 0; i < threads.length; i++) {
            final int key = i;
            threads[i] = new Thread(() -> {
                try { start.await(); keys.add(key); }
                catch (RejectedExecutionException expected) { rejected.incrementAndGet(); }
                catch (InterruptedException failure) { Thread.currentThread().interrupt(); }
            });
            threads[i].start();
        }
        start.countDown();
        for (Thread thread : threads) thread.join();
        check(keys.size() == 32 && rejected.get() == 32);
        concurrent.close();
        check(keys.isEmpty());
        try { keys.add(99); throw new AssertionError(); }
        catch (RejectedExecutionException expected) { }
        concurrent.close();
        var bytes=new com.nice.mm.core.lifecycle.StateCapacity(10);
        var first=new BoundedStateMap<String,String>(8,bytes,(k,v)->(long)v.length());
        var second=new BoundedStateMap<String,String>(8,bytes,(k,v)->(long)v.length());
        first.put("a","123456");second.put("b","1234");check(bytes.used()==10);
        try {second.put("c","1");throw new AssertionError();}catch(RejectedExecutionException expected){}
        check(second.size()==1&&bytes.used()==10);
        first.put("a","12");check(bytes.used()==6);second.put("c","1234");check(bytes.used()==10);
        first.remove("a");check(bytes.used()==8);first.close();second.close();check(bytes.used()==0);
        var global=new com.nice.mm.core.lifecycle.StateCapacity(10);
        var one=new com.nice.mm.core.lifecycle.StateCapacity(8,global);
        var two=new com.nice.mm.core.lifecycle.StateCapacity(8,global);
        one.replace(0,8);two.replace(0,2);
        try{two.replace(2,3);throw new AssertionError();}catch(RejectedExecutionException expected){}
        check(global.used()==10&&two.used()==2);one.replace(8,0);two.replace(2,8);check(global.used()==8);two.replace(8,0);
        table.close();
        System.out.println("PASS: state capacity/no eviction, atomic admission, immutable snapshot and late-write rejection after close");
    }
}