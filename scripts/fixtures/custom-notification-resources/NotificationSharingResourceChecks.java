package com.nice.mm.runtime;

import com.nice.mm.core.feature.*;
import com.nice.mm.core.lifecycle.ResourceBudget;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.*;

/** Actual production adapters; exact signature and callback bodies below are explicit JVM doubles. */
public final class NotificationSharingResourceChecks {
    static final String N="custom_notification", A="custom_friend_avatar", R="round_avatar";
    static final List<String> PAYMENT=List.of("auto_redpacket","auto_transfer","script_plugins","auto_cache",N,"real_name_tail","group_leave_monitor");
    static int checks, cycles;
    static void check(boolean value,String label){checks++;if(!value)throw new AssertionError(label);}
    interface Open {AutoCloseable run(Executable target,String owner,FeatureInterceptor callback)throws Exception;}
    interface Action {void run()throws Exception;}
    static void rejected(Action action)throws Exception{try{action.run();throw new AssertionError("refusal absent");}catch(RejectedExecutionException expected){}}
    static final class Engine {
        final Map<Executable,FeatureInterceptor> hooks=new HashMap<>();
        final Map<Executable,FeatureInterceptor> retired=new HashMap<>();
        final List<Throwable> errors=new ArrayList<>();
        boolean failInstall,failClose;
        AutoCloseable install(Executable target,FeatureInterceptor callback){
            if(failInstall)throw new IllegalStateException("fixture install");
            check(hooks.putIfAbsent(target,callback)==null,"one physical hook per exact executable");
            return ()->{if(failClose)throw new IllegalStateException("fixture unhook");hooks.remove(target,callback);retired.put(target,callback);};
        }
        Object invoke(Executable target,List<String> events,Throwable failure)throws Throwable{return invoke(hooks.get(target),target,events,failure);}
        Object invoke(FeatureInterceptor hook,Executable target,List<String> events,Throwable failure)throws Throwable{
            Object[] args=new Object[target.getParameterCount()];Object result=new Object();
            return hook.invoke(new FeatureInvocation(){
                public Object receiver(){return Engine.this;}
                public Object argument(int i){return args[i];}public int argumentCount(){return args.length;}public void argument(int i,Object v){args[i]=v;}
                public Object proceed()throws Throwable{events.add("host");if(failure!=null)throw failure;return result;}
                public Object proceedWith(Object owner,Object[] supplied)throws Throwable{return proceed();}
            });
        }
    }
    static List<Executable> avatarTargets()throws Exception{
        return List.of(com.tencent.mm.pluginsdk.ui.u.class.getDeclaredMethod("b",android.widget.ImageView.class,String.class,float.class,boolean.class),
            ds1.e.class.getDeclaredConstructors()[0],ds1.e.class.getDeclaredMethod("c",ds1.e.class,com.tencent.mm.sdk.coroutines.LifecycleScope.class,String.class,float.class,boolean.class,String.class,int.class,Object.class),
            android.app.NotificationManager.class.getDeclaredMethod("notify",int.class,android.app.Notification.class),
            android.app.NotificationManager.class.getDeclaredMethod("notify",String.class,int.class,android.app.Notification.class),
            com.tencent.mm.booter.notification.NotificationItem.class.getDeclaredMethod("a",android.content.Context.class),
            com.tencent.mm.booter.notification.e0.class.getDeclaredMethod("b",tm.a.class));
    }
    static List<Executable> paymentTargets()throws Exception{
        return List.of(com.tencent.mm.plugin.messenger.foundation.a2.class.getDeclaredMethod("b",com.tencent.mm.modelbase.p0.class,pc5.p35.class,tn3.e5.class),
            com.tencent.mm.plugin.messenger.foundation.a2.class.getDeclaredMethod("c",pc5.k4.class,Object.class,int.class,pc5.p35.class,tn3.e5.class));
    }
    static FeatureInterceptor record(String owner,List<String> events){return call->{events.add(owner+":before");Object result=call.proceed();events.add(owner+":after");return result;};}
    static void basic(Executable target,List<String> owners,boolean avatar)throws Throwable{
        for(boolean reverse:new boolean[]{false,true})for(boolean closeReverse:new boolean[]{false,true})for(int cycle=0;cycle<20;cycle++){
            Engine engine=new Engine();Map<String,Long> parts=new HashMap<>();for(String owner:owners)parts.put(owner,1L);
            ResourceBudget handles=new ResourceBudget(parts), payment=new ResourceBudget(Map.of("auto_redpacket",2L));
            Open open;
            if(avatar){var shared=new SharedAvatarTargets(engine::install,handles,engine.errors::add);open=shared::subscribe;}
            else{var shared=new SharedPaymentMessages(engine::install,handles,payment,engine.errors::add);open=shared::subscribe;}
            var order=new ArrayList<>(owners);if(reverse)Collections.reverse(order);
            var subscriptions=new LinkedHashMap<String,AutoCloseable>();List<String> events=new ArrayList<>();
            for(String owner:order)subscriptions.put(owner,open.run(target,owner,record(owner,events)));
            check(handles.used()==owners.size()&&engine.hooks.size()==1,"all direct consumers charged; one physical target");
            String duplicate=owners.get(0);rejected(()->open.run(target,duplicate,FeatureInvocation::proceed));
            engine.invoke(target,events,null);check(Collections.frequency(events,"host")==1,"host once");
            for(String owner:owners)check(events.contains(owner+":before")&&events.contains(owner+":after"),"each consumer participates "+owner);
            if(avatar){
                List<String> before=events.stream().filter(e->e.endsWith(":before")).map(e->e.substring(0,e.indexOf(':'))).toList();
                List<String> expected;
                if(target.getDeclaringClass()==android.app.NotificationManager.class)expected=List.of(N,A,R);
                else if(owners.contains(N))expected=List.of(N,A);else expected=List.of(R,A);
                check(before.equals(expected),"reviewed avatar order independent of installation "+target);
            }
            var closing=new ArrayList<>(order);if(closeReverse)Collections.reverse(closing);
            Set<String> remaining=new HashSet<>(owners);
            for(String owner:closing){
                var stale=engine.hooks.get(target);subscriptions.get(owner).close();remaining.remove(owner);events.clear();
                if(!remaining.isEmpty()){
                    engine.invoke(target,events,null);check(Collections.frequency(events,"host")==1,"host once after independent close");
                    for(String peer:owners)check(events.contains(peer+":before")==remaining.contains(peer),"only remaining consumer runs "+peer);
                }else{
                    engine.invoke(stale,target,events,null);check(events.equals(List.of("host")),"late retired chain reaches host but no closed callback");
                }
            }
            check(handles.used()==0&&payment.used()==0&&engine.hooks.isEmpty()&&engine.errors.isEmpty(),"complete cycle releases all accepted budgets");cycles++;
        }
    }
    static void failureEdges(Executable target,List<String> owners,boolean avatar)throws Throwable{
        Engine engine=new Engine();ResourceBudget handles=new ResourceBudget(owners.size(),owners.size(),owners.size());
        ResourceBudget payment=new ResourceBudget(Map.of("auto_redpacket",2L));Open open;
        if(avatar){var shared=new SharedAvatarTargets(engine::install,handles,engine.errors::add);open=shared::subscribe;}
        else{var shared=new SharedPaymentMessages(engine::install,handles,payment,engine.errors::add);open=shared::subscribe;}
        String owner=owners.get(0);engine.failInstall=true;
        try{open.run(target,owner,FeatureInvocation::proceed);throw new AssertionError("install failure absent");}catch(IllegalStateException expected){}
        check(handles.used()==0&&payment.used()==0&&engine.hooks.isEmpty(),"native install refusal repays unaccepted subscription");engine.failInstall=false;
        List<String> events=new ArrayList<>();
        Throwable hostFailure=new IllegalStateException("host exception identity");
        try(var h=open.run(target,owner,call->{try{return call.proceed();}catch(Throwable ignored){return null;}})){
            try{engine.invoke(target,events,hostFailure);throw new AssertionError("consumer swallowed original host exception");}
            catch(Throwable expected){check(expected==hostFailure,"host exception cannot be swallowed by a shared consumer");}
        }
        check(engine.errors.isEmpty(),"host failure is not misreported as module failure");
        try(var h=open.run(target,owner,call->null)){events.clear();check(engine.invoke(target,events,null)==null&&events.isEmpty(),"intentional short-circuit never executes host");}
        for(boolean after:new boolean[]{false,true}){
            try(var h=open.run(target,owner,call->{if(after)call.proceed();else call.argument(0,"temporary");throw new IllegalStateException("module failure");})){
                events.clear();engine.invoke(target,events,null);check(events.equals(List.of("host")),"module failure cannot duplicate host");
            }
        }
        check(engine.errors.size()==2,"module errors isolated and reported once");engine.errors.clear();
        var hold=open.run(target,owner,FeatureInvocation::proceed);engine.failClose=true;
        try{hold.close();throw new AssertionError("cleanup failure absent");}catch(IllegalStateException expected){}
        check(handles.used()==1&&engine.hooks.size()==1,"failed native cleanup retains subscription and physical hook");
        rejected(()->open.run(target,owner,FeatureInvocation::proceed));
        events.clear();engine.invoke(target,events,null);check(events.equals(List.of("host")),"failed-unhook callback already inactive");
        engine.failClose=false;hold.close();hold.close();check(handles.used()==0&&payment.used()==0&&engine.hooks.isEmpty(),"cleanup retry returns retained permits");
        try(var debt=handles.reserve(owner,owners.size())){rejected(()->open.run(target,owner,FeatureInvocation::proceed));check(engine.hooks.isEmpty(),"over-limit refuses before native installation");}
    }
    public static void main(String[] args)throws Throwable{
        for(Executable target:avatarTargets()){
            List<String> owners=List.of(N,A,R).stream().filter(o->SharedAvatarTargets.accepts(target,o)).toList();
            check(!owners.isEmpty()&&!SharedAvatarTargets.accepts(target,"other"),"exact reviewed avatar owner gate");
            basic(target,owners,true);failureEdges(target,owners,true);
        }
        for(Executable target:paymentTargets()){
            List<String> owners=PAYMENT.stream().filter(o->SharedPaymentMessages.accepts(target,o)).toList();
            check(owners.size()==(target.getName().equals("b")?7:4),"all exact AddMsg direct owners and delegate exclusion");
            check(!SharedPaymentMessages.accepts(target,"other"),"unknown payment owner refused");
            basic(target,owners,false);failureEdges(target,owners,false);
        }
        System.out.println("PASS actual SharedAvatarTargets/SharedChatBindings all seven targets and three consumer IDs; SharedPaymentMessages both targets and seven exact consumer IDs; two enable/two close orders x20, cycles="+cycles+", checks="+checks);
        System.out.println("PASS install rollback, weighted/duplicate refusal, unaccepted permits, short-circuit, original host failure despite consumer catch, module failure isolation, late callbacks, failed-unhook holding and retry; callback/host ABI doubles, not consumer business/ART evidence");
    }
}
