package com.nice.mm.runtime.plugin;

import android.app.Application;
import android.os.Looper;
import com.nice.mm.core.config.ConfigSchema;
import com.nice.mm.core.feature.*;
import com.nice.mm.core.lifecycle.*;
import java.lang.reflect.Executable;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import java.util.function.Consumer;

/** Real BeanShell, owner, registry and removable leases. Native Hook/Android are explicit doubles. */
public final class HostScriptChecks {
    public static final class Target { public int value(int n) { return n + 1; } }
    private static final class Resources implements FeatureResources {
        final Map<Executable, FeatureInterceptor> hooks = new ConcurrentHashMap<>();
        final ThreadPoolExecutor pool = new ThreadPoolExecutor(1,1,0,TimeUnit.MILLISECONDS,new ArrayBlockingQueue<>(8));
        public TaskOwner tasks(String id, Consumer<Throwable> errors) { return new TaskOwner(pool, 2, errors); }
        public <K,V> BudgetCache<K,V> cache(String id) { throw new UnsupportedOperationException(); }
        public AutoCloseable own(String id, AutoCloseable handle) { return handle; }
        public AutoCloseable observe(Executable method, String id, Consumer<Executable> callback) { throw new UnsupportedOperationException(); }
        public AutoCloseable modify(Executable method, String id, FeatureInterceptor callback) {
            if (hooks.putIfAbsent(method, callback) != null) throw new IllegalStateException("Conflict");
            return () -> hooks.remove(method, callback);
        }
    }
    private static final class Invocation implements FeatureInvocation {
        int count; Object argument = 2; boolean fail;
        public Object receiver() { return new Target(); }
        public Object argument(int i) { return argument; }
        public int argumentCount() { return 1; }
        public void argument(int i, Object value) { argument = value; }
        public Object proceed() { count++; if (fail) throw new IllegalArgumentException("Host"); return ((Number)argument).intValue()+1; }
        public Object proceedWith(Object receiver,Object[] args) { return proceed(); }
    }
    public static void main(String[] args) throws Throwable {
        Looper.getMainLooper();
        Resources resources = new Resources();
        List<Throwable> errors = new CopyOnWriteArrayList<>();
        FeatureRegistry registry = new FeatureRegistry(ConfigSchema.standard(), resources, "com.tencent.mm", errors::add);
        AtomicReference<FeatureContext> context = new AtomicReference<>();
        registry.register(FeatureDefinitions.all().stream().filter(d -> d.id().equals(ScriptPluginSettings.ID)).findFirst().orElseThrow(),context::set);
        registry.apply(Map.of(ScriptPluginSettings.ENABLED.id(),true, ScriptPluginSettings.RUN_ON_START.id(),false, ScriptPluginSettings.SELECTED.id(),""),3180L);
        Path directory=Files.createTempDirectory("nice-host-script-");
        var method=Target.class.getMethod("value",int.class);
        try {
            for (int round=0;round<20;round++) {
                PluginOwner owner=new PluginOwner(context.get(),new Application(),"host",directory,(id,state)->{});
                owner.start("void onLoad() {} void before(c) { c.argument(0, 5); } void after(c) { if(c.error()!=null) c.result(41); else c.result(9); } void replace(c) { c.proceed(); c.result(12); } void broken(c) { c.proceed(); throw new RuntimeException(); }");
                Future<?> ready=owner.execute(()->{});ready.get(5,TimeUnit.SECONDS);
                PluginApi api=new PluginApi(owner);
                for(String phase:List.of("before","after","replace")) {
                    AtomicReference<String> token=new AtomicReference<>();
                    owner.execute(()->{ try {token.set(api.hook(method,phase,phase));}catch(Exception e){throw new RuntimeException(e);} }).get(5,TimeUnit.SECONDS);
                    Invocation invocation=new Invocation();
                    Object result=resources.hooks.get(method).invoke(invocation);
                    check(invocation.count==1);
                    if (((Number)result).intValue()!=(phase.equals("before")?6:phase.equals("after")?9:12)) {
                        for(Throwable failure:errors) failure.printStackTrace();
                        throw new AssertionError(phase+" result="+result+" state="+owner.state());
                    }
                    if(phase.equals("after")){Invocation failed=new Invocation();failed.fail=true;check(((Number)resources.hooks.get(method).invoke(failed)).intValue()==41);check(failed.count==1);}
                    owner.execute(()->{try {api.unhook(token.get());}catch(Exception e){throw new RuntimeException(e);} }).get(5,TimeUnit.SECONDS);
                    check(resources.hooks.isEmpty());
                }
                AtomicReference<String> token=new AtomicReference<>();
                owner.execute(()->{try{token.set(api.hook(method,"replace","broken"));}catch(Exception e){throw new RuntimeException(e);}}).get(5,TimeUnit.SECONDS);
                Invocation broken=new Invocation();check(((Number)resources.hooks.get(method).invoke(broken)).intValue()==3);check(broken.count==1);
                owner.close();
                long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(3);
                while(!owner.cleanupComplete() && System.nanoTime()<deadline) Thread.sleep(2);
                check(owner.cleanupComplete());check(resources.hooks.isEmpty());
            }
            HostScript loop=new HostScript("loop",HostScriptChecks.class.getClassLoader(),new Object(),()->true);
            boolean stopped=false;
            try {loop.load("while(true){}");}catch(Throwable expected){stopped=true;}
            check(stopped);
            HostScript recurse=new HostScript("recursion",HostScriptChecks.class.getClassLoader(),new Object(),()->true);
            recurse.load("void recurse(){ recurse(); }");
            boolean recursionStopped=false;
            try {recurse.call("recurse",null,false,8,false);}catch(Throwable expected){recursionStopped=true;}
            check(recursionStopped);
            ResourceScope leases=new ResourceScope(1,errors::add,true);
            for(int i=0;i<100;i++){AutoCloseable lease=leases.lease(()->()->{});lease.close();check(leases.size()==0);}
            leases.close();
            System.out.println("PASS trusted host real interpreter: before/after/replace, host exception recovery, post-proceed script failure at-most-once, 20 owners, 100 removable leases, loop/recursion budget, shutdown and zero hook residue (Android/native doubles)");
        } finally {registry.close();resources.pool.shutdownNow();Files.delete(directory);}
    }
    static void check(boolean value) {if(!value)throw new AssertionError();}
}