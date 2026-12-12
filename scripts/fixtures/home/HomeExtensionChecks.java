package com.nice.mm.runtime;

import android.app.Application;
import android.content.ContentResolver;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.ListView;
import com.nice.mm.core.config.ConfigSchema;
import com.nice.mm.core.feature.*;
import com.nice.mm.core.host.HostCapabilities;
import com.nice.mm.runtime.features.home.HomeExtensionFeature;
import com.nice.mm.runtime.host.HostDirectory;
import com.nice.mm.runtime.host.HostDomains;
import com.nice.mm.runtime.host.home.HomeServices;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.*;
import static com.nice.mm.runtime.PaymentInstallationBudgetChecks.*;

/** Actual installers/ownership; platform queues, HTTP, database and native interception are doubles. */
public final class HomeExtensionChecks {
    static void check(boolean value,String message){if(!value)throw new AssertionError(message);}
    static final FeatureDefinition DEFINITION=FeatureDefinitions.all().stream().filter(d->d.id().equals(HomeExtensionSettings.ID)).findFirst().orElseThrow();
    static Object active()throws Exception{return field(null,HomeServices.class,"active");}
    static Object call(Object owner,String name,Object...args)throws Exception{
        Method selected=Arrays.stream(owner.getClass().getDeclaredMethods()).filter(m->(m.getName().equals(name)||m.getName().startsWith(name+"$"))&&m.getParameterCount()==args.length).findFirst().orElseThrow();
        selected.setAccessible(true);try{return selected.invoke(owner,args);}catch(InvocationTargetException e){if(e.getCause() instanceof Exception x)throw x;throw new AssertionError(e.getCause());}
    }
    static final class Session implements AutoCloseable {
        final Application app=new Application();final List<Throwable> errors=new CopyOnWriteArrayList<>();
        final RuntimeServices services;final FeatureRegistry registry;FeatureContext context;
        final Map<String,Object> values=new HashMap<>(ConfigSchema.standard().defaults());
        Session()throws Exception{
            services=new RuntimeServices(api(),errors::add);
            var capabilities=(HostCapabilities)field(services,RuntimeServices.class,"capabilities");
            capabilities.register(HostDomains.DIRECTORY,()->HostDirectory.class.getDeclaredConstructor().newInstance());
            registry=new FeatureRegistry(ConfigSchema.standard(),services,"com.tencent.mm",errors::add);
            registry.register(DEFINITION,c->{context=c;HomeExtensionFeature.install(c,app);});
            values.put(HomeExtensionSettings.CALENDAR.id(),false);values.put(HomeExtensionSettings.RECENT.id(),false);values.put(HomeExtensionSettings.AVATAR_ORBIT.id(),false);
        }
        void enable(boolean enabled)throws Exception{
            values.put(HomeExtensionSettings.ENABLED.id(),enabled);
            for(int i=0;i<100;i++){
                registry.apply(values,3180);Handler.drain();
                if(registry.states().get(HomeExtensionSettings.ID).equals(enabled?"ENABLED":"DISABLED"))return;
                Thread.sleep(2);
            }
            throw new AssertionError(registry.states()+" "+errors);
        }
        public void close()throws Exception{
            failAt=-1;failTarget=null;app.failUnregister=false;
            for(int i=0;i<100;i++){registry.close();Handler.drain();if(registry.states().values().stream().allMatch("DISABLED"::equals))break;Thread.sleep(2);}
            check(registry.states().values().stream().allMatch("DISABLED"::equals),"Deferred cleanup finished "+registry.states());
            services.close();released(services);check(active()==null&&app.callbacks()==0&&Handler.pending()==0,"No owner/listeners/queued main work");
        }
    }
    static void waitFor(java.util.function.BooleanSupplier ready)throws Exception{
        long until=System.nanoTime()+TimeUnit.SECONDS.toNanos(4);
        while(!ready.getAsBoolean()){Handler.drain();if(System.nanoTime()>until)throw new AssertionError("Timed work did not finish");Thread.sleep(2);}
    }
    static void lifecycle()throws Exception{
        try(var s=new Session()){
            s.enable(false);check(nativeHooks.isEmpty(),"Default off");s.enable(true);
            check(s.errors.isEmpty()&&nativeHooks.size()==3&&s.app.callbacks()==1,"Three shared observations and one lifecycle listener "+s.errors);
            FeatureContext old=s.context;Object previous=active();int installed=attempts;
            s.values.put(HomeExtensionSettings.GREETING.id(),"new greeting");s.registry.apply(s.values,3180);HomeServices.configure(s.values);Handler.drain();
            check(attempts==installed&&s.context==old,"Live config keeps installed targets");
            SharedPreferences prefs=(SharedPreferences)call(previous,"getPreferences");check(prefs.getString("greeting","").equals("new greeting"),"Live settings apply");
            s.enable(false);check(!old.isActive(),"Old callbacks invalidated");s.enable(true);check(active()!=previous,"Reopen gets a new owner");
            for(int i=0;i<20;i++){s.enable(false);check(nativeHooks.isEmpty(),"Each close removes hooks");s.enable(true);}
            check(s.errors.isEmpty(),"Repeated opens healthy "+s.errors);
        }
        System.out.println("PASS real homepage default-off, three shared observations, live settings, late generation and 20 full reopen/zero-residual cycles");
    }
    static void headers()throws Exception{
        try(var s=new Session()){
            s.enable(true);var activity=new android.app.Activity();activity.application=s.app;
            var list=new com.tencent.mm.ui.conversation.ConversationListView(activity);var adapter=new com.tencent.mm.ui.conversation.o2();
            Method set=ListView.class.getDeclaredMethod("setAdapter",android.widget.ListAdapter.class);
            QuickTerminateChecks.onMain(set,list,adapter);Handler.drain();
            check(list.headers==1&&adapter.observers.size()==1&&nativeHooks.size()==4,"One native header/observer and guarded row binding "+s.errors);
            QuickTerminateChecks.onMain(set,list,adapter);Handler.drain();check(list.headers==1&&adapter.observers.size()==1,"Repeated attachment idempotent");
            Method render=adapter.getClass().getDeclaredMethod("getView",int.class,View.class,android.view.ViewGroup.class);
            QuickTerminateChecks.onMain(render,adapter,0,list.owned.get(0),null);check(adapter.received==null&&adapter.calls==1,"Own header never recycled into host rows; host once");
            var ordinary=new View(activity);QuickTerminateChecks.onMain(render,adapter,0,ordinary,null);check(adapter.received==ordinary&&adapter.calls==2,"Ordinary row identity preserved");
            list.failRemove=true;s.values.put(HomeExtensionSettings.ENABLED.id(),false);s.registry.apply(s.values,3180);Handler.drain();s.registry.apply(s.values,3180);
            check(s.registry.states().get(HomeExtensionSettings.ID).equals("FAILED"),"Failed header removal retains cleanup ownership");
            list.failRemove=false;s.enable(false);check(list.headers==0&&adapter.observers.isEmpty(),"Retry removes only owned header and observer");
            s.errors.clear();
        }
        System.out.println("PASS inherited ListView hook identity, one header/observer, ordinary rows unchanged, host once, header removal failure charged and retried");
    }
    static void adapterTurnover()throws Exception{
        try(var s=new Session()){
            s.enable(true);var activity=new android.app.Activity();activity.application=s.app;
            var list=new com.tencent.mm.ui.conversation.ConversationListView(activity);
            Method set=ListView.class.getDeclaredMethod("setAdapter",android.widget.ListAdapter.class);
            var held=new ArrayList<com.tencent.mm.ui.conversation.o2>();
            for(int i=0;i<25;i++){
                var adapter=new com.tencent.mm.ui.conversation.o2();held.add(adapter);
                QuickTerminateChecks.onMain(set,list,adapter);Handler.drain();
                check(s.errors.isEmpty(),"replacement adapter must not abort owner at observer capacity: "+s.errors);
                check(list.headers==1&&adapter.observers.size()==1,"replacement keeps one header and current observer");
                check(held.stream().filter(a->!a.observers.isEmpty()).count()==1,"obsolete adapters unregister even when externally retained");
            }
            var second=new com.tencent.mm.ui.conversation.ConversationListView(activity);
            var shared=held.get(held.size()-1);QuickTerminateChecks.onMain(set,second,shared);Handler.drain();
            var next=new com.tencent.mm.ui.conversation.o2();QuickTerminateChecks.onMain(set,list,next);Handler.drain();
            check(shared.observers.size()==1&&next.observers.size()==1,"two current lists retain independent shares");
            QuickTerminateChecks.onMain(set,second,next);Handler.drain();
            check(shared.observers.isEmpty()&&next.observers.size()==1,"last current-list reference releases obsolete adapter only");
            Looper.onMain(()->List.copyOf(s.app.lifecycle).forEach(c->c.onActivityDestroyed(activity)));Handler.drain();
            check(next.observers.isEmpty(),"Activity destruction releases current adapter shares without another attach");
            s.enable(false);check(next.observers.isEmpty()&&held.stream().allMatch(a->a.observers.isEmpty()),"close unregisters every current observer");
        }
        System.out.println("PASS 25 real-owner adapter replacements with strongly retained old adapters, two-list sharing and independent final cleanup");
    }
    static void adapterObserverFailures()throws Exception{
        try(var s=new Session()){
            s.enable(true);var activity=new android.app.Activity();activity.application=s.app;
            var list=new com.tencent.mm.ui.conversation.ConversationListView(activity);
            var adapter=new com.tencent.mm.ui.conversation.o2();adapter.failObserverRegister=true;adapter.failObserverUnregister=true;
            Method set=ListView.class.getDeclaredMethod("setAdapter",android.widget.ListAdapter.class);
            QuickTerminateChecks.onMain(set,list,adapter);Handler.drain();s.registry.apply(s.values,3180);Handler.drain();
            check(s.registry.states().get(HomeExtensionSettings.ID).equals("FAILED")&&!adapter.observers.isEmpty(),
                    "register-then-throw and failed unregister preserve explicit failed owner and registered observer debt");
            check(active()!=null,"failed observer cleanup retains original runtime ownership");
            var lateObserver=adapter.observers.iterator().next();
            adapter.failObserverUnregister=false;s.enable(false);
            lateObserver.onChanged();
            check(Handler.pending()==0,"late observer after failed-owner shutdown cannot requeue inactive work");
            check(adapter.observers.isEmpty(),"explicit retry unregisters partially registered observer");s.errors.clear();
        }
        try(var s=new Session()){
            s.enable(true);var activity=new android.app.Activity();activity.application=s.app;
            var list=new com.tencent.mm.ui.conversation.ConversationListView(activity);
            var old=new com.tencent.mm.ui.conversation.o2();var replacement=new com.tencent.mm.ui.conversation.o2();
            Method set=ListView.class.getDeclaredMethod("setAdapter",android.widget.ListAdapter.class);
            QuickTerminateChecks.onMain(set,list,old);Handler.drain();old.failObserverUnregister=true;
            QuickTerminateChecks.onMain(set,list,replacement);Handler.drain();s.registry.apply(s.values,3180);Handler.drain();
            check(!old.observers.isEmpty()&&replacement.observers.isEmpty()&&active()!=null,
                    "failed stale unregister cannot consume another observer slot or hide cleanup debt");
            old.failObserverUnregister=false;s.enable(false);check(old.observers.isEmpty(),"turnover cleanup retry releases original observer");s.errors.clear();
        }
        System.out.println("PASS observer partial-registration rollback and stale-unregister failure retain owner until explicit successful retry");
    }
    static void nativeHomepageAdapter()throws Exception{
        try(var s=new Session()){
            s.enable(true);var activity=new android.app.Activity();activity.application=s.app;
            var list=new com.tencent.mm.ui.conversation.ConversationListView(activity);var adapter=new jo5.y0();
            Method set=ListView.class.getDeclaredMethod("setAdapter",android.widget.ListAdapter.class);
            Method attached=list.getClass().getDeclaredMethod("onAttachedToWindow");
            Method render=jo5.y0.class.getDeclaredMethod("getView",int.class,View.class,android.view.ViewGroup.class);
            Looper.onMain(()->adapter.Y(list));
            QuickTerminateChecks.onMain(attached,list);Handler.drain();
            if (!s.errors.isEmpty()) throw new AssertionError("Native homepage attachment failed", s.errors.get(0));
            check(list.headers==1&&adapter.observers.size()==1&&nativeHooks.size()==4&&s.errors.isEmpty(),
                    "Real 3180 MainUI jo5.y0.Y(ListView) path mounts homepage header: "+s.errors);
            var root=list.owned.get(0);
            QuickTerminateChecks.onMain(set,list,new android.widget.HeaderViewListAdapter(adapter));Handler.drain();
            check(list.headers==1&&list.owned.get(0)==root&&adapter.observers.size()==1&&nativeHooks.size()==4,
                    "Already wrapped native adapter reuses exact header, observer and physical hook");
            QuickTerminateChecks.onMain(render,adapter,0,root,null);
            check(adapter.received==null&&adapter.calls==1,"Native adapter rejects only own recycled header; host once");
            var ordinary=new View(activity);QuickTerminateChecks.onMain(render,adapter,0,ordinary,null);
            check(adapter.received==ordinary&&adapter.calls==2,"Native ordinary row and return identity preserved");
            var expected=new IllegalStateException("native getView failure");adapter.failure=expected;
            try{QuickTerminateChecks.onMain(render,adapter,0,ordinary,null);throw new AssertionError("Host exception expected");}
            catch(IllegalStateException actual){check(actual==expected&&adapter.calls==3,"Native getView exception identity preserved; no retry");}
            adapter.failure=null;
            for(int i=0;i<20;i++){
                s.enable(false);check(list.headers==0&&adapter.observers.isEmpty()&&nativeHooks.isEmpty(),"Native close removes own resources");
                s.enable(true);QuickTerminateChecks.onMain(attached,list);Handler.drain();
                check(list.headers==1&&adapter.observers.size()==1&&nativeHooks.size()==4,"Native 20 reopens stay bounded");
            }
            s.enable(false);check(s.errors.isEmpty(),"Native lifecycle has no feature failures "+s.errors);
        }
        try(var s=new Session()){
            s.enable(true);var activity=new android.app.Activity();activity.application=s.app;
            var list=new com.tencent.mm.ui.conversation.ConversationListView(activity);
            Method set=ListView.class.getDeclaredMethod("setAdapter",android.widget.ListAdapter.class);
            QuickTerminateChecks.onMain(set,list,new jo5.UnreviewedAdapter());Handler.drain();
            check(list.headers==0&&s.errors.stream().anyMatch(e->e instanceof IllegalStateException),"Unreviewed adapter still rejected before header attachment");
            s.enable(false);check(nativeHooks.isEmpty(),"Rejected adapter rolls back all homepage resources");s.errors.clear();
        }
        try(var s=new Session()){
            s.enable(true);var activity=new android.app.Activity();activity.application=s.app;
            var list=new com.tencent.mm.ui.conversation.ConversationListView(activity);var adapter=new jo5.y0();
            Method set=ListView.class.getDeclaredMethod("setAdapter",android.widget.ListAdapter.class);
            Method render=jo5.y0.class.getDeclaredMethod("getView",int.class,View.class,android.view.ViewGroup.class);
            failTarget=render;
            try{QuickTerminateChecks.onMain(set,list,adapter);Handler.drain();}finally{failTarget=null;}
            check(list.headers==0&&adapter.observers.isEmpty()&&!s.errors.isEmpty(),"Native getView install failure does not attach unguarded header");
            s.enable(false);check(nativeHooks.isEmpty(),"Native dynamic failure fully rolls back");s.errors.clear();
            s.enable(true);QuickTerminateChecks.onMain(set,list,adapter);Handler.drain();
            check(list.headers==1&&adapter.observers.size()==1&&s.errors.isEmpty(),"Native dynamic failure recovers on next enable");
        }
        System.out.println("PASS real 3180 jo5.y0 native binding, HeaderViewListAdapter unwrap/idempotence, own-header isolation, ordinary rows/exception identity, 20 reopens, unknown adapter rejection and dynamic installation failure/recovery");
    }
    static void photoCard()throws Exception{
        try(var s=new Session()){
            s.values.put(HomeExtensionSettings.PHOTO.id(),true);s.enable(true);
            var activity=new android.app.Activity();activity.application=s.app;
            var list=new com.tencent.mm.ui.conversation.ConversationListView(activity);var adapter=new jo5.y0();
            Method set=ListView.class.getDeclaredMethod("setAdapter",android.widget.ListAdapter.class);
            QuickTerminateChecks.onMain(set,list,adapter);Handler.drain();
            if(!s.errors.isEmpty())throw new AssertionError("Photo card render failed",s.errors.get(0));
            check(list.headers==1,"Photo card uses native list header");
            var root=(android.widget.LinearLayout)list.owned.get(0);
            check(root.getVisibility()==View.VISIBLE&&root.getChildCount()==1&&root.getChildAt(0) instanceof android.widget.TextView,
                    "Enabled photo card renders a visible placeholder without an attachment");
            check(((android.widget.TextView)root.getChildAt(0)).getText().toString().equals("请在首页扩展中添加照片或视频"),"Photo placeholder content");
            s.values.put(HomeExtensionSettings.PHOTO.id(),false);HomeServices.configure(s.values);Handler.drain();
            check(root.getVisibility()==View.GONE&&root.getChildCount()==0,"Disabled photo card hides the empty header");
            s.values.put(HomeExtensionSettings.PHOTO.id(),true);HomeServices.configure(s.values);Handler.drain();
            if(!s.errors.isEmpty())throw new AssertionError("Photo card re-render failed",s.errors.get(0));
            check(root.getVisibility()==View.VISIBLE&&root.getChildCount()==1,"Re-enabled photo card renders again");
        }
        System.out.println("PASS enabled photo card visible placeholder, live disable/hide and re-enable/render on the mounted native header");
    }
    static void persistence()throws Exception{
        try(var s=new Session()){
            s.enable(true);var prefs=(SharedPreferences)call(active(),"getPreferences");
            ContentResolver.home.clear();ContentResolver.homeWrites.set(0);ContentResolver.homeFail=true;
            prefs.edit().putString("greeting","first").apply();waitFor(()->ContentResolver.homeWrites.get()>0);Thread.sleep(20);
            ContentResolver.homeFail=false;prefs.edit().putString("greeting","latest").putInt("calendar_alpha",42).apply();
            waitFor(()->"latest".equals(ContentResolver.home.get("greeting"))&&Integer.valueOf(42).equals(ContentResolver.home.get("calendar_alpha")));
            Handler.drain();int done=ContentResolver.homeWrites.get();Thread.sleep(30);Handler.drain();check(done==ContentResolver.homeWrites.get(),"No idle write loop");
            s.errors.clear();
        }finally{ContentResolver.homeFail=false;}
        System.out.println("PASS production serial persistence retains failed batches, latest edit wins, complete batch and no idle write loop");
    }
    static void failures()throws Exception{
        for(int position=1;position<=3;position++)try(var s=new Session()){
            failAt=attempts+position;s.values.put(HomeExtensionSettings.ENABLED.id(),true);s.registry.apply(s.values,3180);Handler.drain();s.registry.close();Handler.drain();s.registry.close();
            check(nativeHooks.isEmpty()&&active()==null,"Each native observation failure rolls back resources");
            failAt=-1;s.errors.clear();s.enable(true);check(s.errors.isEmpty(),"Recovery opens cleanly");
        }
        try(var s=new Session()){
            s.enable(true);s.app.failUnregister=true;s.values.put(HomeExtensionSettings.ENABLED.id(),false);s.registry.apply(s.values,3180);Handler.drain();s.registry.apply(s.values,3180);
            check(s.registry.states().get(HomeExtensionSettings.ID).equals("FAILED")&&s.app.callbacks()==1,"Listener failure remains charged");
            s.app.failUnregister=false;s.errors.clear();s.enable(false);check(s.app.callbacks()==0,"Listener retry succeeds");
        }
        System.out.println("PASS all three physical observation install failures rollback/recovery and platform unregister failure retained/retried");
    }
    static void musicTicks()throws Exception{
        try(var s=new Session()){
            s.enable(true);Object music=call(active(),"getMusic");var seek=new android.widget.SeekBar(s.app);
            call(music,"bindSeek",seek,null,null);
            Looper.onMain(()->seek.attaches.forEach(listener->listener.onViewAttachedToWindow(seek)));Handler.drain();
            check(Handler.pending()==0,"Paused classic player has no idle progress polling");
            var playing=music.getClass().getDeclaredField("playing");playing.setAccessible(true);playing.setBoolean(music,true);call(music,"changed");Handler.drain();
            check(Handler.pending()==1,"Playing visible classic player schedules exactly one progress tick");
            seek.setVisibility(View.GONE);seek.getViewTreeObserver().scroll.forEach(listener->listener.onScrollChanged());Handler.expire();
            check(Handler.pending()==0,"Hidden player cancels repeated progress work");
            seek.setVisibility(View.VISIBLE);seek.getViewTreeObserver().scroll.forEach(listener->listener.onScrollChanged());Handler.drain();
            check(Handler.pending()==1,"Scrolling back into view resumes progress once");
            seek.windowFocus=false;seek.getViewTreeObserver().focus.forEach(listener->listener.onWindowFocusChanged(false));Handler.drain();
            check(Handler.pending()==0,"Focus loss stops idle wakeups");
            seek.windowFocus=true;seek.getViewTreeObserver().focus.forEach(listener->listener.onWindowFocusChanged(true));Handler.drain();
            check(Handler.pending()==1,"Focus return resumes playing progress");
            playing.setBoolean(music,false);call(music,"changed");Handler.drain();check(Handler.pending()==0,"Pause removes scheduled progress");
            seek.attaches.forEach(listener->listener.onViewDetachedFromWindow(seek));
            check(seek.getViewTreeObserver().focus.isEmpty()&&seek.getViewTreeObserver().scroll.isEmpty(),"Detach removes only own observers");
        }
        System.out.println("PASS production classic music progress: no paused/hidden/unfocused polling, visible/focus resume, one tick and detach observer cleanup");
    }
    static void locations()throws Exception{
        try(var s=new Session()){
            s.enable(true);Object owner=active();var manager=new android.location.LocationManager();var listener=new android.location.LocationListener(){};
            Looper.onMain(()->{try{call(owner,"trackLocation",manager,listener);}catch(Exception e){throw new RuntimeException(e);}});
            manager.failRemove=true;s.values.put(HomeExtensionSettings.ENABLED.id(),false);s.registry.apply(s.values,3180);Handler.drain();s.registry.apply(s.values,3180);
            check(s.registry.states().get(HomeExtensionSettings.ID).equals("FAILED")&&active()==owner,"Location cleanup failure preserves old owner");
            manager.failRemove=false;s.errors.clear();s.enable(false);check(manager.removals==1,"Failed location cleanup retried exactly once");
        }
        System.out.println("PASS location unregister failure retains generation, retry releases the original listener");
    }
    @FunctionalInterface interface CheckedAction { void run() throws Exception; }
    // HEAD retires qh0.p.C/x51.q.i provenance hooks (specified-mention review);
    // old + forward + game = 115, termination adds 3, home adds 3 (resume is shared).
    static void combinations()throws Exception{
        for(boolean homeFirst:new boolean[]{false,true})for(boolean homeClosesFirst:new boolean[]{false,true})try(var prior=new ForwardCombinationChecks.Session()){
            var registry=new FeatureRegistry(ConfigSchema.standard(),prior.services,"com.tencent.mm",prior.errors::add);
            registry.register(DEFINITION,c->HomeExtensionFeature.install(c,prior.app));
            var associated=new FeatureRegistry(ConfigSchema.standard(),prior.services,"com.tencent.mm",prior.errors::add);
            var game=FeatureDefinitions.all().stream().filter(d->d.id().equals(GameEmojiSettings.ID)).findFirst().orElseThrow();
            var terminate=FeatureDefinitions.all().stream().filter(d->d.id().equals(QuickTerminateSettings.ID)).findFirst().orElseThrow();
            associated.register(game,c->com.nice.mm.runtime.features.gameemoji.GameEmojiFeature.install(c,prior.app));
            associated.register(terminate,c->com.nice.mm.runtime.features.terminate.QuickTerminateFeature.install(c,prior.app));
            CheckedAction oldOn=()->{prior.old(true);prior.forward(true);prior.values.put(GameEmojiSettings.PICK_BEFORE_SEND.id(),true);prior.values.put(QuickTerminateSettings.ENABLED.id(),true);associated.apply(prior.values,3180);Handler.drain();};
            CheckedAction oldOff=()->{prior.values.put(GameEmojiSettings.PICK_BEFORE_SEND.id(),false);prior.values.put(QuickTerminateSettings.ENABLED.id(),false);associated.apply(prior.values,3180);Handler.drain();associated.apply(prior.values,3180);prior.forward(false);prior.old(false);};
            prior.old(false);prior.forward(false);prior.values.put(HomeExtensionSettings.CALENDAR.id(),false);prior.values.put(HomeExtensionSettings.RECENT.id(),false);
            var activity=new android.app.Activity();activity.application=prior.app;
            var list=new com.tencent.mm.ui.conversation.ConversationListView(activity);var adapter=new jo5.y0();
            Method set=ListView.class.getDeclaredMethod("setAdapter",android.widget.ListAdapter.class);
            Runnable on=()->{prior.values.put(HomeExtensionSettings.ENABLED.id(),true);registry.apply(prior.values,3180);Handler.drain();QuickTerminateChecks.onMain(set,list,adapter);Handler.drain();};
            Runnable off=()->{prior.values.put(HomeExtensionSettings.ENABLED.id(),false);registry.apply(prior.values,3180);Handler.drain();registry.apply(prior.values,3180);};
            if(homeFirst)on.run();else oldOn.run();var previous=new HashMap<>(nativeHooks);
            if(homeFirst)oldOn.run();else on.run();ForwardCombinationChecks.retain(previous);
            check(prior.errors.isEmpty()&&nativeHooks.size()==121&&list.headers==1&&adapter.observers.size()==1,"Existing118 + list2 + native jo5.y0 row guard + shared Activity resume: hooks="+nativeHooks.size()+", headers="+list.headers+", observers="+adapter.observers.size()+", errors="+prior.errors);
            if(homeClosesFirst)off.run();else oldOff.run();
            check(nativeHooks.size()==(homeClosesFirst?118:4),"First close leaves other graph");
            if(homeClosesFirst)oldOff.run();else off.run();check(nativeHooks.isEmpty(),"Both sides close to zero");
            for(int i=0;i<20;i++){on.run();oldOn.run();check(nativeHooks.size()==121,"Full graph opens");off.run();oldOff.run();check(nativeHooks.isEmpty()&&list.headers==0&&adapter.observers.isEmpty(),"Full mounted graph closes");}
            registry.close();associated.close();Handler.drain();registry.close();associated.close();
        }
        System.out.println("PASS homepage plus eleven related consumers including game/termination: 121 physical targets with native jo5.y0 header mounted, both enable/close orders and 80 full graph reopens with zero residual resources");
    }
    static void reverseFailures()throws Exception{
        try(var prior=new ForwardCombinationChecks.Session()){
            var registry=new FeatureRegistry(ConfigSchema.standard(),prior.services,"com.tencent.mm",prior.errors::add);
            registry.register(DEFINITION,c->HomeExtensionFeature.install(c,prior.app));
            prior.old(true);prior.forward(true);var existing=new HashMap<>(nativeHooks);
            failTarget=ListView.class.getDeclaredMethod("setAdapter",android.widget.ListAdapter.class);
            prior.values.put(HomeExtensionSettings.ENABLED.id(),true);
            try{registry.apply(prior.values,3180);Handler.drain();}finally{failTarget=null;}
            ForwardCombinationChecks.retain(existing);
            check(registry.states().get(HomeExtensionSettings.ID).equals("FAILED"),"Home install failure explicit with existing graph");
            prior.errors.clear();registry.apply(prior.values,3180);Handler.drain();
            check(registry.states().get(HomeExtensionSettings.ID).equals("ENABLED"),"Home recovery preserves old graph");
            prior.forward(false);prior.old(false);existing=new HashMap<>(nativeHooks);failAt=attempts+1;
            try{
                var configure=BalanceCoexistenceChecks.class.getDeclaredMethod("configure",Map.class,String.class,boolean.class);configure.setAccessible(true);
                for(String id:ForwardCombinationChecks.EXISTING)configure.invoke(null,prior.values,id,true);
                var old=(FeatureRegistry)field(prior.old,prior.old.getClass(),"registry");old.apply(prior.values,3180);
                check(old.states().values().stream().anyMatch("FAILED"::equals),"Existing failure explicit");
            }finally{failAt=-1;}
            ForwardCombinationChecks.retain(existing);check(registry.states().get(HomeExtensionSettings.ID).equals("ENABLED"),"Existing failure cannot disable home");
            prior.errors.clear();prior.old(true);registry.close();Handler.drain();registry.close();prior.forward(false);prior.old(false);
            check(nativeHooks.isEmpty()&&active()==null,"Reverse failure cleanup complete");
        }finally{failTarget=null;failAt=-1;}
        System.out.println("PASS homepage/existing reverse installation failure, retained physical handle identities and independent recovery/cleanup");
    }
    public static void main(String[]args)throws Exception{HomeQueueRejectionChecks.main(new String[0]);HomeSurfaceSharingChecks.run();SideOwnerChecks.run();com.nice.mm.runtime.host.home.HomeWeatherCredentialChecks.run();HomeAttachmentChecks.run();HomeDataChecks.run();lifecycle();headers();adapterTurnover();adapterObserverFailures();nativeHomepageAdapter();photoCard();persistence();failures();musicTicks();locations();combinations();reverseFailures();}
}