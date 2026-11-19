package com.nice.mm.runtime;

import static com.nice.mm.runtime.ChatUtilityRuntimeChecks.*;
import static com.nice.mm.runtime.ForwardChecks.check;
import static com.nice.mm.runtime.PaymentInstallationBudgetChecks.*;
import com.nice.mm.core.feature.*;
import com.nice.mm.runtime.features.antirecall.AntiRecallFeature;
import com.nice.mm.runtime.platform.HostRecoverySignals;
import android.os.Handler;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/** Real installers and hook chains, with the host's event inheritance and readiness fault modeled. */
public final class ChatLogRepairChecks {
    private static void setup(ForwardChecks.Session s) {
        add(s);
        var recall = FeatureDefinitions.all().stream().filter(d -> d.id().equals(AntiRecallSettings.ID)).findFirst().orElseThrow();
        s.registry.register(recall, c -> AntiRecallFeature.install(c, LOADER));
        s.values.put(AntiRecallSettings.NOTICE.id(), false);
        s.values.put(AntiRecallSettings.KEEP_SELF.id(), true);
    }

    private static void events(boolean recallOn, boolean callOn) throws Throwable {
        var method = event();
        var revoke = new com.tencent.mm.autogen.events.RevokeNativeMsgEvent();
        var scene = new com.tencent.mm.modelsimple.d1();
        scene.e = 42L;
        scene.f = "fixture@chatroom";
        var completion = scene.getClass().getMethod("onGYNetEnd", int.class,int.class,int.class,String.class,
                com.tencent.mm.network.y0.class, byte[].class);
        var voice = new com.tencent.mm.autogen.events.VoipCheckIsDeviceUsingEvent();
        var calls = new AtomicInteger();
        // Ordinary revoke events outside the self-recall scope still reach the host.
        check(fire(method, revoke, new Object[0], a -> { calls.incrementAndGet(); return true; }).equals(true), "ordinary event result");
        check(calls.get() == 1, "ordinary event once");
        var nativeFault = new IllegalStateException("native event fixture");
        try {
            fire(guard(), null, new Object[3], a -> fire(method, voice, new Object[0], b -> { throw nativeFault; }));
            throw new AssertionError("native event failure lost");
        } catch (Throwable actual) { check(actual == nativeFault, "native exception identity"); }
        check(voice.g.a && voice.g.b && voice.g.c, "no VoIP edit on native failure");
        fire(method, voice, new Object[0], a -> true);
        check(voice.g.a && voice.g.b && voice.g.c, "voice scope restored after failure");
        fire(guard(), null, new Object[3], a -> {
            fire(completion, scene, new Object[]{0,0,0,"",null,null}, b -> {
                Object blocked = fire(method, revoke, new Object[0], args -> { calls.incrementAndGet(); return true; });
                check(blocked.equals(!recallOn), "only scoped self revoke suppressed");
                Object result = fire(method, voice, new Object[0], args -> { calls.incrementAndGet(); return false; });
                check(result.equals(false), "actual event return retained");
                return null;
            });
            return true;
        });
        check(calls.get() == (recallOn ? 2 : 3), "correct underlying dispatch count");
        check(voice.g.a == !callOn && voice.g.b == !callOn && voice.g.c == !callOn && voice.g.d.equals("original"), "only VoIP result flags cleared");
    }

    private static void coexist() throws Throwable {
        for (boolean recallFirst : new boolean[]{true,false}) for (boolean recallCloses : new boolean[]{true,false}) {
            try (var s = new ForwardChecks.Session(true)) {
                setup(s);
                var recall = AntiRecallSettings.ENABLED.id();
                var media = RemoveRestrictionsSettings.CALL_MEDIA.id();
                for (int cycle = 0; cycle < 20; cycle++) {
                    s.values.put(recallFirst ? recall : media, true); s.apply();
                    var physical = nativeHooks.get(event());
                    check(physical != null, "single owner installed event");
                    s.values.put(recallFirst ? media : recall, true); s.apply();
                    healthy(s, AntiRecallSettings.ID); healthy(s, RemoveRestrictionsSettings.ID);
                    check(nativeHooks.get(event()) == physical, "both owners share one physical hook");
                    events(true, true);
                    s.values.put(recallCloses ? recall : media, false); s.apply();
                    check(nativeHooks.get(event()) == physical, "surviving owner keeps the same hook");
                    events(!recallCloses, recallCloses);
                    s.values.put(recallCloses ? media : recall, false); s.apply();
                    check(nativeHooks.isEmpty(), "no hooks after both owners close");
                    released(s.services);
                }
            }
        }
        System.out.println("PASS both real event consumers, 80 cycles, return/exception/scope and independent removal");
    }

    private static void forward() throws Throwable {
        try (var s = new ForwardChecks.Session(true)) {
            setup(s);
            s.values.put(MessageForwardSettings.CHAT_ENABLED.id(), true);
            s.values.put(RemoveRestrictionsSettings.TYPING.id(), true);
            dm3.k0.failure = new b41.c();
            var refreshRequests = new AtomicInteger();
            try (var signals = HostRecoverySignals.open(s.app, s.registry::needsRecovery,
                    s.registry::waitingForHost, refreshRequests::incrementAndGet)) {
                s.apply();
                healthy(s, RemoveRestrictionsSettings.ID);
                var survivor = nativeHooks.get(typing());
                check(s.registry.states().get(MessageForwardSettings.ID).equals("WAITING"), "exact native readiness failure is WAITING, not FAILED");
                check(s.registry.waitingForHost() && nativeHooks.size() == 1 && s.app.callbacks() == 1, "waiting attempt rolled back all forward resources");
                signals.dependenciesChanged();
                check(Handler.pending() == 1, "existing recovery window scheduled once");
                dm3.k0.failure = null;
                Handler.expire();
                check(refreshRequests.get() == 1, "main callback requested a control refresh");
                s.apply(); s.await(); signals.dependenciesChanged();
                s.healthy();
                check(Handler.pending() == 0 && !s.registry.waitingForHost(), "successful retry stops timer");
                check(nativeHooks.get(typing()) == survivor && nativeHooks.size() == 5, "unrelated owner unchanged; forward installed all targets");
            }
            s.values.put(MessageForwardSettings.CHAT_ENABLED.id(), false); s.apply(); Handler.drain();
            var expected = new IllegalStateException("real storage fault");
            dm3.k0.failure = expected;
            s.values.put(MessageForwardSettings.CHAT_ENABLED.id(), true); s.apply();
            check(s.registry.states().get(MessageForwardSettings.ID).equals("FAILED") && !s.registry.waitingForHost(), "other storage failure remains FAILED");
            check(s.errors.contains(expected), "unrelated failure is preserved");
        } finally { dm3.k0.failure = null; }
        System.out.println("PASS forward cold-start rollback and existing retry; unrelated errors remain visible");
    }

    public static void main(String[] args) throws Throwable {
        if (List.of(args).contains("forward")) forward(); else if (List.of(args).contains("event")) coexist();
        else { coexist(); forward(); }
    }
}
