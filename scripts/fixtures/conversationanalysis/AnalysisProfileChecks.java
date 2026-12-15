package com.nice.mm.runtime;

import android.app.Activity;
import android.app.Application;
import android.os.Bundle;
import android.os.Handler;
import android.view.*;
import com.nice.mm.core.feature.*;
import com.nice.mm.core.host.*;
import com.nice.mm.core.lifecycle.*;
import com.nice.mm.runtime.features.conversationanalysis.ConversationAnalysisFeature;
import com.nice.mm.runtime.host.HostDirectory;
import com.nice.mm.runtime.host.HostDomains;
import com.nice.mm.runtime.host.conversationanalysis.*;
import com.nice.mm.runtime.host.versions.HostCapabilityManifest;
import com.tencent.mm.ui.chatting.viewitems.*;
import java.lang.reflect.Executable;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.Consumer;

/** Actual registry, menu installer and shared modification chain. Platform and directory bodies are synthetic. */
public final class AnalysisProfileChecks implements FeatureResources {
    static final String ID = ConversationAnalysisSettings.ID, ROOM = "test@chatroom";
    static final int ITEM = 0x4843414f;
    static int checks;
    static void check(boolean ok) { if (!ok) throw new AssertionError("check " + (checks + 1)); checks++; }
    final Application app = new Application();
    final Map<Executable, FeatureInterceptor> installed = new HashMap<>();
    final List<Throwable> errors = new ArrayList<>();
    final HostDirectory directory = new HostDirectory();
    RuntimeException nativeError;
    final ResourceBudget budget = new ResourceBudget(Map.of(ID, 2L, "message_menu_grid", 1L, "edit_message", 2L));
    int failAt, leases, recoveries;
    final SharedChatBindings sharing = new SharedChatBindings((target, callback) -> {
        if (installed.size()+1 == failAt) throw new IllegalStateException("install failure");
        check(installed.putIfAbsent(target, callback) == null);
        return () -> check(installed.remove(target, callback));
    }, budget, errors::add, SharedForwardTargets::accepts, 2, SharedForwardTargets::order);

    @Override public TaskOwner tasks(String id, Consumer<Throwable> errors) { throw new AssertionError(); }
    @Override public <K,V> BudgetCache<K,V> cache(String id) { throw new AssertionError(); }
    @Override public AutoCloseable own(String id, AutoCloseable handle) { return handle; }
    @Override public void requestReinstallation(String id) { check(id.equals(ID)); recoveries++; }
    @Override public AutoCloseable observe(Executable m, String id, Consumer<Executable> callback) { throw new AssertionError(); }
    @Override public AutoCloseable modify(Executable m, String id, FeatureInterceptor callback) throws Exception {
        return sharing.subscribe(m, id, callback);
    }
    @Override public <T extends AutoCloseable> CapabilityLease<T> capability(CapabilityKey<T> key, String id) {
        check(key == HostDomains.DIRECTORY && ++leases == 1);
        return new CapabilityLease<>() {
            public T get() { return key.type().cast(directory); }
            public void close() { check(--leases == 0); }
        };
    }
    int invoke(Executable method, Object receiver, Object... args) throws Throwable {
        int[] calls = {0};
        installed.get(method).invoke(new FeatureInvocation() {
            public Object receiver() { return receiver; }
            public Object argument(int i) { return args[i]; }
            public void argument(int i,Object value) { args[i]=value; }
            public int argumentCount() { return args.length; }
            public Object result() { return null; }
            public Object proceed() {
                check(++calls[0] == 1);
                if (nativeError != null) throw nativeError;
                return null;
            }
            public Object proceedWith(Object target,Object[] values) { check(target == receiver); return proceed(); }
        });
        return calls[0];
    }
    void clean() {
        Handler.drain();
        check(installed.isEmpty() && budget.used() == 0 && leases == 0 && Handler.pending() == 0);
    }
    void run(FeatureEnvironment env) throws Throwable {
        var definition = FeatureDefinitions.all().stream().filter(d -> d.id().equals(ID)).findFirst().orElseThrow();
        var schema = FeatureDefinitions.schema(List.of(definition));
        var values = new HashMap<String,Object>(schema.defaults());
        values.put(definition.enabled().id(), true);
        Bundle config = new Bundle(); config.putBoolean(definition.enabled().id(), true);
        ConversationAnalysisRuntimeConfig.configure(config);
        var create = o0.class.getDeclaredMethod("a", kj5.i4.class, View.class, ContextMenu.ContextMenuInfo.class);
        var click = r0.class.getDeclaredMethod("onMMMenuItemSelected", MenuItem.class, int.class);
        try (var registry = new FeatureRegistry(schema, this, "com.tencent.mm", errors::add)) {
            FeatureContext[] owner = new FeatureContext[1];
            registry.register(definition, context -> {
                owner[0] = context;
                ConversationAnalysisFeature.install(context, app);
            });
            for (var cap : List.of(HostCapability.DIRECTORY, HostCapability.CONVERSATION_ANALYSIS)) {
                var subset = new HashSet<>(env.capabilities()); subset.remove(cap);
                registry.apply(values, new FeatureEnvironment(env.profile(), subset));
                check(registry.featureStatuses().get(ID).missingRequired().equals(Set.of(cap)) && owner[0] == null);
                clean();
            }
            registry.apply(values, HostCapabilityManifest.environment(HostProfile.UNKNOWN));
            check(registry.states().get(ID).equals("UNSUPPORTED")); clean();
            for (failAt = 1; failAt <= 2; failAt++) {
                registry.apply(values, env);
                check(registry.states().get(ID).equals("FAILED") && !errors.isEmpty());
                errors.clear(); clean();
            }
            failAt = 0;
            for (boolean first : List.of(false, true)) for (boolean closeFirst : List.of(false, true)) {
                for (int cycle=0;cycle<20;cycle++) {
                    values.put(definition.enabled().id(), true);
                    if (first) registry.apply(values, env);
                    var grid = sharing.subscribe(create, "message_menu_grid", FeatureInvocation::proceed);
                    var edit = sharing.subscribe(click, "edit_message", FeatureInvocation::proceed);
                    if (!first) registry.apply(values, env);
                    if (!errors.isEmpty()) throw new AssertionError(errors.get(0));
                    check(registry.states().get(ID).equals("ENABLED") && installed.size()==2 && budget.used()==4);
                    var row = new View(new Activity()); var wrapper = new ps(); row.setTag(wrapper);
                    var menu = new kj5.i4(new Activity());
                    wrapper.message.set("private"); check(invoke(create,new o0(),menu,row,null)==1 && menu.size()==0);
                    wrapper.message.set(ROOM);
                    nativeError = new IllegalStateException("native");
                    try { invoke(create,new o0(),menu,row,null); throw new AssertionError("native exception lost"); }
                    catch (IllegalStateException e) { check(e == nativeError && menu.size()==0); }
                    finally { nativeError = null; }
                    check(invoke(create,new o0(),menu,row,null)==1 && menu.size()==1);
                    check(invoke(create,new o0(),menu,row,null)==1 && menu.size()==1);
                    var old = menu.findItem(ITEM); check(old != null);
                    var other = new kj5.i4(new Activity()).add(0,ITEM,0,"native");
                    check(invoke(click,new r0(),other,0)==1);
                    check(invoke(click,new r0(),old,0)==0 && Handler.pending()==1);
                    check(invoke(click,new r0(),old,0)==1);
                    values.put(definition.enabled().id(), false);
                    if (closeFirst) registry.apply(values, env);
                    else { grid.close(); edit.close(); }
                    check(installed.size()==2 && budget.used()==2);
                    menu.clear(); check(invoke(create,new o0(),menu,row,null)==1 && menu.size()==(closeFirst?0:1));
                    if (closeFirst) { grid.close(); edit.close(); } else registry.apply(values, env);
                    clean(); check(errors.isEmpty());
                }
            }
            values.put(definition.enabled().id(), true);
            for (int change=0; change<2; change++) {
                registry.apply(values, env);
                var api = new AnalysisHostApi(owner[0], app, directory);
                com.tencent.mm.storage.f9.table="message_2";
                check(api.summary(ROOM,0,100).getPeriodTotal()==3);
                check(api.ranking(ROOM,0,100).get(0).getCount()==2);
                check(api.messages(ROOM,0,100,1).size()==1);
                var file = Files.writeString(Path.of(System.getProperty("nice.install.files"),"synthetic"),"sample");
                check(!api.sendScreenshot(file.toFile(), Collections.nCopies(10,"to-fixture")));
                check(api.sendScreenshot(file.toFile(), List.of("to-fixture")) && qs5.v5.calls==change+1);
                directory.afterRead = change==0 ? () -> directory.database=new Object() : () -> directory.user="other";
                try { api.messages(ROOM,0,100,1); throw new AssertionError("stale result escaped"); }
                catch (RejectedExecutionException expected) { check(recoveries==change+1); }
                directory.afterRead=null;
                clean();
            }
        }
        check(errors.isEmpty()); clean();
    }
    public static void main(String[] args) throws Throwable {
        boolean modern = Boolean.parseBoolean(args[0]), candidate = Boolean.parseBoolean(args[1]);
        var profile = modern ? HostProfile.V8080_3220 : HostProfile.V8078_3180;
        var caps = new HashSet<>(HostCapabilityManifest.environment(profile).capabilities());
        if (candidate) check(modern && caps.add(HostCapability.CONVERSATION_ANALYSIS));
        check(!modern || !caps.contains(HostCapability.LEGACY_CONTRACTS));
        new AnalysisProfileChecks().run(new FeatureEnvironment(profile, caps));
        System.out.println("PASS group analysis " + profile + " candidate=" + candidate + " checks=" + checks
                + " 80 shared menu lifecycles, identity, rollback, account and partition, synthetic image dispatch");
    }
}
