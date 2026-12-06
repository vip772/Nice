package com.nice.mm.runtime;

import android.app.Application;
import com.nice.mm.core.config.ConfigSchema;
import com.nice.mm.core.feature.*;
import com.nice.mm.core.lifecycle.ResourceBudget;
import com.nice.mm.runtime.features.groupmute.NewGroupMuteFeature;
import com.nice.mm.runtime.host.HostEnvironment;
import fixture.DensityHooks;
import fixture.GroupHost;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;

/** Actual installer, reflection, registry and RuntimeServices; Android/native host are explicit doubles. */
public final class NewGroupMuteRuntimeChecks {
    private static final String ID = NewGroupMuteSettings.ID;
    private static int checks;
    private static void check(boolean value, String label) { checks++; if (!value) throw new AssertionError(label); }
    private static FeatureDefinition definition() {
        return FeatureDefinitions.all().stream().filter(d -> d.id().equals(ID)).findFirst().orElseThrow();
    }
    private static Map<String,Object> config(boolean enabled) {
        var values = new TreeMap<>(ConfigSchema.standard().defaults());
        values.put(NewGroupMuteSettings.ENABLED.id(), enabled); return values;
    }
    private static FeatureRegistry registry(RuntimeServices services, FeatureDefinition d, List<Throwable> errors) {
        var registry = new FeatureRegistry(ConfigSchema.standard(), services, "com.tencent.mm", errors::add);
        registry.register(d, c -> NewGroupMuteFeature.install(c, new Application())); return registry;
    }
    private static long used(RuntimeServices s, String name) throws Exception {
        var f = RuntimeServices.class.getDeclaredField(name); f.setAccessible(true);
        return ((ResourceBudget) f.get(s)).used(ID);
    }
    private static void released(RuntimeServices s) throws Exception {
        check(DensityHooks.hooks.isEmpty(), "native hooks released");
        for (var name : List.of("handles", "ownedHandles", "cacheBytes", "cacheEntries"))
            check(used(s, name) == 0, "released " + name);
    }
    private static void sync(pc5.yt4 c, boolean get, boolean init) {
        com.tencent.mm.plugin.messenger.foundation.v.b(c, "", new byte[0], get, init, 0);
    }
    private static void fresh(String room, int time, boolean get) {
        sync(GroupHost.command(room, time, "self", "other"), get, false);
    }
    private static void semantics() throws Exception {
        GroupHost.reset(); var errors = new ArrayList<Throwable>();
        try (var s = new RuntimeServices(DensityHooks.api(), errors::add)) {
            var r = registry(s, definition(), errors); r.apply(config(true), 3180);
            if (!errors.isEmpty()) errors.forEach(Throwable::printStackTrace);
            check(DensityHooks.hooks.size() == 2 && used(s, "handles") == 3 && used(s, "cacheBytes") == NewGroupMuteSettings.STATE_BYTES, "exact real peak admitted");
            for (String suffix : List.of("@chatroom", "@im.chatroom")) {
                for (int mode = 0; mode <= 2; mode++) {
                    GroupHost.mode = mode; String room = mode + suffix; int before = GroupHost.requests;
                    GroupHost.contact(room, mode == 0 ? 0 : 1); fresh(room, 2001, mode == 2);
                    check(GroupHost.requests == before + 1 && GroupHost.contacts.get(room).T == 0, "one native mute including GetContact/zero local default");
                    check(GroupHost.push == (mode == 1 ? 6 : mode == 2 ? 7 : 0), "native repairer push semantics");
                    check(GroupHost.contacts.get(room).nickname.equals("unchanged"), "other contact fields preserved");
                    GroupHost.contacts.get(room).T = 1; fresh(room, 2001, false);
                    check(GroupHost.requests == before + 1 && GroupHost.contacts.get(room).T == 1, "manual unmute respected");
                }
                String created = "created" + suffix; int before = GroupHost.requests;
                check(b41.u1.t(created, new ArrayList<>(List.of("self", "other")), "self"), "native create success preserved");
                check(GroupHost.requests == before + 1, "ordinary and OpenIM create success handled");
                GroupHost.contacts.get(created).T = 1;
                b41.u1.t(created, new ArrayList<>(List.of("new-other")), null);
                check(GroupHost.requests == before + 1 && GroupHost.contacts.get(created).T == 1, "adding others is not self join");
            }
            int before = GroupHost.requests;
            fresh("older@chatroom", 1999, false);
            fresh("unknown@chatroom", 0, false);
            sync(GroupHost.command("init@chatroom", 2001, "self"), false, true);
            fresh("person", 2001, false);
            GroupHost.members.put("existing@chatroom", List.of("self", "old")); fresh("existing@chatroom", 2001, false);
            b41.u1.t("add-only@chatroom", new ArrayList<>(List.of("self")), null);
            check(GroupHost.requests == before, "history, unknown first sight, init, people, existing and add-other excluded");
            GroupHost.members.put("rejoin@chatroom", List.of("other")); fresh("rejoin@chatroom", 0, false);
            check(GroupHost.requests == before + 1, "explicit absent-to-self rejoin allowed without timestamp");
            var fallback = GroupHost.command("fallback@chatroom", 2001, "self"); fallback.d = new pc5.q16(); fallback.d.text = fallback.Z1; fallback.Z1 = "";
            sync(fallback, false, false); check(GroupHost.requests == before + 2, "native username fallback");
            GroupHost.skipMembership = true; fresh("failed-members@chatroom", 2001, false); GroupHost.skipMembership = false;
            check(GroupHost.requests == before + 2, "no mute until membership really persists");
            GroupHost.createFalse = true; b41.u1.t("false@chatroom", new ArrayList<>(List.of("self")), "self"); GroupHost.createFalse = false;
            check(GroupHost.requests == before + 2, "false native result not treated as success");
            GroupHost.beforeHost = () -> GroupHost.account = "other-account";
            fresh("account@chatroom", 2001, false); GroupHost.account = "self"; GroupHost.beforeHost = () -> {};
            check(GroupHost.requests == before + 2, "account changed during native call isolated");
            int calls = GroupHost.hostCalls; GroupHost.failHost = true;
            try { fresh("throw@chatroom", 2001, false); throw new AssertionError("missing host exception"); }
            catch (RuntimeException failure) { check(failure == GroupHost.FAILURE, "original host exception identity"); }
            GroupHost.failHost = false; check(GroupHost.hostCalls == calls + 1, "throwing host runs exactly once");
            HostEnvironment.mainThread = true; fresh("main@chatroom", 2001, false); HostEnvironment.mainThread = false;
            check(GroupHost.requests == before + 2 && errors.size() == 1, "no main-thread storage work; failure reported"); errors.clear();
            for (int failure = 0; failure < 3; failure++) {
                GroupHost.failSubmit = failure == 0; GroupHost.failSave = failure == 1; GroupHost.saveZero = failure == 2;
                int requests = GroupHost.requests; fresh("write-failure" + failure + "@chatroom", 2001, false);
                check(GroupHost.requests == requests + 1 && errors.size() == failure + 1, "write failure reported, never replayed");
            }
            GroupHost.failSubmit = false; GroupHost.failSave = false; GroupHost.saveZero = false; errors.clear();
            int requestsBeforeLimits = GroupHost.requests;
            var exactMembers = GroupHost.command("exact-members@chatroom", 2001, "self");
            for (int i = 1; i < 5000; i++) { var member = new pc5.a00(); member.d = "member" + i; exactMembers.L1.e.add(member); }
            sync(exactMembers, false, false);
            check(GroupHost.requests == requestsBeforeLimits + 1, "exact 5000-member native input accepted");
            var overMembers = GroupHost.command("over-members@chatroom", 2001, "self");
            overMembers.L1.e.addAll(exactMembers.L1.e);
            sync(overMembers, false, false);
            check(GroupHost.requests == requestsBeforeLimits + 1 && errors.size() == 1, "5001-member capture rejected explicitly without blocking host");
            errors.clear();
            String exactRoom = "r".repeat(119) + "@chatroom";
            fresh(exactRoom, 2001, false); fresh("r" + exactRoom, 2001, false);
            check(GroupHost.requests == requestsBeforeLimits + 2, "exact 128-char room accepted; 129 rejected");
            r.apply(config(false), 3180); released(s);
            check(GroupHost.contacts.get("rejoin@chatroom").T == 0, "disable never reverses native mute"); r.close();
        }
        check(errors.isEmpty(), "no normal errors remain");
    }
    private static void lifecycle() throws Throwable {
        GroupHost.reset(); var errors = new ArrayList<Throwable>();
        try (var s = new RuntimeServices(DensityHooks.api(), errors::add)) {
            var r = registry(s, definition(), errors);
            for (int i = 0; i < 20; i++) {
                r.apply(config(true), 3180); int installs = DensityHooks.install;
                var changed = new TreeMap<>(config(true)); changed.put(QuickSettingsSettings.ENABLED.id(), false);
                r.apply(changed, 3180); check(DensityHooks.install == installs, "unrelated config does not reinstall");
                var entry = DensityHooks.hooks.entrySet().iterator().next();
                r.apply(config(false), 3180); released(s);
                int count = GroupHost.requests;
                Object[] args = {GroupHost.command("late@chatroom", 2001, "self"), "", new byte[0], false, false, 0};
                DensityHooks.invoke(entry.getValue(), entry.getKey(), null, args, a -> { GroupHost.sync((pc5.yt4)a[0]); return null; });
                check(GroupHost.requests == count, "late old-generation callback cannot apply");
            }
            r.close();
        }
        for (int position = 1; position <= 2; position++) {
            DensityHooks.install = 0; DensityHooks.failAt = position; errors.clear();
            try (var s = new RuntimeServices(DensityHooks.api(), errors::add)) {
                var r = registry(s, definition(), errors); r.apply(config(true), 3180);
                check("FAILED".equals(r.states().get(ID)), "every install failure exposed"); released(s);
                DensityHooks.failAt = 0; r.apply(config(true), 3180); check(DensityHooks.hooks.size() == 2, "install failure retry"); r.close(); released(s);
            }
        }
        errors.clear();
        try (var s = new RuntimeServices(DensityHooks.api(), errors::add)) {
            var r = registry(s, definition(), errors); r.apply(config(true), 3180); DensityHooks.failUnhook = true;
            r.apply(config(false), 3180); check("FAILED".equals(r.states().get(ID)) && used(s,"handles") >= 2, "unhook failure debt retained");
            int before = DensityHooks.install; r.apply(config(true), 3180); check(DensityHooks.install == before, "old hook debt blocks reopen");
            DensityHooks.failUnhook = false; r.apply(config(false), 3180); released(s); r.close();
        }
        for (int reduction = 0; reduction < 5; reduction++) {
            var o = definition(); var b = o.budget();
            var smaller = new FeatureBudget(reduction == 0 ? 1 : 2, reduction == 1 ? 2 : 3,
                    reduction == 2 ? 0 : 1, 0, 0, reduction == 3 ? 0 : 1, reduction == 3 ? 0 : reduction == 4 ? NewGroupMuteSettings.STATE_BYTES - 1 : NewGroupMuteSettings.STATE_BYTES, 0, 0, 0);
            var d = new FeatureDefinition(o.category(),o.id(),o.title(),o.keywords(),o.route(),o.enabled(),o.settings(),o.processes(),o.versions(),o.resourceLimit(),smaller);
            errors.clear(); try (var s = new RuntimeServices(DensityHooks.api(), errors::add, List.of(d))) {
                var r = registry(s,d,errors); r.apply(config(true),3180);
                check("FAILED".equals(r.states().get(ID)), "over-limit resource refused " + reduction); released(s); r.close();
            }
        }
    }
    private static void await(CountDownLatch latch) { try { if (!latch.await(10,TimeUnit.SECONDS)) throw new AssertionError("latch timeout"); }
        catch (InterruptedException failure) { Thread.currentThread().interrupt(); throw new AssertionError(failure); } }
    private static void concurrentClose() throws Exception {
        GroupHost.reset(); var errors = Collections.synchronizedList(new ArrayList<Throwable>());
        try (var s = new RuntimeServices(DensityHooks.api(), errors::add)) {
            var r = registry(s,definition(),errors); r.apply(config(true),3180);
            var entered = new CountDownLatch(1); var release = new CountDownLatch(1); var threadFailure = new AtomicReference<Throwable>();
            GroupHost.beforeHost = () -> { entered.countDown(); await(release); };
            Thread worker = new Thread(() -> {try { fresh("blocked@chatroom",2001,false); } catch(Throwable t){threadFailure.set(t);} }); worker.start(); await(entered);
            r.apply(config(false),3180); check(used(s,"cacheBytes") == NewGroupMuteSettings.STATE_BYTES && used(s,"ownedHandles") == 1, "in-flight actual exit retains weight and owner");
            int before = DensityHooks.install; r.apply(config(true),3180); check(DensityHooks.install == before, "pending actual exit blocks new generation");
            release.countDown(); worker.join(10000); check(!worker.isAlive() && threadFailure.get() == null && GroupHost.requests == 0, "closed in-flight callback cannot write");
            r.apply(config(false),3180); released(s); r.close();
        }
    }
    public static void main(String[] args) throws Throwable {
        semantics(); lifecycle(); concurrentClose();
        System.out.println("PASS new group mute production installer/native-reflection/semantics/20 cycles/failures/capacity/actual-exit: " + checks + " assertions; host/Android/API102 doubles, not ART or device acceptance");
    }
}
