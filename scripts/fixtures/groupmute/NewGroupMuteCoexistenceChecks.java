package com.nice.mm.runtime;

import android.app.Application;
import com.nice.mm.core.config.ConfigSchema;
import com.nice.mm.core.feature.*;
import com.nice.mm.core.lifecycle.ResourceBudget;
import com.nice.mm.runtime.features.groupmute.NewGroupMuteFeature;
import com.nice.mm.runtime.host.profile.*;
import fixture.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;

/** Real registry, new installer and existing InitialGroupJoinObserver; explicit host/Handler/API102 doubles. */
public final class NewGroupMuteCoexistenceChecks {
    private static final String ID = NewGroupMuteSettings.ID, PROFILE = ProfileExtensionSettings.ID;
    private static int checks;
    private static void check(boolean ok, String label) { checks++; if (!ok) throw new AssertionError(label); }
    private static FeatureDefinition definition(String id) {
        return FeatureDefinitions.all().stream().filter(d -> d.id().equals(id)).findFirst().orElseThrow();
    }
    private static Map<String,Object> config(boolean mute, boolean profile) {
        var values = new TreeMap<>(ConfigSchema.standard().defaults());
        values.put(NewGroupMuteSettings.ENABLED.id(), mute);
        values.put(ProfileExtensionSettings.JOIN_TIME.id(), profile); return values;
    }
    private static long used(RuntimeServices s, String field) throws Exception {
        var f = RuntimeServices.class.getDeclaredField(field); f.setAccessible(true);
        return ((ResourceBudget)f.get(s)).used(ID);
    }
    private static void apply(FeatureRegistry registry, Map<String,Object> values, long version) {
        registry.apply(values,version); android.os.Handler.drain();
        registry.apply(values,version); android.os.Handler.drain();
    }
    private static void sync(String room) {
        com.tencent.mm.plugin.messenger.foundation.v.b(GroupHost.command(room,2001,"self","other"),"",new byte[0],false,false,0);
    }
    private static void created(String room) {
        var scene = new qn.o(room); check(scene.doScene(null,null) == 1, "native dispatch result");
        scene.onGYNetEnd(0,0,0,"",null,new byte[0]);
    }
    private static void profileCoexistence() throws Exception {
        for (boolean reverse : List.of(false,true)) for (boolean muteClosesFirst : List.of(false,true)) {
            GroupHost.reset(); var errors = new ArrayList<Throwable>(); var accepted = new ArrayList<String>();
            try (var services = new RuntimeServices(DensityHooks.api(),errors::add)) {
                var registry = new FeatureRegistry(ConfigSchema.standard(),services,"com.tencent.mm",errors::add);
                registry.register(definition(ID), c -> NewGroupMuteFeature.install(c,new Application()));
                registry.register(definition(PROFILE), c -> {
                    var resources = new ProfileResources(c);
                    var recovery = new JoinTimeRecovery(c,resources); c.own(recovery); recovery.open();
                    var observer = new InitialGroupJoinObserver(resources); observer.setContext(c); observer.setRecovery(recovery);
                    c.own(observer::close);
                    observer.start(NewGroupMuteCoexistenceChecks.class.getClassLoader(), (account,room,members) -> {
                        check(account.equals("self") && members.equals(Set.of("other")), "unchanged native selection/account");
                        accepted.add(room); return kotlin.Unit.INSTANCE;
                    });
                });
                for (int cycle = 0; cycle < 20; cycle++) {
                    apply(registry,config(false,false),3180);
                    apply(registry,config(!reverse,reverse),3180);
                    apply(registry,config(true,true),3180);
                    check(DensityHooks.hooks.size() == 4 && errors.isEmpty(), "two native owners coexist with four exact targets: " + registry.states() + " hooks=" + DensityHooks.hooks.size() + " errors=" + errors);
                    String room = reverse + "-" + muteClosesFirst + "-" + cycle + "@chatroom";
                    int before = GroupHost.requests, observed = accepted.size(); created(room);
                    check(GroupHost.requests == before + 1 && accepted.size() == observed + 1, "nested native member write mutes once; outer observer still records join");
                    apply(registry,config(!muteClosesFirst,muteClosesFirst),3180);
                    before = GroupHost.requests; observed = accepted.size(); created("after-" + room);
                    check(GroupHost.requests == before + (muteClosesFirst ? 0 : 1), "remaining native mute independent");
                    check(accepted.size() == observed + (muteClosesFirst ? 1 : 0), "remaining profile observer independent");
                    check(DensityHooks.hooks.size() == 2, "only closed owner's native hooks released");
                    apply(registry,config(false,false),3180);
                    check(DensityHooks.hooks.isEmpty() && errors.isEmpty(), "both owners close without debt");
                }
                registry.close();
            }
        }
    }
    private static void await(CountDownLatch latch) {
        try { if (!latch.await(10,TimeUnit.SECONDS)) throw new AssertionError("latch timeout"); }
        catch (InterruptedException failure) { Thread.currentThread().interrupt(); throw new AssertionError(failure); }
    }
    private static void concurrentCapacity() throws Exception {
        GroupHost.reset(); var errors = new CopyOnWriteArrayList<Throwable>();
        try (var services = new RuntimeServices(DensityHooks.api(),errors::add)) {
            var registry = new FeatureRegistry(ConfigSchema.standard(),services,"com.tencent.mm",errors::add);
            registry.register(definition(ID), c -> NewGroupMuteFeature.install(c,new Application())); apply(registry,config(true,false),3180);
            var entered = new CountDownLatch(8); var release = new CountDownLatch(1); var failure = new AtomicReference<Throwable>();
            GroupHost.beforeHost = () -> { if (Thread.currentThread().getName().startsWith("join-")) { entered.countDown(); await(release); } };
            var workers = new ArrayList<Thread>();
            try {
                for (int i=0;i<8;i++) { final int index=i; var worker=new Thread(() -> { try { sync(index+"@chatroom"); } catch(Throwable t) { failure.set(t); } },"join-"+i); workers.add(worker); worker.start(); }
                await(entered); sync("ninth@chatroom");
                check(errors.size()==1 && GroupHost.requests==0, "ninth callback rejected explicitly; native host still proceeds");
                check(used(services,"cacheBytes")==NewGroupMuteSettings.STATE_BYTES, "eight concurrent captures remain inside declared weight");
                apply(registry,config(false,false),3180);
                check(used(services,"cacheBytes")==NewGroupMuteSettings.STATE_BYTES, "closed captures retain weight until actual exit");
            } finally { release.countDown(); for(var worker:workers)worker.join(10000); }
            check(workers.stream().noneMatch(Thread::isAlive) && failure.get()==null && GroupHost.requests==0, "eight closed-generation callbacks exit without writes");
            apply(registry,config(false,false),3180); check(used(services,"cacheBytes")==0,"actual exit releases working-set weight"); registry.close();
        }
    }
    private static void closeDuringSubmission() throws Exception {
        GroupHost.reset(); var errors = new ArrayList<Throwable>();
        try (var services = new RuntimeServices(DensityHooks.api(),errors::add)) {
            var registry = new FeatureRegistry(ConfigSchema.standard(),services,"com.tencent.mm",errors::add);
            registry.register(definition(ID),c -> NewGroupMuteFeature.install(c,new Application())); apply(registry,config(true,false),3180);
            GroupHost.beforeSubmit = () -> {
                apply(registry,config(false,false),3180);
                try { check(used(services,"cacheBytes")==NewGroupMuteSettings.STATE_BYTES,"native pair remains charged during close"); }
                catch(Exception failure) { throw new AssertionError(failure); }
            };
            sync("submitted@chatroom");
            check(GroupHost.requests==1 && GroupHost.contacts.get("submitted@chatroom").T==0,"already admitted native submit/save pair finishes once, not retried or rolled back");
            apply(registry,config(false,false),3180); check(used(services,"cacheBytes")==0 && errors.isEmpty(),"pair exit releases debt"); registry.close();
        }
    }
    public static void main(String[] args) throws Exception {
        profileCoexistence(); concurrentCapacity(); closeDuringSubmission();
        System.out.println("PASS native join observer/new mute: 80 dual-owner cycles, both enable/close orders, eight-callback exact/+1 capacity and close inside native submission; "+checks+" assertions; explicit host/Handler/API102 doubles, not ART/device acceptance");
    }
}
