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
        ConfigSchema schema=ConfigSchema.standard();
        Map<String,Object> values=new TreeMap<>(schema.defaults()); values.put(ConfigSchema.MODULE.id(),true);
        byte[] backup=ConfigCodec.encode(schema,values,true);
        check(ConfigCodec.decode(schema,backup,true).equals(values));
        reject(() -> ConfigCodec.decode(schema,backup,false));
        byte[] damaged=backup.clone(); damaged[10]^=1; reject(() -> ConfigCodec.decode(schema,damaged,true));
        reject(() -> ConfigCodec.decode(schema,Arrays.copyOf(backup,backup.length-1),true));
        reject(() -> ConfigCodec.readBounded(new ByteArrayInputStream(new byte[ConfigCodec.MAX_BYTES+1])));
        reject(() -> schema.validate(Collections.singletonMap("unknown",true)));
        reject(() -> schema.validate(Collections.singletonMap(ConfigSchema.MODULE.id(),"true")));
        reject(() -> new ConfigSchema(Arrays.asList(ConfigSchema.MODULE,ConfigSchema.MODULE)));
        SettingKey<String> secret=new SettingKey<>("test.secret","test",String.class,"",1,BackupPolicy.EXCLUDE_SENSITIVE,v -> true);
        ConfigSchema privateSchema=new ConfigSchema(Arrays.asList(secret));
        byte[] sanitized=ConfigCodec.encode(privateSchema,Collections.singletonMap(secret.id(),"private-value"),true);
        check("".equals(ConfigCodec.decode(privateSchema,sanitized,true).get(secret.id())));
        SettingKey<Boolean> enabled=new SettingKey<>("test.enabled","test",Boolean.class,false,1,BackupPolicy.INCLUDE,v -> true);
        ConfigSchema featureSchema=new ConfigSchema(Arrays.asList(ConfigSchema.MODULE,ConfigSchema.SAFE,enabled));
        FeatureRegistry registry=new FeatureRegistry(featureSchema,error -> {});
        AtomicInteger installs=new AtomicInteger(), closes=new AtomicInteger();
        registry.register(new FeatureRegistry.Definition("test",enabled,Collections.singleton(123L),s -> {
            installs.incrementAndGet(); s.own(closes::incrementAndGet);
        },8));
        Map<String,Object> on=new TreeMap<>(featureSchema.defaults());
        on.put(ConfigSchema.MODULE.id(),true); on.put(ConfigSchema.SAFE.id(),false); on.put(enabled.id(),true);
        registry.apply(on,999L); check(installs.get()==0);
        registry.apply(on,123L); registry.apply(on,123L); check(installs.get()==1);
        on.put(ConfigSchema.SAFE.id(),true); registry.apply(on,123L); check(closes.get()==1); registry.close();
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
            owner.close(); check(running.isCancelled() && queued.isCancelled() && owner.size()==0);
            check(executor.getQueue().isEmpty()); reject(() -> owner.submit(() -> {})); exit.countDown();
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