package com.nice.mm.runtime.plugin;

import android.app.Application;
import android.os.Looper;
import android.view.*;
import com.nice.mm.core.config.ConfigSchema;
import com.nice.mm.core.feature.*;
import com.nice.mm.core.host.HostNotReadyException;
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
    private static void verifyPlAccount(FeatureContext feature, Path root, List<Throwable> errors) throws Throwable {
        PluginOwner owner = new PluginOwner(feature, new Application(), "pl-account", root, (id, state) -> {});
        gp0.j1.Database previous = gp0.j1.STORE.f;
        gp0.j1.Database db = new gp0.j1.Database();
        gp0.j1.STORE.f = db;
        try {
            owner.start("""
                    nice.usePlCompatibility();
                    String login(event) { return getLoginWxid(); }
                    String alias(event) { return getLoginAlias(); }
                    String nativeAccount(event) { return nice.data().account(); }
                    """);
            HostScriptChecks.awaitRunning(owner, errors);
            PluginData data = bindTestDirectory(owner);
            work(owner, () -> {
                db.accountValue = "";
                check("".equals(owner.invoke("login", null, true, 2000)));
                check(db.accountReads == 1 && db.closes == 1);
                db.accountValue = "\u3000\u00a0";
                check("".equals(owner.invoke("login", null, true, 2000)));
                check(db.accountReads == 2 && db.closes == 2);
                db.aliasValue = "unbound profile";
                check("".equals(owner.invoke("alias", null, true, 2000)));
                check(db.accountReads == 3 && db.aliasReads == 1 && db.closes == 3);
                db.accountValue = "";
                try { data.account(); throw new AssertionError("native not-ready was swallowed"); }
                catch (HostNotReadyException expected) { }
                db.accountValue = "a".repeat(513);
                try { data.plLoginWxid(); throw new AssertionError("oversized value was accepted"); }
                catch (IllegalStateException expected) { check(expected.getMessage().equals("Directory result budget")); }
                String raw = "\u3000fixture-account\u00a0";
                db.accountValue = raw;
                check("fixture-account".equals(owner.invoke("login", null, true, 2000)));
                check(raw.equals(owner.invoke("nativeAccount", null, true, 2000)));
                check(db.accountReads == 7 && db.closes == 7);
                String alias = "\u3000distinct-alias\u00a0";
                db.aliasValue = alias;
                check(alias.equals(owner.invoke("alias", null, true, 2000)));
                db.aliasValue = null;
                check("fixture-account".equals(owner.invoke("alias", null, true, 2000)));
                db.aliasValue = "\u3000\u00a0";
                check("fixture-account".equals(owner.invoke("alias", null, true, 2000)));
                db.aliasValue = "b".repeat(513);
                try { data.plLoginAlias(); throw new AssertionError("oversized alias accepted"); }
                catch (IllegalStateException expected) { check(expected.getMessage().equals("Directory result budget")); }
                check(db.accountReads == 11 && db.aliasReads == 5 && db.closes == db.accountReads);
                db.aliasValue = alias;
                db.accountValue = "";
                try { data.plLoginWxid(); throw new AssertionError("lost bound account was masked"); }
                catch (HostNotReadyException expected) { }
                try { data.plLoginAlias(); throw new AssertionError("lost bound alias account was masked"); }
                catch (HostNotReadyException expected) { }
                db.accountValue = "other-fixture-account";
                try { data.plLoginAlias(); throw new AssertionError("account switch returned an alias"); }
                catch (IllegalStateException expected) { check(expected.getMessage().equals("Plugin account changed")); }
                try { data.plLoginWxid(); throw new AssertionError("account switch was accepted"); }
                catch (IllegalStateException expected) { check(expected.getMessage().equals("Plugin account changed")); }
                db.accountValue = raw;
            });
            int reads = db.accountReads;
            reject(() -> owner.synchronous("login", null));
            reject(() -> owner.synchronous("alias", null));
            check(db.accountReads == reads);
            work(owner, () -> {
                db.change = true;
                try { data.plLoginWxid(); throw new AssertionError("database switch was accepted"); }
                catch (IllegalStateException expected) { check(expected.getMessage().equals("Plugin database changed")); }
                check(db.accountReads == reads + 1 && db.closes == db.accountReads);
                try { data.plLoginAlias(); throw new AssertionError("replacement database returned an alias"); }
                catch (IllegalStateException expected) { check(expected.getMessage().equals("Plugin database changed")); }
            });
            check(errors.isEmpty());
        } finally {
            gp0.j1.STORE.f = previous;
            owner.close();
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(4);
            while (!owner.cleanupComplete() && System.nanoTime() < deadline) Thread.sleep(2);
            check(owner.cleanupComplete());
        }
        System.out.println("PASS PL getLoginWxid and getLoginAlias: one query each, real interpreter, custom alias/fallback, cursor closure, native contract, worker and identity checks");
    }

    static PluginData bindTestDirectory(PluginOwner owner) throws Exception {
        Field apiField = PluginOwner.class.getDeclaredField("api");
        apiField.setAccessible(true);
        PluginData data = ((PluginApi) apiField.get(owner)).data();
        Field directory = PluginData.class.getDeclaredField("directory");
        directory.setAccessible(true);
        work(owner, () -> directory.set(data, new com.nice.mm.runtime.host.HostDirectory(
                PluginCapabilitiesChecks.class.getClassLoader())));
        return data;
    }

    private static void verifyPlContactNames(FeatureContext feature, Path root, List<Throwable> errors) throws Throwable {
        PluginOwner owner = new PluginOwner(feature, new Application(), "pl-contact-text", root, (id, state) -> {});
        gp0.j1.Database original = gp0.j1.STORE.f;
        gp0.j1.Database db = new gp0.j1.Database();
        gp0.j1.STORE.f = db;
        AtomicInteger reads = new AtomicInteger();
        db.scriptContact = (sql,args) -> {
            check(args.length == 1);
            reads.incrementAndGet();
            if (sql.contains(" FROM chatroom WHERE")) return switch (args[0]) {
                case "group@chatroom", "group@im.chatroom" -> List.<Object[]>of(new Object[]{";one;; two ;one; ;"});
                case "empty@chatroom" -> List.<Object[]>of(new Object[]{";;;"});
                case "missing@chatroom" -> List.of();
                case "large@chatroom" -> List.<Object[]>of(new Object[]{"x".repeat(262145)});
                default -> throw new AssertionError("Unexpected member count lookup");
            };
            return switch (args[0]) {
                case "absent" -> List.of();
                case "long" -> List.<Object[]>of(new Object[]{"n".repeat(4097)});
                case "friend" -> {
                    String value;
                    if (sql.startsWith("SELECT substr(nickname,")) value = " Display Nick ";
                    else if (sql.startsWith("SELECT substr(conRemark,")) value = " Remark ";
                    else if (sql.startsWith("SELECT substr(coalesce(nullif(conRemark,''),nullif(nickname,''),alias),")) value = " Remark ";
                    else if (sql.startsWith("SELECT substr(CASE WHEN conRemark")) value = " Remark  ( Display Nick )";
                    else throw new AssertionError("Unexpected contact text query");
                    yield List.<Object[]>of(new Object[]{value});
                }
                case "group@chatroom", "group@im.chatroom" -> {
                    if (sql.startsWith("SELECT substr(conRemark,")) yield List.<Object[]>of(new Object[]{"Group Remark"});
                    check(sql.startsWith("SELECT substr(nickname,"));
                    yield List.<Object[]>of(new Object[]{"Group Title"});
                }
                default -> throw new AssertionError("Unexpected contact lookup");
            };
        };
        try {
            owner.start("""
                    nice.usePlCompatibility();
                    String nick(value) { return getFriendNickName(value); }
                    String remark(value) { return getFriendRemarkName(value); }
                    String group(value) { return getGroupRemarkName(value); }
                    String name(value) { return getFriendName(value); }
                    String roomName(value) { return getGroupName(value); }
                    String roomAlias(value) { return getChatroomName(value); }
                    int roomCount(value) { return getGroupMemberCount(value); }
                    """);
            HostScriptChecks.awaitRunning(owner, errors);
            PluginData data = bindTestDirectory(owner);
            work(owner, () -> {
                check("".equals(owner.invoke("nick", null, true, 2000)));
                check("".equals(owner.invoke("group", "\u3000\u00a0", true, 2000)));
                check("".equals(owner.invoke("roomAlias", null, true, 2000)));
                check(Integer.valueOf(0).equals(owner.invoke("roomCount", null, true, 2000)));
                check(Integer.valueOf(0).equals(owner.invoke("roomCount", "friend", true, 2000)));
                check(reads.get() == 0 && db.accountReads == 0);
                check(" Display Nick ".equals(owner.invoke("nick", "friend", true, 2000)));
                check(" Remark ".equals(owner.invoke("remark", "friend", true, 2000)));
                check("Group Remark".equals(owner.invoke("group", "group@chatroom", true, 2000)));
                check(" Remark ".equals(owner.invoke("name", "friend", true, 2000)));
                check("absent".equals(owner.invoke("name", "absent", true, 2000)));
                check("".equals(owner.invoke("nick", "absent", true, 2000)));
                check("Group Title".equals(owner.invoke("roomName", "group@chatroom", true, 2000)));
                check("Group Title".equals(owner.invoke("roomAlias", "group@chatroom", true, 2000)));
                check("Group Title".equals(owner.invoke("roomAlias", "group@im.chatroom", true, 2000)));
                check(" Remark  ( Display Nick )".equals(owner.invoke("roomName", "friend", true, 2000)));
                check("absent".equals(owner.invoke("roomAlias", "absent", true, 2000)));
                check(Integer.valueOf(4).equals(owner.invoke("roomCount", "group@chatroom", true, 2000)));
                check(Integer.valueOf(4).equals(owner.invoke("roomCount", "group@im.chatroom", true, 2000)));
                check(Integer.valueOf(0).equals(owner.invoke("roomCount", "empty@chatroom", true, 2000)));
                check(Integer.valueOf(0).equals(owner.invoke("roomCount", "missing@chatroom", true, 2000)));
                check(reads.get() == 15 && db.accountReads == 30 && db.closes == 45);
                try { data.plGroupMemberCount("large@chatroom"); throw new AssertionError("member count capacity missed"); }
                catch (IllegalStateException expected) { check(expected.getMessage().equals("Directory result budget")); }
                var field = com.nice.mm.runtime.host.HostDirectory.ScriptContactText.NICKNAME;
                try { data.plContactName("long", field); throw new AssertionError("contact text capacity missed"); }
                catch (IllegalStateException expected) { check(expected.getMessage().equals("Directory result budget")); }
                db.changeOnContactClose = true;
                try { data.plContactName("friend", field); throw new AssertionError("foreign database contact escaped"); }
                catch (IllegalStateException expected) { check(expected.getMessage().equals("Database or account changed during operation")); }
                check(reads.get() == 18 && db.closes == db.accountReads + reads.get());
            });
            reject(() -> owner.synchronous("nick", "friend"));
            check(reads.get() == 18 && errors.isEmpty());
        } finally {
            gp0.j1.STORE.f = original;
            owner.close();
            HostScriptChecks.awaitOwnerExit(owner);
        }
        System.out.println("PASS PL fixed contact text: three raw field entries and one name overload, group-name aliases and member counts, no lists, exact whitespace/missing fields, real interpreter and account/DB closure");
    }

    public static void main(String[] args)throws Throwable {
        Looper.getMainLooper();Path root=Files.createTempDirectory("nice-capabilities-");System.setProperty("nice.plugin.test.files",root.toString());
        Resources resources=new Resources();List<Throwable> errors=new CopyOnWriteArrayList<>();
        FeatureRegistry registry=new FeatureRegistry(ConfigSchema.standard(),resources,"com.tencent.mm",errors::add);
        AtomicReference<FeatureContext> context=new AtomicReference<>();
        registry.register(FeatureDefinitions.all().stream().filter(d->d.id().equals("script_plugins")).findFirst().orElseThrow(),context::set);
        registry.apply(Map.of(ScriptPluginSettings.ENABLED.id(),true),3180L);
        PluginOwner owner=new PluginOwner(context.get(),new Application(),"capabilities",root,(id,state)->{});
        owner.start("int calls=0; void onLoad(){} void onAction(e){calls++;} void idle(e){} void onUnload(){}");
        work(owner,()->{});
        try {
            if (args.length == 1 && args[0].equals("room-directory")) {
                PlGroupMembersChecks.verify(context.get(), root, errors);
                return;
            }
            verifyPlAccount(context.get(), root, errors);
            verifyPlContactNames(context.get(), root, errors);
            PlGroupMembersChecks.verify(context.get(), root, errors);
            PlChatTargetChecks.verify(context.get(), root, errors);
            PlContactProfileChecks.verify(context.get(), root, errors);
            PlClientVersionChecks.verify(context.get(), root, errors);
            PlAvatarUrlChecks.verify(context.get(), root, errors);
            PlContactLabelChecks.verify(context.get(), root, errors);
            PlUnreadChecks.verify(context.get(), root, errors);
            PlFavoriteChecks.verify(context.get(), root, errors);
            PlContactDirectoryChecks.verify(context.get(), root, errors);
            PlGroupDirectoryChecks.verify(context.get(), root, errors);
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
            PluginMenus menus=new PluginMenus(context.get(),PluginCapabilitiesChecks.class.getClassLoader(), () -> {});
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
