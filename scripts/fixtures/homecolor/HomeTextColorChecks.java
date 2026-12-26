package com.nice.mm.runtime;
import static com.nice.mm.runtime.PaymentInstallationBudgetChecks.*;
import android.app.Application;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.LinearGradient;
import android.graphics.Shader;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.RelativeLayout;
import android.widget.TextView;
import com.nice.mm.core.config.ConfigSchema;
import com.nice.mm.core.feature.*;
import com.nice.mm.runtime.features.homecolor.HomeTextColorFeature;
import com.nice.mm.runtime.host.homecolor.HomeTextColorRuntime;
import com.nice.mm.runtime.host.monet.MonetUiTheme;
import io.github.libxposed.api.XposedInterface;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.*;

/** Actual Nice registry/services/installer/renderer; native callbacks and Android drawing are JVM doubles. */
public final class HomeTextColorChecks {
    private static final Application APP = new Application();
    private static final String ID = HomeTextColorSettings.ID;
    private static final int ORIGINAL = 0xff123456, TITLE = 0xff315579, SUBTITLE = 0xff7799bb;
    private static final Context LAUNCHER = new com.tencent.mm.ui.LauncherUI();
    private HomeTextColorChecks() { }
    private static void check(boolean value, String message) { if (!value) throw new AssertionError(message); }
    private static Method legacy() throws Exception {
        return com.tencent.mm.ui.conversation.o2.class.getDeclaredMethod("getView", int.class, View.class, ViewGroup.class);
    }
    private static Method adapter(Class<?> type) throws Exception {
        return type.getDeclaredMethod("getView", int.class, View.class, ViewGroup.class);
    }
    public static final class FaultText extends TextView {
        boolean failAfter, refuseRestore;
        int colorWrites;
        FaultText(Context context) { super(context); }
        @Override public void setTextColor(ColorStateList value) {
            if (refuseRestore && value.getDefaultColor() == ORIGINAL) throw new IllegalStateException("restore fixture");
            super.setTextColor(value);
            colorWrites++;
            if (failAfter) { failAfter = false; throw new IllegalStateException("after-write fixture"); }
        }
    }
    private static final class Row {
        final RelativeLayout root;
        final FaultText title, subtitle, time;
        Row() { this(LAUNCHER); }
        Row(Context context) {
            root = new RelativeLayout(context);
            title = label(context, "nickname_tv", "conversation");
            subtitle = label(context, "last_msg_tv", "summary");
            time = label(context, "update_time_tv", "12:34");
            root.addView(title); root.addView(subtitle); root.addView(time);
        }
        static FaultText label(Context context, String anchor, String value) {
            var text = new FaultText(context); text.setTag(anchor); text.setText(value); text.setTextColor(ORIGINAL); return text;
        }
    }
    private static final class Run implements AutoCloseable {
        final List<Throwable> errors = new ArrayList<>();
        final RuntimeServices services = new RuntimeServices(api(), errors::add);
        final ConfigSchema schema = ConfigSchema.standard();
        final Map<String, Object> values = new HashMap<>(schema.defaults());
        FeatureContext context;
        final FeatureRegistry registry = new FeatureRegistry(schema, services, "com.tencent.mm", errors::add);
        Run() {
            register(ID, context -> { this.context = context; HomeTextColorFeature.install(context, APP); });
            values.put(HomeTextColorSettings.TITLE_COLOR.id(), "#FF315579");
            values.put(HomeTextColorSettings.SUBTITLE_COLOR.id(), "#FF7799BB");
        }
        void register(String id, FeatureRegistry.Installer installer) {
            var definition = FeatureDefinitions.all().stream().filter(d -> d.id().equals(id)).findFirst().orElseThrow();
            registry.register(definition, installer);
        }
        void apply(boolean enabled) {
            values.put(HomeTextColorSettings.ENABLED.id(), enabled); flush();
        }
        void flush() { for (int i = 0; i < 3; i++) { registry.apply(values, 3180); Handler.drain(); } }
        Object invoke(Method target, Object receiver, Object[] args, java.util.concurrent.Callable<Object> nativeBody) throws Throwable {
            var hook = nativeHooks.get(target); check(hook != null, "native hook installed: " + target);
            int[] calls = {0}; Object[] result = {null}; Throwable[] failure = {null};
            var chain = (XposedInterface.Chain) Proxy.newProxyInstance(getClass().getClassLoader(),
                    new Class<?>[]{XposedInterface.Chain.class}, (self, method, arguments) -> switch (method.getName()) {
                        case "getThisObject" -> receiver;
                        case "getArgs" -> Arrays.asList(args);
                        case "proceed", "proceedWith" -> { check(++calls[0] == 1, "host at most once"); yield nativeBody.call(); }
                        default -> throw new AssertionError(method);
                    });
            Looper.onMain(() -> { try { result[0] = hook.intercept(chain); } catch (Throwable error) { failure[0] = error; } });
            check(calls[0] == 1, "host exactly once");
            if (failure[0] != null) throw failure[0];
            return result[0];
        }
        void bind(Row row) throws Throwable {
            invoke(legacy(), new com.tencent.mm.ui.conversation.o2(), new Object[]{0, row.root, row.root}, () -> row.root);
        }
        void healthy() {
            for (var error : errors) error.printStackTrace();
            check(errors.isEmpty(), "no unexpected source/adapter failures");
            check(registry.states().get(ID).equals("ENABLED"), "enabled runtime");
        }
        @Override public void close() throws Exception {
            registry.close(); Handler.drain(); registry.close(); Handler.drain(); registry.close();
            services.close(); released(services);
            check(budget(services, RuntimeServices.class, "cacheBytes") == 0, "all deferred cache weight released");
            check(Handler.pending() == 0, "all owned main callbacks drained");
        }
    }
    private static void sourceBranches() throws Throwable {
        try (var run = new Run()) {
            run.apply(true); check(nativeHooks.size() == 9, "seven modifying plus holder/resume success hooks");
            Row row = new Row(); run.bind(row);
            int boundWrites = row.title.colorWrites;
            Handler.drain(); run.healthy();
            check(row.title.colorWrites == boundWrites, "stable post-bind check must not rewrite title");
            check(row.title.getCurrentTextColor() == TITLE, "conversation title");
            check(row.subtitle.getCurrentTextColor() == SUBTITLE && row.time.getCurrentTextColor() == SUBTITLE, "summary and time subtitle");
            check(MonetUiTheme.isForegroundProtected(row.title), "explicit foreground ownership");
            run.invoke(legacy(), new com.tencent.mm.ui.conversation.o2(), new Object[]{0, row.root, row.root}, () -> {
                check(row.title.getCurrentTextColor() == ORIGINAL, "restore before native recycle"); return row.root;
            });
            var failure = new IllegalArgumentException("native failure fixture");
            try { run.invoke(legacy(), new com.tencent.mm.ui.conversation.o2(), new Object[]{0,row.root,row.root}, () -> { throw failure; }); throw new AssertionError("native exception lost"); }
            catch (IllegalArgumentException expected) { check(expected == failure, "original native exception preserved"); }
            run.bind(row); row.title.setTextColor(0xff998877); run.apply(false);
            check(row.title.getCurrentTextColor() == 0xff998877, "later native write not overwritten");
            check(row.subtitle.getCurrentTextColor() == ORIGINAL, "disable restores original identity");
            check(!MonetUiTheme.isForegroundProtected(row.title), "foreground ownership relinquished");
        }
        try (var run = new Run()) {
            run.apply(true);
            Row row = new Row(); run.bind(row);
            row.title.setTextColor(0xff345678);
            Handler.drain(); run.healthy();
            check(row.title.getCurrentTextColor() == TITLE, "post-bind native color is corrected");
            run.apply(false);
            check(row.title.getCurrentTextColor() == 0xff345678, "restore native post-bind color");
        }
        try (var run = new Run()) {
            run.values.put(HomeTextColorSettings.TITLE_COLOR.id(), "#FF112233,#FF445566"); run.apply(true);
            Row row = new Row(); Shader original = new Shader(); row.title.getPaint().setShader(original);
            run.bind(row); run.healthy(); check(row.title.getPaint().getShader() instanceof LinearGradient, "source horizontal gradient");
            LinearGradient gradient = (LinearGradient) row.title.getPaint().getShader();
            check(gradient.start == 0xff112233 && gradient.end == 0xff445566 && gradient.width > 0, "source gradient stops and text width");
            row.title.setText("short");
            Handler.drain(); run.healthy();
            LinearGradient resized = (LinearGradient) row.title.getPaint().getShader();
            check(resized.width == row.title.getPaint().measureText("short") && resized.width != gradient.width,
                "changed text width refreshes the gradient");
            run.apply(false); check(row.title.getPaint().getShader() == original, "exact original shader restored");
        }
        try (var run = new Run()) {
            run.apply(true);
            Row row = new Row(); run.bind(row);
            row.title.setTag("last_msg_tv"); row.subtitle.setTag("nickname_tv");
            row.time.setVisibility(android.view.View.GONE);
            Handler.drain(); run.healthy();
            check(row.title.getCurrentTextColor() == SUBTITLE && row.subtitle.getCurrentTextColor() == TITLE,
                "post-bind role exchange with the same views");
            check(row.time.getCurrentTextColor() == ORIGINAL && !MonetUiTheme.isForegroundProtected(row.time),
                "hidden time relinquishes its color and protection");
            run.apply(false);
            check(row.title.getCurrentTextColor() == ORIGINAL && row.subtitle.getCurrentTextColor() == ORIGINAL,
                "close restores exchanged views");
        }
        try (var run = new Run()) {
            run.values.put(HomeTextColorSettings.TITLE_COLOR.id(), ""); run.values.put(HomeTextColorSettings.SUBTITLE_COLOR.id(), "");
            run.apply(true); Row row = new Row(); run.bind(row); Handler.drain(); run.healthy();
            check(row.title.getCurrentTextColor() == ORIGINAL && row.subtitle.getCurrentTextColor() == ORIGINAL, "empty stays native");
        }
        try (var run = new Run()) {
            run.apply(true); Row contacts = new Row(); contacts.title.setTag("kbq"); contacts.subtitle.setTag("kjp");
            run.invoke(adapter(com.tencent.mm.ui.contact.e.class), new com.tencent.mm.ui.contact.e(),
                    new Object[]{0,contacts.root,contacts.root}, () -> contacts.root);
            check(contacts.title.getCurrentTextColor() == TITLE && contacts.subtitle.getCurrentTextColor() == SUBTITLE, "source contact roles");
            Row preference = new Row();
            run.invoke(adapter(com.tencent.mm.ui.base.preference.g0.class), new com.tencent.mm.ui.base.preference.g0(),
                    new Object[]{0,preference.root,preference.root}, () -> preference.root);
            check(preference.title.getCurrentTextColor() == TITLE, "launcher discover/me preference title");
            Row outside = new Row(APP);
            run.invoke(adapter(com.tencent.mm.ui.base.preference.g0.class), new com.tencent.mm.ui.base.preference.g0(),
                    new Object[]{0,outside.root,outside.root}, () -> outside.root);
            check(outside.title.getCurrentTextColor() == ORIGINAL, "non-home preference excluded"); run.healthy();
        }
        for (String spec : new String[]{"#112233", "#112233,#112233"}) try (var run = new Run()) {
            run.values.put(HomeTextColorSettings.TITLE_COLOR.id(), spec);run.apply(true);
            Row row = new Row();run.bind(row);Handler.drain();run.healthy();
            check(row.title.getCurrentTextColor() == 0xff112233, "six-digit source colour is opaque");
            check(row.title.getPaint().getShader() == null, "equal stops use source non-gradient decision");
        }
        System.out.println("PASS source conversation/contact/preference roles, native exclusions, empty values, six/eight-digit colors, equal stops, gradient, native host once/error and compare-restore");
    }
    private static void modernAndFixed() throws Throwable {
        try (var run = new Run()) {
            run.apply(true); var nativeOwner = new jo5.i0(); var holder = new jo5.s(); Row row = new Row();
            Method initialize = jo5.i0.class.getMethod("b", jo5.s.class, View.class);
            run.invoke(initialize, nativeOwner, new Object[]{holder,row.root}, () -> { nativeOwner.b(holder,row.root); return null; });
            Method bind = jo5.i0.class.getMethod("a", int.class,jo5.s.class,jo5.z.class,com.tencent.mm.storage.k4.class);
            Object[] args = {0,holder,new jo5.z(),new com.tencent.mm.storage.k4()};
            run.invoke(bind,nativeOwner,args,() -> null); Handler.drain(); run.healthy();
            check(row.title.getCurrentTextColor() == TITLE, "modern holder identity route");
            var adapter = new com.tencent.mm.view.recyclerview.WxRecyclerAdapter(); var recycler = new androidx.recyclerview.widget.k3(); recycler.itemView = row.root;
            for (boolean payload : new boolean[]{false,true}) {
                Method method = payload ? adapter.getClass().getMethod("P",recycler.getClass(),int.class,List.class)
                        : adapter.getClass().getMethod("O",recycler.getClass(),int.class);
                run.invoke(method,adapter,payload ? new Object[]{recycler,0,List.of()} : new Object[]{recycler,0},() -> null);
                check(row.title.getCurrentTextColor() == TITLE,"source recycler full/payload bridge");
            }
            var fixed = Row.label(LAUNCHER,"n9","new friends");
            Method factory = com.tencent.mm.ui.gd.class.getMethod("onCreateView",String.class,Context.class,android.util.AttributeSet.class);
            run.invoke(factory,new com.tencent.mm.ui.gd(),new Object[]{"TextView",LAUNCHER,null},() -> fixed);
            Handler.drain(); check(fixed.getCurrentTextColor() == TITLE,"fixed official entry");
            Row measured = new Row(); measured.root.removeView(measured.title);
            var nativeText = new com.tencent.mm.ui.base.NoMeasuredTextView(LAUNCHER); nativeText.setTag("nickname_tv"); measured.root.addView(nativeText);
            run.bind(measured); Handler.drain(); check(nativeText.getCurrentTextColor() == TITLE,"source NoMeasuredTextView access");
            run.apply(false); check(nativeText.getCurrentTextColor() == ORIGINAL && fixed.getCurrentTextColor() == ORIGINAL,"all native/fixed owners restored");
            check(run.errors.isEmpty(), "native and fixed branches healthy");
        }
        System.out.println("PASS production modern holder identity, both RecyclerView bridges, fixed contacts and NoMeasuredTextView source paths");
    }
    private static void lifecycleFailures() throws Throwable {
        for (int at = 1; at <= 9; at++) try (var run = new Run()) {
            failAt = attempts + at; run.apply(true); failAt = -1;
            check(!run.errors.isEmpty(), "installation failure recorded"); run.apply(false);
            check(nativeHooks.isEmpty(), "partial installation rolled back");
            check(budget(run.services,RuntimeServices.class,"cacheBytes") == 0,"failed installation weight returned");
        } finally { failAt = -1; }
        try (var run = new Run()) {
            run.apply(true); Row row = new Row(); row.title.failAfter = true; run.bind(row);
            check(!run.errors.isEmpty(), "after-write failure recorded"); run.apply(false);
            check(row.title.getCurrentTextColor() == ORIGINAL,"partial native write restored from pre-write ledger");
        }
        try (var run = new Run()) {
            run.apply(true); Row row = new Row(), other = new Row(); run.bind(row); run.bind(other); Handler.drain();
            row.title.refuseRestore = true; run.apply(false);
            check(run.registry.states().get(ID).equals("FAILED"), "restore failure prevents generation replacement");
            check(budget(run.services,RuntimeServices.class,"cacheBytes") == HomeTextColorSettings.STATE_BYTES,"cleanup failure retains 4MiB charge");
            check(other.title.getCurrentTextColor() == ORIGINAL,"failure isolation restores other row");
            run.apply(true); check(run.registry.states().get(ID).equals("FAILED"), "old debt blocks reopen");
            row.title.refuseRestore = false; run.errors.clear(); run.apply(false);
            check(row.title.getCurrentTextColor() == ORIGINAL,"explicit cleanup retry restores native");
        }
        try (var run = new Run()) {
            for (int i = 0; i < 20; i++) {
                run.apply(true); Row row = new Row(); run.bind(row); run.apply(false); Handler.drain();
                check(row.title.getCurrentTextColor() == ORIGINAL,"late post cannot recolor closed generation");
                check(nativeHooks.isEmpty(),"20-cycle hook release");
            }
        }
        System.out.println("PASS all 9 install rollback positions, partial writes, failed cleanup charged/retried, isolated restoration and 20 enable/disable/late-post cycles");
    }
    private static void replayAndConfiguration() throws Throwable {
        for(boolean recycler:new boolean[]{false,true})try(var run=new Run()) {
            var activity=new com.tencent.mm.ui.LauncherUI();var root=new RelativeLayout(activity);
            activity.window.decor=root;Row conversation=new Row(activity),contacts=new Row(activity),preference=new Row(activity);
            contacts.title.setTag("kbq");contacts.subtitle.setTag("kjp");
            if(recycler){
                var list=new androidx.recyclerview.widget.RecyclerView(activity);list.addView(conversation.root);list.addView(contacts.root);root.addView(list);
            }else{
                var list=new android.widget.ListView(activity);list.setAdapter(new com.tencent.mm.ui.conversation.o2());list.addView(conversation.root);root.addView(list);
                var contactList=new android.widget.ListView(activity);contactList.setAdapter(new android.widget.HeaderViewListAdapter(new com.tencent.mm.ui.contact.e()));contactList.addView(contacts.root);root.addView(contactList);
            }
            var prefList=new android.widget.ListView(activity);prefList.setAdapter(new com.tencent.mm.ui.base.preference.g0());prefList.addView(preference.root);root.addView(prefList);
            Method resume=android.app.Activity.class.getDeclaredMethod("onResume");
            run.apply(true);run.invoke(resume,activity,new Object[0],()->null);Handler.drain();run.healthy();
            check(conversation.title.getCurrentTextColor()==TITLE && contacts.title.getCurrentTextColor()==TITLE && preference.title.getCurrentTextColor()==TITLE,"single existing-row replay for all native roles");
            int installed=attempts;run.values.put(ConfigSchema.LOGGING_ENABLED.id(),true);run.flush();check(attempts==installed,"unrelated setting never reinstalls home runtime");
            run.values.put(HomeTextColorSettings.TITLE_COLOR.id(),"#FF123ABC");run.flush();
            check(conversation.title.getCurrentTextColor()==ORIGINAL,"old generation restores before replacement");
            run.invoke(resume,activity,new Object[0],()->null);Handler.drain();run.healthy();
            check(conversation.title.getCurrentTextColor()==0xff123abc && contacts.title.getCurrentTextColor()==0xff123abc && preference.title.getCurrentTextColor()==0xff123abc,"config reinstall replays existing native rows without rebinding");
            conversation.title.setTextColor(0xff998877);run.invoke(resume,activity,new Object[0],()->null);Handler.drain();
            check(conversation.title.getCurrentTextColor()==0xff998877,"replay is once per generation, not resume polling");
            run.apply(false);check(contacts.title.getCurrentTextColor()==ORIGINAL,"replayed state restores on close");
        }
        try(var run=new Run()){
            run.apply(true);var resources=new com.nice.mm.runtime.host.homecolor.HomeTextColorResources(run.context);
            int[][] states=new int[32][2];int[] colors=new int[32];Arrays.fill(colors,ORIGINAL);
            check(resources.accepts(new ColorStateList(states,colors)),"32 states / 64 terms accepted");
            states[0]=new int[3];check(!resources.accepts(new ColorStateList(states,colors)),"65 state terms refused");
            check(!resources.accepts(new ColorStateList(new int[33][0],new int[33])),"33 states refused");resources.stopUpdates();
        }
        System.out.println("PASS legacy/wrapped-list/recycler existing-role replay, config reinstall, unrelated settings, once-only resume and exact color-state capacities");
    }
    private static void capacityAndRejection() throws Throwable {
        // Keep every row live so a weak-key collection cannot hide a capacity violation.
        try (var run = new Run()) {
            run.values.put(HomeTextColorSettings.SUBTITLE_COLOR.id(), ""); run.apply(true);
            var rows = new ArrayList<Row>();
            for (int i=0;i<256;i++) { Row row=new Row();rows.add(row);run.bind(row);Handler.drain(); }
            run.healthy();check(rows.get(255).title.getCurrentTextColor()==TITLE,"256 live row boundary");
            Row excess=new Row();run.bind(excess);check(!run.errors.isEmpty(),"257th row refuses explicitly");
            run.apply(false);for(var row:rows)check(row.title.getCurrentTextColor()==ORIGINAL,"no evicted restore debt");
        }
        try (var run = new Run()) {
            run.apply(true); var rows=new ArrayList<Row>();
            for(int i=0;i<170;i++){Row row=new Row();rows.add(row);run.bind(row);Handler.drain();}
            Row boundary=new Row();boundary.root.removeView(boundary.time);rows.add(boundary);run.bind(boundary);Handler.drain();
            run.healthy();check(boundary.subtitle.getCurrentTextColor()==SUBTITLE,"512 live owner boundary");
            Row excess=new Row();run.bind(excess);check(!run.errors.isEmpty(),"513th owner refuses, never evicts");
            run.apply(false);for(var row:rows)check(row.title.getCurrentTextColor()==ORIGINAL,"all 512 owners restored");
        }
        try (var run = new Run()) {
            run.apply(true);var resources=new com.nice.mm.runtime.host.homecolor.HomeTextColorResources(run.context);
            try {
                for(int i=0;i<512;i++)resources.post("capacity-"+i,()->kotlin.Unit.INSTANCE);
                resources.post("capacity-0",()->kotlin.Unit.INSTANCE);
                check(Handler.pending()==512,"same-key replacement does not expand 512 queue");
                boolean rejected=false;try{resources.post("overflow",()->kotlin.Unit.INSTANCE);}catch(java.util.concurrent.RejectedExecutionException e){rejected=true;}
                check(rejected,"513th queued update rejected");
            } finally { resources.stopUpdates(); }
            check(resources.drained(),"all test-owned callback reservations returned");
            run.apply(false);check(Handler.pending()==0,"abort-triggered production cleanup also drained");
        }
        try (var run = new Run()) {
            Handler.rejecting=true;try{run.apply(true);}finally{Handler.rejecting=false;}
            check(!run.errors.isEmpty(),"native queue rejection reported");run.apply(false);
            check(nativeHooks.isEmpty() && budget(run.services,RuntimeServices.class,"cacheBytes")==0,"queue rejection rolls back hooks and charged state");
            run.errors.clear();run.apply(true);run.healthy();
        }
        System.out.println("PASS 256/257 live rows, 512/513 owners and callbacks, coalescing, no eviction, platform refusal and full return");
    }
    private static void traversalAndReplacement() throws Throwable {
        for (boolean overflow:new boolean[]{false,true}) try(var run=new Run()) {
            run.apply(true);Row row=new Row();int extra=2048-4+(overflow?1:0);
            for(int i=0;i<extra;i++)row.root.addView(new View(LAUNCHER));
            run.bind(row);Handler.drain();
            check(run.errors.isEmpty()!=overflow,"2048/2049 node boundary");
            run.apply(false);check(row.title.getCurrentTextColor()==ORIGINAL,"node refusal has no leaked writes");
        }
        for(boolean overflow:new boolean[]{false,true})try(var run=new Run()) {
            run.apply(true);Row row=new Row();row.root.removeView(row.title);
            ViewGroup parent=row.root;
            for(int i=0;i<31+(overflow?1:0);i++){var child=new RelativeLayout(LAUNCHER);parent.addView(child);parent=child;}
            parent.addView(row.title);run.bind(row);Handler.drain();
            check(run.errors.isEmpty()!=overflow,"depth 32/33 capacity");run.apply(false);
        }
        for(boolean overflow:new boolean[]{false,true})try(var run=new Run()) {
            run.apply(true);Row row=new Row();row.root.removeView(row.subtitle);row.root.removeView(row.time);
            row.title.setText("x".repeat(65536+(overflow?1:0)));run.bind(row);Handler.drain();
            check(run.errors.isEmpty()!=overflow,"65536/65537 text capacity");run.apply(false);
        }
        try(var run=new Run()) {
            run.apply(true);Row row=new Row();row.root.removeView(row.title);
            var wrapped=Row.label(LAUNCHER,"ignored","old wrapped");
            var owner=new com.tencent.mm.ui.widget.MMNeat7extView(LAUNCHER,wrapped);owner.setTag("nickname_tv");row.root.addView(owner);
            run.bind(row);Handler.drain();check(wrapped.getCurrentTextColor()==TITLE,"Neat wrapper source setter");
            var replacement=Row.label(LAUNCHER,"ignored","new native");replacement.setTextColor(0xff998877);
            owner.wrapped=replacement;owner.textColor=0xff998877;owner.removeView(wrapped);owner.addView(replacement);
            run.apply(false);
            check(wrapped.getCurrentTextColor()==ORIGINAL,"old exact wrapped node restored");
            check(replacement.getCurrentTextColor()==0xff998877 && owner.textColor==0xff998877,"replacement and its wrapper state untouched");
            check(!MonetUiTheme.isForegroundProtected(owner),"wrapper protection released");
        }
        System.out.println("PASS tree/text exact boundaries, failure cleanup and native Neat replacement identity isolation");
    }
    private static void sharedSurfaceBindings() throws Throwable {
        String immersive="four_page_immersive", key=ImmersiveSettings.ENABLE.id();
        for(boolean colorFirst:new boolean[]{true,false})for(boolean closeColorFirst:new boolean[]{true,false})
            try(var run=new Run()) {
                int[] observations={0};
                run.register(immersive,context->{
                    for(Class<?> type:List.of(com.tencent.mm.ui.contact.e.class,com.tencent.mm.ui.base.preference.g0.class))
                        context.after(adapter(type),call->{check(call.result()==call.argument(1),"immersive observes exact native row");observations[0]++;});
                });
                for(int cycle=0;cycle<20;cycle++) {
                    for(String feature:colorFirst?List.of(ID,immersive):List.of(immersive,ID)) {
                        run.values.put(feature.equals(ID)?HomeTextColorSettings.ENABLED.id():key,true);run.flush();
                    }
                    run.healthy();
                    for(Class<?> type:List.of(com.tencent.mm.ui.contact.e.class,com.tencent.mm.ui.base.preference.g0.class)) {
                        Row row=new Row();
                        if(type==com.tencent.mm.ui.contact.e.class){row.title.setTag("kbq");row.subtitle.setTag("kjp");}
                        Object receiver=type.getConstructor().newInstance();int previous=observations[0];
                        run.invoke(adapter(type),receiver,new Object[]{0,row.root,row.root},()->row.root);
                        check(row.title.getCurrentTextColor()==TITLE && observations[0]==previous+1,
                                "real colour renderer and immersive observer both run");
                    }
                    if(closeColorFirst){run.apply(false);check(run.registry.states().get(immersive).equals("ENABLED"),"observer survives colour close");}
                    run.values.put(key,false);run.flush();
                    if(!closeColorFirst){Row row=new Row();run.bind(row);check(row.title.getCurrentTextColor()==TITLE,"real colour survives immersive close");run.apply(false);}
                    check(nativeHooks.isEmpty(),"no dynamic surface binding residue");
                }
            }
        System.out.println("PASS real HomeTextColor installer/rendering + exact immersive success subscribers: contacts/preference, both enable/close orders x20, independent colour and observation, clean restart; immersive callbacks are explicit peer doubles");
    }
    private static void sharedHomeChain() throws Throwable {
        String extension="home_extension", immersive="four_page_immersive";
        String[][] orders={{ID,extension,immersive},{ID,immersive,extension},{extension,ID,immersive},
                {extension,immersive,ID},{immersive,ID,extension},{immersive,extension,ID}};
        for(String[] order:orders)for(boolean homeClosesFirst:new boolean[]{false,true})try(var run=new Run()) {
            var trace=new ArrayList<String>();
            for(String peer:new String[]{extension,immersive})run.register(peer,context->context.modify(legacy(),call->{
                trace.add(peer+":before");Object result=call.proceed();trace.add(peer+":after");return result;
            }));
            for(int cycle=0;cycle<20;cycle++) {
                for(String feature:order){run.values.put(FeatureDefinitions.all().stream().filter(d->d.id().equals(feature)).findFirst().orElseThrow().enabled().id(),true);run.flush();}
                Row row=new Row();run.bind(row);Handler.drain();run.healthy();
                check(row.title.getCurrentTextColor()==TITLE,"home colour survives shared wrappers");
                check(trace.equals(List.of(extension+":before",immersive+":before",immersive+":after",extension+":after")),"reviewed home wrapper order");trace.clear();
                if(homeClosesFirst){run.apply(false);check(nativeHooks.containsKey(legacy()),"peers survive home close");}
                for(String peer:new String[]{extension,immersive}){run.values.put(FeatureDefinitions.all().stream().filter(d->d.id().equals(peer)).findFirst().orElseThrow().enabled().id(),false);run.flush();}
                if(!homeClosesFirst){run.bind(row);Handler.drain();check(row.title.getCurrentTextColor()==TITLE,"home survives peer close");run.apply(false);}
                check(nativeHooks.isEmpty(),"shared cycle leaves no physical hooks");
            }
        }
        System.out.println("PASS exact production home sharing manager: all six owner orders, both close directions, 240 reopen cycles and host once; peer callback bodies are explicit doubles");
    }
    private static void messageIndependence() throws Throwable {
        for(boolean homeFirst:new boolean[]{false,true})for(boolean homeClosesFirst:new boolean[]{false,true})try(var run=new Run()) {
            run.register(MessageTextColorSettings.ID,c->com.nice.mm.runtime.features.textcolor.MessageTextColorFeature.install(c,APP));
            for(int cycle=0;cycle<20;cycle++){
                if(homeFirst)run.apply(true);
                run.values.put(MessageTextColorSettings.ENABLED.id(),true);run.flush();
                if(!homeFirst)run.apply(true);
                Row row=new Row();run.bind(row);Handler.drain();run.healthy();check(row.title.getCurrentTextColor()==TITLE,"home display with message runtime");
                check(run.registry.states().get(MessageTextColorSettings.ID).equals("ENABLED"),"independent message installer enabled");
                if(homeClosesFirst)run.apply(false);
                run.values.put(MessageTextColorSettings.ENABLED.id(),false);run.flush();
                if(!homeClosesFirst){run.bind(row);Handler.drain();check(row.title.getCurrentTextColor()==TITLE,"message close leaves home intact");run.apply(false);}
                check(nativeHooks.isEmpty(),"both actual colour installers release independently");
            }
        }
        System.out.println("PASS real message/home installers: 80 dual-enable/close order cycles and independent resource release; message render paths covered by message suite");
    }
    public static void main(String[] args) throws Throwable {
        sourceBranches(); modernAndFixed(); lifecycleFailures(); replayAndConfiguration(); capacityAndRejection(); traversalAndReplacement(); sharedHomeChain();sharedSurfaceBindings(); messageIndependence();
        System.out.println("PASS homepage-colour production installer checks; ART/pixels/real scrolling and long-term memory remain unverified");
    }
}