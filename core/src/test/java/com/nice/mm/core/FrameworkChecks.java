package com.nice.mm.core;

import com.nice.mm.core.config.*;
import com.nice.mm.core.feature.*;
import com.nice.mm.core.lifecycle.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

public final class FrameworkChecks {
    private static void check(boolean value) { if (!value) throw new AssertionError(); }
    private static void reject(Throwing action) throws Exception {
        boolean rejected=false;
        try { action.run(); } catch (IOException | IllegalArgumentException | RejectedExecutionException expected) { rejected=true; }
        check(rejected);
    }
    @FunctionalInterface private interface Throwing { void run() throws Exception; }
    public static void main(String[] args) throws Exception {
        AtomicInteger released=new AtomicInteger();
        FeatureController controller=new FeatureController("test",4,error -> {});
        FeatureController.Session[] session=new FeatureController.Session[1];
        check(!controller.enable(s -> { session[0]=s; s.own(released::incrementAndGet); throw new IOException(); }));
        check(released.get()==1 && !session[0].isActive() && controller.state()==FeatureController.State.FAILED);
        check(controller.enable(s -> { session[0]=s; s.own(released::incrementAndGet); }));
        FeatureController.Session old=session[0];
        check(controller.enable(s -> { throw new AssertionError("duplicate installation"); }));
        controller.close(); controller.close(); check(released.get()==2 && !old.isActive());
        check(controller.enable(s -> session[0]=s)); check(!old.isActive() && session[0].isActive()); controller.close();
        AtomicInteger errorReleased = new AtomicInteger();
        FeatureController errorController = new FeatureController("error_test", 4, failure -> { throw new LinkageError(); });
        var cleanupAttempts = new AtomicInteger();
        check(!errorController.enable(s -> {
            session[0] = s;
            s.own(errorReleased::incrementAndGet);
            s.own(() -> { if (cleanupAttempts.incrementAndGet() == 1) throw new LinkageError(); });
            throw new AssertionError("injected installer failure");
        }));
        check(errorController.state() == FeatureController.State.FAILED && !session[0].isActive() && errorReleased.get() == 1);
        check(errorController.enable(s -> session[0] = s) && cleanupAttempts.get() == 2);
        errorController.close();
        ConfigSchema schema=ConfigSchema.standard();
        Map<String,Object> values=new TreeMap<>(schema.defaults());
        byte[] backup=ConfigCodec.encode(schema,values,true);
        check(ConfigCodec.decode(schema,backup,true).equals(values));
        reject(() -> ConfigCodec.decode(schema,backup,false));
        byte[] damaged=backup.clone(); damaged[10]^=1; reject(() -> ConfigCodec.decode(schema,damaged,true));
        reject(() -> ConfigCodec.decode(schema,Arrays.copyOf(backup,backup.length-1),true));
        reject(() -> ConfigCodec.readBounded(new ByteArrayInputStream(new byte[ConfigCodec.MAX_BYTES+1])));
        reject(() -> schema.validate(Collections.singletonMap("unknown",true)));


        SettingKey<String> secret=new SettingKey<>("test.secret","test",String.class,"",1,BackupPolicy.EXCLUDE_SENSITIVE,v -> true);
        ConfigSchema privateSchema=new ConfigSchema(Arrays.asList(secret));
        byte[] sanitized=ConfigCodec.encode(privateSchema,Collections.singletonMap(secret.id(),"private-value"),true);
        check("".equals(ConfigCodec.decode(privateSchema,sanitized,true).get(secret.id())));
        SettingKey<Boolean> enabled=new SettingKey<>("test.enabled","test",Boolean.class,false,1,BackupPolicy.INCLUDE,v -> true);
        ConfigSchema featureSchema=new ConfigSchema(Arrays.asList(enabled));
        FeatureRegistry registry=new FeatureRegistry(featureSchema, FeatureContextChecks.resources(), "com.tencent.mm", error -> {});
        AtomicInteger installs=new AtomicInteger(), closes=new AtomicInteger();
        registry.register(new FeatureDefinition("test", "Test", "", "test", enabled, List.of(enabled),
                Set.of("com.tencent.mm"), Set.of(123L), 8), s -> {
            installs.incrementAndGet(); s.own(closes::incrementAndGet);
        });
        Map<String,Object> on=new TreeMap<>(featureSchema.defaults());
        on.put(enabled.id(),true);
        registry.apply(on,999L); check(installs.get()==0);
        registry.apply(on,123L); registry.apply(on,123L); check(installs.get()==1);
        on.put(enabled.id(),false); registry.apply(on,123L); check(closes.get()==1); registry.close();
        FeatureContextChecks.Services recoveryServices = new FeatureContextChecks.Services();
        FeatureRegistry recoveryRegistry = new FeatureRegistry(featureSchema, recoveryServices, "com.tencent.mm", error -> {});
        FeatureContext[] recoveryContext = new FeatureContext[1];
        AtomicInteger recoveryInstalls = new AtomicInteger(), recoveryCloses = new AtomicInteger();
        recoveryRegistry.register(new FeatureDefinition("test", "Test", "", "test", enabled, List.of(enabled),
                Set.of("com.tencent.mm"), Set.of(123L), 8), context -> {
            recoveryContext[0] = context; recoveryInstalls.incrementAndGet();
            context.own(recoveryCloses::incrementAndGet);
        });
        on.put(enabled.id(), true);
        recoveryRegistry.apply(on, 123L);
        FeatureContext expired = recoveryContext[0];
        expired.requestReinstallation();
        check(recoveryServices.recoveries.get() == 1);
        check(!expired.isActive() && recoveryCloses.get() == 1);
        recoveryRegistry.apply(on, 123L);
        check(recoveryInstalls.get() == 2 && recoveryContext[0].isActive());
        expired.requestReinstallation();
        check(recoveryServices.recoveries.get() == 1);
        check(recoveryContext[0].isActive() && recoveryCloses.get() == 1);
        recoveryRegistry.apply(on, 123L);
        check(recoveryInstalls.get() == 2);
        recoveryRegistry.close();
        check(recoveryCloses.get() == 2);
        recoveryServices.close();
        var unavailable = new java.util.concurrent.atomic.AtomicBoolean(true);
        var retryRegistry = new FeatureRegistry(featureSchema, FeatureContextChecks.resources(), "com.tencent.mm", error -> {});
        var retryInstalls = new AtomicInteger();
        retryRegistry.register(new FeatureDefinition("test", "Test", "", "test", enabled, List.of(enabled),
                Set.of("com.tencent.mm"), Set.of(123L), 8), context -> {
            retryInstalls.incrementAndGet();
            if (unavailable.get()) throw new IllegalStateException();
        });
        retryRegistry.apply(on, 123L);check(retryRegistry.needsRecovery() && retryInstalls.get()==1);
        unavailable.set(false);retryRegistry.apply(on, 123L);
        check(!retryRegistry.needsRecovery() && retryInstalls.get()==2);
        retryRegistry.apply(on,123L);check(retryInstalls.get()==2);
        retryRegistry.close();check(!retryRegistry.needsRecovery());

        ThreadPoolExecutor executor=new ThreadPoolExecutor(1,1,1,TimeUnit.SECONDS,new ArrayBlockingQueue<>(2));
        try {
            TaskOwner owner=new TaskOwner(executor,2,error -> {});
            CountDownLatch entered=new CountDownLatch(1), exit=new CountDownLatch(1);
            Future<?> running=owner.submit(() -> {
                entered.countDown(); try { exit.await(); } catch (InterruptedException expected) { Thread.currentThread().interrupt(); }
            });
            check(entered.await(3,TimeUnit.SECONDS));
            Future<?> queued=owner.submit(() -> { throw new AssertionError("queued task ran"); });
            reject(() -> owner.submit(() -> {}));
            owner.close();
            if (!running.isCancelled()) throw new AssertionError("Owner close did not cancel running task");
            if (!queued.isCancelled()) throw new AssertionError("Owner close allowed queued task to finish instead of cancelling");
            if (owner.size() > 1) throw new AssertionError("Owner close retained an unclaimed queued task");
            check(executor.getQueue().isEmpty()); reject(() -> owner.submit(() -> {})); exit.countDown();
            long ownerDeadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
            while (owner.size() != 0 && System.nanoTime() < ownerDeadline) Thread.yield();
            check(owner.size() == 0);
            TaskOwner stubborn = new TaskOwner(executor, 1, error -> {});
            CountDownLatch stubbornEntered = new CountDownLatch(1), release = new CountDownLatch(1);
            Future<?> stubbornFuture = stubborn.submit(() -> {
                stubbornEntered.countDown();
                boolean finished = false;
                while (!finished) {
                    try { release.await(); finished = true; }
                    catch (InterruptedException ignored) { /* Simulate a non-cooperative operation. */ }
                }
            });
            check(stubbornEntered.await(3, TimeUnit.SECONDS));
            stubborn.close();
            check(stubbornFuture.isCancelled() && stubborn.size() == 1);
            release.countDown();
            executor.submit(() -> {}).get(3, TimeUnit.SECONDS);
            check(stubborn.size() == 0);
            ErrorBudget budget = new ErrorBudget(10);
            check(budget.acquire(-20) && !budget.acquire(-19));
            check(budget.acquire(-10) && !budget.acquire(-1) && budget.acquire(0));
            TaskOwner completed=new TaskOwner(executor,2,error -> {});
            for (int i=0;i<100;i++) {
                completed.submit(() -> {}).get(3,TimeUnit.SECONDS);
                long until=System.nanoTime()+TimeUnit.SECONDS.toNanos(3);
                while(completed.size()!=0 && System.nanoTime()<until) Thread.yield();
                check(completed.size()==0);
            }
            completed.close();
        } finally { executor.shutdownNow(); check(executor.awaitTermination(3,TimeUnit.SECONDS)); }
        System.out.println("PASS: lifecycle rollback/reopen/generation, registry compatibility/safety, backup corruption/type/size/exclusion, task capacity/cancel/completion");
    }
}
