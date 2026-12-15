package com.nice.mm.runtime;

import android.os.Looper;
import android.os.ManualMainQueue;
import com.nice.mm.core.feature.*;
import com.nice.mm.core.host.*;
import com.nice.mm.runtime.features.nicknamewidth.GroupNicknameWidthFeature;
import com.nice.mm.runtime.features.restrictions.RemoveRestrictionsFeature;
import com.nice.mm.runtime.host.versions.HostCapabilityManifest;
import java.lang.reflect.*;
import java.util.*;

/** Real production registry/services/installers; Android scheduling and native bodies are doubles. */
public final class IndependentContractChecks {
    private static final ClassLoader LOADER = IndependentContractChecks.class.getClassLoader();
    private static HostProfile profile;
    private static boolean current;
    private static int assertions;
    private static void check(boolean ok, String message) { assertions++; if (!ok) throw new AssertionError(message); }
    private static Class<?> type(String name) throws Exception { return Class.forName(name); }
    private static Method method(String owner, String name, Class<?>... parameters) throws Exception { return type(owner).getMethod(name, parameters); }
    private static FeatureEnvironment environment() { return HostCapabilityManifest.environment(profile); }
    private static final class Session implements AutoCloseable {
        final RealTailInstallationHarness h = new RealTailInstallationHarness(RemoveRestrictionsSettings.ID, GroupNicknameWidthSettings.ID);
        final android.app.Application app = new android.app.Application();
        final Map<String,Object> values = new HashMap<>(h.schema.defaults());
        Session() {
            h.register(RemoveRestrictionsSettings.ID, c -> RemoveRestrictionsFeature.install(c, LOADER));
            h.register(GroupNicknameWidthSettings.ID, c -> GroupNicknameWidthFeature.install(c, app));
        }
        void apply() throws Exception { Looper.worker(() -> h.registry.apply(values, environment())); }
        void all(boolean value) { for (var key : RemoveRestrictionsSettings.SWITCHES) values.put(key.id(), value); }
        void healthy(String id) { check("ENABLED".equals(h.registry.states().get(id)), id + " state " + h.registry.states() + h.errors); }
        public void close() throws Exception { h.close(); }
    }
    private static Method typing() throws Exception { return method("com.tencent.mm.ui.chatting.component." + (current ? "nn" : "cn"), "u0", int.class); }
    private static Method limit() throws Exception { return method("com.tencent.mm.ui.transmit.SelectConversationUI", current ? "M8" : "s8", boolean.class); }
    private static Method guard() throws Exception { return method("com.tencent.mm.ui.chatting.viewitems." + (current ? "sq" : "nq"), "g", type(current ? "wk5.d" : "gk5.d"), type("com.tencent.mm.storage." + (current ? "f9" : "e9")), type("com.tencent.mm.plugin.msgquote.model.MsgQuoteItem")); }
    private static Method binder() throws Exception { return method("com.tencent.mm.ui.chatting.viewitems.b0", "p", type("com.tencent.mm.ui.chatting.viewitems.h0"), type(current ? "wk5.d" : "gk5.d"), type("com.tencent.mm.storage." + (current ? "f9" : "e9")), String.class); }
    private static Object fire(Session s, Method target, Object receiver, Object[] args, Api102Driver.NativeCall body) throws Throwable { return s.h.nativeApi.call(target, receiver, args, body).invoke(); }
    private static void restrictionSwitches() throws Throwable {
        for (int mask = 0; mask < 8; mask++) try (var s = new Session()) {
            for (int i = 0; i < 3; i++) s.values.put(RemoveRestrictionsSettings.SWITCHES.get(i).id(), (mask & (1 << i)) != 0);
            s.apply();
            if (mask != 0) s.healthy(RemoveRestrictionsSettings.ID);
            check(s.h.nativeApi.targets().size() == (((mask&1)!=0?1:0)+((mask&2)!=0?11:0)+((mask&4)!=0?3:0)), "Only selected exact targets");
            int[] calls = {0};
            fire(s, typing(), typing().getDeclaringClass().getConstructor().newInstance(), new Object[]{1}, (r,a) -> { calls[0]++; return null; });
            check(calls[0] == ((mask&1)!=0?0:1), "Typing preserves switch");
            check(fire(s, limit(), limit().getDeclaringClass().getConstructor().newInstance(), new Object[]{true}, (r,a)->true).equals((mask&4)==0), "Forward limit switch");
            var occupy = method(current ? "sq.b" : "pq.b", "v", android.content.Context.class);
            check(fire(s, occupy, null, new Object[]{s.app}, (r,a)->true).equals((mask&2)==0), "Occupancy switch");
            if ((mask&2)!=0) {
                Method event = method("com.tencent.mm.sdk.event.IEvent", "e");
                Object ev = type("com.tencent.mm.autogen.events.VoipCheckIsDeviceUsingEvent").getConstructor().newInstance();
                Object result = ev.getClass().getField("g").get(ev);
                fire(s,event,ev,new Object[0],(r,a)->true);
                check(result.getClass().getField("a").getBoolean(result), "Outside voice scope unchanged");
                fire(s,guard(),null,new Object[]{null,null,null},(r,a)-> {fire(s,event,ev,new Object[0],(x,b)->true);return true;});
                for (String name : List.of("a","b","c")) check(!result.getClass().getField(name).getBoolean(result), "Scoped boolean cleared");
                check("keep".equals(result.getClass().getField("d").get(result)), "String retained");
                var failure = new IllegalStateException("sentinel");
                try { fire(s,guard(),null,new Object[]{null,null,null},(r,a)-> {throw failure;}); throw new AssertionError(); }
                catch (Throwable actual) { check(actual == failure, "Guard exception unchanged"); }
                result.getClass().getField("a").setBoolean(result,true);
                fire(s,event,ev,new Object[0],(r,a)->true);
                check(result.getClass().getField("a").getBoolean(result), "Depth unwound after exception");
            }
            check(s.h.errors.isEmpty(), "No hidden errors " + s.h.errors);
        }
    }
    private static void forwardRewrite() throws Throwable {
        try (var s = new Session()) {
            s.values.put(RemoveRestrictionsSettings.FORWARD.id(),true);s.apply();s.healthy(RemoveRestrictionsSettings.ID);
            Method config = method(current ? "ls5.h5" : "sr5.d5", current ? "J7" : "F7");
            for (int source=0; source<5; source++) for (int cap : new int[]{-1,5,9,12}) {
                Object ui = config.getDeclaringClass().getConstructor().newInstance();
                var intent = (android.content.Intent)ui.getClass().getMethod("getIntent").invoke(ui);
                intent.putExtra("max_limit_num",cap).putExtra("too_many_member_tip_string","tip");
                if(source==1)intent.putExtra("list_type",14);if(source==2)intent.putExtra("ForwardParams_ForwardByUIC",true);
                if(source==3)intent.putExtra("Retr_Msg_Id",1L);if(source==4)intent.putExtra("Retr_Msg_view_model",true);
                int[] calls={0}; fire(s,config,ui,new Object[0],(r,a)-> {calls[0]++; return null;});
                boolean changed=source>0&&cap==9;
                check(intent.getIntExtra("max_limit_num",-1)==(changed?Integer.MAX_VALUE:cap),"Only forwarding default cap rewritten");
                check(intent.hasExtra("too_many_member_tip_string")!=changed&&calls[0]==1,"Tip and native once");
            }
            var page = new com.tencent.mm.ui.mvvm.MvvmContactListUI();
            page.setIntent(new android.content.Intent().putExtra("max_limit_num",9).putExtra("list_type",14));
            fire(s,method(page.getClass().getName(),"onCreate",android.os.Bundle.class),page,new Object[]{null},(r,a)-> {check(page.getIntent().getIntExtra("max_limit_num",0)==Integer.MAX_VALUE,"Page rewrite precedes native");return null;});
        }
    }
    private static void rollback() throws Throwable {
        for(int position=1;position<=15;position++) try(var s=new Session()) {
            s.all(true);s.h.nativeApi.failInstallAt=position;s.apply();
            check("FAILED".equals(s.h.registry.states().get(RemoveRestrictionsSettings.ID)),"Install failure explicit");
            check(s.h.nativeApi.targets().isEmpty(),"All partial targets rolled back");
            s.h.nativeApi.clearFailures();s.h.errors.clear();s.apply();s.healthy(RemoveRestrictionsSettings.ID);
        }
    }
    private static void nickname() throws Throwable {
        Method target=binder();
        check(SharedChatNameBindings.accepts(target,GroupNicknameWidthSettings.ID),"Exact width binder admitted");
        if(current) {
            check(SharedChatNameBindings.accepts(target,"member_title"),"Reviewed title binder only");
            check(!SharedChatNameBindings.accepts(target,"profile_extension"),"Unrelated owner rejected");
            check(!SharedChatNameBindings.accepts(target,"real_name_tail"),"Unmigrated tail owner rejected");
        }
        try(var s=new Session()) {
            s.values.put(GroupNicknameWidthSettings.ENABLED.id(),true);s.apply();s.healthy(GroupNicknameWidthSettings.ID);
            var view = new android.widget.TextView();
            var holder = new com.tencent.mm.ui.chatting.viewitems.h0(view);
            Object chat=type(current?"wk5.d":"gk5.d").getConstructor().newInstance();
            Object msg=type("com.tencent.mm.storage."+(current?"f9":"e9")).getConstructor().newInstance();
            Object[] args={holder,chat,msg,"member"};
            var failure=new IllegalStateException("native failure");
            try{fire(s,target,new com.tencent.mm.ui.chatting.viewitems.b0(),args,(r,a)->{throw failure;});throw new AssertionError();}
            catch(Throwable actual){check(actual==failure&&view.getMaxWidth()==240,"Native exception before width unchanged");}
            fire(s,target,new com.tencent.mm.ui.chatting.viewitems.b0(),args,(r,a)->null);
            check(view.getMaxWidth()==Integer.MAX_VALUE,"Group width applied");
            chat.getClass().getField("room").set(chat,"private");
            fire(s,target,new com.tencent.mm.ui.chatting.viewitems.b0(),args,(r,a)->null);
            check(view.getMaxWidth()==240,"Private row reuse restores");
            chat.getClass().getField("room").set(chat,"room@im.chatroom");
            fire(s,target,new com.tencent.mm.ui.chatting.viewitems.b0(),args,(r,a)->null);
            var retired=s.h.nativeApi.capture(target);
            s.values.put(GroupNicknameWidthSettings.ENABLED.id(),false);s.apply();ManualMainQueue.runReady();s.apply();
            check(view.getMaxWidth()==240,"Close restores on main");
            s.h.assertRuntimeReleased(GroupNicknameWidthSettings.ID);
            s.h.nativeApi.call(target,new com.tencent.mm.ui.chatting.viewitems.b0(),args,(r,a)->null).invokeCaptured(retired);
            check(view.getMaxWidth()==240,"Late callback inert");
            for(int cycle=0;cycle<20;cycle++) {
                s.all(true);s.values.put(GroupNicknameWidthSettings.ENABLED.id(),true);s.apply();
                s.healthy(GroupNicknameWidthSettings.ID);s.healthy(RemoveRestrictionsSettings.ID);
                check(s.h.nativeApi.targets().size()==16,"Both actual installers coexist");
                s.all(false);s.apply();check(s.h.nativeApi.targets().equals(Set.of(target)),"Width survives restriction close");
                s.values.put(GroupNicknameWidthSettings.ENABLED.id(),false);s.apply();ManualMainQueue.runReady();s.apply();
                check(s.h.nativeApi.targets().isEmpty(),"Repeated close releases all");
            }
            check(s.h.errors.isEmpty(),"No lifecycle errors "+s.h.errors);
        }
    }
    private static void rejectedProfiles() throws Exception {
        try(var s=new Session()) {
            s.all(true);s.values.put(GroupNicknameWidthSettings.ENABLED.id(),true);
            Looper.worker(()->s.h.registry.apply(s.values,new FeatureEnvironment(HostProfile.UNKNOWN, Set.of())));
            check(s.h.nativeApi.targets().isEmpty(),"UNKNOWN no installs");
            var caps=EnumSet.allOf(HostCapability.class);caps.remove(HostCapability.REMOVE_RESTRICTIONS);caps.remove(HostCapability.GROUP_NICKNAME_WIDTH);
            int attempts=s.h.nativeApi.installAttempts;
            Looper.worker(()->s.h.registry.apply(s.values,new FeatureEnvironment(profile,caps)));
            check(s.h.nativeApi.targets().isEmpty(),"Missing independent contracts no installs");
            check(s.h.nativeApi.installAttempts==attempts&&s.h.errors.isEmpty(),"Missing contracts rejected before installer and native API");
        }
    }
    public static void main(String[] args) throws Throwable {
        current=args[0].equals("8080");profile=current?HostProfile.V8080_3220:HostProfile.V8078_3180;
        check(environment().supports(HostCapability.REMOVE_RESTRICTIONS)&&environment().supports(HostCapability.GROUP_NICKNAME_WIDTH),"Production manifest publishes both independent contracts");
        if(current)check(!environment().supports(HostCapability.LEGACY_CONTRACTS),"Production 8080 manifest does not grant legacy");
        restrictionSwitches();forwardRewrite();rollback();nickname();rejectedProfiles();
        System.out.println("PASS "+args[0]+" independent contracts: "+assertions+" assertions; switch masks, forward filters, 15 rollback positions, nickname restore, 20 both-installer cycles, owner/profile/capability negatives; explicit JVM boundaries");
    }
}
