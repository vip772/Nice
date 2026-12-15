package com.nice.mm.runtime;

import static com.nice.mm.runtime.ForwardChecks.*;
import static com.nice.mm.runtime.PaymentInstallationBudgetChecks.*;
import android.app.Activity;
import android.os.Handler;
import android.view.View;
import com.nice.mm.core.feature.*;
import com.nice.mm.core.host.HostCapability;
import com.nice.mm.core.host.HostProfile;
import com.nice.mm.core.lifecycle.ResourceBudget;
import com.nice.mm.runtime.features.voice.VoicePreviewFeature;
import com.nice.mm.runtime.features.voice.VoiceTransferFeature;
import com.nice.mm.runtime.host.versions.HostCapabilityManifest;
import com.tencent.mm.ui.chatting.component.b5;
import com.tencent.mm.ui.chatting.component.l5;
import com.tencent.mm.ui.chatting.component.m5;
import com.tencent.mm.ui.chatting.component.n5;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/** Actual production owners on one manifest and one isolated host ABI per process. */
public final class ForwardProfileChecks {
    static final FeatureEnvironment ENV = HostCapabilityManifest.environment(HostProfile.V8078_3180);
    private static final List<String> VOICE = List.of(VoicePreviewSettings.ID,
            MultiVoiceForwardSettings.ID, MultiVoiceMergeSettings.ID);

    private static void configure(Session s, boolean forward, boolean voice) throws Exception {
        for (var key : MessageForwardSettings.ACTIVATION_SWITCHES) s.values.put(key.id(), forward);
        for (var id : VOICE) s.values.put(id + ".enabled", voice);
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(8);
        while (true) {
            s.apply(); s.pump();
            var states = s.registry.states();
            check(s.errors.isEmpty(), "Installer errors " + s.errors + states);
            if (states.get(ID).equals(forward ? "ENABLED" : "DISABLED") &&
                    VOICE.stream().allMatch(id -> states.get(id).equals(voice ? "ENABLED" : "DISABLED"))) break;
            check(System.nanoTime() < deadline, "Pending cleanup " + states);
            Thread.yield();
        }
        int targets = forward ? (voice ? 30 : 29) : (voice ? 5 : 0);
        check(nativeHooks.size() == targets, "Physical targets " + nativeHooks.keySet());
        var shared = field(s.services, RuntimeServices.class, "modifying");
        var used = shared.getClass().getDeclaredMethod("used", String.class);
        used.setAccessible(true);
        int expected = forward ? (voice ? 11 : 10) : targets;
        check((int) used.invoke(shared, "forward_menu_sharing") == expected, "Exact shared partition use");
    }

    private static void menus(boolean forward, boolean voice) throws Throwable {
        var page = new Activity();
        var row = new View(page);
        var wrapper = new com.tencent.mm.ui.chatting.viewitems.ps();
        var first = wrapper.nativeMessage;
        first.field_type = 34; first.field_msgId = 201; first.field_talker = "friend";
        first.field_content = "one.amr:1200:1";
        var second = nativeText(202, 2, "two.amr:1300:1"); second.field_type = 34;
        row.setTag(wrapper);
        var single = new kj5.i4(page);
        var multi = new kj5.i4(page);
        int[] calls = {0,0};
        onUi(() -> {
            ForwardSharedChecks.dispatch(ForwardSharedChecks.create(), new com.tencent.mm.ui.chatting.viewitems.o0(),
                    new Object[]{single,row,null}, a -> {calls[0]++;return null;});
            var parent = new l5(new b5());
            var messages = List.of(first,second);
            var key = new ck5.j();
            var selected = new n5(parent,messages,key,row);
            if (voice) invoke(n5.class.getConstructor(l5.class,List.class,ck5.j.class,View.class),
                    selected,new Object[]{parent,messages,key,row});
            ForwardSharedChecks.dispatch(m5.class.getMethod("onCreateMMMenu",kj5.i4.class),new m5(parent),
                    new Object[]{multi},a -> {calls[1]++;return null;});
            java.lang.ref.Reference.reachabilityFence(selected);
        });
        check(calls[0]==1 && calls[1]==1, "Native once per menu");
        check((single.findItem(0x48434657)!=null)==forward && (single.findItem(0x4E435650)!=null)==voice,
                "Independent single message entries");
        check((multi.findItem(0x48434d50)!=null)==forward && (multi.findItem(0x4E43564D)!=null)==voice &&
                (multi.findItem(0x4E43564E)!=null)==voice, "Independent multi entries");
    }

    private static void admission() throws Exception {
        try (var s = new Session(true)) {
            s.values.put(MessageForwardSettings.CHAT_ENABLED.id(),true);
            for (var missing : List.of(HostCapability.MESSAGE_FORWARD, HostCapability.DIRECTORY)) {
                var caps = EnumSet.copyOf(ENV.capabilities());
                check(caps.remove(missing), "Missing published capability " + missing);
                s.registry.apply(s.values, new FeatureEnvironment(ENV.profile(),caps));
                check("UNSUPPORTED".equals(s.registry.states().get(ID)) && nativeHooks.isEmpty()
                        && s.app.callbacks()==0 && s.context==null, "Rejected before installation " + missing);
            }
            s.registry.apply(s.values, HostCapabilityManifest.environment(HostProfile.UNKNOWN));
            check("UNSUPPORTED".equals(s.registry.states().get(ID)) && s.context==null,"Unknown build");
            s.apply(); s.healthy();
        }
    }

    public static void main(String[] args) throws Throwable {
        admission();
        for (boolean first : new boolean[]{false,true}) for (boolean closeFirst : new boolean[]{false,true}) {
            try (var s = new Session(true)) {
                for (var d : FeatureDefinitions.all()) if (VOICE.contains(d.id())) {
                    if (d.id().equals(VoicePreviewSettings.ID)) s.registry.register(d, c -> VoicePreviewFeature.install(c,s.app));
                    else s.registry.register(d, c -> VoiceTransferFeature.install(c,s.app));
                }
                for (int round=0;round<20;round++) {
                    configure(s,first,!first); menus(first,!first);
                    var initial = Map.copyOf(nativeHooks);
                    configure(s,true,true); menus(true,true);
                    initial.forEach((target,hook) -> check(nativeHooks.get(target)==hook,"Stable subscription " + target));
                    configure(s,!closeFirst,closeFirst); menus(!closeFirst,closeFirst);
                    configure(s,false,false);
                    check(s.app.callbacks()==0 && Handler.pending()==0,"Listeners and callbacks released");
                    for (var field : List.of("handles","ownedHandles","cacheBytes","capabilityLeases")) {
                        var budget = (ResourceBudget)field(s.services,RuntimeServices.class,field);
                        check(budget.used(ID)==0 && VOICE.stream().allMatch(id -> budget.used(id)==0),"Released " + field);
                    }
                }
            }
        }
        System.out.println("PASS " + ENV.profile() + " missing contracts/unknown refusal and recovery, all four forward sources with preview and both multi voice owners, 30 targets, shared 11/11, 80 cycles, both menu survivors and zero ownership");
    }
}
