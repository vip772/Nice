package com.nice.mm.runtime;

import static com.nice.mm.runtime.PaymentInstallationBudgetChecks.*;
import static com.nice.mm.runtime.ForwardChecks.*;
import com.nice.mm.core.config.*;
import com.nice.mm.core.feature.*;
import com.nice.mm.core.lifecycle.ResourceBudget;
import com.nice.mm.runtime.plugin.*;
import android.view.*;
import android.os.Handler;
import java.lang.reflect.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import kotlin.Unit;

/** Production shared adapter and real PluginMenus/PluginOwner/BeanShell, with platform/native doubles. */
public final class ForwardSharedChecks {
    static final ClassLoader LOADER=ForwardSharedChecks.class.getClassLoader();
    static Method create() throws Exception{return com.tencent.mm.ui.chatting.viewitems.o0.class.getMethod("a",kj5.i4.class,View.class,ContextMenu.ContextMenuInfo.class);}
    static Method click() throws Exception{return com.tencent.mm.ui.chatting.viewitems.r0.class.getMethod("onMMMenuItemSelected",MenuItem.class,int.class);}
    static Method done() throws Exception{return com.tencent.mm.ui.transmit.MsgRetransmitUI.class.getMethod("i7",String.class);}
    interface Body{Object run(Object[] args)throws Throwable;}
    static Object dispatch(Method target,Object receiver,Object[] args,Body body)throws Throwable{
        var hook=nativeHooks.get(target);check(hook!=null,"Hook installed");int[] calls={0};
        var chain=(io.github.libxposed.api.XposedInterface.Chain)Proxy.newProxyInstance(LOADER,new Class<?>[]{io.github.libxposed.api.XposedInterface.Chain.class},(self,m,a)->switch(m.getName()){
            case "getThisObject"->receiver;case "getArgs"->Arrays.asList(args);
            case "proceed","proceedWith"->{check(++calls[0]==1,"Native once");yield body.run(a==null||a.length==0?args:(Object[])a[a.length-1]);}
            default->throw new AssertionError(m);});return hook.intercept(chain);
    }
    static void semantics()throws Throwable{
        for(Method target:List.of(create(),click(),done()))for(boolean forwardFirst:new boolean[]{false,true})for(boolean forwardCloses:new boolean[]{false,true}){
            String peer=target.equals(done())?"swipe_quote":"script_plugins";
            var errors=new ArrayList<Throwable>();try(var s=new RuntimeServices(api(),errors::add)){
                var events=new ArrayList<String>();
                FeatureInterceptor a=call->{events.add("forward-before");call.argument(0,"next");var result=call.proceed();events.add("forward-after");return result;};
                FeatureInterceptor b=call->{events.add("peer-before");check(call.argument(0).equals("next"),"Peer sees modified arguments");var result=call.proceed();events.add("peer-after");return result;};
                AutoCloseable forward,other;
                if(forwardFirst){forward=s.modify(target,"message_forward",a);other=s.exclusiveModification(target,peer,b);}
                else{other=s.exclusiveModification(target,peer,b);forward=s.modify(target,"message_forward",a);}
                check(nativeHooks.size()==1,"Shared native target");
                dispatch(target,new Object(),new Object[]{"old"},args->{check(args[0].equals("next"),"Host arguments visible");events.add("host");return null;});
                check(events.equals(List.of("forward-before","peer-before","host","peer-after","forward-after")),"Fixed ordering");
                (forwardCloses?forward:other).close();check(nativeHooks.size()==1,"Independent survivor");
                (forwardCloses?other:forward).close();
                for(int cycle=0;cycle<20;cycle++){forward=s.modify(target,"message_forward",call->null);other=s.modify(target,peer,FeatureInvocation::proceed);
                    AtomicInteger host=new AtomicInteger();dispatch(target,new Object(),new Object[]{"old"},args->{host.incrementAndGet();return null;});check(host.get()==0,"Short circuit skips peer and native");forward.close();other.close();}
                other=s.modify(target,peer,FeatureInvocation::proceed);
                forward=s.modify(target,"message_forward",call->{call.argument(0,"bad");throw new IllegalStateException("pre fixture");});
                dispatch(target,new Object(),new Object[]{"old"},args->{check(args[0].equals("old"),"Pre failure restores args");return null;});forward.close();
                forward=s.modify(target,"message_forward",call->{call.proceed();throw new IllegalStateException("post fixture");});AtomicInteger count=new AtomicInteger();
                dispatch(target,new Object(),new Object[]{"old"},args->{count.incrementAndGet();return null;});check(count.get()==1,"Post failure no second native");forward.close();
                forward=s.modify(target,"message_forward",FeatureInvocation::proceed);var failure=new IllegalArgumentException("host fixture");
                try{dispatch(target,new Object(),new Object[]{"old"},args->{throw failure;});throw new AssertionError("Expected native failure");}catch(Throwable actual){check(actual==failure,"Original native failure identity");}
                try{s.observe(target,"message_forward",ignored->{});throw new AssertionError("Cross entry conflict");}catch(RejectedExecutionException expected){}
                try{s.modify(target,"auto_transfer",FeatureInvocation::proceed);throw new AssertionError("Unreviewed owner");}catch(RejectedExecutionException expected){}
                forward.close();other.close();released(s);
            }
        }
        System.out.println("PASS all three shared forward targets, both install/close orders, 240 reopen cycles, fixed argument visibility/nesting, short circuit, native/pre/post exceptions and cross-entry conflict");
    }
    static final class MenuModel{
        final kj5.i4 menu=new kj5.i4(new android.app.Activity());
        final List<MenuItem> items=menu.d;
    }
    static void set(Object owner,String name,Object value)throws Exception{var f=owner.getClass().getDeclaredField(name);f.setAccessible(true);f.set(owner,value);}
    static void menuConsumers()throws Throwable{
        for(boolean forwardFirst:new boolean[]{false,true})for(boolean forwardCloses:new boolean[]{false,true})try(var s=new Session(true)){
            AtomicReference<PluginOwner> owner=new AtomicReference<>();AtomicReference<PluginMenus> menus=new AtomicReference<>();AtomicReference<AutoCloseable> registration=new AtomicReference<>();AtomicInteger actions=new AtomicInteger();
            var definition=FeatureDefinitions.all().stream().filter(d->d.id().equals("script_plugins")).findFirst().orElseThrow();
            s.registry.register(definition,c->{
                var worker=new PluginOwner(c,s.app,"forward_check",Path.of(System.getProperty("nice.install.files"),"plugin"),(id,state)->{});c.own(worker);owner.set(worker);
                var constructor=PluginMenus.class.getDeclaredConstructor(FeatureContext.class,ClassLoader.class,Runnable.class);constructor.setAccessible(true);var adapter=constructor.newInstance(c,LOADER,(Runnable)()->{});c.own(adapter);menus.set(adapter);
            });
            if(forwardFirst){s.enable();s.healthy();}
            s.values.put(ScriptPluginSettings.ENABLED.id(),true);s.apply();s.await();Handler.drain();check(owner.get()!=null && owner.get().active(),"Plugin installed "+s.registry.states()+" "+s.errors);
            var script=new HostScript("forward_check",LOADER,actions,()->owner.get().active());script.load("onAction(event) { nice.incrementAndGet(); }");set(owner.get(),"script",script);set(owner.get(),"state","RUNNING");
            owner.get().execute(()->{try{registration.set(menus.get().add(owner.get(),"插件操作","onAction"));}catch(Exception error){throw new RuntimeException(error);}}).get(3,TimeUnit.SECONDS);
            if(!forwardFirst)s.enable();s.healthy();check(nativeHooks.size()==4,"Real menu consumers share 2 targets, forward completion+scene remain");
            var model=new MenuModel();var view=new View(s.app);view.setTag(nativeText(10,1,"content"));AtomicInteger creates=new AtomicInteger();
            onUi(()->dispatch(create(),new com.tencent.mm.ui.chatting.viewitems.o0(),new Object[]{model.menu,view,null},args->{creates.incrementAndGet();return null;}));
            check(creates.get()==1&&model.items.size()==2,"Native once and both actual menu entries");
            MenuItem plugin=model.items.stream().filter(row->row.getItemId()!=0x48434657).findFirst().orElseThrow();AtomicInteger nativeClicks=new AtomicInteger();
            onUi(()->dispatch(click(),new com.tencent.mm.ui.chatting.viewitems.r0(),new Object[]{plugin,0},args->{nativeClicks.incrementAndGet();return null;}));
            owner.get().execute(()->{}).get(3,TimeUnit.SECONDS);check(actions.get()==1&&nativeClicks.get()==0,"Real plugin menu invokes real interpreter once");
            onUi(()->dispatch(click(),new com.tencent.mm.ui.chatting.viewitems.r0(),new Object[]{item(1),0},args->{nativeClicks.incrementAndGet();return null;}));check(nativeClicks.get()==1,"Native unowned click preserved");
            s.values.put(forwardCloses?MessageForwardSettings.CHAT_ENABLED.id():ScriptPluginSettings.ENABLED.id(),false);s.apply();s.await();Handler.drain();
            check(nativeHooks.size()==(forwardCloses?2:4),"Independent consumer close");
            if(forwardCloses){
                model.items.clear();onUi(()->dispatch(create(),new com.tencent.mm.ui.chatting.viewitems.o0(),new Object[]{model.menu,view,null},args->null));check(model.items.size()==1,"Plugin survives forward close");
                onUi(()->dispatch(click(),new com.tencent.mm.ui.chatting.viewitems.r0(),new Object[]{model.items.get(0),0},args->{throw new AssertionError("Plugin click entered native");}));owner.get().execute(()->{}).get(3,TimeUnit.SECONDS);check(actions.get()==2,"Plugin still operational");
            }else{
                model.items.clear();onUi(()->dispatch(create(),new com.tencent.mm.ui.chatting.viewitems.o0(),new Object[]{model.menu,view,null},args->null));check(model.items.size()==1&&model.items.get(0).getItemId()==0x48434657,"Forward survives plugin close");
            }
        }
        System.out.println("PASS actual PluginMenus plus forward installers, real PluginOwner/BeanShell callbacks, both enable/close orders, native menu/click once and surviving feature behavior");
    }
    static void editMessageCompatibility() throws Throwable {
        for (Method target : List.of(create(), click())) {
            for (boolean editFirst : new boolean[] {false, true}) {
                for (boolean editClosesFirst : new boolean[] {false, true}) {
                    var errors = new ArrayList<Throwable>();
                    try (var services = new RuntimeServices(api(), errors::add)) {
                        var events = new ArrayList<String>();
                        FeatureInterceptor edit = call -> { events.add("edit-before"); Object result = call.proceed(); events.add("edit-after"); return result; };
                        FeatureInterceptor forward = call -> { events.add("forward-before"); Object result = call.proceed(); events.add("forward-after"); return result; };
                        AutoCloseable editHandle, forwardHandle;
                        if (editFirst) { editHandle = services.modify(target, "edit_message", edit); forwardHandle = services.modify(target, "message_forward", forward); }
                        else { forwardHandle = services.modify(target, "message_forward", forward); editHandle = services.modify(target, "edit_message", edit); }
                        check(nativeHooks.size() == 1, "edit and forwarding share the single native menu target");
                        dispatch(target, new Object(), new Object[]{new Object(), new Object(), new Object()}, args -> { events.add("host"); return null; });
                        check(events.equals(List.of("forward-before", "edit-before", "host", "edit-after", "forward-after")), "fixed forwarding/edit chain and native once: " + events);
                        (editClosesFirst ? editHandle : forwardHandle).close();
                        events.clear();
                        dispatch(target, new Object(), new Object[]{new Object(), new Object(), new Object()}, args -> { events.add("host"); return null; });
                        check(events.size() == 3 && events.contains("host"), "surviving owner remains operational");
                        (editClosesFirst ? forwardHandle : editHandle).close();
                        released(services);
                        check(errors.isEmpty(), "no shared edit/forward errors");
                    }
                }
            }
        }
        System.out.println("PASS edit-message/forward shared context-menu targets, both registration and close orders, one native call and survivor behavior");
    }
    public static void main(String[] args)throws Throwable{semantics();menuConsumers();editMessageCompatibility();}
}
