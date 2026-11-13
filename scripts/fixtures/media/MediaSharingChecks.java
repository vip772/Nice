package com.nice.mm.runtime;

import com.nice.mm.core.feature.*;
import com.nice.mm.core.lifecycle.ResourceBudget;
import java.lang.reflect.Method;
import java.util.*;
import java.util.concurrent.atomic.*;
import static com.nice.mm.runtime.PaymentInstallationBudgetChecks.*;
import static com.nice.mm.runtime.MediaFeatureChecks.check;

/** Four direct consumers of the production shared adapter; native API and host bodies are fixtures. */
public final class MediaSharingChecks {
    private static final String[] IDS={"auto_redpacket","auto_transfer","script_plugins","auto_cache"};
    private static FeatureInvocation call(Method method,AtomicInteger host,Throwable failure) {
        Object[] arguments=new Object[method.getParameterCount()];if(arguments.length==5)arguments[2]=0;
        return new FeatureInvocation() {
            public Object receiver(){return null;}public Object argument(int i){return arguments[i];}public int argumentCount(){return arguments.length;}
            public void argument(int i,Object value){arguments[i]=value;}public Object result(){return null;}
            public Object proceed() throws Throwable {host.incrementAndGet();if(failure!=null)throw failure;return "host-result";}
            public Object proceedWith(Object receiver,Object[] args) throws Throwable {System.arraycopy(args,0,arguments,0,args.length);return proceed();}
        };
    }
    private static void orders(Method method) throws Throwable {
        int owners=method.getName().equals("b")?4:3;
        for(int a=0;a<owners;a++)for(int b=0;b<owners;b++)for(int c=0;c<owners;c++)for(int d=0;d<(owners==4?4:1);d++) {
            int[] order=owners==4?new int[]{a,b,c,d}:new int[]{a,b,c};if(Arrays.stream(order).distinct().count()!=owners)continue;
            for(int cycle=0;cycle<20;cycle++) {
                var errors=new ArrayList<Throwable>();var hooks=new AtomicReference<FeatureInterceptor>();var physical=new AtomicInteger();
                var budgets=new ResourceBudget(Map.of(IDS[0],2L,IDS[1],2L,IDS[2],2L,IDS[3],2L));
                var adapter=new SharedPaymentMessages((m,h)->{hooks.set(h);physical.incrementAndGet();return ()->physical.decrementAndGet();},budgets,new ResourceBudget(2,2,1),errors::add);
                var counts=new int[owners];var handles=new AutoCloseable[owners];
                for(int index:order)handles[index]=adapter.subscribe(method,IDS[index],v->{Object result=v.proceed();counts[index]++;return result;});
                var host=new AtomicInteger();check(hooks.get().invoke(call(method,host,null)).equals("host-result"),"Host result retained");check(host.get()==1&&physical.get()==1&&Arrays.stream(counts).allMatch(v->v==1),"All allowed owners and host once");
                handles[a].close();hooks.get().invoke(call(method,host,null));check(counts[a]==1,"Closed owner isolated");
                for(int i=0;i<owners;i++)if(i!=a)check(counts[i]==2,"Remaining owners active");
                for(int index:order)handles[index].close();check(physical.get()==0&&budgets.used()==0&&errors.isEmpty(),"All owners release one native target");
            }
        }
    }
    private static void failures(Method method) throws Throwable {
        String owner=method.getName().equals("b")?"auto_cache":"auto_transfer";
        var errors=new ArrayList<Throwable>();var hook=new AtomicReference<FeatureInterceptor>();var physical=new AtomicInteger();var rejectInstall=new AtomicBoolean(true);var rejectClose=new AtomicBoolean();
        var budgets=new ResourceBudget(Map.of(IDS[0],1L,IDS[1],1L,IDS[2],1L,IDS[3],1L));var payments=new ResourceBudget(2,2,1);
        var adapter=new SharedPaymentMessages((m,h)->{if(rejectInstall.get())throw new IllegalStateException();hook.set(h);physical.incrementAndGet();return ()->{if(rejectClose.get())throw new IllegalStateException();physical.decrementAndGet();};},budgets,payments,errors::add);
        try{adapter.subscribe(method,owner,FeatureInvocation::proceed);throw new AssertionError();}catch(IllegalStateException expected){}check(budgets.used()==0,"Install failure rollback");rejectInstall.set(false);
        var cache=adapter.subscribe(method,owner,v->{v.argument(0,"temporary");throw new IllegalArgumentException();});
        var script=adapter.subscribe(method,"script_plugins",v->{check(v.argument(0)==null,"Arguments restored after module failure");return v.proceed();});
        var host=new AtomicInteger();hook.get().invoke(call(method,host,null));check(host.get()==1&&errors.size()==1,"Module failure isolated");errors.clear();
        Throwable failure=new IllegalStateException();try{hook.get().invoke(call(method,host,failure));throw new AssertionError();}catch(IllegalStateException expected){check(expected==failure,"Host exception identity");}
        cache.close();rejectClose.set(true);try{script.close();throw new AssertionError();}catch(IllegalStateException expected){}check(budgets.used()==1&&physical.get()==1,"Failed unhook retains budget");
        try{adapter.subscribe(method,owner,FeatureInvocation::proceed);throw new AssertionError();}catch(java.util.concurrent.RejectedExecutionException expected){}
        var lateHost=new AtomicInteger();hook.get().invoke(call(method,lateHost,null));check(lateHost.get()==1,"Late native hook passes through after failed detach");rejectClose.set(false);script.close();check(budgets.used()==0&&physical.get()==0,"Unhook retry releases budget");
        try(var exhausted=budgets.reserve(owner,1)) {try{adapter.subscribe(method,owner,FeatureInvocation::proceed);throw new AssertionError();}catch(java.util.concurrent.RejectedExecutionException expected){}}
    }
    private static void runtimeDispatch(Method method) throws Exception {
        var errors=new ArrayList<Throwable>();try(var services=new RuntimeServices(api(),errors::add)) {
            var leases=new ArrayList<AutoCloseable>();for(String id:IDS)if(!id.equals("auto_cache")||method.getName().equals("b"))leases.add(services.modify(method,id,FeatureInvocation::proceed));
            if(method.getName().equals("c")) {
                check(!SharedPaymentMessages.accepts(method,"auto_cache"),"Cache owner rejected on void delegate");
                try{services.modify(method,"auto_cache",FeatureInvocation::proceed);throw new AssertionError("Cache cannot bypass shared owner rejection");}
                catch(IllegalArgumentException|java.util.concurrent.RejectedExecutionException expected){}
            }
            check(nativeHooks.size()==1,"RuntimeServices uses the exact reviewed owner set");
            for(var lease:leases)lease.close();released(services);check(errors.isEmpty(),"Runtime dispatcher clean");
        }
    }
    public static void main(String[] args) throws Throwable {
        for(var method:List.of(com.tencent.mm.plugin.messenger.foundation.a2.class.getDeclaredMethod("b",com.tencent.mm.modelbase.p0.class,pc5.p35.class,tn3.e5.class),com.tencent.mm.plugin.messenger.foundation.a2.class.getDeclaredMethod("c",pc5.k4.class,Object.class,int.class,pc5.p35.class,tn3.e5.class))) {orders(method);failures(method);runtimeDispatch(method);}
        System.out.println("PASS exact AddMsg sharing: b four owners/24 orders, c three owners/6 orders x20 cycles; cache c rejected, independent close, host-once/result/exception, argument rollback, install failure, budget refusal, late callbacks and failed-unhook retry");
    }
}