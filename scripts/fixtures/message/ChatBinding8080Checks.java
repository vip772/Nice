package com.nice.mm.runtime;

import static com.nice.mm.runtime.PaymentInstallationBudgetChecks.*;
import com.nice.mm.core.feature.FeatureInvocation;
import java.lang.reflect.Method;
import java.util.*;
import java.util.concurrent.RejectedExecutionException;

/** Exact contract inventory and live production shared manager; API102/native bodies are doubles. */
public final class ChatBinding8080Checks {
    static void check(boolean ok,String label){if(!ok)throw new AssertionError(label);}
    public static void main(String[] ignored)throws Exception {
        Method item=nm5.g.class.getDeclaredMethod("h",qw5.s0.class,qw5.c.class,int.class,int.class,boolean.class,List.class);
        Method full=com.tencent.mm.ui.chatting.adapter.k.class.getDeclaredMethod("C0",qw5.s0.class,int.class);
        Method payload=com.tencent.mm.view.recyclerview.WxRecyclerAdapter.class.getDeclaredMethod("D0",qw5.s0.class,int.class,List.class);
        for(Method target:List.of(item,full,payload)) {
            for(String owner:List.of("message_details","message_text_color","message_bubble","chat_time_style","anti_recall","mention_extension","swipe_quote","group_member_history","script_plugins")) {
                boolean expected=owner.equals("message_details")||owner.equals("message_text_color")&&!target.equals(item)
                    ||List.of("swipe_quote","mention_extension").contains(owner)&&target.equals(full)
                    ||List.of("message_bubble","chat_time_style","anti_recall").contains(owner)&&target.equals(item);
                check(SharedChatBindings.accepts(target,owner)==expected,"Exact owner qualification "+target+owner);
            }
        }
        check(!SharedChatBindings.accepts(com.tencent.mm.ui.chatting.adapter.k.class.getMethod("getItem",int.class),"message_details"),"No broad getter contract");
        for(boolean detailsFirst:new boolean[]{false,true})for(boolean detailsCloseFirst:new boolean[]{false,true}) {
            var errors=new ArrayList<Throwable>();
            try(var services=new RuntimeServices(api(),errors::add)) {
                var leases=new ArrayList<AutoCloseable>();
                for(Method target:List.of(item,full,payload)) {
                    String peer=target.equals(item)?"chat_time_style":"message_text_color";
                    AutoCloseable details,other;
                    if(detailsFirst){details=services.modify(target,"message_details",FeatureInvocation::proceed);other=services.modify(target,peer,FeatureInvocation::proceed);}
                    else{other=services.modify(target,peer,FeatureInvocation::proceed);details=services.modify(target,"message_details",FeatureInvocation::proceed);}
                    leases.add(detailsCloseFirst?other:details);
                    (detailsCloseFirst?details:other).close();
                    check(nativeHooks.containsKey(target),"Independent survivor retains exact target");
                }
                check(nativeHooks.size()==3,"Three native targets at exact capacity");
                var first=services.modify(full,detailsFirst?"swipe_quote":"mention_extension",FeatureInvocation::proceed);
                var second=services.modify(full,detailsFirst?"mention_extension":"swipe_quote",FeatureInvocation::proceed);
                check(nativeHooks.size()==3,"Full row swipe and mention share the existing physical target");
                (detailsCloseFirst?first:second).close();
                check(nativeHooks.containsKey(full),"Closing one modifier preserves other owners");
                (detailsCloseFirst?second:first).close();
                check(nativeHooks.containsKey(full),"Closing swipe and mention preserves other owners");
                for(Method denied:List.of(item,payload)) {
                    try{services.modify(denied,"mention_extension",FeatureInvocation::proceed);throw new AssertionError("Unreviewed mention target "+denied);}
                    catch(RejectedExecutionException expected){}
                }
                for(String denied:List.of("group_member_history","script_plugins")) {
                    try{services.modify(full,denied,FeatureInvocation::proceed);throw new AssertionError("Unreviewed owner admitted "+denied);}
                    catch(RejectedExecutionException expected){}
                }
                for(AutoCloseable lease:leases)lease.close();
                released(services);check(errors.isEmpty(),"No shared manager errors");
            }
        }
        System.out.println("PASS exact 8080 item/full/payload owner matrix, three-target capacity, both enable/close orders and unreviewed owner rejection");
    }
}
