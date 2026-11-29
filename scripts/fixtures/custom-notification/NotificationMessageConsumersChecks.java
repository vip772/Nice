package com.nice.mm.runtime;

import static com.nice.mm.runtime.CustomNotificationChecks.*;
import static com.nice.mm.runtime.NotificationJvmBridge.*;
import com.nice.mm.core.feature.*;
import com.nice.mm.core.lifecycle.*;
import com.nice.mm.runtime.features.media.AutoCacheFeature;
import com.nice.mm.runtime.features.plugin.ScriptPluginFeature;
import com.nice.mm.runtime.features.transfer.AutoTransferFeature;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

/** Real message consumers on one production RuntimeServices; Android/host bodies remain explicit doubles. */
public final class NotificationMessageConsumersChecks {
    static final List<String> PEERS=List.of("auto_redpacket","auto_transfer","script_plugins","auto_cache");
    static int calls;
    static void require(boolean value,String label){if(!value)throw new AssertionError(label);}
    static void set(Run run,String id,boolean enabled)throws Exception {
        if(id.equals("auto_redpacket"))run.values.putAll(AutoRedPacketSettings.patch(run.values,Map.of("hb_auto_enable",enabled)));
        else if(id.equals("auto_transfer"))run.values.putAll(AutoTransferSettings.patch(run.values,Map.of("transfer_auto_enable",enabled)));
        else run.values.put(id+".enabled",enabled);
        run.flush();await(run);run.healthy();
        // A cleanup task can exit after the last registry snapshot. Retry only explicit close
        // control events, retaining the final state/ownership checks and a bounded deadline.
        if(!enabled){
            long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(5);
            while(!"DISABLED".equals(run.registry.states().get(id))){
                run.healthy();require(System.nanoTime()<deadline,"actual consumer cleanup did not finish "+id+run.registry.states());
                run.once();await(run);Thread.yield();
            }
        }
        require(run.registry.states().get(id).equals(enabled?"ENABLED":"DISABLED"),"actual consumer state "+id+run.registry.states());
    }
    static void await(Run run)throws Exception {
        SharedTasks tasks=(SharedTasks)field(run.services,"tasks");long end=System.nanoTime()+TimeUnit.SECONDS.toNanos(5);
        while(true){List<TaskOwner> owners;synchronized(tasks){owners=((Map<?,?>)field(tasks,"owners")).values().stream().map(o->(TaskOwner)o).toList();}
            if(owners.stream().allMatch(o->o.size()==0)){android.os.Handler.drain();return;}
            require(System.nanoTime()<end,"all current real consumer tasks exit");Thread.yield();}
    }
    static void register(Run run)throws Exception {
        PaymentInstallationBudgetChecks.install(run.services,run.registry,definition("auto_redpacket"),run.values,new boolean[1]);
        run.registry.register(definition("auto_transfer"),c->{run.generations.add(c);AutoTransferFeature.install(c,APP);});
        run.registry.register(definition("script_plugins"),c->{run.generations.add(c);ScriptPluginFeature.install(c,APP);});
        run.registry.register(definition("auto_cache"),c->{run.generations.add(c);AutoCacheFeature.install(c,APP);});
    }
    static Set<String> owners(Run run,Method target)throws Exception {
        Object shared=field(run.services,"paymentMessages");Object entry=((Map<?,?>)field(shared,"targets")).get(target);
        Set<String> result=new HashSet<>();if(entry!=null)for(Object callback:(Object[])field(entry,"callbacks"))result.add((String)field(callback,"feature"));
        return result;
    }
    static void dispatch(Run run,Set<String> expected)throws Throwable {
        Method b=addMsg();require(owners(run,b).equals(expected),"real b consumers "+owners(run,b)+" expected="+expected);
        Method c=com.tencent.mm.plugin.messenger.foundation.a2.class.getDeclaredMethod("c",pc5.k4.class,Object.class,int.class,pc5.p35.class,tn3.e5.class);
        Set<String> cExpected=new HashSet<>(expected);cExpected.remove(N);cExpected.remove("auto_cache");
        require(owners(run,c).equals(cExpected),"real delegate consumers "+owners(run,c));
        var message=message("friend","ordinary incoming message","",1,0);
        var raw=new pc5.k4();raw.e=new pc5.q16("friend");raw.f=new pc5.q16("fixture-account");raw.h=new pc5.q16("ordinary incoming message");raw.g=1;raw.r=message.field_msgSvrId;raw.o=1800000000;
        AtomicInteger host=new AtomicInteger();var result=new com.tencent.mm.modelbase.q0(message);
        Object actual=invoke(b,null,new Object[]{new com.tencent.mm.modelbase.p0(raw),new pc5.p35(),null},a->{host.incrementAndGet();return result;});
        require(actual==result&&host.get()==1,"all real wrappers retain host-once/result identity");await(run);run.advance(900);await(run);
        long delivered=moduleCount();require(delivered==(expected.contains(N)?1:0),"only enabled actual notification consumer publishes after the real AddMsg result");
        RuntimeException original=new RuntimeException("fixture native AddMsg identity");
        try{invoke(b,null,new Object[]{new com.tencent.mm.modelbase.p0(raw),new pc5.p35(),null},a->{host.incrementAndGet();throw original;});throw new AssertionError("native exception swallowed");}
        catch(RuntimeException failure){require(failure==original,"original native error survives all actual consumer wrappers");}
        await(run);run.advance(900);require(moduleCount()==delivered,"failed host call cannot publish notification result");
        if(!cExpected.isEmpty()){
            AtomicInteger delegate=new AtomicInteger();invoke(c,new com.tencent.mm.plugin.messenger.foundation.a2(),new Object[]{raw,null,0,new pc5.p35(),null},a->{delegate.incrementAndGet();return null;});
            require(delegate.get()==1,"real redpacket/transfer/plugin void delegate host once");
            try{invoke(c,new com.tencent.mm.plugin.messenger.foundation.a2(),new Object[]{raw,null,0,new pc5.p35(),null},a->{throw original;});throw new AssertionError("delegate native error swallowed");}
            catch(RuntimeException failure){require(failure==original,"void delegate original native error identity");}
        }
        run.healthy();calls++;
    }
    public static void main(String[] args)throws Throwable {
        for(boolean reverse:new boolean[]{false,true})for(boolean closeReverse:new boolean[]{false,true})try(Run run=new Run()){
            register(run);run.rules(draft("friend"));List<String> order=new ArrayList<>(PEERS);order.add(N);if(reverse)Collections.reverse(order);
            Set<String> active=new HashSet<>();for(String id:order){set(run,id,true);active.add(id);}
            dispatch(run,active);
            List<String> closing=new ArrayList<>(order);if(closeReverse)Collections.reverse(closing);
            for(String id:closing){set(run,id,false);active.remove(id);android.app.NotificationManager.delivered.clear();dispatch(run,active);}
        }
        System.out.println("PASS actual notification + four direct message consumers: four real redpacket Hook installers, full transfer/script-plugin/auto-cache/notification roots; two enable/two close orders, each independent close, real b/c owner sets, host-once/result/original-error identity and no failed-host notification; dispatch scenarios="+calls);
        System.out.println("BOUNDARY ordinary incoming text; script root has no selected external plugin; payment receipt, media download, arbitrary plugin effects, Android/ART/Binder and long-run performance are not asserted.");
    }
}
