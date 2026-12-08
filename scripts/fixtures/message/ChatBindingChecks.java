package com.nice.mm.runtime;

import static com.nice.mm.runtime.PaymentInstallationBudgetChecks.*;
import com.nice.mm.core.feature.FeatureInvocation;
import com.nice.mm.core.lifecycle.ResourceBudget;
import io.github.libxposed.api.XposedInterface;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;

/** Production RuntimeServices and shared adapter; only native API102 invocation is a proxy. */
public final class ChatBindingChecks {
    private static final ClassLoader LOADER = ChatBindingChecks.class.getClassLoader();
    private static void check(boolean value, String label) { if (!value) throw new AssertionError(label); }
    interface Native { Object run(Object[] args) throws Throwable; }
    interface Work { void run() throws Exception; }
    private static void rejects(Work work) throws Exception {
        try { work.run(); throw new AssertionError("Expected rejection"); }
        catch (RejectedExecutionException expected) { }
    }
    private static Method item() throws Exception { return xl5.g.class.getMethod("h", vv5.s0.class, vv5.c.class, int.class, int.class, boolean.class, List.class); }
    private static Method full() throws Exception { return com.tencent.mm.ui.chatting.adapter.k.class.getMethod("E0", vv5.s0.class, int.class); }
    private static Method payload() throws Exception { return com.tencent.mm.view.recyclerview.WxRecyclerAdapter.class.getMethod("F0", vv5.s0.class, int.class, List.class); }
    private static Object invoke(XposedInterface.Hooker hook, Object[] args, Native body) throws Throwable {
        var receiver = new Object();
        int[] calls = {0};
        var chain = (XposedInterface.Chain) Proxy.newProxyInstance(LOADER, new Class<?>[]{XposedInterface.Chain.class},
                (self, method, values) -> switch (method.getName()) {
                    case "getArgs" -> Arrays.asList(args);
                    case "getThisObject" -> receiver;
                    case "proceed", "proceedWith" -> {
                        check(++calls[0] == 1, "Host at most once");
                        Object[] next = (Object[]) values[values.length - 1];
                        yield body.run(next);
                    }
                    default -> throw new AssertionError(method);
                });
        return hook.intercept(chain);
    }
    private static void orders() throws Throwable {
        for (Method target : List.of(item(), full())) for (boolean detailsFirst : new boolean[]{false, true})
            for (boolean detailsClosesFirst : new boolean[]{false, true}) {
                var errors = new ArrayList<Throwable>();
                String related = target.equals(item()) ? "anti_recall" : "mention_extension";
                try (var services = new RuntimeServices(api(), errors::add)) {
                    var events = new ArrayList<String>();
                    com.nice.mm.core.feature.FeatureInterceptor details = call -> {
                        events.add("details-before"); Object result = call.proceed(); events.add("details-after"); return result;
                    };
                    com.nice.mm.core.feature.FeatureInterceptor other = call -> {
                        events.add("other-before"); Object result = call.proceed(); events.add("other-after"); return result;
                    };
                    AutoCloseable a, b;
                    if (detailsFirst) { a = services.modify(target,"message_details",details); b = services.modify(target,related,other); }
                    else { b = services.modify(target,related,other); a = services.modify(target,"message_details",details); }
                    check(nativeHooks.size() == 1, "Exactly one physical binding");
                    invoke(nativeHooks.get(target), new Object[]{3}, args -> {events.add("host");return null;});
                    check(events.equals(List.of("details-before","other-before","host","other-after","details-after")), "Stable adapter nesting regardless of enable order");
                    (detailsClosesFirst ? a : b).close();
                    check(nativeHooks.size() == 1, "Survivor keeps native handle");
                    events.clear();invoke(nativeHooks.get(target), new Object[]{3}, args -> {events.add("host");return null;});
                    check(events.equals(detailsClosesFirst ? List.of("other-before","host","other-after") : List.of("details-before","host","details-after")), "Independent close");
                    (detailsClosesFirst ? b : a).close();a.close();b.close();
                    for(int cycle=0;cycle<20;cycle++) {
                        a=services.modify(target,"message_details",details);b=services.modify(target,related,other);a.close();b.close();
                    }
                    check(errors.isEmpty(), "No adapter errors");released(services);
                }
            }
        System.out.println("PASS exact item/full bindings, both enable/close orders, stable nesting, single native execution and 160 reopen cycles");
    }
    private static void semantics() throws Throwable {
        var errors = new ArrayList<Throwable>();
        Method target = item();
        try (var s = new RuntimeServices(api(), errors::add)) {
            AtomicInteger observed = new AtomicInteger();
            var b=s.after(target,"anti_recall", call -> {
                observed.incrementAndGet();check(call.result()==null,"Successful void result visible");
                try {call.argument(0,9);throw new AssertionError("Read-only after");}catch(UnsupportedOperationException expected){}
                try {call.proceed();throw new AssertionError("No after proceed");}catch(UnsupportedOperationException expected){}
                catch(Throwable failure){throw new AssertionError(failure);}
            });
            var a=s.modify(target,"message_details", call -> {call.argument(0,7);return call.proceed();});
            invoke(nativeHooks.get(target),new Object[]{3},args -> {check(args[0].equals(7),"Modified args visible to host");return null;});
            check(observed.get()==1,"Successful observation once");
            var nativeFailure=new IllegalStateException("Host fixture");
            try {invoke(nativeHooks.get(target),new Object[]{3},args->{throw nativeFailure;});throw new AssertionError("Expected host failure");}
            catch(Throwable error){check(error==nativeFailure,"Original host exception identity");}
            check(observed.get()==1,"No success observer on host exception");a.close();
            a=s.modify(target,"message_details",call->{call.argument(0,99);throw new IllegalArgumentException("Module pre fixture");});
            invoke(nativeHooks.get(target),new Object[]{3},args->{check(args[0].equals(3),"Pre-failure restores args");return null;});
            a.close();
            a=s.modify(target,"message_details",call->{call.proceed();throw new IllegalArgumentException("Module post fixture");});
            AtomicInteger hostCalls=new AtomicInteger();invoke(nativeHooks.get(target),new Object[]{3},args->{hostCalls.incrementAndGet();return null;});
            check(hostCalls.get()==1,"Post failure cannot repeat native bind");a.close();
            a=s.modify(target,"message_details",call->{try {return call.proceed();}catch(Throwable swallowed){return null;}});
            try {invoke(nativeHooks.get(target),new Object[]{3},args->{throw nativeFailure;});throw new AssertionError("Swallowed host failure");}
            catch(Throwable error){check(error==nativeFailure,"Host failure cannot be swallowed by module callback");}a.close();
            a=s.modify(target,"message_details",call->null);hostCalls.set(0);int before=observed.get();
            invoke(nativeHooks.get(target),new Object[]{3},args->{hostCalls.incrementAndGet();return null;});
            check(hostCalls.get()==0&&observed.get()==before,"Short circuit skips host and success observers");a.close();
            b.close();
        }
    }
    private static void failures() throws Throwable {
        Method target=item();
        try(var s=new RuntimeServices(api(),ignored->{})) {
            var a=s.modify(target,"message_details",FeatureInvocation::proceed);
            rejects(()->s.modify(target,"message_details",FeatureInvocation::proceed));
            rejects(()->s.modify(target,"auto_transfer",FeatureInvocation::proceed));
            rejects(()->s.exclusiveModification(target,"script_plugins",FeatureInvocation::proceed));
            rejects(()->s.observe(target,"anti_recall",ignored->{}));
            rejects(()->s.scoped(target,"mention_extension"));
            a.close();released(s);
            attempts=0;failAt=1;
            try {s.modify(target,"message_details",FeatureInvocation::proceed);throw new AssertionError("Install failure");}
            catch(IllegalStateException expected){}finally{failAt=-1;}
            released(s);
            var quota=(ResourceBudget)field(s,RuntimeServices.class,"handles");
            var held=quota.reserve("message_details",32);
            rejects(()->s.modify(target,"message_details",FeatureInvocation::proceed));
            check(nativeHooks.isEmpty(),"Quota refusal does not install native hook");
            held.close();released(s);
        }
        AtomicBoolean failUnhook=new AtomicBoolean(true);var delegate=api();
        var fault=(XposedInterface)Proxy.newProxyInstance(LOADER,new Class<?>[]{XposedInterface.class},(self,event,args)-> {
            Object builder=event.invoke(delegate,args);
            return Proxy.newProxyInstance(LOADER,new Class<?>[]{XposedInterface.HookBuilder.class},(proxy,operation,values)-> {
                Object result=operation.invoke(builder,values);if(!operation.getName().equals("intercept"))return proxy;
                return Proxy.newProxyInstance(LOADER,new Class<?>[]{XposedInterface.HookHandle.class},(handle,action,parameters)->{
                    if(action.getName().equals("unhook")&&failUnhook.compareAndSet(true,false))throw new IllegalStateException("Unhook fixture");return action.invoke(result,parameters);
                });
            });
        });
        try(var s=new RuntimeServices(fault,ignored->{})) {
            var a=s.modify(target,"message_details",FeatureInvocation::proceed);var old=nativeHooks.get(target);
            try{a.close();throw new AssertionError("Unhook failure");}catch(IllegalStateException expected){}
            check(nativeHooks.get(target)==old,"Failed unhook retains native handle");
            check(budget(s,RuntimeServices.class,"handles")>0,"Failed cleanup retains permits");
            rejects(()->s.modify(target,"anti_recall",FeatureInvocation::proceed));
            AtomicInteger host=new AtomicInteger();invoke(old,new Object[0],args->{host.incrementAndGet();return null;});check(host.get()==1,"Retiring callback is inert");
            a.close();a.close();released(s);
            var b=s.modify(target,"anti_recall",FeatureInvocation::proceed);b.close();released(s);
        }
        System.out.println("PASS immutable after, original host exception, module pre/post failure, short circuit, cross-entry conflicts, failed install/unhook and retry");
    }
    private static List<String> reverse(List<String> order){var result=new ArrayList<>(order);Collections.reverse(result);return result;}
    private static void threeOwners() throws Throwable {
        for(var order:List.of(List.of("message_details","swipe_quote","mention_extension"), List.of("mention_extension","swipe_quote","message_details"),
                List.of("swipe_quote","message_details","mention_extension"),List.of("swipe_quote","mention_extension","message_details"),
                List.of("message_details","mention_extension","swipe_quote"),List.of("mention_extension","message_details","swipe_quote"))) {
            for(var closing:List.of(order,reverse(order))) try(var s=new RuntimeServices(api(),ignored->{})) {
                var handles=new HashMap<String,AutoCloseable>();var events=new ArrayList<String>();Method target=full();
                for(String owner:order)handles.put(owner,s.modify(target,owner,call->{events.add(owner+"-before");var result=call.proceed();events.add(owner+"-after");return result;}));
                check(nativeHooks.size()==1,"Three consumers use one native hook");
                invoke(nativeHooks.get(target),new Object[]{3},args->{events.add("host");return null;});
                check(events.equals(List.of("message_details-before","swipe_quote-before","mention_extension-before","host","mention_extension-after","swipe_quote-after","message_details-after")),"Deterministic three-owner nesting");
                for(String owner:closing){handles.get(owner).close();events.clear();if(nativeHooks.containsKey(target)){
                    invoke(nativeHooks.get(target),new Object[]{3},args->{events.add("host");return null;});
                    check(events.stream().noneMatch(value->value.startsWith(owner+"-")),"Closed owner is inert");
                    check(events.stream().filter("host"::equals).count()==1,"Survivors execute host once");
                }}released(s);
            }
        }
        System.out.println("PASS swipe/details/mention all six installation orders, both close directions, one native hook and survivor isolation");
    }
    private static void textColorContract() throws Throwable {
        Method target = full();
        check(SharedChatBindings.accepts(target, "message_text_color"), "Message text colour exact full target");
        for (boolean colorFirst : new boolean[]{false, true})
            for (boolean colorClosesFirst : new boolean[]{false, true})
                try (var services = new RuntimeServices(api(), ignored -> {})) {
                    var events = new ArrayList<String>();
                    var details = (com.nice.mm.core.feature.FeatureInterceptor) call -> {
                        events.add("details-before"); Object result = call.proceed(); events.add("details-after"); return result;
                    };
                    var color = (com.nice.mm.core.feature.FeatureInterceptor) call -> {
                        events.add("color-before"); Object result = call.proceed(); events.add("color-after"); return result;
                    };
                    AutoCloseable first, second;
                    if (colorFirst) {
                        first = services.modify(target, "message_text_color", color);
                        second = services.modify(target, "message_details", details);
                    } else {
                        first = services.modify(target, "message_details", details);
                        second = services.modify(target, "message_text_color", color);
                    }
                    AutoCloseable colorLease = colorFirst ? first : second;
                    AutoCloseable detailsLease = colorFirst ? second : first;
                    check(nativeHooks.size() == 1, "Text colour shares one physical full hook");
                    invoke(nativeHooks.get(target), new Object[]{3}, args -> { events.add("host"); return null; });
                    check(events.equals(List.of("details-before", "color-before", "host", "color-after", "details-after")),
                            "Text colour preserves reviewed outer message-details order");
                    events.clear();
                    (colorClosesFirst ? colorLease : detailsLease).close();
                    check(nativeHooks.size() == 1, "Surviving text colour/details owner retains hook");
                    invoke(nativeHooks.get(target), new Object[]{3}, args -> { events.add("host"); return null; });
                    check(events.stream().filter("host"::equals).count() == 1, "Survivor executes host once");
                    (colorClosesFirst ? detailsLease : colorLease).close();
                    first.close(); second.close();
                    for (int cycle = 0; cycle < 20; cycle++) {
                        var lease = services.modify(target, "message_text_color", color);
                        lease.close();
                    }
                    released(services);
                }
        System.out.println("PASS message text colour exact full binding, details coexistence, both close orders and 20 reopen cycles");
    }

    private static void textColorSuccessObservers() throws Throwable {
        Method fullTarget = full();
        for (Method target : List.of(fullTarget, payload()))
        for (String related : target.equals(fullTarget)
                ? List.of("message_details", "mention_extension", "swipe_quote") : List.of("message_details"))
            for(boolean colorFirst:new boolean[]{false,true}) for(boolean colorCloseFirst:new boolean[]{false,true})
                try(var services=new RuntimeServices(api(),ignored->{})) {
                    int[] count={0,0};
                    var peer=(com.nice.mm.core.feature.FeatureInterceptor)call->{count[1]++;return call.proceed();};
                    AutoCloseable colorLease,peerLease;
                    if(colorFirst){colorLease=services.after(target,"message_text_color",call->count[0]++);peerLease=services.modify(target,related,peer);}
                    else{peerLease=services.modify(target,related,peer);colorLease=services.after(target,"message_text_color",call->count[0]++);}
                    for(int cycle=0;cycle<20;cycle++) invoke(nativeHooks.get(target),new Object[]{3},args->null);
                    check(count[0]==20 && count[1]==20,"Both consumers execute 20 successful bindings");
                    var nativeFailure=new IllegalStateException("native bind failure");
                    try{invoke(nativeHooks.get(target),new Object[]{3},args->{throw nativeFailure;});throw new AssertionError("native failure");}
                    catch(Throwable error){check(error==nativeFailure,"Original native failure survives colour/peer");}
                    check(count[0]==20,"Colour observes success only");
                    (colorCloseFirst?colorLease:peerLease).close();
                    invoke(nativeHooks.get(target),new Object[]{3},args->null);
                    check(colorCloseFirst?count[0]==20:count[0]==21,"Colour close/survivor independence");
                    (colorCloseFirst?peerLease:colorLease).close();released(services);
                    for(int reopen=0;reopen<20;reopen++) {
                        AutoCloseable c,p;
                        if(colorFirst){c=services.after(target,"message_text_color",call->count[0]++);p=services.modify(target,related,peer);}
                        else{p=services.modify(target,related,peer);c=services.after(target,"message_text_color",call->count[0]++);}
                        invoke(nativeHooks.get(target),new Object[]{3},args->null);
                        (colorCloseFirst?c:p).close();(colorCloseFirst?p:c).close();released(services);
                    }
                }
        System.out.println("PASS production success-only text-colour subscription on full/payload with applicable details/mention/swipe: both enable/close orders, 20 binds and 20 reopen cycles per combination, original native failure and zero residue");
    }

    public static void main(String[] args) throws Throwable {orders();semantics();failures();threeOwners();textColorContract();textColorSuccessObservers();}
}
