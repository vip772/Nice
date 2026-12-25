package com.nice.mm.runtime;

import android.os.Handler;
import android.view.View;
import android.graphics.Canvas;
import android.graphics.SweepGradient;
import android.view.animation.AnimationUtils;
import com.nice.mm.runtime.platform.RecallBadge;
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
        boolean reap;
        Session() {
            services.setRecovery(() -> reap=true);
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
            RecallBadge.configure(config);
            if (current != null) settle(current);
            if (reap) {
                reap=false;
                registry.apply(config, environment());
                RecallBadge.configure(config);
                if (current != null) settle(current);
            }
            expect(problems.isEmpty(), "install/apply diagnostics " + problems);
            expect((enabled ? "ENABLED" : "DISABLED").equals(registry.states().get(ID)), "requested " + enabled + " state " + registry.states());
            expect(app.observers == (enabled && AntiRecallSettings.visual(config) ? 1 : 0), "activity subscription count");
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
            expect(used(s.services,"cacheEntries")==4 && used(s.services,"cacheBytes")<=s.definition.budget().cacheBytes() &&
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
    static void dynamic() throws Throwable {
        var db = gp0.j1.store.f;
        db.reset(); db.account = "animation"; db.outgoing = 0;
        var row = new Row();
        var target = b41.t.class.getMethod("c",String.class,long.class,com.tencent.mm.modelbase.p0.class,
                String.class,String.class,String.class);
        var args = List.<Object>of("room",91L,new com.tencent.mm.modelbase.p0(),"测试撤回了一条消息","","");
        try (var s = new Session()) {
            s.config.put(AntiRecallSettings.NOTICE.id(), false);
            s.config.put(AntiRecallSettings.NOTICE_MARKER.id(), false);
            s.config.put(AntiRecallSettings.DYNAMIC.id(), true);
            s.set(true); row.bind(); row.marked(false);
            var calls = new AtomicInteger();
            invokeArguments(target,calls,null,args); settle(s.current);
            expect(calls.get()==0 && db.inserts==0 && row.row.overlay.items.size()==1 && row.body.alpha==1f,
                    "live dynamic-only, without notice or fading");
            var owner = s.current;
            var drawable = row.row.overlay.items.iterator().next();
            s.config.put(AntiRecallSettings.PERIOD.id(),300);
            s.config.put(AntiRecallSettings.WIDTH.id(),12);
            s.config.put(AntiRecallSettings.COLORS.id(),"#010203,#12345678,#abcdef");
            Set<Integer> signatures=new HashSet<>();
            for (int style=0;style<3;style++) {
                s.config.put(AntiRecallSettings.STYLE.id(),style); s.set(true);
                expect(owner==s.current && row.row.overlay.items.contains(drawable),"hot style without rebind");
                int builds=SweepGradient.builds, paths=android.graphics.Path.builds;
                for (int i=0;i<60;i++) {
                    AnimationUtils.now=i*5;
                    var canvas=new Canvas();
                    drawable.draw(canvas);
                    signatures.add(canvas.paths);
                    expect(canvas.paths>0 && canvas.lines==0 && (canvas.circles>0)==(style==2),"motion only");
                    expect(Math.abs(android.graphics.Shader.angle-i*6f)<.001f,"period and phase");
                    expect(SweepGradient.last[0]==SweepGradient.last[3] && SweepGradient.last[1]==0x12345678,"palette");
                    expect(row.row.frames.size()==1,"one pending frame");
                    var next=row.row.frames.iterator().next(); row.row.frames.remove(next); next.run();
                    expect(row.row.frames.isEmpty(),"callback alone cannot poll");
                }
                expect(SweepGradient.builds==builds+1 && android.graphics.Path.builds==paths+1,"scratch reused");
            }
            expect(signatures.size()==3,"three distinct draw passes");
            var initial=new Canvas(); drawable.draw(initial);
            row.body.x+=12; row.body.width+=40; row.body.height+=8;
            var resized=new Canvas(); drawable.draw(resized);
            expect(resized.x-initial.x==32f && resized.y-initial.y==4f && resized.lastX!=initial.lastX,"draw-time geometry");
            for(int cycle=0;cycle<20;cycle++) {
                s.config.put(AntiRecallSettings.NOTICE_MARKER.id(),true); s.set(true);
                row.marked(true); var both=new Canvas(); drawable.draw(both);
                expect(both.lines>0 && both.paths>0 && row.row.frames.size()==1,"combined");
                s.config.put(AntiRecallSettings.DYNAMIC.id(),false); s.set(true);
                row.marked(true); var marker=new Canvas(); drawable.draw(marker);
                expect(marker.lines>0 && marker.paths==0 && row.row.frames.isEmpty(),"marker only");
                s.config.put(AntiRecallSettings.DYNAMIC.id(),true); s.set(true);
                s.config.put(AntiRecallSettings.NOTICE_MARKER.id(),false); s.set(true);
                expect(s.current==owner && row.body.alpha==1f && row.row.overlay.items.size()==1,"dynamic only");
            }
            drawable.draw(new Canvas());
            var late=row.row.frames.iterator().next();
            for(var listener:List.copyOf(row.row.attaches)) listener.onViewDetachedFromWindow(row.row);
            expect(row.row.frames.isEmpty() && row.row.overlay.items.isEmpty() && row.body.layouts.isEmpty(),"detach stops motion");
            for(var listener:List.copyOf(row.row.attaches)) listener.onViewAttachedToWindow(row.row);
            drawable.draw(new Canvas());
            row.data.d.b.field_msgId=43; row.data.d.b.field_msgSvrId=92; row.bind(); row.marked(false);
            late.run(); expect(row.row.frames.isEmpty(),"recycle suppresses old frame");
            row.data.d.b.field_msgId=42; row.data.d.b.field_msgSvrId=91; row.bind(); drawable.draw(new Canvas());
            s.config.put(AntiRecallSettings.DYNAMIC.id(), false); s.set(true); row.marked(false);
            expect(!hooks.containsKey(row.bind) && row.row.frames.isEmpty(),"neither decoration needs row observation");
            s.config.put(AntiRecallSettings.DYNAMIC.id(),true); s.set(true); row.bind();
            var fresh=row.row.overlay.items.iterator().next(); fresh.draw(new Canvas());
            expect(fresh!=drawable && row.row.frames.size()==1,"restart restores account record");
            row.row.windowVisibility=8;
            var next=row.row.frames.iterator().next(); row.row.frames.clear(); next.run();
            fresh.draw(new Canvas()); expect(row.row.frames.isEmpty(),"hidden window stops");
            row.row.windowVisibility=0; fresh.draw(new Canvas());
            s.reap=false; s.config.put(AntiRecallSettings.ENABLED.id(),false);
            s.registry.apply(s.config,environment());
            expect(!s.current.isActive() && !s.reap && used(s.services,"cacheBytes")>=AntiRecallSettings.MOTION_BYTES
                    && used(s.services,"ownedHandles")>0,"pending UI still charged");
            late.run(); fresh.draw(new Canvas());
            settle(s.current); expect(s.reap,"UI completion requests resource recovery");
            s.set(false); late.run(); fresh.draw(new Canvas());
            expect(row.row.frames.isEmpty() && row.row.attaches.isEmpty(),"old generation retired");
        } finally { db.reset(); db.account="one"; db.outgoing=1; }
        System.out.println("PASS dynamic recall: 3 styles, geometry, hot switches x20, lifecycle and late frames");
    }
    static void historyAndRetry() throws Throwable {
        var db=gp0.j1.store.f; db.reset(); db.account="retained"; db.outgoing=0;
        try (var s=new Session()) {
            s.config.put(AntiRecallSettings.NOTICE_MARKER.id(), false);
            s.config.put(AntiRecallSettings.NOTICE.id(), false);
            s.set(true);
            var target=b41.t.class.getMethod("c",String.class,long.class,com.tencent.mm.modelbase.p0.class,
                    String.class,String.class,String.class);
            invokeArguments(target,new AtomicInteger(),null,List.of("room",91L,new com.tencent.mm.modelbase.p0(),
                    "测试撤回了一条消息","",""));
            settle(s.current);
            var first=new Row();
            expect(!hooks.containsKey(first.bind) && db.inserts==0,"record only");
            s.config.put(AntiRecallSettings.DYNAMIC.id(),true); s.set(true);
            first.bind(); expect(first.row.overlay.items.size()==1,"recall before decoration enabled");
            first.row.overlay.items.iterator().next().draw(new Canvas());
            var rows=new ArrayList<Row>();
            int paths=android.graphics.Path.builds;
            for (int i=0;i<64;i++) {
                Row next=new Row(); rows.add(next); next.bind();
                next.row.overlay.items.iterator().next().draw(new Canvas());
            }
            expect(android.graphics.Path.builds==paths && first.row.frames.isEmpty() && first.row.attaches.isEmpty()
                    && first.row.overlay.items.isEmpty(),"65th row evicts oldest, one shared path");
            Row failed=rows.get(1); failed.row.overlay.failOnce=true;
            s.config.put(AntiRecallSettings.ENABLED.id(),false);
            s.registry.apply(s.config,environment()); settle(s.current);
            expect(!s.problems.isEmpty() && !s.reap && used(s.services,"cacheBytes")==AntiRecallSettings.MOTION_BYTES,
                    "failed detach retains only visual charge");
            for (Row r:rows) expect(r.row.frames.isEmpty() && (r==failed || r.row.attaches.isEmpty()),
                    "one failed row cannot retain peers");
            s.problems.clear(); s.set(false);
            expect(failed.row.overlay.items.isEmpty() && failed.row.attaches.isEmpty() && used(s.services,"cacheBytes")==0,
                    "explicit detach retry releases visual charge");
        } finally { db.reset(); db.account="one"; db.outgoing=1; }
        System.out.println("PASS disabled history, 64/65 eviction, one brush, partial detach retention and retry");
    }
    static void capacity() throws Exception {
        try (var s = new Session()) {
            s.config.put(AntiRecallSettings.DYNAMIC.id(),true);
            var bytes=budget(s.services,"cacheBytes");
            s.set(true); long need=bytes.used(ID); s.set(false);
            long slack=s.definition.budget().cacheBytes()-need;
            try (var held=bytes.reserve(ID, slack)) {
                s.set(true); expect(bytes.used(ID)==s.definition.budget().cacheBytes(),"exact capacity"); s.set(false);
            }
            try (var held=bytes.reserve(ID,slack+1)) {
                s.config.put(AntiRecallSettings.ENABLED.id(),true);
                s.registry.apply(s.config,environment()); settle(s.current);
                expect(!s.current.isActive() && !s.problems.isEmpty() && hooks.isEmpty() && bytes.used(ID)==slack+1,
                        "one-byte denial rolls back registration");
                s.problems.clear(); s.set(false);
            }
            s.set(true); s.set(false);
        }
        System.out.println("PASS visual capacity exact, +1 refusal, rollback and retry");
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
                    s.config.put(AntiRecallSettings.DYNAMIC.id(), true);
                    s.config.put(AntiRecallSettings.NOTICE_MARKER.id(), cycle % 2 == 0);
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
        full(); dynamic(); historyAndRetry(); capacity(); coexist(); installationFailures();
        System.out.println("PASS " + PROFILE + " full and shared checks=" + checks);
    }
}
