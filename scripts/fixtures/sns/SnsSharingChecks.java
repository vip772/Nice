package com.nice.mm.runtime;

import static com.nice.mm.runtime.SnsTestSupport.*;
import android.content.ContentValues;
import com.nice.mm.core.feature.FeatureInvocation;
import com.nice.mm.core.lifecycle.ResourceBudget;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.atomic.*;

/** Four actual adapter owners, exact official query descriptors and independent cleanup. */
public final class SnsSharingChecks {
    private static final List<Class<?>> BACKENDS=List.of(com.tencent.wcdb.database.SQLiteDatabase.class,
            com.tencent.wcdb.compat.SQLiteDatabase.class,android.database.sqlite.SQLiteDatabase.class);
    // 3180 lk4.g.T7 -> uf5 builder: real column order, qualifier and bit comparison.
    private static final String TIMELINE_QUERY="SELECT rowid, * FROM SnsInfo WHERE (SnsInfo.sourceType & 2) <> 0 AND SnsInfo.stringSeq < ? ORDER BY SnsInfo.createTime DESC LIMIT 10 OFFSET 0";
    private static final String RETAINED_QUERY="SELECT rowid, * FROM SnsInfo WHERE (1=1) AND SnsInfo.stringSeq < ? ORDER BY SnsInfo.createTime DESC LIMIT 10 OFFSET 0";
    private static Method update(Class<?> type)throws Exception {
        return type.getMethod("updateWithOnConflict",String.class,ContentValues.class,String.class,String[].class,int.class);
    }
    private static void writes()throws Throwable {
        for(Class<?> type:BACKENDS)for(boolean snsFirst:new boolean[]{true,false})for(boolean snsClosesFirst:new boolean[]{true,false}) {
            try(var h=new Harness()) {
                Method target=update(type);Object database=type.getConstructor().newInstance();
                for(int cycle=0;cycle<20;cycle++) {
                    var events=new ArrayList<String>();var blocked=new AtomicBoolean();
                    AutoCloseable recall,payment,pinned;
                    if(snsFirst)h.apply(true,false);
                    recall=h.services.modify(target,"anti_recall",call->{events.add("recall");return blocked.get()?0:call.proceed();});
                    payment=h.services.modify(target,"auto_redpacket",call->{events.add("payment-before");Object result=call.proceed();events.add("payment-after");return result;});
                    pinned=h.services.after(target,"pinned_groups",call->{
                        events.add("pinned");check(call.result().equals(1),"pinned result");
                        try{call.argument(0,"forbidden");throw new AssertionError("pinned mutable invocation");}catch(UnsupportedOperationException expected){}
                    });
                    if(!snsFirst)h.apply(true,false);
                    var values=new ContentValues();values.put("sourceType",0);values.put("type",1);
                    var nativeCalls=new AtomicInteger();
                    Object[] arguments={"SnsInfo",values,"snsId=?",new String[]{"42"},0};
                    call(target,database,arguments,args->{nativeCalls.incrementAndGet();check(!((ContentValues)args[1]).containsKey("sourceType"),"SNS transform absent from shared chain");return 1;});
                    check(nativeCalls.get()==1&&events.equals(List.of("recall","payment-before","pinned","payment-after")),"deterministic write order/native-once "+events);
                    check(values.containsKey("sourceType"),"shared write input mutated");
                    blocked.set(true);events.clear();
                    call(target,database,arguments,args->{nativeCalls.incrementAndGet();return 1;});
                    check(nativeCalls.get()==1&&events.equals(List.of("recall")),"anti-recall short circuit must remain outermost");blocked.set(false);
                    var failure=new IllegalStateException("native write failure");events.clear();
                    try{call(target,database,arguments,args->{throw failure;});throw new AssertionError("host exception lost");}
                    catch(IllegalStateException actual){check(actual==failure,"host failure changed");}
                    check(events.equals(List.of("recall","payment-before")),"success observer ran on host failure");
                    if(snsClosesFirst)h.apply(false,false);else {recall.close();payment.close();pinned.close();}
                    events.clear();
                    call(target,database,arguments,args->{
                        check(((ContentValues)args[1]).containsKey("sourceType")==snsClosesFirst,"independent close altered sibling behavior");return 1;
                    });
                    check(events.isEmpty()!=snsClosesFirst,"remaining owner callbacks missing");
                    if(snsClosesFirst){recall.close();payment.close();pinned.close();}else h.apply(false,false);
                    check(RuntimeHookChecks.hooks.isEmpty(),"write reopen leaked hook");
                }
                check(h.errors.isEmpty(),"write sharing errors "+h.errors);
            }
        }
        System.out.println("PASS real SNS installer with anti_recall/auto_redpacket/pinned_groups on three backends: both install/close orders x20, deterministic native-once chain, independent close, exception identity");
    }
    private static void queries()throws Throwable {
        int admitted=0;
        for(Class<?> type:BACKENDS) {
            boolean platform=type==android.database.sqlite.SQLiteDatabase.class;
            for(Method target:type.getDeclaredMethods())if(target.getName().startsWith("rawQuery")) {
                boolean wrong=target.getParameterTypes()[target.getName().equals("rawQuery")?1:2]!=(platform?String[].class:Object[].class);
                check(SharedDatabaseQueries.accepts(target,"sns_anti_recall")==!wrong,"query array descriptor admission "+target);
                check(SharedDatabaseQueries.accepts(target,"pinned_groups")==!wrong,"pinned query descriptor "+target);
                check(!SharedDatabaseQueries.accepts(target,"auto_redpacket"),"unreviewed query owner accepted");
                if(wrong)continue;admitted++;
                for(boolean snsFirst:new boolean[]{true,false})for(int cycle=0;cycle<20;cycle++) {
                    try(var h=new Harness()) {
                        var pinCalls=new AtomicInteger();AutoCloseable pin;
                        if(snsFirst)h.apply(true,false);
                        pin=h.services.modify(target,"pinned_groups",call->{pinCalls.incrementAndGet();return call.proceed();});
                        if(!snsFirst)h.apply(true,false);
                        int index=target.getName().equals("rawQuery")?0:1;
                        Object[] args=new Object[target.getParameterCount()];args[index]=TIMELINE_QUERY;
                        Object selection=platform?new String[]{"sequence"}:new Object[]{"sequence"};
                        args[index+1]=selection;
                        var nativeCalls=new AtomicInteger();
                        call(target,type.getConstructor().newInstance(),args,actual->{
                            nativeCalls.incrementAndGet();
                            check(RETAINED_QUERY.equals(actual[index]),"native T7 query missed SNS retention through shared target "+target);
                            check(actual[index+1]==selection,"query selection/cancellation contract changed");return null;
                        });
                        check(nativeCalls.get()==1&&pinCalls.get()==1,"shared query executed repeatedly");
                        if(snsFirst){
                            h.apply(false,false);args[index]=TIMELINE_QUERY;
                            call(target,null,args,actual->{check(TIMELINE_QUERY.equals(actual[index]),"SNS query transform survived its close");return null;});
                            check(pinCalls.get()==2,"query sibling lost on SNS close");pin.close();
                        } else {
                            pin.close();args[index]=TIMELINE_QUERY;
                            call(target,null,args,actual->{check(RETAINED_QUERY.equals(actual[index]),"SNS retention lost on pinned close");return null;});
                            check(pinCalls.get()==1,"closed pinned subscriber ran");h.apply(false,false);
                        }
                        check(RuntimeHookChecks.hooks.isEmpty(),"query cleanup");
                        check(h.errors.isEmpty(),"query errors "+h.errors);
                    }
                }
            }
        }
        check(admitted==10,"official 4 WCDB +2 compat +4 platform query descriptors");
        System.out.println("PASS native T7 SQL retained through ten official rawQuery/factory signatures: selection identity, both install orders x20, independent SNS/pinned close, WCDB Object[] vs platform String[], cancellation types and wrong-array/owner refusal");
    }
    private static void failures()throws Throwable {
        for(boolean query:new boolean[]{false,true}) {
            Method target=query?com.tencent.wcdb.compat.SQLiteDatabase.class.getMethod("rawQuery",String.class,Object[].class):update(com.tencent.wcdb.compat.SQLiteDatabase.class);
            var errors=new ArrayList<Throwable>();
            try(var services=new RuntimeServices(RuntimeHookChecks.api(),errors::add)) {
                RuntimeHookChecks.failInstall=true;
                try{services.modify(target,"sns_anti_recall",FeatureInvocation::proceed);throw new AssertionError("missing install failure");}
                catch(IllegalStateException expected){check(RuntimeHookChecks.hooks.isEmpty(),"failed registration leaked target");}
                finally{RuntimeHookChecks.failInstall=false;}
                AutoCloseable lease=services.modify(target,"sns_anti_recall",FeatureInvocation::proceed);
                RuntimeHookChecks.failUnhook=true;
                try{lease.close();throw new AssertionError("missing cleanup failure");}
                catch(IllegalStateException expected){}
                finally{RuntimeHookChecks.failUnhook=false;}
                refused(()->services.modify(target,query?"pinned_groups":"auto_redpacket",FeatureInvocation::proceed));
                lease.close();lease.close();check(RuntimeHookChecks.hooks.isEmpty(),"cleanup retry failed");
                Field handles=RuntimeServices.class.getDeclaredField("handles");handles.setAccessible(true);
                ResourceBudget budget=(ResourceBudget)handles.get(services);
                AutoCloseable full=budget.reserve("sns_anti_recall",RuntimeHookChecks.definition("sns_anti_recall").budget().handles());
                refused(()->services.modify(target,"sns_anti_recall",FeatureInvocation::proceed));
                check(RuntimeHookChecks.hooks.isEmpty(),"quota failure installed hook");full.close();
                var bad=new IllegalStateException("module callback failure");
                AutoCloseable broken=services.modify(target,"sns_anti_recall",call->{call.argument(query?0:0,"changed");throw bad;});
                AtomicInteger nativeCalls=new AtomicInteger();Object[] args=query?new Object[]{"SELECT 1",new Object[0]}:
                        new Object[]{"SnsInfo",new ContentValues(),"snsId=?",new String[]{"42"},0};
                Object expected=args[0];
                call(target,null,args,actual->{nativeCalls.incrementAndGet();check(actual[0].equals(expected),"module failure did not restore arguments");return query?null:1;});
                check(nativeCalls.get()==1&&errors.contains(bad),"module error isolation/native-once");
                broken.close();
                check(RuntimeHookChecks.hooks.isEmpty(),"failure test cleanup");
            }
        }
        System.out.println("PASS write/query failed-install rollback, declared-handle quota, failed-unhook quarantine/retry, module exception restoration and native once");
    }
    public static void main(String[] args)throws Throwable {writes();queries();failures();}
}
