package com.nice.mm.runtime.plugin;

import android.app.Application;
import android.os.Looper;
import com.nice.mm.core.feature.*;
import com.nice.mm.core.host.*;
import com.nice.mm.core.lifecycle.*;
import com.nice.mm.runtime.features.plugin.ScriptPluginFeature;
import com.nice.mm.runtime.host.versions.HostCapabilityManifest;
import java.lang.reflect.Executable;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;

/** Empty selection for the production installer. Existing adapter tests use only in-tree synthetic cases. */
public final class PluginProfileChecks implements FeatureResources {
    static final String ID = ScriptPluginSettings.ID;
    static final String TARGET = System.getProperty("nice.plugin.profile");
    static final HostProfile PROFILE = TARGET.equals("profile-3180") ? HostProfile.V8078_3180 : HostProfile.V8080_3220;
    static FeatureEnvironment environment() {
        var caps = new HashSet<>(HostCapabilityManifest.environment(PROFILE).capabilities());
        if (TARGET.endsWith("-candidate")) check(caps.add(HostCapability.SCRIPT_PLUGINS));
        check(caps.contains(HostCapability.SCRIPT_PLUGINS));
        check(PROFILE != HostProfile.V8080_3220 || !caps.contains(HostCapability.LEGACY_CONTRACTS));
        return new FeatureEnvironment(PROFILE, caps);
    }
    static void check(boolean ok) { if (!ok) throw new AssertionError(TARGET); }
    final Application app = new Application();
    final List<Throwable> errors = new CopyOnWriteArrayList<>();
    final Map<Executable, FeatureInterceptor> hooks = new HashMap<>();
    final ThreadPoolExecutor executor = new ThreadPoolExecutor(1,1,0,TimeUnit.MILLISECONDS,new ArrayBlockingQueue<>(8));
    final ExecutorService worker = Executors.newSingleThreadExecutor();
    int failAt;
    Consumer<FeatureInvocation> resume;
    FeatureContext context;
    @Override public AutoCloseable modify(Executable target, String id, FeatureInterceptor callback) {
        check(id.equals(ID) && Set.of("b","c").contains(target.getName()));
        if (hooks.size()+1 == failAt) throw new IllegalStateException("fixture install");
        check(hooks.putIfAbsent(target,callback) == null);
        return () -> check(hooks.remove(target,callback));
    }
    @Override public AutoCloseable after(Executable target, String id, Consumer<FeatureInvocation> callback) {
        check(id.equals(ID) && target.getName().equals("onResume") && resume == null);
        if (failAt == 3) throw new IllegalStateException("fixture install");
        resume = callback;
        return () -> { check(resume==callback); resume=null; };
    }
    @Override public AutoCloseable observe(Executable target, String id, Consumer<Executable> callback) { throw new AssertionError(); }
    @Override public AutoCloseable own(String id,AutoCloseable handle) { return handle; }
    @Override public TaskOwner tasks(String id, Consumer<Throwable> errors) {return new TaskOwner(executor,2,errors);}
    @Override public <K,V> BudgetCache<K,V> cache(String id) {throw new AssertionError("empty selection");}
    void apply(FeatureRegistry registry, Map<String,Object> config, FeatureEnvironment env) throws Exception {
        worker.submit(() -> registry.apply(config,env)).get(5,TimeUnit.SECONDS);
    }
    void run() throws Throwable {
        var definition = FeatureDefinitions.all().stream().filter(d->ID.equals(d.id())).findFirst().orElseThrow();
        var schema = FeatureDefinitions.schema(List.of(definition));
        var config = new HashMap<String,Object>(schema.defaults());
        var env = environment();
        config.put(definition.enabled().id(), true);
        check(config.get(ScriptPluginSettings.SELECTED.id()).equals(""));
        try (var registry = new FeatureRegistry(schema,this,"com.tencent.mm",errors::add)) {
            registry.register(definition, c -> { context = c; ScriptPluginFeature.install(c,app); });
            var subset = new HashSet<>(env.capabilities());
            subset.remove(HostCapability.SCRIPT_PLUGINS);
            registry.apply(config,new FeatureEnvironment(PROFILE,subset));
            check(registry.featureStatuses().get(ID).missingRequired().equals(Set.of(HostCapability.SCRIPT_PLUGINS)));
            registry.apply(config, HostCapabilityManifest.environment(HostProfile.UNKNOWN));
            check(context == null && registry.states().get(ID).equals("UNSUPPORTED"));
            for (failAt=1;failAt<=3;failAt++) {
                apply(registry,config,env);
                if (errors.size()!=1 || !"fixture install".equals(errors.get(0).getMessage())) throw new AssertionError(errors.toString());
                check(registry.states().get(ID).equals("FAILED"));
                check(hooks.isEmpty() && resume == null && HostPluginRuntime.current()==null);
                errors.clear();
            }
            failAt=0;
            for (int i=0;i<20;i++) {
                config.put(definition.enabled().id(),true);
                apply(registry,config,env);
                if (!errors.isEmpty()) throw new AssertionError(errors.get(0));
                check(hooks.size()==2 && resume!=null && context.hostProfile()==PROFILE);
                check(!HostPluginRuntime.current().hasRunning());
                for (var hook : hooks.values()) {
                    var call = new PluginCapabilitiesChecks.Invocation((Object)null);
                    hook.invoke(call); check(call.calls==1);
                }
                config.put(definition.enabled().id(),false);
                apply(registry,config,env);
                executor.submit(()->{}).get(5,TimeUnit.SECONDS);
                apply(registry,config,env);
                check(hooks.isEmpty() && resume==null && HostPluginRuntime.current()==null && errors.isEmpty());
            }
            config.put(definition.enabled().id(), true);
            apply(registry,config,env);
            Path root = Path.of(System.getProperty("nice.plugin.test.files"));
            PlChatTargetChecks.verify(context,root,errors);
            PlFavoriteChecks.verify(context,root,errors);
            PlGroupMembersChecks.verify(context,root,errors);
        } finally {worker.shutdownNow();executor.shutdownNow();}
        check(hooks.isEmpty() && resume==null && HostPluginRuntime.current()==null && errors.isEmpty());
        System.out.println("PASS " + TARGET + " actual installer, unsupported hosts, empty selection, 3 faults, 20 reopens, native once");
    }
    public static void main(String[] args) throws Throwable {
        Looper.getMainLooper();
        new PluginProfileChecks().run();
    }
}
