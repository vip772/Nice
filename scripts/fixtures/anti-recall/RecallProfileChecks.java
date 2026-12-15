package com.nice.mm.runtime;

import android.os.Handler;
import android.view.View;
import android.view.ViewGroup;
import com.nice.mm.core.feature.*;
import com.nice.mm.core.host.*;
import com.nice.mm.core.lifecycle.ResourceBudget;
import com.nice.mm.core.lifecycle.TaskOwner;
import com.nice.mm.runtime.features.antirecall.AntiRecallFeature;
import com.nice.mm.runtime.host.versions.HostCapabilityManifest;
import java.lang.reflect.Method;
import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import static com.nice.mm.runtime.RuntimeHookChecks.*;

/** Full production installer and synthetic, process-local Android and message fixtures. */
public final class RecallProfileChecks {
    static final HostProfile PROFILE = HostProfile.valueOf(System.getProperty("nice.profile"));
    static final String ID = AntiRecallSettings.ID;
    static final boolean CANDIDATE = Boolean.getBoolean("nice.candidate");
    static int checks, installs, failAt;
    static void expect(boolean condition, String label) {
        checks++;
        if (!condition) throw new AssertionError(label);
    }
    public static FeatureEnvironment environment() {
        if (CANDIDATE) return new FeatureEnvironment(PROFILE, Set.of(HostCapability.ANTI_RECALL));
        return HostCapabilityManifest.environment(PROFILE);
    }
    static ResourceBudget budget(RuntimeServices services, String key) throws Exception {
        var field = RuntimeServices.class.getDeclaredField(key);
        field.setAccessible(true);
        return (ResourceBudget)field.get(services);
    }
    static long used(RuntimeServices services, String key) throws Exception { return budget(services,key).used(); }
    static void settle(FeatureContext context) throws Exception {
        var field = FeatureContext.class.getDeclaredField("tasks");
        field.setAccessible(true);
        var owner = (TaskOwner)field.get(context);
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (owner != null && owner.size() != 0 && System.nanoTime() < end) Thread.sleep(1);
        expect(owner == null || owner.size() == 0, "production work did not exit");
        Handler.drain();
    }
    static final class Session implements AutoCloseable {
        final android.app.Application app = new android.app.Application();
        final List<Throwable> problems = new CopyOnWriteArrayList<>();
        final RuntimeServices services = new RuntimeServices(api(), problems::add);
        final FeatureDefinition definition = definition(ID);
        final com.nice.mm.core.config.ConfigSchema schema = FeatureDefinitions.schema(List.of(definition));
        final HashMap<String,Object> config = new HashMap<>(schema.defaults());
        final FeatureRegistry registry = new FeatureRegistry(schema, services, "com.tencent.mm", problems::add);
        FeatureContext current;
        Session() {
            registry.register(definition, context -> {
                current = context;
                AntiRecallFeature.install(context, app);
            });
            registry.apply(config, environment());
            expect(current == null && hooks.isEmpty(), "default off");
            config.put(AntiRecallSettings.KEEP_SELF.id(), true);
        }
        void set(boolean enabled) throws Exception {
            config.put(AntiRecallSettings.ENABLED.id(), enabled);
            registry.apply(config, environment());
            if (current != null) settle(current);
            expect(problems.isEmpty(), "install/apply diagnostics " + problems);
            expect((enabled ? "ENABLED" : "DISABLED").equals(registry.states().get(ID)), "requested " + enabled + " state " + registry.states());
            expect(app.observers == (enabled ? 1 : 0), "activity subscription count");
        }
        public void close() throws Exception {
            registry.close();
            if (current != null) settle(current);
            registry.close();
            services.close();
            expect(problems.isEmpty() && hooks.isEmpty() && app.observers == 0, "final cleanup " + problems);
            for (String key : List.of("handles", "ownedHandles", "cacheBytes", "cacheEntries", "afterSubscriptions"))
                expect(used(services,key) == 0, key + " released");
        }
    }
    static final class Row {
        final ViewGroup row = new ViewGroup();
        final View body = new View();
        final vv5.s0 view = new vv5.s0();
        final am5.d data = new am5.d();
        final xl5.g binder = new xl5.g();
        final Method bind = xl5.g.class.getDeclaredMethod("h",vv5.s0.class,vv5.c.class,int.class,int.class,boolean.class,List.class);
        Row() throws Exception {
            var nativeHolder = new com.tencent.mm.ui.chatting.viewitems.ae();
            nativeHolder.clickArea = body;
            row.tag = nativeHolder;
            row.width = 1000;
            body.parent = row;
            view.itemView = row;
            data.d = new hn5.a();
            data.d.b = new com.tencent.mm.storage.e9();
            data.d.b.field_talker = "room";
            data.d.b.field_msgId = 42;
            data.d.b.field_msgSvrId = 91;
            data.d.b.field_type = 1;
        }
        void bind() throws Throwable {
            int before = binder.calls;
            nativeFixture(bind,binder,new Object[]{view,data,0,0,false,List.of()});
            expect(binder.calls == before + 1, "one host item bind");
        }
        void marked(boolean visible) {
            expect(row.overlay.items.size() == (visible ? 1 : 0) && body.alpha == (visible ? .5f : 1f), "mark " + visible);
        }
    }
    static void full() throws Throwable {
        var db = gp0.j1.store.f;
        db.reset();
        db.outgoing = 0;
        var row = new Row();
        var target = b41.t.class.getMethod("c",String.class,long.class,com.tencent.mm.modelbase.p0.class,
                String.class,String.class,String.class);
        var args = List.<Object>of("room",91L,new com.tencent.mm.modelbase.p0(),"小明撤回了一条消息","","");
        var calls = new AtomicInteger();
        try (var s = new Session()) {
            s.config.put(AntiRecallSettings.ENABLED.id(),true);
            for (var refused : List.of(new FeatureEnvironment(PROFILE,Set.of()), HostCapabilityManifest.environment(HostProfile.UNKNOWN))) {
                s.registry.apply(s.config,refused);
                expect(s.current == null && hooks.isEmpty() && "UNSUPPORTED".equals(s.registry.states().get(ID)), "missing profile/capability");
            }
            s.set(true);
            var handles = budget(s.services,"handles");
            System.out.println("Full installer physical=" + hooks.size() + " total handles=" + handles.used() +
                    " feature handles=" + handles.used(ID) +
                    " owned=" + used(s.services,"ownedHandles") + " after=" + used(s.services,"afterSubscriptions") +
                    " entries=" + used(s.services,"cacheEntries") + " synthetic schema bytes=" + used(s.services,"cacheBytes"));
            expect(hooks.size()==20 && handles.used(ID)==26 && handles.used()==33, "feature and shared partitions");
            expect(handles.used("native_system_notice")==2 && handles.used("chat_message_binding")==1 &&
                    handles.used("database_write_sharing")==2 && handles.used("event_dispatch_sharing")==1 &&
                    handles.used("chat_binding_observers")==1, "seven shared physical slots");
            expect(used(s.services,"cacheEntries")==3 && used(s.services,"cacheBytes")<=1024*1024 &&
                    used(s.services,"ownedHandles")==5 && used(s.services,"scopedSubscriptions")==2, "full owner budget");
            expect(hooks.containsKey(target) && hooks.containsKey(row.bind) && used(s.services,"afterSubscriptions") == 3,
                    "revoke plus item and two resume subscriptions");
            row.bind(); row.marked(false);
            invokeArguments(target,calls,null,args);
            settle(s.current);
            expect(calls.get() == 0 && db.inserts == 1 && s.problems.isEmpty(), "incoming local notice " + s.problems);
            expect(xw3.l.last.field_content.equals("小明撤回了上一条消息 fixture") && xw3.l.last.field_createTime == 1001,
                    "local message template and time");
            row.marked(true);
            row.data.d.b.field_type = 10000; row.bind(); row.marked(false);
            row.data.d.b.field_type = 1; row.bind(); row.marked(true);
            var old = s.current;
            s.config.put(AntiRecallSettings.NOTICE_TEXT.id(), "{name}撤回消息");
            s.set(true);
            expect(!old.isActive() && old != s.current, "configuration replacement");
            row.bind(); row.marked(true);
            invokeArguments(target,calls,null,args); settle(s.current);
            expect(db.inserts == 1, "persistent identity prevents duplicates");
            db.account = "two";
            nativeFixture(android.app.Activity.class.getDeclaredMethod("onResume"), new android.app.Activity(),new Object[0]);
            settle(s.current); row.marked(false);
            db.account = "one";
            nativeFixture(android.app.Activity.class.getDeclaredMethod("onResume"), new android.app.Activity(),new Object[0]);
            settle(s.current); row.marked(true);
            s.registry.apply(s.config, HostCapabilityManifest.environment(HostProfile.UNKNOWN));
            expect(!s.current.isActive(), "unknown revokes current generation");
            settle(s.current); row.marked(false);
            expect(hooks.isEmpty() && row.row.attaches.isEmpty(), "no stale subscriptions");
            s.set(true);
            s.set(false);
        } finally { db.reset(); db.outgoing=1; }
        System.out.println("PASS full installer, capability gates, live marker, centered/reused rows, restart, notice persistence, account switch and unknown");
    }
    static void coexist() throws Throwable {
        Method event = com.tencent.mm.sdk.event.IEvent.class.getMethod("e");
        Method update = com.tencent.wcdb.database.SQLiteDatabase.class.getMethod("updateWithOnConflict",String.class,
                android.content.ContentValues.class,String.class,String[].class,int.class);
        for (boolean first : new boolean[]{true,false}) for (boolean closeFirst : new boolean[]{true,false}) {
            try (var s = new Session()) {
                var row = new Row();
                for (int cycle=0; cycle<20; cycle++) {
                    var peers = new ArrayList<AutoCloseable>();
                    var rows = new AtomicInteger(); var events = new AtomicInteger(); var writes = new AtomicInteger();
                    if (first) s.set(true);
                    for (String id : List.of("message_details","message_bubble"))
                        peers.add(s.services.modify(row.bind,id,c -> {rows.incrementAndGet();return c.proceed();}));
                    peers.add(s.services.after(row.bind,"chat_time_style",c -> rows.incrementAndGet()));
                    peers.add(s.services.after(event,"remove_restrictions",c -> events.incrementAndGet()));
                    peers.add(s.services.modify(update,"sns_anti_recall",c -> {writes.incrementAndGet();return c.proceed();}));
                    if (!first) s.set(true);
                    row.bind();
                    nativeFixture(event,new com.tencent.mm.sdk.event.IEvent(),new Object[0]);
                    nativeFixture(update,new com.tencent.wcdb.database.SQLiteDatabase(),new Object[]{"other",new android.content.ContentValues(),"id=?",new String[]{"42"},0});
                    expect(rows.get()==3 && events.get()==1 && writes.get()==1,"all shared peers participate");
                    if (closeFirst) {
                        s.set(false); expect(hooks.size()==3,"all peer targets remain");
                        row.bind(); expect(rows.get()==6,"peers still receive row after recall closes");
                    }
                    for (var peer : peers) peer.close();
                    if (!closeFirst) {
                        expect(hooks.containsKey(row.bind) && hooks.containsKey(event) && hooks.containsKey(update),"recall retains targets");
                        row.bind(); expect(rows.get()==3,"peer callbacks retired"); s.set(false);
                    }
                    expect(hooks.isEmpty() && used(s.services,"handles")==0,"all peers closed");
                }
            }
        }
        System.out.println("PASS shared item, success event and database update, 5 peer callbacks, 80 enable and close cycles");
    }
    static void installationFailures() throws Throwable {
        try (var s = new Session()) {
            for (int position=1; position<=20; position++) {
                installs=0; failAt=position;
                s.config.put(AntiRecallSettings.ENABLED.id(),true);
                try { s.registry.apply(s.config,environment()); }
                finally { failAt=0; }
                expect(!s.current.isActive() && installs==position && !s.problems.isEmpty(),"partial install fails at " + position);
                settle(s.current);
                s.problems.clear();
                s.set(false);
                expect(hooks.isEmpty() && used(s.services,"handles")==0 && used(s.services,"cacheBytes")==0,
                        "partial install repaid at " + position);
                s.set(true);
                s.set(false);
            }
            s.set(true);
            failUnhook=true;
            s.config.put(AntiRecallSettings.ENABLED.id(),false);
            try { s.registry.apply(s.config,environment()); }
            finally { failUnhook=false; }
            expect(!s.current.isActive() && !s.problems.isEmpty() && !hooks.isEmpty() && used(s.services,"handles")>0,
                    "unhook failure retains inactive hook and charge");
            s.problems.clear();
            s.set(false);
            expect(hooks.isEmpty() && used(s.services,"handles")==0,"explicit unhook retry");
        }
        System.out.println("PASS 20 physical installation failures, rollback, retry and failed unhook retention");
    }
    public static void main(String[] args) throws Throwable {
        System.out.println("RUN " + PROFILE + (CANDIDATE ? " candidate" : " production manifest"));
        expect(HostCapabilityManifest.environment(PROFILE).supports(HostCapability.ANTI_RECALL) != CANDIDATE,"admission snapshot");
        recallChecks(); selfRecallChecks(); recallQueueChecks(); recordsChecks(); scopedChecks();
        full(); coexist(); installationFailures();
        System.out.println("PASS " + PROFILE + " full and shared checks=" + checks);
    }
}
