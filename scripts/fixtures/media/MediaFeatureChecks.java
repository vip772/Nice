package com.nice.mm.runtime;

import static com.nice.mm.runtime.PaymentInstallationBudgetChecks.*;
import android.app.Application;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import com.nice.mm.core.config.*;
import com.nice.mm.core.feature.*;
import com.nice.mm.core.host.HostCapabilities;
import com.nice.mm.core.lifecycle.SharedTasks;
import com.nice.mm.core.lifecycle.TaskOwner;
import com.nice.mm.runtime.features.media.*;
import com.nice.mm.runtime.host.HostDirectory;
import com.nice.mm.runtime.host.HostDomains;
import com.tencent.mm.plugin.gallery.ui.*;
import com.tencent.mm.plugin.gallery.model.GalleryItem$MediaItem;
import com.tencent.mm.ui.chatting.gallery.ImageGalleryUI;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.*;

/** Actual registry/installers/ownership; only Android and host method bodies are fixtures. */
public final class MediaFeatureChecks {
    public static final Application APP = new Application();
    public static final List<String> IDS = List.of("auto_cache","auto_original_image","auto_merge","auto_view_original");
    public static void check(boolean value,String label) { if(!value)throw new AssertionError(label); }
    public static boolean hasHook(Method method) { return nativeHooks.containsKey(method); }
    public static int hookCount() { return nativeHooks.size(); }
    private static int targetCount(String id) { return id.equals("auto_cache") ? 1 : 2; }
    public static final class Session implements AutoCloseable {
        public final List<Throwable> errors = new CopyOnWriteArrayList<>();
        public final RuntimeServices services = new RuntimeServices(api(),errors::add);
        public final ConfigSchema schema = ConfigSchema.standard();
        public final Map<String,Object> values = new HashMap<>(schema.defaults());
        public final FeatureRegistry registry = new FeatureRegistry(schema,services,"com.tencent.mm",errors::add);
        public final Map<String,FeatureContext> contexts = new HashMap<>();
        private final FeatureEnvironment environment;
        public int recoveries;
        public Session() throws Exception { this(null); }
        public Session(FeatureEnvironment environment) throws Exception {
            this.environment = environment;
            services.setRecovery(()->recoveries++);
            var capabilities=(HostCapabilities)field(services,RuntimeServices.class,"capabilities");
            capabilities.register(HostDomains.DIRECTORY,()->HostDirectory.class.getDeclaredConstructor().newInstance());
            for(var d:FeatureDefinitions.all())if(IDS.contains(d.id()))registry.register(d,c->{
                contexts.put(d.id(),c);
                switch(d.id()) {
                    case "auto_cache" -> AutoCacheFeature.install(c,APP);
                    case "auto_original_image" -> AutoOriginalImageFeature.install(c,APP);
                    case "auto_merge" -> AutoMergeFeature.install(c,APP);
                    case "auto_view_original" -> AutoViewOriginalFeature.install(c,APP);
                    default -> throw new AssertionError(d.id());
                }
            });
        }
        public void await() throws Exception {
            var shared=(SharedTasks)field(services,RuntimeServices.class,"tasks");
            long end=System.nanoTime()+TimeUnit.SECONDS.toNanos(5);
            while(true) {
                List<TaskOwner> owners;
                synchronized(shared){owners=((Map<?,?>)field(shared,shared.getClass(),"owners")).values().stream().map(v->(TaskOwner)v).toList();}
                if(owners.stream().allMatch(v->v.size()==0))return;
                check(System.nanoTime()<end,"Managed tasks must exit");Thread.sleep(1);
            }
        }
        public void apply() throws Exception {
            if(environment!=null){apply(environment);return;}
            registry.apply(values,3180);await();Handler.drain();registry.apply(values,3180);await();Handler.drain();
        }
        public void apply(FeatureEnvironment environment) throws Exception {
            registry.apply(values,environment);await();Handler.drain();registry.apply(values,environment);await();Handler.drain();
        }
        public void set(String id,boolean enabled) throws Exception { values.put(id+".enabled",enabled);apply(); }
        public void healthy() {
            check(errors.isEmpty(),"Unexpected errors "+errors+" states="+registry.states());
            for(String id:IDS)check(registry.states().get(id).equals(Boolean.TRUE.equals(values.get(id+".enabled"))?"ENABLED":"DISABLED"),"State "+id+registry.states());
        }
        public void close() throws Exception {
            registry.close();await();Handler.drain();registry.close();Handler.drain();registry.close();services.close();released(services);
            check(budget(services,RuntimeServices.class,"cacheBytes")==0,"Cache weight released");
            check(Handler.pending()==0,"Callbacks released");
        }
    }
    @FunctionalInterface public interface Body { Object run() throws Throwable; }
    public static Object invoke(Method method,Object receiver,Object[] args,Body body) throws Throwable {
        var hook=nativeHooks.get(method);check(hook!=null,"Target installed "+method);
        int[] calls={0};
        var chain=(io.github.libxposed.api.XposedInterface.Chain)Proxy.newProxyInstance(MediaFeatureChecks.class.getClassLoader(),new Class<?>[]{io.github.libxposed.api.XposedInterface.Chain.class},(self,event,values)->switch(event.getName()) {
            case "getArgs" -> Arrays.asList(args);
            case "getThisObject" -> receiver;
            case "proceed","proceedWith" -> {check(++calls[0]==1,"Host at most once");yield body.run();}
            default -> throw new AssertionError(event);
        });
        return hook.intercept(chain);
    }
    public static void mainThread(Body body) { Looper.onMain(()->{try{body.run();}catch(Throwable failure){throw new AssertionError(failure);}}); }
    private static void lifecycle() throws Exception {
        for(int a=0;a<IDS.size();a++)for(int b=a+1;b<IDS.size();b++)for(boolean reverse:new boolean[]{false,true})for(boolean closeReverse:new boolean[]{false,true})try(var s=new Session()) {
            String first=IDS.get(reverse?b:a),second=IDS.get(reverse?a:b);
            s.apply();s.healthy();check(nativeHooks.isEmpty(),"Default off");
            s.set(first,true);s.healthy();var previous=new HashMap<>(nativeHooks);
            s.set(second,true);s.healthy();previous.forEach((m,h)->check(nativeHooks.get(m)==h,"Existing native handle survives"));
            int installed=attempts;s.values.put(ConfigSchema.LOGGING_ENABLED.id(),true);s.apply();s.healthy();check(attempts==installed,"Unrelated config does not reinstall");
            s.set(closeReverse?second:first,false);s.healthy();check(nativeHooks.size()==targetCount(closeReverse?first:second),"Other function survives");
            s.set(closeReverse?first:second,false);s.healthy();check(nativeHooks.isEmpty(),"Pair cleanup");
        }
        try(var s=new Session()) {
            for(int cycle=0;cycle<20;cycle++) {
                for(String id:IDS)s.values.put(id+".enabled",true);s.apply();s.healthy();check(nativeHooks.size()==7,"Four real installers use seven physical targets");
                for(String id:IDS)s.values.put(id+".enabled",false);s.apply();s.healthy();check(nativeHooks.isEmpty(),"Full graph cleanup");
            }
            s.values.put(AutoCacheSettings.TYPE.id(),"media_pdf");s.set("auto_cache",true);var old=s.contexts.get("auto_cache");
            s.values.put(AutoCacheSettings.CHATS.id(),"wxid_only|room@chatroom");s.apply();s.healthy();check(old!=s.contexts.get("auto_cache")&&!old.isActive(),"Configuration replaces generation");
        }
        System.out.println("PASS four actual media installers: six pairs/both enable-close orders, 20 full reopen cycles, config reinstall, exact seven targets and zero residue");
    }
    private static void rollback() throws Exception {
        for(String id:IDS)for(int point=1;point<=targetCount(id);point++)try(var s=new Session()) {
            attempts=0;failAt=point;s.values.put(id+".enabled",true);
            try{s.registry.apply(s.values,3180);}finally{failAt=-1;}
            check(s.registry.states().get(id).equals("FAILED"),"Each hook install failure surfaces "+id+point);
            Handler.drain();s.registry.close();Handler.drain();s.registry.close();check(nativeHooks.isEmpty(),"Failed install releases resources");
            s.errors.clear();s.apply();s.healthy();
        }finally{failAt=-1;}
        System.out.println("PASS all seven media native installation failure points rollback and retry");
    }
    private static GalleryItem$MediaItem item(int type,String path) {var value=new GalleryItem$MediaItem(){public int getType(){return type;}};value.e=path;return value;}
    static void gallery(FeatureEnvironment environment) throws Exception {
        try(var s=new Session(environment)) {
            s.set("auto_original_image",true);s.set("auto_merge",true);s.healthy();
            var album=new AlbumPreviewUI();album.getIntent().putExtra("GalleryUI_ToUser","wxid_peer");
            var create=AlbumPreviewUI.class.getDeclaredMethod("onCreate",android.os.Bundle.class);
            mainThread(()->invoke(create,album,new Object[]{null},()->{album.onCreate(null);return null;}));
            check(album.created==1&&album.raw,"Raw extras visible before host create, missing source uses source default");
            var other=new AlbumPreviewUI();other.getIntent().putExtra("GalleryUI_ToUser","wxid_peer").putExtra("query_source_type",4);
            mainThread(()->invoke(create,other,new Object[]{null},()->{other.onCreate(null);return null;}));check(!other.raw,"Non-chat selection stays native");
            album.getIntent().putExtra("query_source_type",3);album.m.g.add(item(1,"a"));album.m.g.add(item(2,"b"));
            var task=new l93.c0$$f();task.d=album;var run=task.getClass().getDeclaredMethod("run");
            mainThread(()->invoke(run,task,new Object[0],()->{task.run();return null;}));check(!album.i2,"Two media not merged");
            album.m.g.add(item(1,"c"));mainThread(()->invoke(run,task,new Object[0],()->{task.run();return null;}));
            check(album.i2&&album.k2.isChecked()&&album.j2.clicks==1,"Native merge click updates checkbox and send state");
            mainThread(()->invoke(run,task,new Object[0],()->{task.run();return null;}));check(album.j2.clicks==1,"Already merged not toggled off");
            var preview=new ImagePreviewUI();preview.getIntent().putExtra("query_source_type",3).putExtra("GalleryUI_ToUser","room@chatroom");
            preview.n.addAll(List.of(item(1,"a"),item(2,"b"),item(1,"c"),item(3,"voice")));preview.m.addAll(List.of("a","b"));
            var previewTask=new l93.q3$$k();previewTask.d=preview;var previewRun=previewTask.getClass().getDeclaredMethod("run");
            mainThread(()->invoke(previewRun,previewTask,new Object[0],()->{previewTask.run();return null;}));check(!preview.T1,"Preview counts only selected paths");
            preview.m.add("c");mainThread(()->invoke(previewRun,previewTask,new Object[0],()->{previewTask.run();return null;}));check(preview.T1&&preview.V1.isChecked(),"Preview native merge");
            task.fail=true;album.i2=false;album.k2.setChecked(false);
            try{invoke(run,task,new Object[0],()->{task.run();return null;});throw new AssertionError("Host throw");}catch(IllegalArgumentException expected){}catch(Throwable failure){throw new AssertionError(failure);}
            check(!album.i2,"No merge after host failure");s.healthy();
        }
        System.out.println("PASS album/preview raw flags and merge native clicks, chat/source filtering, selected media, repeated refresh and host exception propagation");
    }
    static void pages(FeatureEnvironment environment) throws Exception {
        try(var s=new Session(environment)) {
            s.set("auto_view_original",true);var page=new ImageGalleryUI();var action=new View(APP);action.setOnClickListener(v->{});page.views.put(101,action);
            var resume=ImageGalleryUI.class.getDeclaredMethod("onResume");var destroy=ImageGalleryUI.class.getDeclaredMethod("onDestroy");
            mainThread(()->invoke(resume,page,new Object[0],()->{page.onResume();return null;}));Handler.drain();check(action.clicks==1&&page.n.listeners.size()==1,"Resume attaches one listener and views original");
            mainThread(()->invoke(resume,page,new Object[0],()->{page.onResume();return null;}));Handler.drain();check(action.clicks==1&&page.n.listeners.size()==1,"Resume idempotent");
            for(int index=1;index<=300;index++){final int next=index;Looper.onMain(()->page.n.select(next));Handler.expire();}
            check(action.clicks==301,"Long galleries keep working after 256 success positions");
            Looper.onMain(()->page.n.select(301));page.n.current=302;Handler.expire();check(action.clicks==301,"Stale retry cannot click a different current page");
            var stale=page.n.listeners.get(0);page.n.failRemove=true;s.values.put("auto_view_original.enabled",false);s.apply();
            check(s.registry.states().get("auto_view_original").equals("FAILED"),"Failed remove retains ownership for retry");
            check(budget(s.services, RuntimeServices.class,"cacheBytes")==65536,"Unremoved listener keeps page state charged");
            Looper.onMain(()->stale.onPageSelected(400));Handler.expire();check(action.clicks==301,"Late listener inactive after close");
            s.set("auto_view_original",true);check(!hasHook(resume)&&page.n.listeners.size()==1,"Old debt blocks a new generation");
            page.n.failRemove=false;s.errors.clear();s.set("auto_view_original",false);s.healthy();check(page.n.listeners.isEmpty(),"Cleanup retry removes native listener");
            check(budget(s.services, RuntimeServices.class,"cacheBytes")==0,"Actual detach returns cache reservation");
            s.set("auto_view_original",true);mainThread(()->invoke(resume,page,new Object[0],()->{page.onResume();return null;}));Handler.drain();
            mainThread(()->invoke(destroy,page,new Object[0],()->{page.onDestroy();return null;}));check(page.n.listeners.isEmpty(),"Destroy removes listener before native destruction");s.healthy();
        }
        System.out.println("PASS view-original actual page hooks, 301 pages, idempotence, stale-page guard, late listeners and removal failure/retry");
    }
    public static void main(String[] args) throws Exception { lifecycle();rollback();gallery(null);pages(null);AutoOriginalImage8080Checks.run(); }
}
