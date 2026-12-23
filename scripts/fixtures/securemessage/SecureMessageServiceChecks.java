package com.nice.mm.runtime;

import com.nice.mm.core.config.ConfigSchema;
import com.nice.mm.core.feature.*;
import com.nice.mm.core.lifecycle.ResourceBudget;
import com.nice.mm.runtime.features.securemessage.SecureMessageFeature;
import io.github.libxposed.api.XposedInterface;
import java.lang.reflect.*;
import java.util.*;

/** Production RuntimeServices and feature installer; API102 native attachment is a proxy double. */
public final class SecureMessageServiceChecks {
    static final Map<Executable,XposedInterface.Hooker> HOOKS=new LinkedHashMap<>();
    static int attempts,failAt,assertions; static boolean failClose;
    static void check(boolean value,String message){assertions++;if(!value)throw new AssertionError(message);}
    static Object proxy(Class<?> c,InvocationHandler h){return Proxy.newProxyInstance(c.getClassLoader(),new Class<?>[]{c},h);}
    static XposedInterface api(){return (XposedInterface)proxy(XposedInterface.class,(p,m,a)->{
        if(!m.getName().equals("hook"))throw new UnsupportedOperationException();
        Executable target=(Executable)a[0];
        return proxy(XposedInterface.HookBuilder.class,(builder,operation,values)->{
            if(!operation.getName().equals("intercept"))return builder;
            if(++attempts==failAt)throw new IllegalStateException("fixture native install");
            check(HOOKS.putIfAbsent(target,(XposedInterface.Hooker)values[0])==null,"single native attachment");
            return proxy(XposedInterface.HookHandle.class,(handle,event,ignored)->{
                if(event.getName().equals("unhook")){if(failClose)throw new IllegalStateException("fixture native unhook");HOOKS.remove(target);}
                return event.getName().equals("getExecutable")?target:null;
            });
        });
    });}
    static long used(RuntimeServices services,String field,String owner)throws Exception{
        Field f=RuntimeServices.class.getDeclaredField(field);f.setAccessible(true);
        return ((ResourceBudget)f.get(services)).used(owner);
    }
    static FeatureRegistry registry(RuntimeServices services,List<Throwable> errors){
        FeatureRegistry registry=new FeatureRegistry(ConfigSchema.standard(),services,"com.tencent.mm",errors::add);
        var def=FeatureDefinitions.all().stream().filter(d->d.id().equals("secure_message")).findFirst().orElseThrow();
        registry.register(def,c->SecureMessageFeature.install(c,new android.app.Application()));return registry;
    }
    static Map<String,Object> config(boolean enabled){
        var cfg=new HashMap<String,Object>(ConfigSchema.standard().defaults());
        for(var key:SecureMessageSettings.ALL_SETTINGS)cfg.put(key.id(),enabled);return cfg;
    }
    public static void main(String[] args)throws Exception{
        for(int round=0;round<20;round++){
            List<Throwable> errors=new ArrayList<>();
            try(var services=new RuntimeServices(api(),errors::add)){
                var registry=registry(services,errors);registry.apply(config(true),3180);
                check(errors.isEmpty(),"actual runtime installation "+errors);
                check(HOOKS.size()==15 && used(services,"handles","secure_message")==15,"exact 15 targets/subscriptions");
                check(used(services,"handles","message_source_sharing")==2,"two physical source targets");
                check(used(services,"handles","message_insert_sharing")==1,"insert adapter");
                check(used(services,"handles","forward_menu_sharing")==1,"menu adapter");
                Method builder=vu1.d1.class.getDeclaredMethod("a",com.tencent.mm.storage.e9.class);
                var other=services.modify(builder,"mention_extension",call->call.proceed());
                check(HOOKS.size()==15,"mention shares physical builder");
                registry.apply(config(false),3180);
                check(HOOKS.size()==1&&used(services,"handles","secure_message")==0,"other owner survives disable");
                other.close();registry.close();check(HOOKS.isEmpty(),"zero physical residue");
            }
        }
        for(int position=1;position<=15;position++){
            attempts=0;failAt=position;List<Throwable> errors=new ArrayList<>();
            try(var services=new RuntimeServices(api(),errors::add)){var registry=registry(services,errors);
                registry.apply(config(true),3180);check(!errors.isEmpty()&&HOOKS.isEmpty(),"native failure rollback "+position);
                check(used(services,"handles","secure_message")==0,"failed permit returned");registry.close();}
        }
        failAt=0;List<Throwable> errors=new ArrayList<>();
        try(var services=new RuntimeServices(api(),errors::add)){
            var registry=registry(services,errors);registry.apply(config(true),3180);failClose=true;
            registry.apply(config(false),3180);check(used(services,"handles","secure_message")==15,"failed unhook still charged");
            int old=attempts;registry.apply(config(true),3180);check(attempts==old,"old cleanup debt blocks reinstall");
            failClose=false;registry.close();check(HOOKS.isEmpty()&&used(services,"handles","secure_message")==0,"retry release");
        }
        System.out.println("PASS production RuntimeServices secure-message "+assertions+" assertions; API102 attachment double, no ART acceptance");
    }
}
