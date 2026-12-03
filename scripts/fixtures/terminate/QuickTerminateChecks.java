package com.nice.mm.runtime;

import android.app.Application;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.util.SparseArray;
import com.nice.mm.core.config.ConfigSchema;
import com.nice.mm.core.feature.*;
import com.nice.mm.runtime.features.terminate.QuickTerminateFeature;
import com.tencent.mm.ui.*;
import io.github.libxposed.api.XposedInterface;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;
import static com.nice.mm.runtime.PaymentInstallationBudgetChecks.*;
import static com.nice.mm.runtime.GameEmojiChecks.check;

/** Production registry/menu adapter. Platform queue, native Hook and process bodies are doubles. */
public final class QuickTerminateChecks {
    static final Method SHOW, CLICK, RENDER;
    static {try {
        RENDER = rg.class.getDeclaredMethod("getView", int.class, android.view.View.class, android.view.ViewGroup.class);
        SHOW = com.tencent.mm.ui.tools.hd.class.getDeclaredMethod("d", int.class);
        CLICK = wg.class.getDeclaredMethod("onItemClick", android.widget.AdapterView.class, android.view.View.class, int.class, long.class);
    } catch(Exception e){throw new ExceptionInInitializerError(e);}}
    static Object invoke(Method target, Object receiver, Object... args) throws Throwable {
        return invokeHook(nativeHooks.get(target),target,receiver,args);
    }
    static Object invokeHook(XposedInterface.Hooker hook,Method target,Object receiver,Object...args)throws Throwable {
        int[] proceeds={0};
        var chain=(XposedInterface.Chain)Proxy.newProxyInstance(QuickTerminateChecks.class.getClassLoader(),
            new Class<?>[]{XposedInterface.Chain.class},(self,method,values)->switch(method.getName()) {
                case "getThisObject" -> receiver;
                case "getArgs" -> Arrays.asList(args);
                case "proceed", "proceedWith" -> {
                    check(++proceeds[0]==1,"Host executes at most once");
                    Object actualReceiver=method.getName().equals("proceedWith")?values[0]:receiver;
                    Object[] actualArgs=values==null||values.length==0
                        ||(method.getName().equals("proceedWith")&&values.length==1)
                        ?args:(Object[])values[values.length-1];
                    try{yield target.invoke(actualReceiver,actualArgs);}
                    catch(InvocationTargetException e){throw e.getCause();}
                }
                default -> throw new AssertionError(method);
            });
        if(hook!=null)return hook.intercept(chain);
        try{return target.invoke(receiver,args);}catch(InvocationTargetException e){throw e.getCause();}
    }
    static void onMain(Method target,Object receiver,Object... args) {
        Looper.onMain(()->{try{invoke(target,receiver,args);}catch(RuntimeException|Error e){throw e;}catch(Throwable e){throw new AssertionError(e);}});
    }
    static void show(wg menu){onMain(SHOW,menu,0);}
    static void click(wg menu,int position){onMain(CLICK,menu,null,null,position,0L);}
    static android.view.View render(rg adapter,int position,android.view.View previous){
        final Object[] result={null};
        Looper.onMain(()->{try{result[0]=invoke(RENDER,adapter,position,previous,null);}catch(RuntimeException|Error e){throw e;}catch(Throwable e){throw new AssertionError(e);}});
        return (android.view.View)result[0];
    }
    static android.widget.ImageView icon(android.view.View row){return (android.widget.ImageView)row.findViewById(0x7f0a38f8);}
    static SparseArray<tg> original(){var items=new SparseArray<tg>();items.put(0,new tg(new ug(10,"扫一扫","",1,0)));items.put(1,new tg(new ug(20,"收付款","",2,0)));return items;}
    static final class Session implements AutoCloseable {
        final Application app=new Application();final List<Throwable> errors=new CopyOnWriteArrayList<>();
        final RuntimeServices services;final FeatureRegistry registry;
        final Map<String,Object> values=new HashMap<>(ConfigSchema.standard().defaults());FeatureContext context;
        Session() throws Exception{this(api());}
        Session(XposedInterface api)throws Exception{
            services=new RuntimeServices(api,errors::add);registry=new FeatureRegistry(ConfigSchema.standard(),services,"com.tencent.mm",errors::add);
            var definition=FeatureDefinitions.all().stream().filter(d->d.id().equals(QuickTerminateSettings.ID)).findFirst().orElseThrow();
            registry.register(definition,c->{context=c;QuickTerminateFeature.install(c,app);});
            Process.kills=0;Process.lastPid=0;Process.failing=false;Process.returns=false;Process.beforeReturn=null;
        }
        void apply(){registry.apply(values,3180);}
        void enabled(boolean enabled){values.put(QuickTerminateSettings.ENABLED.id(),enabled);for(int i=0;i<3;i++){apply();Handler.drain();}}
        public void close()throws Exception{registry.close();Handler.drain();registry.close();services.close();released(services);
            check(budget(services,RuntimeServices.class,"ownedHandles")==0&&Handler.pending()==0,"No owned cleanup or queued work");}
    }
    static void behavior()throws Exception{
        try(var s=new Session()){
            s.apply();check(nativeHooks.isEmpty(),"Default disabled");s.enabled(true);check(s.errors.isEmpty()&&nativeHooks.size()==3,"Two modifying and one successful-render targets");
            check(budget(s.services,RuntimeServices.class,"handles")==7&&budget(s.services,RuntimeServices.class,"ownedHandles")==1,"Four feature subscriptions/owner plus two shared modifying physical handles and one observation / one owned");
            var shared=original();var menu=new wg(shared);show(menu);
            check(menu.s!=shared&&shared.size()==2&&menu.s.size()==3,"Copy-on-write leaves dynamic host config unchanged");
            var row=menu.s.get(2);check(row.b.a.equals("一键强停")&&row.b.b==android.R.drawable.ic_lock_power_off,"Native title and power resource");
            show(menu);check(menu.s.size()==3&&menu.s.get(2)==row,"Repeated show idempotent");click(menu,0);
            check(menu.clicks==1&&menu.lastId==10&&Process.kills==0,"Ordinary host action once");
            Process.failing=true;click(menu,2);Process.failing=false;s.errors.clear();
            check(Process.kills==1&&Process.lastPid==3180&&menu.dismisses==1&&menu.clicks==1,"Dismiss before current pid kill; no host action");
            menu.s=shared;show(menu);check(shared.size()==2&&menu.s.size()==3,"HomeUI rebuild reattaches without polluting shared array");
            var foreign=new tg(new ug(30,"Other","",3,0));menu.s.put(3,foreign);
            s.enabled(false);check(menu.s.size()==3&&menu.s.get(2)==foreign&&menu.r.changes>0,"Close removes only owned row and compacts appended row");
            check(nativeHooks.isEmpty()&&s.errors.isEmpty(),"Independent close");
            s.enabled(true);show(menu);int attemptsBefore=attempts;s.values.put(ConfigSchema.LOGGING_ENABLED.id(),true);s.apply();check(attempts==attemptsBefore,"Unrelated config preserves hooks");
        }
        System.out.println("PASS native menu copy/rebuild/idempotence, real identity click, ordinary passthrough, dismiss/current pid, independent close and measured 4 owner + 3 shared physical / 1 owned handles");
    }
    static void rendering()throws Exception{
        try(var s=new Session()){
            var disabled=new wg(original());render(disabled.r,0,null);
            check(nativeHooks.isEmpty(),"Default-off installs no render hook");s.enabled(true);
            var menu=new wg(original());show(menu);var normal=render(menu.r,0,null);var white=render(menu.r,2,normal);
            check(normal!=white&&menu.r.renders==2,"3180 render ignores convertView and creates a fresh row once per call");
            var power=icon(white);check(power.getImageTintList().getDefaultColor()==android.graphics.Color.WHITE
                &&power.mode==android.graphics.PorterDuff.Mode.SRC_IN&&power.filter==-1
                &&power.filterMode==android.graphics.PorterDuff.Mode.SRC_IN&&power.getDrawable().mutated
                &&power.getDrawable().tint()==-1,"Owned power icon is explicitly white on isolated drawable and ImageView tint/filter");
            check(((android.widget.TextView)white.findViewById(0x7f0a6b08)).getText().toString().equals("一键强停"),"Title is not recolored/replaced");
            check(icon(normal).getImageTintList()==null&&icon(normal).getDrawable().tint()==0xff222222
                &&android.widget.ImageView.SHARED.tint==0xff222222,"Ordinary icon and shared drawable constant state unchanged");
            var next=render(menu.r,1,white);check(next!=white&&icon(next).getImageTintList()==null
                &&icon(next).getDrawable().tint()==0xff222222,"Ordinary row following owned row has no leaked white state");
            var other=new wg(menu.s);check(icon(render(other.r,2,null)).getImageTintList()==null,"Shared array on unrelated helper cannot acquire tint ownership");
            var alternate=new rg(menu);check(icon(render(alternate,2,null)).getImageTintList()==null,"Foreign adapter cannot acquire current helper identity");
            var owned=menu.s.get(2);menu.s.put(2,new tg(new ug(owned.b.c,"一键强停","",0,0)));
            check(icon(render(menu.r,2,null)).getImageTintList()==null,"Same ID and title without owned row identity cannot tint");menu.s.put(2,owned);
            menu.r.failRender=true;int before=menu.r.renders;
            try{render(menu.r,2,null);throw new AssertionError("Host render failure expected");}catch(IllegalStateException expected){}
            check(menu.r.renders==before+1,"Host render exception propagated without retry");menu.r.failRender=false;
            menu.r.omitIcon=true;check(render(menu.r,2,null).findViewById(0x7f0a38f8)==null,"Missing icon preserves host result");menu.r.omitIcon=false;
            menu.r.wrongIcon=true;check(!(render(menu.r,2,null).findViewById(0x7f0a38f8) instanceof android.widget.ImageView),"Unexpected icon view type unchanged");menu.r.wrongIcon=false;
            menu.r.nullDrawable=true;check(icon(render(menu.r,2,null)).getDrawable()==null,"Missing drawable unchanged");menu.r.nullDrawable=false;
            menu.r.failTint=true;before=menu.r.renders;var failedTint=render(menu.r,2,null);
            check(failedTint!=null&&menu.r.renders==before+1&&s.errors.size()==1,"Tint failure returns host row once and is reported");
            check(icon(render(menu.r,0,null)).getImageTintList()==null,"Tint failure does not affect an ordinary row");
            menu.r.failTint=false;s.errors.clear();
            var late=nativeHooks.get(RENDER);s.enabled(false);
            final Object[] stale={null};Looper.onMain(()->{try{stale[0]=invokeHook(late,RENDER,menu.r,0,white,null);}catch(Throwable e){throw new AssertionError(e);}});
            check(icon((android.view.View)stale[0]).getImageTintList()==null,"Closed-generation render callback is inert");
            for(int cycle=0;cycle<20;cycle++){s.enabled(true);menu.s=original();show(menu);check(icon(render(menu.r,2,null)).filter==-1,"White across repeat enable/rebuild");s.enabled(false);check(icon(render(menu.r,0,null)).getImageTintList()==null,"Disable releases render tint");}
            check(s.errors.isEmpty(),"Rendering has no errors");
        }
        try(var s=new Session()){
            var reserved=s.services.modify(RENDER,GameEmojiSettings.ID,call->call.proceed());s.values.put(QuickTerminateSettings.ENABLED.id(),true);s.apply();Handler.drain();
            check(s.registry.states().get(QuickTerminateSettings.ID).equals("FAILED")&&nativeHooks.size()==1,"New render observer refuses existing modify owner and rolls back both menu hooks");
            reserved.close();s.errors.clear();s.enabled(true);boolean refused=false;
            try{s.services.modify(RENDER,GameEmojiSettings.ID,call->call.proceed());}catch(java.util.concurrent.RejectedExecutionException expected){refused=true;}
            check(refused&&nativeHooks.size()==3,"Reverse render modification conflict leaves three native handles unchanged");
        }
        System.out.println("PASS owned-row white tint, isolated drawable/shared state, normal/foreign/spoof/missing rows, fresh-row reuse, host failure, closed callback, 20 render cycles and reverse render conflicts");
    }
    static void safetyAndBounds()throws Exception{
        try(var s=new Session()){
            s.enabled(true);var menu=new wg(original());show(menu);var owned=menu.s.get(2);
            menu.s.put(2,new tg(new ug(owned.b.c,"一键强停","",0,0)));click(menu,2);
            check(Process.kills==0&&menu.clicks==1,"Same private ID/title without row identity cannot terminate");
            s.enabled(false);s.enabled(true);menu=new wg(original());show(menu);menu.failDismiss=true;click(menu,2);
            check(Process.kills==0&&menu.clicks==0&&s.errors.size()==1,"Dismiss failure never kills or calls host");s.errors.clear();
            menu.failDismiss=false;Process.failing=true;click(menu,2);Process.failing=false;
            check(menu.clicks==0,"Kill failure never routes private ID into host");
            s.enabled(false);s.enabled(true);menu=new wg(original());menu.failShow=true;
            try{show(menu);throw new AssertionError("Host exception expected");}catch(IllegalStateException expected){}
            check(menu.shows==1,"Host show exception propagates without retry");
            var other=new com.tencent.mm.ui.tools.hd();onMain(SHOW,other,0);check(other.shows==1,"Other base-class menu unaffected");
            s.enabled(false);s.enabled(true);var retained=new ArrayList<wg>();
            for(int i=0;i<4;i++){var m=new wg(original());retained.add(m);show(m);check(m.s.size()==3,"Four weak menu slots");}
            var excess=new wg(original());show(excess);check(excess.s.size()==2&&excess.shows==1,"Capacity rejection preserves host menu");
            s.errors.clear();for(int cycle=0;cycle<20;cycle++){s.enabled(false);s.enabled(true);var m=retained.get(0);m.s=original();show(m);check(m.s.size()==3,"Twenty reopen cycles");}
            s.enabled(false);s.enabled(true);var oversized=original();for(int i=2;i<32;i++)oversized.put(i,new tg(new ug(i,"host","",0,0)));
            var large=new wg(oversized);show(large);check(large.s==oversized&&large.shows==1,"32-item bound refuses module row only");s.errors.clear();
        }
        System.out.println("PASS identity spoof refusal, dismiss/kill failures, 4-menu/32-item limits and 20 enable/disable cycles");
    }
    static void supportAndConflicts()throws Exception{
        try(var s=new Session()){
            s.values.put(QuickTerminateSettings.ENABLED.id(),true);s.registry.apply(s.values,3181);
            check(nativeHooks.isEmpty()&&s.registry.states().get(QuickTerminateSettings.ID).equals("UNSUPPORTED"),"Unverified host version fails closed");
            s.enabled(true);var menu=new wg(original());menu.s.put(4,new tg(new ug(40,"gapped","",0,0)));show(menu);
            check(menu.s.size()==3&&menu.shows==1,"Unsupported sparse positions preserve host data");s.errors.clear();
            var collision=new wg(original());collision.s.put(2,new tg(new ug(-0x4e494345,"foreign","",0,0)));show(collision);
            check(collision.s.size()==3&&s.errors.size()==0,"ID collision refuses duplicate; per-generation error bounded");
        }
        try(var s=new Session()){
            var reserved=s.services.modify(SHOW,GameEmojiSettings.ID,call->call.proceed());s.values.put(QuickTerminateSettings.ENABLED.id(),true);s.apply();Handler.drain();
            check(s.registry.states().get(QuickTerminateSettings.ID).equals("FAILED")&&nativeHooks.size()==1,"Existing modifying owner cannot be overwritten");
            reserved.close();s.errors.clear();s.enabled(true);check(nativeHooks.size()==3,"Conflict retry after real release");
            boolean refused=false;try{s.services.observe(SHOW,GameEmojiSettings.ID,method->{});}catch(java.util.concurrent.RejectedExecutionException expected){refused=true;}
            check(refused&&nativeHooks.size()==3,"Other management entrance rejects new target conflict");
        }
        System.out.println("PASS unsupported host version, gapped arrays/ID collisions, existing modifying ownership and reverse observation conflict refusal");
    }
    static void partialInstallationAndUnhook()throws Exception{
        final XposedInterface delegate=api();var installing=new wg(original());
        XposedInterface boundary=(XposedInterface)Proxy.newProxyInstance(QuickTerminateChecks.class.getClassLoader(),new Class<?>[]{XposedInterface.class},(self,operation,args)->{
            Object builder=operation.invoke(delegate,args);Object target=args[0];
            return Proxy.newProxyInstance(QuickTerminateChecks.class.getClassLoader(),new Class<?>[]{XposedInterface.HookBuilder.class},(owner,method,values)->{
                if(!method.getName().equals("intercept")){method.invoke(builder,values);return owner;}
                if(target.equals(RENDER)){show(installing);check(installing.s.size()==2,"Menu remains inert until final render observation installs");throw new IllegalStateException("third installation failure fixture");}
                return method.invoke(builder,values);
            });
        });
        try(var session=new Session(boundary)){
            session.values.put(QuickTerminateSettings.ENABLED.id(),true);session.apply();Handler.drain();
            check(nativeHooks.isEmpty()&&installing.s.size()==2,"Partial installation never exposes a dead action");
        }
        for(Method failingTarget:new Method[]{CLICK,RENDER}){
        var failUnhook=new java.util.concurrent.atomic.AtomicBoolean(true);final XposedInterface nativeApi=api();
        XposedInterface failing=(XposedInterface)Proxy.newProxyInstance(QuickTerminateChecks.class.getClassLoader(),new Class<?>[]{XposedInterface.class},(self,operation,args)->{
            Object builder=operation.invoke(nativeApi,args);Object target=args[0];
            return Proxy.newProxyInstance(QuickTerminateChecks.class.getClassLoader(),new Class<?>[]{XposedInterface.HookBuilder.class},(owner,method,values)->{
                if(!method.getName().equals("intercept")){method.invoke(builder,values);return owner;}
                Object handle=method.invoke(builder,values);
                return Proxy.newProxyInstance(QuickTerminateChecks.class.getClassLoader(),new Class<?>[]{XposedInterface.HookHandle.class},(h,event,parameters)->{
                    if(event.getName().equals("unhook")&&target.equals(failingTarget)&&failUnhook.compareAndSet(true,false))throw new IllegalStateException("unhook fixture");
                    return event.invoke(handle,parameters);
                });
            });
        });
        try(var session=new Session(failing)){
            session.enabled(true);var menu=new wg(original());show(menu);session.values.put(QuickTerminateSettings.ENABLED.id(),false);session.apply();Handler.drain();
            check(nativeHooks.size()==1&&budget(session.services,RuntimeServices.class,"handles")>=1,"Unhook failure keeps native target charged");
            click(menu,0);check(menu.clicks==1&&Process.kills==0,"Closed generation retained native callback is inert");
            session.apply();Handler.drain();session.apply();check(nativeHooks.isEmpty()&&menu.s.size()==2,"Unhook cleanup explicit retry succeeds");
        }
        }
        System.out.println("PASS in-flight partial installation remains inert, modifying/render-observer unhook failure retains quota and closed callback/retry");
    }
    static void cleanupAndFailures()throws Exception{
        for(int position=1;position<=3;position++)try(var s=new Session()){
            s.values.put(QuickTerminateSettings.ENABLED.id(),true);failAt=attempts+position;
            try{s.apply();}finally{failAt=-1;}
            check(s.registry.states().get(QuickTerminateSettings.ID).equals("FAILED")&&nativeHooks.isEmpty(),"Each physical installation failure rolls back");
            Handler.drain();check(s.errors.size()==1,"Physical install failure recorded once");s.errors.clear();s.enabled(false);s.enabled(true);check(nativeHooks.size()==3,"Retry installs");
        }finally{failAt=-1;}
        try(var s=new Session()){
            s.enabled(true);var menu=new wg(original());show(menu);
            var stale=nativeHooks.get(CLICK);s.values.put(QuickTerminateSettings.ENABLED.id(),false);s.apply();
            check(Handler.pending()==1&&budget(s.services,RuntimeServices.class,"ownedHandles")==1,"Async main cleanup retains owned permit");
            s.values.put(QuickTerminateSettings.ENABLED.id(),true);s.apply();check(nativeHooks.isEmpty(),"Re-enable waits for deferred detach");
            Handler.drain();s.apply();check(menu.s.size()==2&&nativeHooks.size()==3,"Drain then retry new generation");
            menu.r.failing=true;show(menu);s.values.put(QuickTerminateSettings.ENABLED.id(),false);s.apply();Handler.drain();
            check(budget(s.services,RuntimeServices.class,"ownedHandles")==1,"Failed refresh retains owner for retry");menu.r.failing=false;s.apply();Handler.drain();s.apply();
            check(budget(s.services,RuntimeServices.class,"ownedHandles")==0,"Refresh retry releases permit");
            s.enabled(true);show(menu);Handler.rejecting=true;s.values.put(QuickTerminateSettings.ENABLED.id(),false);s.apply();Handler.rejecting=false;
            check(budget(s.services,RuntimeServices.class,"ownedHandles")==1,"Platform post rejection retains cleanup");
            s.apply();Handler.drain();s.apply();check(menu.s.size()==2&&nativeHooks.isEmpty(),"Post rejection cleanup retries");
            int kills=Process.kills,clicks=menu.clicks;
            Looper.onMain(()->{try{invokeHook(stale,CLICK,menu,null,null,0,0L);}catch(Throwable e){throw new AssertionError(e);}});
            check(Process.kills==kills&&menu.clicks==clicks+1,"Late old callback passes ordinary action once, cannot terminate");
        }
        System.out.println("PASS all three installation failures/retry, deferred-close charged permits, re-enable gating, refresh failure and platform refusal retry");
    }
    static void exitFallback()throws Exception{
        try(var s=new Session()){
            s.enabled(true);var menu=new wg(original());show(menu);Process.returns=true;
            Process.beforeReturn=()->{check(menu.dismisses==1&&Process.lastPid==3180,"Dismiss before fallback");System.out.println("FALLBACK_KILL_RETURNED");};
            click(menu,2);throw new AssertionError("System.exit did not terminate forked JVM");
        }
    }
    public static void main(String[] args)throws Exception{
        if(args.length>0&&args[0].equals("exit-fallback")){exitFallback();return;}
        behavior();rendering();safetyAndBounds();supportAndConflicts();partialInstallationAndUnhook();cleanupAndFailures();
    }
}
