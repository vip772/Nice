package com.nice.mm.runtime.plugin;

import android.app.Application;
import android.os.Looper;
import android.view.*;
import com.nice.mm.core.config.ConfigSchema;
import com.nice.mm.core.feature.*;
import com.nice.mm.core.lifecycle.*;
import java.lang.reflect.*;
import java.nio.file.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import java.util.function.Consumer;

/** Real adapters/interpreter/registry with explicit Android, DB and native hook doubles. */
public final class PluginCapabilitiesChecks {
    static final class Resources implements FeatureResources {
        final Map<Executable,FeatureInterceptor> hooks=new ConcurrentHashMap<>();
        final ThreadPoolExecutor pool=new ThreadPoolExecutor(1,1,0,TimeUnit.MILLISECONDS,new ArrayBlockingQueue<>(8));
        int attempts,failAt=-1;boolean failClose;
        public TaskOwner tasks(String id,Consumer<Throwable> errors){return new TaskOwner(pool,2,errors);}
        public <K,V> BudgetCache<K,V> cache(String id){throw new UnsupportedOperationException();}
        public AutoCloseable own(String id,AutoCloseable h){return h;}
        public AutoCloseable observe(Executable m,String id,Consumer<Executable> c){throw new UnsupportedOperationException();}
        public AutoCloseable modify(Executable m,String id,FeatureInterceptor c){
            if(++attempts==failAt)throw new IllegalStateException("install fault");
            if(hooks.putIfAbsent(m,c)!=null)throw new IllegalStateException("conflict");
            return ()->{if(failClose)throw new IllegalStateException("close fault");hooks.remove(m,c);};
        }
    }
    static final class Invocation implements FeatureInvocation {
        final Object[] args;int calls;
        Invocation(Object... args){this.args=args;}
        public Object receiver(){return null;}public int argumentCount(){return args.length;}
        public Object argument(int i){return args[i];}public void argument(int i,Object v){args[i]=v;}
        public Object proceed(){calls++;return null;}public Object proceedWith(Object o,Object[] a){return proceed();}
    }
    @FunctionalInterface interface Work {void run() throws Throwable;}
    static void reject(Work work)throws Throwable{try{work.run();}catch(Exception expected){return;}throw new AssertionError("expected rejection");}
    static void check(boolean ok){if(!ok)throw new AssertionError();}
    static void work(PluginOwner owner,Work work)throws Exception {
        AtomicReference<Throwable> error=new AtomicReference<>();
        owner.execute(()->{try{work.run();}catch(Throwable e){error.set(e);}}).get(8,TimeUnit.SECONDS);
        if(error.get()!=null)throw new AssertionError(error.get());
    }
    public static void main(String[] args)throws Throwable {
        Looper.getMainLooper();Path root=Files.createTempDirectory("nice-capabilities-");System.setProperty("nice.plugin.test.files",root.toString());
        Resources resources=new Resources();List<Throwable> errors=new CopyOnWriteArrayList<>();
        FeatureRegistry registry=new FeatureRegistry(ConfigSchema.standard(),resources,"com.tencent.mm",errors::add);
        AtomicReference<FeatureContext> context=new AtomicReference<>();
        registry.register(FeatureDefinitions.all().stream().filter(d->d.id().equals("script_plugins")).findFirst().orElseThrow(),context::set);
        registry.apply(Map.of(ScriptPluginSettings.ENABLED.id(),true,ScriptPluginSettings.RUN_ON_START.id(),false),3180L);
        PluginOwner owner=new PluginOwner(context.get(),new Application(),"capabilities",root,(id,state)->{});
        owner.start("int calls=0; void onLoad(){} void onAction(e){calls++;} void idle(e){} void onUnload(){}");
        work(owner,()->{});
        try {
            PluginFiles files=new PluginFiles(owner);
            reject(()->files.text("main-thread.txt","x"));
            work(owner,()->{
                files.text("nested/data.txt","roundtrip");check(files.text("nested/data.txt").equals("roundtrip"));
                files.put("model","test");check(files.get("model","").equals("test"));
                reject(()->files.path("../escape"));reject(()->files.path("a/b/c/d/e/f/g/h/i"));
                Files.createSymbolicLink(Path.of(files.path("link")),root);reject(()->files.path("link/stolen"));Files.delete(Path.of(files.root().toString(),"link"));
                files.cachePut("a",new byte[700000]);files.cachePut("b",new byte[700000]);check(files.cacheGet("a")==null);
                byte[] cached=files.cacheGet("b");cached[0]=1;check(files.cacheGet("b")[0]==0);
                files.clear();check(files.cacheGet("b")==null);
                Path quota=Path.of(files.path("quota"));Files.createDirectories(quota);
                for(int i=0;i<251;i++)Files.write(quota.resolve("f"+i),new byte[0]);
                reject(()->files.text("quota/excess","x"));
                try(var paths=Files.list(quota)){for(Path file:paths.toList())Files.delete(file);}Files.delete(quota);
            });
            PluginData data=new PluginData(owner);
            Constructor<?> ctor=Class.forName("com.nice.mm.runtime.host.HostDirectory").getDeclaredConstructor(ClassLoader.class);ctor.setAccessible(true);
            Field directory=PluginData.class.getDeclaredField("directory");directory.setAccessible(true);
            work(owner,()->{
                directory.set(data,ctor.newInstance(PluginCapabilitiesChecks.class.getClassLoader()));
                gp0.j1.Database db=gp0.j1.STORE.f;
                check(data.account().equals("account"));check(data.query("SELECT id,body FROM message",new String[0],4).size()==1);
                db.rows=List.<Object[]>of(new Object[]{1L,"x"},new Object[]{2L,"y"});int closed=db.closes;
                reject(()->data.query("SELECT id,body FROM message",new String[0],1));check(db.closes>closed);
                db.rows=List.<Object[]>of(new Object[]{1L,"x".repeat(16385)});reject(()->data.query("SELECT id,body FROM message",new String[0],4));
                reject(()->data.query("DELETE FROM message",new String[0],1));
                reject(()->PluginData.validate("SELECT 1; ATTACH x",new String[0],true));
                reject(()->PluginData.validate("PRAGMA x",new String[0],false));
                db.rows=List.<Object[]>of(new Object[]{1L,"x"});db.change=true;
                reject(()->data.query("SELECT id,body FROM message",new String[0],4));
            });
            com.sun.net.httpserver.HttpServer server=com.sun.net.httpserver.HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
            server.createContext("/ok",exchange->{byte[] text="ok".getBytes();exchange.sendResponseHeaders(200,text.length);try(var out=exchange.getResponseBody()){out.write(text);}});
            server.createContext("/large",exchange->{exchange.sendResponseHeaders(200,2*1024*1024);exchange.close();});server.start();
            try {
                PluginHttp http=new PluginHttp(owner,files);String address="http://127.0.0.1:"+server.getAddress().getPort();
                work(owner,()->{
                    check(http.request(address+"/ok","GET",Map.of(),null).get("body").equals("ok"));
                    http.download(address+"/ok",Map.of(),"download.txt");check(files.text("download.txt").equals("ok"));
                    reject(()->http.request("file:///tmp/private","GET",Map.of(),null));
                    reject(()->http.request(address+"/ok","GET",Map.of("X","bad\nvalue"),null));
                    reject(()->http.request(address+"/large","GET",Map.of(),null));
                    check(((Number)owner.runtimeStatus().get("resources")).intValue()==0);
                });
            } finally {server.stop(0);}
            PluginMenus menus=new PluginMenus(context.get(),PluginCapabilitiesChecks.class.getClassLoader());
            Method create=com.tencent.mm.ui.chatting.viewitems.o0.class.getDeclaredMethods()[0],click=com.tencent.mm.ui.chatting.viewitems.r0.class.getDeclaredMethods()[0];
            AtomicReference<AutoCloseable> first=new AtomicReference<>(),second=new AtomicReference<>();
            for(int round=0;round<20;round++) {
                work(owner,()->{first.set(menus.add(owner,"分析","onAction"));second.set(menus.add(owner,"其他","onAction"));});check(resources.hooks.size()==2);
                List<MenuItem> items=new ArrayList<>();
                kj5.i4 menu=(kj5.i4)java.lang.reflect.Proxy.newProxyInstance(PluginCapabilitiesChecks.class.getClassLoader(),new Class[]{kj5.i4.class},(p,m,a)->{
                    if(!m.getName().equals("add"))throw new UnsupportedOperationException();
                    int itemId=(Integer)a[1];MenuItem item=(MenuItem)java.lang.reflect.Proxy.newProxyInstance(PluginCapabilitiesChecks.class.getClassLoader(),new Class[]{MenuItem.class},(q,n,b)->switch(n.getName()){case "getItemId","hashCode"->itemId;case "equals"->q==b[0];default->null;});items.add(item);return item;
                });
                View view=new View();view.setTag(new com.tencent.mm.storage.e9());Invocation make=new Invocation(menu,view,null);resources.hooks.get(create).invoke(make);check(make.calls==1&&items.size()==2);
                Invocation selected=new Invocation(items.get(0),0);resources.hooks.get(click).invoke(selected);check(selected.calls==0);
                Invocation nativeItem=new Invocation((Object)null,0);resources.hooks.get(click).invoke(nativeItem);check(nativeItem.calls==1);
                work(owner,()->{first.get().close();check(resources.hooks.size()==2);second.get().close();});check(resources.hooks.isEmpty());
            }
            resources.attempts=0;resources.failAt=2;work(owner,()->reject(()->menus.add(owner,"失败","onAction")));check(resources.hooks.isEmpty());resources.failAt=-1;
            work(owner,()->first.set(menus.add(owner,"重试","onAction")));resources.failClose=true;work(owner,()->reject(()->first.get().close()));check(resources.hooks.size()==2);resources.failClose=false;
            work(owner,()->first.get().close());check(resources.hooks.isEmpty());menus.close();
            CountDownLatch entered=new CountDownLatch(1),release=new CountDownLatch(1);
            owner.execute(()->{entered.countDown();try{release.await();}catch(InterruptedException e){Thread.currentThread().interrupt();}});check(entered.await(2,TimeUnit.SECONDS));
            String token=owner.background("idle",null);check(owner.cancel(token));release.countDown();work(owner,()->{});
            String delayed=owner.later("idle",null,10000);check(owner.cancel(delayed));check(!owner.cancel(delayed));
            work(owner,()->reject(()->PluginCode.validateElf(new byte[64])));
            System.out.println("PASS real plugin file/config/LRU/path/count budgets, worker rejection, DB bounded cursor closure/database replacement, local HTTP/download/header/overflow/resource release, menu dispatch/20 cycles/partial rollback/unload retry, queued and delayed cancellation; Android/host/native doubles, Dex/JNI and UI device acceptance pending");
        } finally {
            owner.close();long end=System.nanoTime()+TimeUnit.SECONDS.toNanos(4);while(!owner.cleanupComplete()&&System.nanoTime()<end)Thread.sleep(2);check(owner.cleanupComplete());
            registry.close();resources.pool.shutdownNow();try(var paths=Files.walk(root)){for(Path p:paths.sorted(Comparator.reverseOrder()).toList())Files.delete(p);}
        }
    }
}
