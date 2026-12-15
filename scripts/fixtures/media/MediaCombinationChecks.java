package com.nice.mm.runtime;

import com.nice.mm.core.config.*;
import com.nice.mm.core.feature.*;
import com.nice.mm.runtime.features.media.*;
import com.nice.mm.runtime.features.profile.ProfileExtensionFeature;
import android.app.Application;
import android.os.Handler;
import java.lang.reflect.*;
import java.util.*;
import static com.nice.mm.runtime.PaymentInstallationBudgetChecks.*;
import static com.nice.mm.runtime.MediaFeatureChecks.check;

/** Reuse the existing complete installer graph; both registries share one real RuntimeServices. */
public final class MediaCombinationChecks {
    private static Object value(Object owner,String name) throws Exception {var f=owner.getClass().getDeclaredField(name);f.setAccessible(true);return f.get(owner);}
    private static Object method(Object owner,String name,Class<?>[] types,Object...args) throws Exception {
        var m=owner.getClass().getDeclaredMethod(name,types);m.setAccessible(true);
        try{return m.invoke(owner,args);}catch(InvocationTargetException e){if(e.getCause() instanceof Exception ex)throw ex;throw new AssertionError(e.getCause());}
    }
    private static final List<String> EXISTING=List.of("mention_extension","anti_recall","auto_redpacket","auto_transfer","custom_balance","script_plugins","message_details");
    private static final class Session implements AutoCloseable {
        final AutoCloseable old;final RuntimeServices services;final Map<String,Object> values;final List<Throwable> errors;
        final FeatureRegistry media;final Application app=new Application();
        @SuppressWarnings("unchecked") Session() throws Exception {
            var type=Class.forName("com.nice.mm.runtime.BalanceCoexistenceChecks$Session");var constructor=type.getDeclaredConstructor();constructor.setAccessible(true);old=(AutoCloseable)constructor.newInstance();
            services=(RuntimeServices)value(old,"services");values=(Map<String,Object>)value(old,"values");errors=(List<Throwable>)value(old,"errors");
            media=new FeatureRegistry(ConfigSchema.standard(),services,"com.tencent.mm",errors::add);
            for(var d:FeatureDefinitions.all())if(MediaFeatureChecks.IDS.contains(d.id()))media.register(d,c->{switch(d.id()){
                case "auto_cache" -> AutoCacheFeature.install(c,app);case "auto_original_image" -> AutoOriginalImageFeature.install(c,app);
                case "auto_merge" -> AutoMergeFeature.install(c,app);case "auto_view_original" -> AutoViewOriginalFeature.install(c,app);default -> throw new AssertionError();}});
        }
        void old(boolean enabled) throws Exception {method(old,"set",new Class<?>[]{Collection.class,boolean.class},EXISTING,enabled);method(old,"healthy",new Class<?>[0]);}
        void media(boolean enabled) throws Exception {for(String id:MediaFeatureChecks.IDS)values.put(id+".enabled",enabled);apply();}
        void apply() throws Exception {media.apply(values,3180);Handler.drain();media.apply(values,3180);Handler.drain();check(errors.isEmpty(),"Combined installer errors "+errors+media.states());for(String id:MediaFeatureChecks.IDS)check(media.states().get(id).equals(Boolean.TRUE.equals(values.get(id+".enabled"))?"ENABLED":"DISABLED"),"Combined media state "+id);}
        public void close() throws Exception {media.close();Handler.drain();media.close();Handler.drain();media.close();old.close();}
    }
    private static void retain(Map<java.lang.reflect.Executable,io.github.libxposed.api.XposedInterface.Hooker> previous){previous.forEach((m,h)->check(nativeHooks.get(m)==h,"Retain unrelated handle "+m));}
    private static Set<Executable> oldGraph, mediaGraph, fullGraph, profileGraph;
    private static Method exact(String owner,String name,Class<?>...arguments) throws Exception {
        return Class.forName(owner).getDeclaredMethod(name,arguments);
    }
    private static FeatureRegistry profile(Session s) throws Exception {
        var registry=new FeatureRegistry(ConfigSchema.standard(),s.services,"com.tencent.mm",s.errors::add);
        var definition=FeatureDefinitions.all().stream().filter(d->d.id().equals("profile_extension")).findFirst().orElseThrow();
        registry.register(definition,c->ProfileExtensionFeature.install(c,s.app));
        ProfileExtensionSettings.ACTIVATION_SWITCHES.forEach(k->s.values.put(k.id(),true));
        registry.apply(s.values,3180);method(s.old,"awaitTasks",new Class<?>[0]);Handler.drain();
        check("ENABLED".equals(registry.states().get("profile_extension"))&&s.errors.isEmpty(),"Profile graph healthy "+s.errors);
        return registry;
    }
    private static void closeProfile(FeatureRegistry profile) {profile.close();Handler.drain();profile.close();Handler.drain();profile.close();}
    private static void graph(Set<Executable> expected,String stage) {
        var missing=new HashSet<>(expected);missing.removeAll(nativeHooks.keySet());
        var extra=new HashSet<>(nativeHooks.keySet());extra.removeAll(expected);
        check(missing.isEmpty()&&extra.isEmpty(),stage+" missing="+missing+" extra="+extra);
    }
    private static void owners(Session s,boolean media) throws Exception {
        var expected=new HashMap<>(Map.ofEntries(
                Map.entry("anti_recall",13),Map.entry("auto_redpacket",17),Map.entry("chat_message_binding",3),
                Map.entry("custom_balance",11),Map.entry("database_transaction_sharing",5),Map.entry("database_write_sharing",5),
                Map.entry("event_dispatch_sharing",1),Map.entry("game_emoji_send_sharing",1),Map.entry("mention_extension",11),
                Map.entry("message_insert_sharing",1),
                Map.entry("message_details",1),Map.entry("native_system_notice",2),Map.entry("payment_message_sharing",2),
                Map.entry("red_packet_scene_sharing",1),Map.entry("view_group_touch_sharing",1)));
        if(media){expected.put("auto_original_image",2);expected.put("auto_merge",2);expected.put("auto_view_original",2);}
        var targets=(RuntimeServices.ModificationTargets)value(s.services,"modifying");
        var actual=new HashMap<String,Integer>();
        RuntimeServices.ModificationTargets.LIMITS.keySet().forEach(id->{if(targets.used(id)>0)actual.put(id,targets.used(id));});
        check(actual.equals(expected),"Exact physical modifying owners "+actual);
        check(targets.size()+targets.observationSize()==nativeHooks.size(),"Reservations match native target graph");
    }
    private static void inventory() throws Exception {
        var individual=Map.of("mention_extension",18,"anti_recall",20,"auto_redpacket",28,"auto_transfer",5,
                "custom_balance",11,"script_plugins",3,"message_details",5);
        oldGraph=new HashSet<>();
        for(String id:EXISTING)try(var s=new Session()) {
            method(s.old,"set",new Class<?>[]{Collection.class,boolean.class},List.of(id),true);method(s.old,"healthy",new Class<?>[0]);
            check(nativeHooks.size()==individual.get(id),"Isolated owner graph "+id+" actual="+nativeHooks.size());
            oldGraph.addAll(nativeHooks.keySet());
        }
        // Specified-mention migration retired these two provenance hooks; historical 82 included both.
        check(oldGraph.size()==80 && oldGraph.stream().noneMatch(m->
                m.getDeclaringClass().getName().equals("qh0.p")&&m.getName().equals("C") ||
                m.getDeclaringClass().getName().equals("x51.q")&&m.getName().equals("i")),"80 current targets exclude retired text provenance hooks");
        var addMsg=exact("com.tencent.mm.plugin.messenger.foundation.a2","b",Class.forName("com.tencent.mm.modelbase.p0"),Class.forName("pc5.p35"),Class.forName("tn3.e5"));
        mediaGraph=Set.of(addMsg,
                exact("com.tencent.mm.plugin.gallery.ui.AlbumPreviewUI","onCreate",android.os.Bundle.class),
                exact("com.tencent.mm.plugin.gallery.ui.ImagePreviewUI","onCreate",android.os.Bundle.class),
                exact("com.tencent.mm.ui.chatting.gallery.ImageGalleryUI","onResume"),
                exact("com.tencent.mm.ui.chatting.gallery.ImageGalleryUI","onDestroy"),
                exact("l93.c0$$f","run"),exact("l93.q3$$k","run"));
        try(var s=new Session()){s.media(true);graph(mediaGraph,"Isolated media exact seven declarations");}
        var shared=new HashSet<>(mediaGraph);shared.retainAll(oldGraph);
        check(shared.equals(Set.of(addMsg)),"Only AddMsg b is shared with the existing graph");
        fullGraph=new HashSet<>(oldGraph);fullGraph.addAll(mediaGraph);
        check(fullGraph.size()==86,"80 existing plus six unique media targets");
        try(var s=new Session()) {
            var registry=profile(s);profileGraph=Set.copyOf(nativeHooks.keySet());
            check(profileGraph.size()==10 && Collections.disjoint(profileGraph,fullGraph),"Ten profile declarations are distinct from media/existing graph");
            closeProfile(registry);check(nativeHooks.isEmpty(),"Isolated profile cleanup");
        }
    }
    public static void main(String[]args) throws Exception {
        inventory();
        for(boolean mediaFirst:new boolean[]{false,true})for(boolean closeMediaFirst:new boolean[]{false,true})try(var s=new Session()) {
            if(mediaFirst)s.media(true);else s.old(true);var previous=new HashMap<>(nativeHooks);
            if(mediaFirst)s.old(true);else s.media(true);retain(previous);graph(fullGraph,"Both enable orders");owners(s,true);
            int installs=attempts;s.values.put(ConfigSchema.LOGGING_ENABLED.id(),true);s.old(true);s.apply();check(attempts==installs,"Global settings retain complete graph");
            var survivor=new HashMap<>(nativeHooks);survivor.keySet().retainAll(closeMediaFirst?oldGraph:mediaGraph);
            if(closeMediaFirst)s.media(false);else s.old(false);
            graph(closeMediaFirst?oldGraph:mediaGraph,"Both close orders preserve exact remaining targets");retain(survivor);
            if(closeMediaFirst)owners(s,false);
            if(closeMediaFirst)s.old(false);else s.media(false);check(nativeHooks.isEmpty(),"Combined graph releases all targets");
            for(int cycle=0;cycle<20;cycle++){s.old(true);s.media(true);graph(fullGraph,"Full graph re-open");s.media(false);s.old(false);check(nativeHooks.isEmpty(),"Repeated full cleanup");}
        }
        try(var s=new Session()) {
            s.old(true);s.media(true);var previous=new HashMap<>(nativeHooks);var registry=profile(s);retain(previous);
            var expected=new HashSet<>(fullGraph);expected.addAll(profileGraph);graph(expected,"Profile plus exact combined graph");
            System.out.println("MEDIA_FULL_TARGET_COUNT "+nativeHooks.size());
            nativeHooks.keySet().stream().map(Object::toString).sorted().forEach(m->System.out.println("MEDIA_FULL_TARGET "+m));
            closeProfile(registry);graph(fullGraph,"Closing profile preserves media and existing owners");retain(previous);owners(s,true);
        }
        System.out.println("PASS real media + existing complete installers: both enable/close orders, 80 full reopens, exact isolated-target union/owner partitions, 86 combined/96 including profile targets and zero residue; retired qh0.p.C/x51.q.i absent, AddMsg b alone shared with media");
    }
}
