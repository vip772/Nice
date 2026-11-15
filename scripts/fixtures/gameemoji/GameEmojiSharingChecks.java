package com.nice.mm.runtime;

import com.nice.mm.core.feature.FeatureInvocation;
import com.nice.mm.core.lifecycle.ResourceBudget;
import io.github.libxposed.api.XposedInterface;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import static com.nice.mm.runtime.PaymentInstallationBudgetChecks.*;
import static com.nice.mm.runtime.GameEmojiChecks.*;

/** Exact game sender sharing, management-entry conflicts and retained failure accounting. */
public final class GameEmojiSharingChecks {
    interface Work { void run() throws Exception; }
    static void rejects(Work work) throws Exception {
        try { work.run(); throw new AssertionError("Expected refusal"); } catch(RejectedExecutionException expected) { }
    }
    static void ordersAndSemantics() throws Exception {
        for(boolean gameFirst:new boolean[]{false,true})for(boolean gameClosesFirst:new boolean[]{false,true}) {
            try(var services=new RuntimeServices(api(),error->{throw new AssertionError(error);})) {
                var events=new ArrayList<String>(); var target=sender();
                com.nice.mm.core.feature.FeatureInterceptor game=call->{events.add("game");call.argument(0,"changed");return call.proceed();};
                com.nice.mm.core.feature.FeatureInterceptor mention=call->{events.add("mention:"+call.argument(0));return call.proceed();};
                AutoCloseable a,b;
                if(gameFirst){a=services.modify(target,"game_emoji_result",game);b=services.modify(target,"mention_extension",mention);}
                else{b=services.modify(target,"mention_extension",mention);a=services.modify(target,"game_emoji_result",game);}
                check(nativeHooks.size()==1,"One physical sender regardless of install order");
                reset(); dispatch(new com.tencent.mm.feature.emoji.b0(),arguments(emoji(2),"friend"));
                check(events.equals(List.of("game","mention:changed"))&&com.tencent.mm.feature.emoji.b0.sends==1,"Stable order, visible arguments and one send");
                (gameClosesFirst?a:b).close();check(nativeHooks.size()==1,"Survivor retains shared handle");
                (gameClosesFirst?b:a).close();released(services);
                for(int cycle=0;cycle<20;cycle++){
                    a=services.modify(target,"game_emoji_result",FeatureInvocation::proceed);
                    b=services.modify(target,"mention_extension",FeatureInvocation::proceed);a.close();b.close();
                }released(services);
            }
        }
        var errors=new ArrayList<Throwable>();
        try(var services=new RuntimeServices(api(),errors::add)) {
            var target=sender();var mention=services.modify(target,"mention_extension",FeatureInvocation::proceed);
            var game=services.modify(target,"game_emoji_result",call->null);reset();
            dispatch(new com.tencent.mm.feature.emoji.b0(),arguments(emoji(2),"friend"));
            check(com.tencent.mm.feature.emoji.b0.sends==0,"Game short circuit never reaches host");game.close();
            game=services.modify(target,"game_emoji_result",call->{call.proceed();throw new IllegalArgumentException("module fixture");});
            dispatch(new com.tencent.mm.feature.emoji.b0(),arguments(emoji(2),"friend"));
            check(com.tencent.mm.feature.emoji.b0.sends==1&&errors.size()==1,"Post failure cannot duplicate native send");game.close();
            game=services.modify(target,"game_emoji_result",call->{call.argument(0,"wrong");throw new IllegalArgumentException("pre fixture");});
            dispatch(new com.tencent.mm.feature.emoji.b0(),arguments(emoji(2),"friend"));
            check(com.tencent.mm.feature.emoji.b0.sends==2&&errors.size()==2,"Pre failure passes through once");game.close();mention.close();released(services);
        }
        System.out.println("PASS exact game/mention sharing, deterministic order/arguments/short circuit, module failures, 80 reopens and independent closes");
    }
    static void conflictsAndFailures() throws Exception {
        var target=sender();
        try(var services=new RuntimeServices(api(),ignored->{})) {
            var game=services.modify(target,"game_emoji_result",FeatureInvocation::proceed);
            rejects(()->services.modify(target,"game_emoji_result",FeatureInvocation::proceed));
            rejects(()->services.modify(target,"message_forward",FeatureInvocation::proceed));
            rejects(()->services.exclusiveModification(target,"script_plugins",FeatureInvocation::proceed));
            rejects(()->services.after(target,"mention_extension",ignored->{}));
            rejects(()->services.observe(target,"mention_extension",ignored->{}));
            rejects(()->services.scoped(target,"mention_extension"));game.close();released(services);
            var quota=(ResourceBudget)field(services,RuntimeServices.class,"handles");
            var held=quota.reserve("game_emoji_result",8);
            rejects(()->services.modify(target,"game_emoji_result",FeatureInvocation::proceed));held.close();released(services);
            attempts=0;failAt=1;
            try{services.modify(target,"game_emoji_result",FeatureInvocation::proceed);throw new AssertionError("Install failure");}
            catch(IllegalStateException expected){}finally{failAt=-1;}released(services);
        }
        var delegate=api();AtomicBoolean fail=new AtomicBoolean(true);
        var faulty=(XposedInterface)Proxy.newProxyInstance(GameEmojiSharingChecks.class.getClassLoader(),new Class<?>[]{XposedInterface.class},(self,method,args)->{
            Object builder=method.invoke(delegate,args);
            return Proxy.newProxyInstance(GameEmojiSharingChecks.class.getClassLoader(),new Class<?>[]{XposedInterface.HookBuilder.class},(proxy,operation,values)->{
                Object result=operation.invoke(builder,values);if(!operation.getName().equals("intercept"))return proxy;
                return Proxy.newProxyInstance(GameEmojiSharingChecks.class.getClassLoader(),new Class<?>[]{XposedInterface.HookHandle.class},(h,event,parameters)->{
                    if(event.getName().equals("unhook")&&fail.compareAndSet(true,false))throw new IllegalStateException("unhook fixture");
                    return event.invoke(result,parameters);
                });
            });
        });
        try(var services=new RuntimeServices(faulty,ignored->{})) {
            var game=services.modify(target,"game_emoji_result",call->null);
            try{game.close();throw new AssertionError("Unhook failure");}catch(IllegalStateException expected){}
            check(nativeHooks.size()==1&&budget(services,RuntimeServices.class,"handles")>0,"Failed cleanup remains charged");
            rejects(()->services.modify(target,"mention_extension",FeatureInvocation::proceed));
            reset();dispatch(new com.tencent.mm.feature.emoji.b0(),arguments(emoji(2),"friend"));
            check(com.tencent.mm.feature.emoji.b0.sends==1,"Retiring callback inert");
            game.close();game.close();released(services);
            var mention=services.modify(target,"mention_extension",FeatureInvocation::proceed);mention.close();released(services);
        }
        System.out.println("PASS cross-entry/unknown owner/duplicate refusal, handle quota rollback, failed install and failed unhook quarantine/accounting/explicit retry");
    }
    public static void main(String[] args) throws Exception {ordersAndSemantics();conflictsAndFailures();}
}