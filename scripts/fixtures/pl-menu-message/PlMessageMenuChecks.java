package com.nice.mm.runtime;

import android.app.Application;
import android.database.Cursor;
import android.os.Handler;
import android.os.Looper;
import android.view.ContextMenu;
import android.view.MenuItem;
import android.view.View;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.feature.FeatureDefinitions;
import com.nice.mm.core.feature.QuickSettingsSettings;
import com.nice.mm.core.feature.ScriptPluginSettings;
import com.nice.mm.runtime.plugin.HostPluginRuntime;
import com.tencent.mm.storage.e9;
import com.tencent.mm.storage.f9;
import com.tencent.mm.ui.chatting.viewitems.o0;
import com.tencent.mm.ui.chatting.viewitems.ps;
import com.tencent.mm.ui.chatting.viewitems.r0;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import kj5.i4;
import static com.nice.mm.runtime.GameEmojiChecks.check;
import static com.nice.mm.runtime.PaymentInstallationBudgetChecks.nativeHooks;
import static com.nice.mm.runtime.QuickTerminateChecks.onMain;

/** Real shared modifier, HostPluginRuntime, worker and BeanShell. Android menu and DB are doubles. */
public final class PlMessageMenuChecks {
    private static final List<String> EVENTS = new CopyOnWriteArrayList<>();
    private static final long TIME = 1780000000000L;
    private static final String THREAD = "fixture@chatroom";
    private static volatile boolean capped;
    private static volatile Object handle;
    public static void capped() { capped = true; }
    public static void handle(Object h) { handle = h; }
    public static void recordPl(long id, String body) {
        check(Looper.myLooper() == Looper.getMainLooper(), "typed callback on main");
        EVENTS.add("pl:" + id + ":" + body);
    }
    public static void recordNice(Map<?,?> map) {
        check(Looper.myLooper() != Looper.getMainLooper(), "ordinary host callback still on worker");
        EVENTS.add("host:" + map.get("messageId") + ":" + map.get("content"));
    }
    private static final String PL = "nice.usePlCompatibility();\n" + """
        import com.nice.mm.runtime.PlMessageMenuChecks;
        import t.mma.hooks.items.script.ScriptMessageBean;
        Object own;
        void accept(ScriptMessageBean m) { PlMessageMenuChecks.recordPl(m.msgId, m.getContent()); }
        void onLoad() {
            own = registerMessageMenu("tail", this);
            PlMessageMenuChecks.handle(own);
            registerMessageMenu("icon", "icon.png", this);
            registerMessageMenu("front", true, this);
            registerMessageMenu("front-icon", "icon.png", true, new Consumer() {
                public void accept(ScriptMessageBean m) {
                    PlMessageMenuChecks.recordPl(m.msgId, m.getContent());
                    removeMenu(own);
                }
            });
            try { registerMessageMenu("over", this); } catch (Exception e) { PlMessageMenuChecks.capped(); }
        }
        """;
    private static final String NICE = """
        import com.nice.mm.runtime.PlMessageMenuChecks;
        void onClick(Object value) { PlMessageMenuChecks.recordNice(value); }
        void onLoad() { nice.messageMenu("ordinary", "onClick"); }
        """;
    private static final class Db implements qf5.k0 {
        volatile int chats, closed;
        volatile CountDownLatch entered, release;
        public Cursor B(String sql, String[] args) {
            check(Looper.myLooper() != Looper.getMainLooper(), "no query on the UI");
            boolean schema = sql.endsWith(" WHERE 0");
            boolean account = sql.contains("userinfo");
            if (!schema && !account) {
                check(sql.startsWith("WITH selected") && args[1].equals(THREAD), "worker uses scoped reader");
                chats++;
                CountDownLatch wait = release;
                if (wait != null) {
                    entered.countDown();
                    boolean interrupted = false;
                    try {
                        for (;;) try {
                            check(wait.await(5, TimeUnit.SECONDS), "bounded fixture read barrier");
                            break;
                        } catch (InterruptedException expected) { interrupted = true; }
                    } finally {
                        if (interrupted) Thread.currentThread().interrupt();
                    }
                }
            }
            Object[] values = account ? new Object[]{"wxid_self"} : new Object[]{Long.valueOf(args.length == 0 ? "71" : args[0]),
                    992L,1,0,0,TIME,THREAD,"wxid_sender:\nfrom database",null,null,null,0,null,null,1};
            return (Cursor) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{Cursor.class}, (proxy,m,a) -> {
                String call = m.getName();
                if (call.equals("getColumnNames")) return new String[]{"msgId","msgSvrId","type","isSend","createTime","talker","content"};
                if (call.equals("moveToFirst")) return !schema;
                if (call.equals("close")) { closed++; return null; }
                Object value = values[(Integer)a[0]];
                return switch (call) {
                    case "getLong" -> ((Number)value).longValue();
                    case "getInt" -> ((Number)value).intValue();
                    case "getString" -> value;
                    case "isNull" -> value == null;
                    case "getType" -> value == null ? Cursor.FIELD_TYPE_NULL : Cursor.FIELD_TYPE_STRING;
                    default -> throw new AssertionError(call);
                };
            });
        }
    }
    private static void write(Path root, String name, String code) throws Exception {
        var dir = Files.createDirectories(root.resolve(name));
        Files.writeString(dir.resolve("info.prop"), "runtime=host\napi=2\nprocess=main\n");
        Files.writeString(dir.resolve("main.java"), code);
    }
    private static void waitFor(BooleanSupplier condition, String what) throws Exception {
        long until = System.nanoTime() + 5_000_000_000L;
        do { Handler.drain(); if (condition.getAsBoolean()) return; Thread.sleep(5); }
        while (System.nanoTime() < until);
        throw new AssertionError(what);
    }
    private static List<String> titles(i4 menu) { return menu.d.stream().map(i -> i.getTitle().toString()).toList(); }
    private static MenuItem item(i4 menu, String title) {
        return menu.d.stream().filter(i -> i.getTitle().toString().equals(title)).findFirst().orElseThrow();
    }
    private static boolean registered(Object handle) {
        try { return handle != null && (Boolean)handle.getClass().getMethod("isRegistered").invoke(handle); }
        catch (ReflectiveOperationException failure) { throw new AssertionError(failure); }
    }
    private static void select(QuickSettingsChecks.Session s, String ids) {
        s.values.put(ScriptPluginSettings.SELECTED.id(), ids);
        HostPluginRuntime.configure(s.values);
    }
    private static final class Peers implements AutoCloseable {
        private final List<AutoCloseable> leases = new ArrayList<>();
        final AtomicInteger selections = new AtomicInteger();
        volatile List<String> gridRows = List.of();
        Peers(QuickSettingsChecks.Session s, java.lang.reflect.Method create, java.lang.reflect.Method click) throws Exception {
            for (String owner : List.of("message_forward","conversation_analysis","edit_message","voice_preview")) {
                int id = 12100 + leases.size();
                leases.add(s.services.exclusiveModification(create,owner,call -> {
                    Object result = call.proceed();
                    ((i4)call.argument(0)).add(127,id,0,owner);
                    return result;
                }));
                leases.add(s.services.exclusiveModification(click,owner,call -> {
                    if (((MenuItem)call.argument(0)).getItemId()!=id) return call.proceed();
                    selections.incrementAndGet();
                    return null;
                }));
            }
            leases.add(s.services.exclusiveModification(create,"message_menu_grid",call -> {
                Object result = call.proceed();
                gridRows = titles((i4)call.argument(0));
                return result;
            }));
        }
        public void close() throws Exception { for (int index=leases.size()-1;index>=0;index--) leases.get(index).close(); }
    }
    public static void main(String[] args) throws Exception {
        Looper.getMainLooper();
        Path root = Files.createDirectories(Path.of(args[0]));
        write(root,"compat",PL); write(root,"plain",NICE);
        Files.write(root.resolve("compat/icon.png"), new byte[]{7});
        var create = o0.class.getDeclaredMethod("a",i4.class,View.class,ContextMenu.ContextMenuInfo.class);
        var click = r0.class.getDeclaredMethod("onMMMenuItemSelected",MenuItem.class,int.class);
        var db = new Db(); var store = new f9(db);
        gp0.j1.m = new gp0.j1(); gp0.j1.m.d = new gp0.b0(db);
        gp0.j1.service = new com.tencent.mm.plugin.messenger.foundation.h2(store);
        var msg = new e9(); msg.field_msgId=71; msg.field_msgSvrId=992; msg.field_createTime=TIME;
        msg.field_talker=THREAD; msg.field_content="visible content";
        var row = new View(new Application()); row.setTag(new ps(msg));
        var host = new o0(); var clicks = new r0();
        try (var s = new QuickSettingsChecks.Session()) {
            var def = FeatureDefinitions.all().stream().filter(d -> d.id().equals(ScriptPluginSettings.ID)).findFirst().orElseThrow();
            var open = HostPluginRuntime.class.getDeclaredMethod("open",FeatureContext.class,Application.class,Path.class);
            open.setAccessible(true);
            s.registry.register(def, f -> open.invoke(null,f,s.app,root));
            s.values.put(QuickSettingsSettings.ENABLED.id(),false);
            s.values.put(ScriptPluginSettings.SELECTED.id(),"compat\nplain");
            s.enabled(ScriptPluginSettings.ID,true);
            HostPluginRuntime.configure(s.values);
            try { waitFor(() -> capped && nativeHooks.containsKey(create) && nativeHooks.containsKey(click), "shared hooks / real registration did not start"); }
            catch (AssertionError failure) {
                s.errors.forEach(error -> error.printStackTrace(System.err));
                throw new AssertionError("states=" + s.registry.states() + " hooks=" + nativeHooks.keySet()
                        + " handle=" + (handle != null) + " capped=" + capped, failure);
            }
            var menu = new i4();
            for (int attempts=0;attempts<10;attempts++) {
                menu = new i4(); onMain(create,host,menu,row,null);
                if (titles(menu).contains("ordinary")) break;
                Thread.sleep(8);
            }
            check(db.chats == 0 && titles(menu).equals(List.of("front","front-icon","native","ordinary","tail","icon")), "both ABIs and order: " + titles(menu) + s.errors);
            check(item(menu,"icon").getIcon() != null && item(menu,"front-icon").getIcon() != null, "both icon overloads");
            var stale = item(menu,"front-icon");
            var fresh = new i4(); onMain(create,host,fresh,row,null);
            onMain(click,clicks,stale,0);
            onMain(click,clicks,item(fresh,"front-icon"),1);
            onMain(click,clicks,item(fresh,"front-icon"),1);
            waitFor(() -> EVENTS.size()==1,"typed callback: " + EVENTS + s.errors);
            check(EVENTS.equals(List.of("pl:71:from database")) && db.chats==1 && clicks.calls==0,
                    "one selected persisted value, stale/double click consumed");
            check(!(Boolean)handle.getClass().getMethod("isRegistered").invoke(handle), "main callback removed its own PL handle");
            var next = new i4(); onMain(create,host,next,row,null);
            check(!titles(next).contains("tail"),"removeMenu updates subsequent popups");
            onMain(click,clicks,item(next,"ordinary"),2);
            waitFor(() -> EVENTS.contains("host:71:visible content"),"ordinary Map unchanged: " + EVENTS + s.errors);
            var beforeEpoch = new i4(); onMain(create,host,beforeEpoch,row,null);
            gp0.j1.m.d = new gp0.b0(db);
            onMain(click,clicks,item(beforeEpoch,"icon"),3);
            Handler.drain();
            check(EVENTS.size()==2 && db.chats==1,"same DB with old account epoch does not deliver");
            try (var peers = new Peers(s,create,click)) {
                var barrier = new i4(); onMain(create,host,barrier,row,null);
                check(peers.gridRows.equals(titles(barrier)) && item(barrier,"voice_preview") != null,
                        "grid sees completed contributions through the real sharing manager");
                db.entered = new CountDownLatch(1); db.release = new CountDownLatch(1);
                int before = db.chats;
                onMain(click,clicks,item(barrier,"icon"),0);
                try {
                    check(db.entered.await(4, TimeUnit.SECONDS), "worker accepted selected row");
                    var whileReading = new i4(); onMain(create,host,whileReading,row,null);
                    onMain(click,clicks,item(whileReading,"front"),0);
                    check(db.chats==before+1, "only one read or posted value admitted per owner");
                    select(s,"plain");
                    var off = new i4();
                    waitFor(() -> {
                        off.d.clear(); onMain(create,host,off,row,null);
                        return !titles(off).contains("front") && titles(off).contains("ordinary");
                    }, "PL removed while cursor is still outstanding");
                    onMain(click,clicks,item(off,"conversation_analysis"),0);
                    check(peers.selections.get()==1 && EVENTS.size()==2, "other owners survive in-flight PL stop");
                } finally { db.release.countDown(); db.release = null; }
                for (int cycle=0;cycle<20;cycle++) {
                    Object old = handle; capped=false;
                    select(s,"compat\nplain");
                    waitFor(() -> capped && handle!=old && registered(handle), "PL owner reopens with its own fresh registrations");
                    var both = new i4(); onMain(create,host,both,row,null);
                    check(titles(both).containsAll(List.of("ordinary","front","edit_message","voice_preview"))
                            && peers.gridRows.equals(titles(both)) && EVENTS.size()==2,
                            "mixed owners and cancelled worker, cycle " + cycle);
                    select(s,"plain");
                    waitFor(() -> !registered(handle), "selected PL owner detached without removing plain owner");
                    check(nativeHooks.containsKey(create) && nativeHooks.containsKey(click), "physical hooks shared until peer exits");
                }
                s.enabled(ScriptPluginSettings.ID,false);
                var peerOnly = new i4(); onMain(create,host,peerOnly,row,null);
                check(titles(peerOnly).containsAll(List.of("message_forward","edit_message")) && !titles(peerOnly).contains("ordinary"),
                        "ordinary/plugin stop retains other menu consumers");
            }
            waitFor(() -> !nativeHooks.containsKey(create) && !nativeHooks.containsKey(click), "last shared owner did not release");
        }
        System.out.println("PASS real PL four menu forms, typed callback, normal Map, stale/double click, remove, account epoch, in-flight close, 20 mixed reopens and shared release (native/Android/DB doubles)");
    }
}
