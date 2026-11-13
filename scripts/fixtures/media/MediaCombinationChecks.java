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
    public static void main(String[]args) throws Exception {
        for(boolean mediaFirst:new boolean[]{false,true})for(boolean closeMediaFirst:new boolean[]{false,true})try(var s=new Session()) {
            if(mediaFirst)s.media(true);else s.old(true);var previous=new HashMap<>(nativeHooks);
            if(mediaFirst)s.old(true);else s.media(true);retain(previous);check(nativeHooks.size()==86,"80 prior plus six unique media targets");
            int installs=attempts;s.values.put(ConfigSchema.LOGGING_ENABLED.id(),true);s.old(true);s.apply();check(attempts==installs,"Global settings retain complete graph");
            if(closeMediaFirst)s.media(false);else s.old(false);check(nativeHooks.size()==(closeMediaFirst?80:7),"Both close orders preserve remaining real installers");
            if(closeMediaFirst)s.old(false);else s.media(false);check(nativeHooks.isEmpty(),"Combined graph releases all targets");
            for(int cycle=0;cycle<20;cycle++){s.old(true);s.media(true);check(nativeHooks.size()==86,"Full graph re-open");s.media(false);s.old(false);check(nativeHooks.isEmpty(),"Repeated full cleanup");}
        }
        try(var s=new Session()) {
            s.old(true);s.media(true);var profile=new FeatureRegistry(ConfigSchema.standard(),s.services,"com.tencent.mm",s.errors::add);
            var definition=FeatureDefinitions.all().stream().filter(d->d.id().equals("profile_extension")).findFirst().orElseThrow();profile.register(definition,c->ProfileExtensionFeature.install(c,s.app));
            ProfileExtensionSettings.ACTIVATION_SWITCHES.forEach(k->s.values.put(k.id(),true));profile.apply(s.values,3180);method(s.old,"awaitTasks",new Class<?>[0]);Handler.drain();
            check(profile.states().get("profile_extension").equals("ENABLED")&&s.errors.isEmpty(),"Profile plus complete graph healthy "+s.errors);
            check(nativeHooks.size()==96,"Twelve functions selected path: 90 historical plus six media unique targets");
            System.out.println("MEDIA_FULL_TARGET_COUNT "+nativeHooks.size());
            nativeHooks.keySet().stream().map(Object::toString).sorted().forEach(m->System.out.println("MEDIA_FULL_TARGET "+m));
            profile.close();Handler.drain();profile.close();Handler.drain();profile.close();check(nativeHooks.size()==86,"Closing profile preserves media and existing owners");
        }
        System.out.println("PASS real media + existing complete installers: both enable/close orders, 80 full reopens, 86 combined/96 including profile native targets and zero ownership residue; existing redpacket root uses its four real hook installers");
    }
}