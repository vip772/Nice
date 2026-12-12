package com.nice.mm.runtime;

import android.app.Application;
import android.os.Handler;
import com.nice.mm.core.config.ConfigSchema;
import com.nice.mm.core.feature.*;
import com.nice.mm.runtime.features.forward.MessageForwardFeature;
import java.lang.reflect.*;
import java.util.*;
import static com.nice.mm.runtime.PaymentInstallationBudgetChecks.*;
import static com.nice.mm.runtime.ForwardChecks.check;

/** Extend the retained eight-feature installer graph using the same production RuntimeServices. */
public final class ForwardCombinationChecks {
    static final List<String> EXISTING=List.of("mention_extension","anti_recall","auto_redpacket","auto_transfer","custom_balance","script_plugins","message_details","swipe_quote");
    static Object call(Object owner,String name,Class<?>[] types,Object...args) throws Exception {
        var method=owner.getClass().getDeclaredMethod(name,types);method.setAccessible(true);
        try{return method.invoke(owner,args);}catch(InvocationTargetException e){if(e.getCause() instanceof Exception x)throw x;throw new AssertionError(e.getCause());}
    }
    static void retain(Map<Executable,io.github.libxposed.api.XposedInterface.Hooker> previous){
        previous.forEach((m,h)->check(nativeHooks.get(m)==h,"Another feature retains its physical hook "+m));
        check(nativeHooks.keySet().stream().noneMatch(m ->
                m.getDeclaringClass().getName().equals("qh0.p") && m.getName().equals("C") ||
                m.getDeclaringClass().getName().equals("x51.q") && m.getName().equals("i")),
                "Retired text-mention provenance targets must remain absent");
    }
    static final class Session implements AutoCloseable {
        final AutoCloseable old;final RuntimeServices services;final Map<String,Object> values;final List<Throwable> errors;
        final FeatureRegistry forward;final Application app=new Application();
        @SuppressWarnings("unchecked") Session() throws Exception {
            var type=Class.forName("com.nice.mm.runtime.BalanceCoexistenceChecks$Session");var constructor=type.getDeclaredConstructor();constructor.setAccessible(true);old=(AutoCloseable)constructor.newInstance();
            services=(RuntimeServices)field(old,type,"services");values=(Map<String,Object>)field(old,type,"values");errors=(List<Throwable>)field(old,type,"errors");
            forward=new FeatureRegistry(ConfigSchema.standard(),services,"com.tencent.mm",errors::add);
            var definition=FeatureDefinitions.all().stream().filter(d->d.id().equals(MessageForwardSettings.ID)).findFirst().orElseThrow();
            forward.register(definition,c->MessageForwardFeature.install(c,app));
        }
        void old(boolean enabled) throws Exception {
            call(old,"set",new Class<?>[]{Collection.class,boolean.class},EXISTING,enabled);
            var registry=(FeatureRegistry)field(old,old.getClass(),"registry");
            long deadline=System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(8);
            // Old installer helpers use three fixed 2ms passes. File/listener cleanup has its
            // own executor, so task-pool idleness is not the terminal lifecycle condition.
            // Retry the real control event until its declared states match, never clear errors.
            while (registry.states().entrySet().stream().anyMatch(entry -> EXISTING.contains(entry.getKey()) &&
                    !entry.getValue().equals(enabled?"ENABLED":"DISABLED"))) {
                check(errors.isEmpty(),"Deferred old-graph errors "+errors+" states="+registry.states());
                check(System.nanoTime()<deadline,"Old graph cleanup/installation must actually finish: "+registry.states());
                Handler.drain();call(old,"awaitTasks",new Class<?>[0]);call(old,"apply",new Class<?>[0]);
            }
            call(old,"healthy",new Class<?>[0]);
        }
        void apply() throws Exception {for(int retry=0;retry<8;retry++){forward.apply(values,3180);Handler.drain();call(old,"awaitTasks",new Class<?>[0]);Thread.sleep(2);}}
        void forward(boolean enabled) throws Exception {for(var key:MessageForwardSettings.ACTIVATION_SWITCHES)values.put(key.id(),enabled);apply();check(errors.isEmpty(),"Combined errors "+errors+forward.states());check(forward.states().get(MessageForwardSettings.ID).equals(enabled?"ENABLED":"DISABLED"),"Forward state "+forward.states());}
        public void close() throws Exception {
            for (int retry = 0; retry < 200; retry++) {
                forward.close();
                Handler.drain();
                call(old, "awaitTasks", new Class<?>[0]);
                // A listener can be removed before its deferred cleanup permit is released.
                if (app.callbacks() == 0 && forward.states().values().stream().allMatch("DISABLED"::equals)) break;
                Thread.sleep(2);
            }
            check(forward.states().values().stream().allMatch("DISABLED"::equals), "Forward deferred cleanup completes");
            old.close();
            check(app.callbacks() == 0, "No combined forward activity listeners");
        }
    }
    static void orders() throws Exception {
        for(boolean forwardFirst:new boolean[]{false,true})for(boolean forwardCloseFirst:new boolean[]{false,true})try(var s=new Session()) {
            s.old(false);s.forward(false);check(nativeHooks.isEmpty(),"Combined all-off baseline");
            if(forwardFirst)s.forward(true);else s.old(true);var initial=new HashMap<>(nativeHooks);
            if(forwardFirst)s.old(true);else s.forward(true);retain(initial);check(nativeHooks.size()==115,"87 existing + 29 forward - shared retransmit target, got "+nativeHooks.size());
            int before=attempts;s.values.put(ConfigSchema.LOGGING_ENABLED.id(),true);s.old(true);s.apply();check(attempts==before,"Unrelated config preserves all physical handles");
            if(forwardCloseFirst)s.forward(false);else s.old(false);
            check(nativeHooks.size()==(forwardCloseFirst?87:29),"Independent close retains remaining installer graph, got "+nativeHooks.size());
            if(forwardCloseFirst)s.old(false);else s.forward(false);check(nativeHooks.isEmpty(),"Combined close baseline");
            for(int cycle=0;cycle<20;cycle++){s.old(true);s.forward(true);check(nativeHooks.size()==115,"Reopened installer graph");s.forward(false);s.old(false);check(nativeHooks.isEmpty(),"Reopened graph cleans to zero");}
        }
        System.out.println("PASS nine-feature production installer graph: 115 physical targets, both enable/close orders, config stability, 80 full reopens, independent handles/contexts/files/activity listeners");
    }
    static void failures() throws Exception {
        try(var s=new Session()) {
            s.old(true);var prior=new HashMap<>(nativeHooks);
            failTarget=com.tencent.mm.ui.chatting.component.m5.class.getMethod("onCreateMMMenu",kj5.i4.class);
            try{for(var key:MessageForwardSettings.ACTIVATION_SWITCHES)s.values.put(key.id(),true);s.forward.apply(s.values,3180);Handler.drain();}finally{failTarget=null;}
            check(s.forward.states().get(MessageForwardSettings.ID).equals("FAILED"),"Forward failure explicit");retain(prior);
            check(nativeHooks.size()==87,"Forward rollback preserves complete existing graph");s.errors.clear();s.forward(true);check(nativeHooks.size()==115,"Forward retry coexists");
        }finally{failTarget=null;}
        try(var s=new Session()) {
            s.forward(true);var prior=new HashMap<>(nativeHooks);failAt=attempts+1;
            try {
                var configure=BalanceCoexistenceChecks.class.getDeclaredMethod("configure",Map.class,String.class,boolean.class);configure.setAccessible(true);
                for(String id:EXISTING)configure.invoke(null,s.values,id,true);
                var registry=(FeatureRegistry)field(s.old,s.old.getClass(),"registry");registry.apply(s.values,3180);
                check(registry.states().values().stream().anyMatch("FAILED"::equals),"Existing installer failure is explicit");
            } finally {failAt=-1;}
            retain(prior);check(s.forward.states().get(MessageForwardSettings.ID).equals("ENABLED"),"Existing install failure preserves forward state");
            s.errors.clear();s.old(true);s.apply();check(nativeHooks.size()==115,"Existing graph retry preserves forward");
        }finally{failAt=-1;}
        System.out.println("PASS forward/related-feature reverse install failure rollback and retry preserve unrelated native handles");
    }
    public static void main(String[] args) throws Exception {orders();failures();}
}