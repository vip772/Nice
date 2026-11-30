package com.nice.mm.runtime;

import android.app.Activity;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.view.View;
import android.view.WindowInsets;
import com.nice.mm.core.config.ConfigSchema;
import com.nice.mm.core.feature.*;
import com.nice.mm.core.lifecycle.ResourceBudget;
import com.nice.mm.runtime.host.floating.FloatingListPadding;
import com.nice.mm.runtime.host.floating.FloatingMutationLedger;
import com.nice.mm.runtime.host.floating.FloatingReparentPolicy;
import com.nice.mm.runtime.host.floating.FloatingStatusBarInsets;
import com.nice.mm.runtime.host.monet.MonetSurfaceHandoff;
import com.nice.mm.runtime.host.monet.MonetHandoffBatchChecks;
import io.github.libxposed.api.XposedInterface;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import kotlin.Unit;

/** Production managers/ledger under explicit native-chain and Android JVM doubles. */
public final class FloatingRuntimeChecks {
    static final String H="floating_chat_header", F="floating_chat_footer", I="four_page_immersive", S="swipe_quote",
            G="floating_group_statistics", T="input_hint";
    static final Map<Executable,XposedInterface.Hooker> hooks=new HashMap<>();
    static Executable failInstall;
    static boolean failClose;
    static final List<Method> targets=new ArrayList<>();
    static void check(boolean yes,String why){if(!yes)throw new AssertionError(why);}
    static Object proxy(Class<?> type,InvocationHandler body){return Proxy.newProxyInstance(type.getClassLoader(),new Class<?>[]{type},body);}
    static XposedInterface api(){return (XposedInterface)proxy(XposedInterface.class,(p,m,a)->{
        if(!m.getName().equals("hook"))throw new UnsupportedOperationException(m.getName());
        Executable target=(Executable)a[0];
        return proxy(XposedInterface.HookBuilder.class,(b,op,v)->{
            if(!op.getName().equals("intercept"))return b;
            if(target.equals(failInstall))throw new IllegalStateException("install fixture");
            check(hooks.putIfAbsent(target,(XposedInterface.Hooker)v[0])==null,"one physical hook");
            return proxy(XposedInterface.HookHandle.class,(h,close,ignored)->{
                if(close.getName().equals("unhook")){
                    if(failClose)throw new IllegalStateException("close fixture");
                    hooks.remove(target);
                }
                return close.getName().equals("getExecutable")?target:null;
            });
        });
    });}
    static FeatureDefinition definition(String id){return FeatureDefinitions.all().stream().filter(d->d.id().equals(id)).findFirst().orElseThrow();}
    static String enabled(String id){return switch(id){case H->FloatingChatHeaderSettings.ENABLED.id();case F->FloatingChatFooterSettings.ENABLED.id();case I->ImmersiveSettings.ENABLE.id();case G->FloatingGroupStatisticsSettings.ENABLED.id();case T->InputHintSettings.ENABLED.id();default->SwipeQuoteSettings.QUOTE_ENABLED.id();};}
    static final class Case implements AutoCloseable {
        final List<Throwable> errors=new ArrayList<>();
        final RuntimeServices services=new RuntimeServices(api(),errors::add);
        final ConfigSchema schema=ConfigSchema.standard();
        final FeatureRegistry registry=new FeatureRegistry(schema,services,"com.tencent.mm",errors::add);
        final Map<String,Object> values=new HashMap<>(schema.defaults());
        final Map<String,Integer> calls=new HashMap<>();
        final Map<String,FeatureContext> contexts=new HashMap<>();
        Case(List<String> order,boolean bindings){
            check(hooks.isEmpty(),"previous native handles retired");
            for(String id:order)registry.register(definition(id),context->{
                contexts.put(id,context);
                if(bindings)for(Method target:targets)if(SharedFloatingTargets.accepts(target,id)){
                    if(id.equals(H)||id.equals(F)||id.equals(G))context.modify(target,call->{
                        Object result=call.proceed();
                        calls.merge(id,1,Integer::sum);
                        return result;
                    });
                    else context.after(target,call->{
                        try{call.proceed();throw new AssertionError("read-only observer");}
                        catch(UnsupportedOperationException expected){}
                        catch(Throwable failure){throw new AssertionError(failure);}
                        calls.merge(id,1,Integer::sum);
                    });
                }
            });
        }
        void set(String id,boolean value){values.put(enabled(id),value);registry.apply(values,3180L);}
        void all(boolean value){for(String id:contexts.keySet())values.put(enabled(id),value);registry.apply(values,3180L);}
        int count(String id){return calls.getOrDefault(id,0);}
        void empty()throws Exception{
            Field field=RuntimeServices.class.getDeclaredField("handles");field.setAccessible(true);
            check(((ResourceBudget)field.get(services)).used()==0,"all subscription/physical/owned permits released");
            check(hooks.isEmpty(),"no native residue");
        }
        public void close(){registry.close();Handler.drain();registry.close();services.close();}
    }
    static void invoke(XposedInterface.Hooker hook,Method method,AtomicInteger nativeCalls,RuntimeException failure)throws Throwable{
        List<Object> input=new ArrayList<>();
        for(Class<?> type:method.getParameterTypes())input.add(type==boolean.class?false:type==int.class?3:null);
        Object result=method.getReturnType()==boolean.class?Boolean.TRUE:null;
        XposedInterface.Chain chain=(XposedInterface.Chain)proxy(XposedInterface.Chain.class,(p,m,a)->switch(m.getName()){
            case "getThisObject"->null;
            case "getArgs"->input;
            case "getExecutable"->method;
            case "proceed","proceedWith"->{nativeCalls.incrementAndGet();if(failure!=null)throw failure;yield result;}
            default->throw new UnsupportedOperationException(m.getName());
        });
        check(Objects.equals(hook.intercept(chain),result),"host result preserved");
    }
    static void bindings()throws Throwable{
        for(List<String> order:List.of(List.of(H,F,I,S,G,T),List.of(T,G,S,I,F,H))){
            try(Case c=new Case(order,true)){
                for(String id:order)c.set(id,true);
                check(hooks.size()==3,"all six reviewed consumers share three exact targets");
                for(int round=0;round<20;round++){
                    AtomicInteger nativeCalls=new AtomicInteger();
                    for(Method target:targets)invoke(hooks.get(target),target,nativeCalls,null);
                    check(nativeCalls.get()==3,"host executes exactly once per operation");
                    int before=c.count(H);RuntimeException host=new IllegalStateException("host fixture");
                    try{invoke(hooks.get(targets.get(0)),targets.get(0),nativeCalls,host);throw new AssertionError("host failure swallowed");}
                    catch(RuntimeException actual){check(actual==host,"host exception identity");}
                    check(c.count(H)==before,"no success mutation on failed host");
                    for(String id:order)c.set(id,false);
                    c.empty();
                    for(String id:order)c.set(id,true);
                }
                int footerBefore=c.count(F);c.set(H,false);
                AtomicInteger calls=new AtomicInteger();invoke(hooks.get(targets.get(0)),targets.get(0),calls,null);
                check(c.count(F)==footerBefore+1,"header close preserves footer");
                for(String id:order)c.set(id,false);c.empty();
            }
        }
        for(Method target:targets){
            failInstall=target;
            try(Case c=new Case(List.of(H,F),true)){
                c.set(H,true);check(!"ENABLED".equals(c.registry.states().get(H)),"required install failure visible");
                failInstall=null;c.set(H,false);c.empty();
            }finally{failInstall=null;}
        }
        try(Case c=new Case(List.of(H),true)){
            c.set(H,true);failClose=true;c.set(H,false);
            check(!hooks.isEmpty(),"unhook failure retains target reservation");
            AtomicInteger calls=new AtomicInteger();int before=c.count(H);
            invoke(hooks.get(targets.get(0)),targets.get(0),calls,null);
            check(c.count(H)==before&&calls.get()==1,"closed callback passes through");
            failClose=false;c.set(H,false);c.empty();
        }finally{failClose=false;}
        check(!SharedFloatingTargets.accepts(targets.get(0),"monet_color"),"unknown owner refused");
        Method detached=Class.forName("com.tencent.mm.pluginsdk.ui.chat.ChatFooter").getMethod("onDetachedFromWindow");
        check(!SharedFloatingTargets.accepts(detached,H),"unreviewed method refused");
        System.out.println("PASS shared production managers: all six direct owners (header/footer/immersive/swipe/statistics/hint), both orders, 40 cycles, exactly-once host, exception/late/installation/unhook boundaries");
    }
    static void mutate(FloatingMutationLedger ledger,View view,Runnable action){ledger.mutate(view,()->{action.run();return Unit.INSTANCE;});}
    static void ledger()throws Throwable{
        try(Case c=new Case(List.of(H,F),false)){
            c.set(H,true);c.set(F,true);
            for(boolean headerFirst:List.of(true,false)){
                FloatingMutationLedger h=new FloatingMutationLedger(c.contexts.get(H),512),f=new FloatingMutationLedger(c.contexts.get(F),512);
                View view=new View(new android.content.Context());view.setPadding(1,2,3,4);
                mutate(h,view,()->view.setPadding(1,20,3,4));mutate(f,view,()->view.setPadding(1,20,3,40));
                if(headerFirst){h.close();check(view.getPaddingTop()==2&&view.getPaddingBottom()==40,"independent padding edges");f.close();}
                else{f.close();check(view.getPaddingTop()==20&&view.getPaddingBottom()==4,"reverse padding edges");h.close();}
                check(view.getPaddingTop()==2&&view.getPaddingBottom()==4,"full padding restoration");
                Activity activity=new Activity();var window=activity.getWindow();h=new FloatingMutationLedger(c.contexts.get(H),512);f=new FloatingMutationLedger(c.contexts.get(F),512);
                h.edgeToEdge(window);f.edgeToEdge(window);
                h.close();check(!window.decorFitsSystemWindows(),"equal second claim retains edge-to-edge");f.close();
                check(window.decorFitsSystemWindows()&&window.getDecorView().getSystemUiVisibility()==0,"last window claimant restores original");
            }
            View equal=new View(new android.content.Context());var base=new android.graphics.drawable.Drawable();var skin=new android.graphics.drawable.Drawable();equal.setBackground(base);
            var one=new FloatingMutationLedger(c.contexts.get(H),512);var two=new FloatingMutationLedger(c.contexts.get(F),512);
            one.background(equal,()->{equal.setBackground(skin);return Unit.INSTANCE;});
            two.background(equal,()->{equal.setBackground(skin);return Unit.INSTANCE;});
            one.close();check(equal.getBackground()==skin,"equal background claim survives first owner");two.close();check(equal.getBackground()==base,"last background claim restores original");
            View view=new View(new android.content.Context());FloatingMutationLedger h=new FloatingMutationLedger(c.contexts.get(H),512);
            mutate(h,view,()->view.setAlpha(.3f));view.setAlpha(.8f);h.close();check(view.getAlpha()==.8f,"native later write retained");
            View broken=new View(new android.content.Context());var original=new android.graphics.drawable.Drawable();broken.setBackground(original);
            h=new FloatingMutationLedger(c.contexts.get(H),512);FloatingMutationLedger saved=h;
            h.background(broken,()->{broken.setBackground(new android.graphics.drawable.Drawable());return Unit.INSTANCE;});
            broken.failBackground=true;try{h.close();throw new AssertionError("restore failure swallowed");}catch(IllegalStateException expected){}
            check(!h.cleanupComplete(),"failed restoration not complete");broken.failBackground=false;h.close();check(h.cleanupComplete()&&broken.getBackground()==original,"restore retry and exact original background");
            FloatingMutationLedger batch=new FloatingMutationLedger(c.contexts.get(H),64);List<View> retained=new ArrayList<>();
            for(int i=0;i<50;i++){View v=new View(new android.content.Context());retained.add(v);mutate(batch,v,()->v.setAlpha(.2f));}
            batch.close();check(!batch.cleanupComplete(),"cleanup yields after bounded batch");Handler.drain();check(batch.cleanupComplete(),"bounded cleanup finishes");
            for(View v:retained)check(v.getAlpha()==1f,"all batched views restored");
            try{mutate(batch,view,()->view.setAlpha(0f));throw new AssertionError("late mutation admitted");}catch(IllegalStateException expected){}
        }
        System.out.println("PASS real restoration ledger: independent edges, equal window claims, native later writes, failed cleanup retry, bounded batches and late callbacks");
    }
    static final class PartialRestoreView extends View {
        boolean failBefore, failAfter;
        PartialRestoreView(){super(new android.content.Context());}
        @Override public void setAlpha(float value){
            if(failBefore)throw new IllegalStateException("restore before write fixture");
            super.setAlpha(value);
            if(failAfter)throw new IllegalStateException("restore after write fixture");
        }
        @Override public void setBackground(Drawable value){
            if(failBefore)throw new IllegalStateException("restore before write fixture");
            super.setBackground(value);
            if(failAfter)throw new IllegalStateException("restore after write fixture");
        }
    }
    static void layeredRestoreRetry(){
        try(Case c=new Case(List.of(H,F),false)){
            c.set(H,true);c.set(F,true);
            for(boolean background:new boolean[]{false,true}) for(boolean after:new boolean[]{false,true})
                for(boolean nativeLater:new boolean[]{false,true}){
                    PartialRestoreView view=new PartialRestoreView();
                    Drawable original=new Drawable(),lowerColor=new Drawable(),upperColor=new Drawable(),hostColor=new Drawable();
                    view.setBackground(original);
                    FloatingMutationLedger lower=new FloatingMutationLedger(c.contexts.get(F),16);
                    FloatingMutationLedger upper=new FloatingMutationLedger(c.contexts.get(H),16);
                    if(background){
                        lower.background(view,()->{view.setBackground(lowerColor);return Unit.INSTANCE;});
                        upper.background(view,()->{view.setBackground(upperColor);return Unit.INSTANCE;});
                    }else{
                        mutate(lower,view,()->view.setAlpha(.3f));mutate(upper,view,()->view.setAlpha(.6f));
                    }
                    view.failBefore=!after;view.failAfter=after;
                    try{upper.close();throw new AssertionError("layered restore failure swallowed");}
                    catch(IllegalStateException expected){}
                    check(!upper.cleanupComplete(),"partial top restore retains exact cleanup debt");
                    view.failBefore=view.failAfter=false;
                    if(nativeLater){if(background)view.setBackground(hostColor);else view.setAlpha(.8f);}
                    upper.close();
                    check(upper.cleanupComplete(),"partial top restore explicit retry completes");
                    check(background?view.getBackground()==(nativeLater?hostColor:lowerColor):view.getAlpha()==(nativeLater?.8f:.3f),
                            "top restore retry preserves remaining layer or later host write");
                    lower.close();
                    check(lower.cleanupComplete() && (background?view.getBackground()==(nativeLater?hostColor:original):view.getAlpha()==(nativeLater?.8f:1f)),
                            "lower owner retains its native restore baseline after top setter before/after-write failure");
                }
        }
        System.out.println("PASS layered ledger restore before/after-write failure retries: scalar/reference layers and later native writes");
    }
    static MonetSurfaceHandoff.BackgroundRestore restoreBinding(View view,Drawable applied,Drawable[] baseline){
        return (target,previous,next)->{
            if(target!=view||view.getBackground()!=applied||baseline[0]!=previous)return false;
            baseline[0]=next;return true;
        };
    }
    static final class FailingStatusWindow extends android.view.Window {
        boolean fail;
        FailingStatusWindow(Activity activity){super(activity);}
        @Override public void setStatusBarColor(int value){
            if(fail)throw new IllegalStateException("status setter fixture");
            super.setStatusBarColor(value);
        }
    }
    static void statusLedgerRetry(){
        try(Case c=new Case(List.of(H),false)){
            c.set(H,true);Activity activity=new Activity();
            FailingStatusWindow window=new FailingStatusWindow(activity);window.setStatusBarColor(55);
            FloatingMutationLedger ledger=new FloatingMutationLedger(c.contexts.get(H),32);
            ledger.transparentStatusBar(window);window.fail=true;
            try{ledger.close();throw new AssertionError("status cleanup failure swallowed");}
            catch(IllegalStateException expected){}
            check(!ledger.cleanupComplete() && activity.getWindow().getDecorView().getTag(0x7e0f4e42)!=null,
                    "failed status restoration retains ledger debt and Monet suspension");
            window.fail=false;ledger.close();
            check(ledger.cleanupComplete() && window.getStatusBarColor()==55 &&
                            activity.getWindow().getDecorView().getTag(0x7e0f4e42)==null,
                    "status close retry restores original then releases Monet claim");
        }
        System.out.println("PASS actual status ledger cleanup retry retains Monet reservation until restoration succeeds");
    }
    static void immersiveBackgroundHandoff(){
        try(Case c=new Case(List.of(H,F),false)){
            c.set(H,true);c.set(F,true);
            final Drawable native1=new Drawable(),floating1=new Drawable(),immersive1=new Drawable();
            final View view1=new View(new android.content.Context());view1.setBackground(native1);
            final FloatingMutationLedger footer1=new FloatingMutationLedger(c.contexts.get(F),16);
            footer1.background(view1,()->{view1.setBackground(floating1);return Unit.INSTANCE;});
            Drawable[] baseline1={floating1};MonetSurfaceHandoff.suspendBackground(view1);
            var binding1=restoreBinding(view1,immersive1,baseline1);MonetSurfaceHandoff.bindBackgroundRestore(view1,binding1);
            view1.setBackground(immersive1);footer1.close();
            check(view1.getBackground()==immersive1&&baseline1[0]==native1,"footer close rebases immersive baseline without overwriting marker");
            MonetSurfaceHandoff.unbindBackgroundRestore(view1,binding1);
            view1.setBackground(baseline1[0]);MonetSurfaceHandoff.resumeBackground(view1);
            check(view1.getBackground()==native1,"footer-first close does not resurrect retired card background");

            final Drawable native2=new Drawable(),floating2=new Drawable(),immersive2=new Drawable();
            final View view2=new View(new android.content.Context());view2.setBackground(native2);
            final FloatingMutationLedger footer2=new FloatingMutationLedger(c.contexts.get(F),16);
            footer2.background(view2,()->{view2.setBackground(floating2);return Unit.INSTANCE;});
            Drawable[] baseline2={floating2};MonetSurfaceHandoff.suspendBackground(view2);
            var binding2=restoreBinding(view2,immersive2,baseline2);MonetSurfaceHandoff.bindBackgroundRestore(view2,binding2);
            view2.setBackground(immersive2);MonetSurfaceHandoff.unbindBackgroundRestore(view2,binding2);
            view2.setBackground(baseline2[0]);MonetSurfaceHandoff.resumeBackground(view2);footer2.close();
            check(view2.getBackground()==native2,"immersive-first close leaves active footer to restore native baseline");

            final Drawable native3=new Drawable(),lower3=new Drawable(),upper3=new Drawable(),immersive3=new Drawable();
            final View view3=new View(new android.content.Context());view3.setBackground(native3);
            final FloatingMutationLedger header3=new FloatingMutationLedger(c.contexts.get(H),16);
            final FloatingMutationLedger footer3=new FloatingMutationLedger(c.contexts.get(F),16);
            header3.background(view3,()->{view3.setBackground(lower3);return Unit.INSTANCE;});
            footer3.background(view3,()->{view3.setBackground(upper3);return Unit.INSTANCE;});
            Drawable[] baseline3={upper3};MonetSurfaceHandoff.suspendBackground(view3);
            var binding3=restoreBinding(view3,immersive3,baseline3);MonetSurfaceHandoff.bindBackgroundRestore(view3,binding3);
            view3.setBackground(immersive3);footer3.close();
            check(baseline3[0]==lower3&&view3.getBackground()==immersive3,"retiring top footer preserves live lower header layer");
            MonetSurfaceHandoff.unbindBackgroundRestore(view3,binding3);
            view3.setBackground(baseline3[0]);MonetSurfaceHandoff.resumeBackground(view3);header3.close();
            check(view3.getBackground()==native3,"last floating layer restores original native background");
        }
        System.out.println("PASS floating/immersive background handoff: both close orders, retired-owner baseline and remaining floating layer");
    }
    static final class PaddingView extends View {
        boolean failPadding,failPaddingAfter;
        PaddingView(){super(new android.content.Context());}
        @Override public void setPadding(int l,int t,int r,int b){
            if(failPadding)throw new IllegalStateException("padding before write fixture");
            super.setPadding(l,t,r,b);
            if(failPaddingAfter)throw new IllegalStateException("padding after write fixture");
        }
    }
    static void padding(){
        for(boolean first:List.of(true,false)){
            Object h=new Object(),f=new Object();View v=new View(new android.content.Context());v.setPadding(1,2,3,7);
            for(int i=0;i<100;i++){FloatingListPadding.set(h,v,50);FloatingListPadding.set(f,v,70);}
            check(v.getPaddingBottom()==77,"shared overlap takes max, no growth");
            FloatingListPadding.release(first?h:f,v);check(v.getPaddingBottom()==(first?77:57),"remaining padding request retained");
            FloatingListPadding.release(first?f:h,v);check(v.getPaddingBottom()==7,"last padding owner restores native");
            FloatingListPadding.set(h,v,30);v.setPadding(1,2,3,99);FloatingListPadding.release(h,v);check(v.getPaddingBottom()==99,"native padding wins");
        }
        Object owner=new Object(),other=new Object();PaddingView broken=new PaddingView();broken.setPadding(1,2,3,7);
        FloatingListPadding.set(owner,broken,70);FloatingListPadding.set(other,broken,50);broken.failPadding=true;
        try{FloatingListPadding.release(owner,broken);throw new AssertionError("padding failure swallowed");}
        catch(IllegalStateException expected){}
        broken.failPadding=false;FloatingListPadding.release(owner,broken);
        check(broken.getPaddingBottom()==57,"failed release retains claim for retry and preserves remaining owner");
        FloatingListPadding.release(other,broken);check(broken.getPaddingBottom()==7,"retry restores final native padding");
        List<PaddingView> views=new ArrayList<>();
        for(int i=0;i<4;i++){PaddingView v=new PaddingView();v.setPadding(1,2,3,7);views.add(v);FloatingListPadding.set(owner,v,40);}
        views.get(1).failPadding=true;
        try{FloatingListPadding.release(owner);throw new AssertionError("batch padding failure swallowed");}
        catch(IllegalStateException expected){}
        for(int i=0;i<views.size();i++)check(views.get(i).getPaddingBottom()==(i==1?47:7),"batch release isolates failed list "+i);
        views.get(1).failPadding=false;FloatingListPadding.release(owner);
        for(PaddingView v:views)check(v.getPaddingBottom()==7,"batch retry restores retained list");
        System.out.println("PASS real floating/immersive padding coordinator: 200 stable updates, both close orders, native rebase, failed-release retry and batch isolation");
    }
    static void paddingPartialFailures(){
        for(boolean after:new boolean[]{false,true})for(boolean remaining:new boolean[]{false,true})
            for(boolean nativeLater:new boolean[]{false,true}){
                Object owner=new Object(),other=new Object();PaddingView view=new PaddingView();view.setPadding(1,2,3,7);
                FloatingListPadding.set(owner,view,70);if(remaining)FloatingListPadding.set(other,view,50);
                view.failPadding=!after;view.failPaddingAfter=after;
                try{FloatingListPadding.release(owner,view);throw new AssertionError("partial padding release failure swallowed");}
                catch(IllegalStateException expected){}
                view.failPadding=view.failPaddingAfter=false;
                if(nativeLater)view.setPadding(1,2,3,99);
                FloatingListPadding.release(owner,view);
                check(view.getPaddingBottom()==(nativeLater?99:remaining?57:7),"partial release retry preserves remaining owner or later native write");
                if(remaining){
                    if(!nativeLater)check(FloatingListPadding.set(other,view,50)==57,"remaining update must not rebase its own failed restore");
                    FloatingListPadding.release(other,view);
                }
                check(view.getPaddingBottom()==(nativeLater?99:7),"last owner restores native baseline after before/after padding failure");
            }
        for(boolean after:new boolean[]{false,true})for(boolean existing:new boolean[]{false,true})
            for(boolean retry:new boolean[]{false,true}){
                Object owner=new Object(),other=new Object();PaddingView view=new PaddingView();view.setPadding(1,2,3,7);
                FloatingListPadding.set(other,view,50);if(existing)FloatingListPadding.set(owner,view,20);
                view.failPadding=!after;view.failPaddingAfter=after;
                try{FloatingListPadding.set(owner,view,70);throw new AssertionError("partial padding set failure swallowed");}
                catch(IllegalStateException expected){}
                view.failPadding=view.failPaddingAfter=false;
                if(retry)check(FloatingListPadding.set(owner,view,70)==77,"set retry must not compound its own partial write");
                FloatingListPadding.release(owner,view);check(view.getPaddingBottom()==57,"failed set retains remaining owner's baseline");
                FloatingListPadding.release(other,view);check(view.getPaddingBottom()==7,"failed set then close restores original padding");
            }
        System.out.println("PASS padding before/after-write failures: 16 release/set scenarios, stable remaining owner, explicit retry/close and native later writes");
    }
    static void batchedHandoffRelease(){
        try(Case c=new Case(List.of(F),false)){
            c.set(F,true);
            FloatingMutationLedger ledger=new FloatingMutationLedger(c.contexts.get(F),128);
            MonetHandoffBatchChecks.Owner owner=new MonetHandoffBatchChecks.Owner();
            for(int i=0;i<60;i++){
                View view=new View(new android.content.Context());
                view.setBackground(new Drawable());MonetHandoffBatchChecks.bind(view,owner);
                ledger.background(view,()->{view.setBackground(new Drawable());return Unit.INSTANCE;});
            }
            int maximum=0,before=owner.refreshCount();ledger.close();
            maximum=Math.max(maximum,owner.refreshCount()-before);
            int turns=0;
            while(!ledger.cleanupComplete()&&turns++<40){
                before=owner.refreshCount();Handler.drainOne();
                maximum=Math.max(maximum,owner.refreshCount()-before);
            }
            check(ledger.cleanupComplete()&&owner.refreshCount()==60,"all handoffs release after bounded UI turns");
            check(maximum<=24,"at most 24 Monet refreshes per cleanup turn: "+maximum);
        }
        System.out.println("PASS Monet background handoff releases are bounded to 24 per cleanup turn");
    }
    static void policies(){
        check(FloatingReparentPolicy.shouldRestore(true,false,true,true),"restore from floating root");
        check(FloatingReparentPolicy.shouldRestore(false,true,true,false),"restore partial remove/add failure");
        check(!FloatingReparentPolicy.shouldRestore(false,true,true,true),"do not resurrect successfully-added host removal");
        check(!FloatingReparentPolicy.shouldRestore(false,false,true,true),"respect host move to a different parent");
        View view=new View(new android.content.Context());view.setRootWindowInsets(new WindowInsets(26,32));
        check(FloatingStatusBarInsets.top(view,27)==26&&FloatingStatusBarInsets.top(view,29)==26,"API 27-29 use legacy status-bar inset");
        check(FloatingStatusBarInsets.top(view,30)==32,"API 30+ use visibility-independent status-bar inset");
        check(FloatingStatusBarInsets.top(new View(new android.content.Context()),27)==0,"missing insets remain safe");
        System.out.println("PASS production floating restore policy and API 27-29/30+ status inset selection");
    }
    public static void main(String[] args)throws Throwable{
        Class<?> footer=Class.forName("com.tencent.mm.pluginsdk.ui.chat.ChatFooter"),layout=Class.forName("com.tencent.mm.pluginsdk.ui.chat.ChattingUILayout");
        targets.add(footer.getMethod("onAttachedToWindow"));targets.add(layout.getMethod("fitSystemWindows",android.graphics.Rect.class));
        targets.add(layout.getMethod("onLayout",boolean.class,int.class,int.class,int.class,int.class));
        check(targets.get(2).getDeclaringClass().getName().equals("com.tencent.mm.ui.KeyboardLinearLayout"),"native onLayout declaring owner matches 3180 DEX");
        check(SharedFloatingTargets.accepts(targets.get(2),H)&&SharedFloatingTargets.accepts(targets.get(2),I),"header and immersive share actual inherited layout target");
        check(!SharedFloatingTargets.accepts(targets.get(2),F),"footer cannot claim header-only layout target");
        com.nice.mm.runtime.host.WindowLayoutHandoffChecks.run();
        com.nice.mm.runtime.host.WindowStatusBarHandoffChecks.run();
        bindings();ledger();layeredRestoreRetry();statusLedgerRetry();immersiveBackgroundHandoff();padding();paddingPartialFailures();batchedHandoffRelease();policies();
    }
}
