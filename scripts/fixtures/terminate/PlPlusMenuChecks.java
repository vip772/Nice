package com.nice.mm.runtime;

import android.app.Activity;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Process;
import android.view.View;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.feature.FeatureDefinitions;
import com.nice.mm.core.feature.QuickSettingsSettings;
import com.nice.mm.core.feature.QuickTerminateSettings;
import com.nice.mm.core.feature.ScriptPluginSettings;
import com.nice.mm.runtime.entry.SettingsEntry;
import com.nice.mm.runtime.plugin.HostPluginRuntime;
import com.tencent.mm.ui.wg;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import static com.nice.mm.runtime.GameEmojiChecks.check;
import static com.nice.mm.runtime.PaymentInstallationBudgetChecks.*;
import static com.nice.mm.runtime.QuickTerminateChecks.*;
import static com.nice.mm.runtime.QuickSettingsChecks.position;

/** Real interpreter, owner, resources and hook composition; explicit Android/native menu doubles. */
public final class PlPlusMenuChecks {
    private static final ConcurrentHashMap<Integer, Object> HANDLES = new ConcurrentHashMap<>();
    private static final List<Object> CLICKS = new CopyOnWriteArrayList<>();
    private static volatile CountDownLatch entered, proceed;
    private static volatile boolean foreignDenied, capDenied;

    public static void beforeRegister() throws Exception {
        entered.countDown();
        if (!proceed.await(4, TimeUnit.SECONDS)) throw new IllegalStateException("fixture registration wait");
    }
    public static void record(int id, Object handle) { HANDLES.put(id, handle); }
    public static void clicked(Object activity) { CLICKS.add(activity == null ? "null" : activity); }
    public static Object otherHandle() { return HANDLES.get(1); }
    public static void deniedForeign() { foreignDenied = true; }
    public static void deniedCapacity() { capDenied = true; }
    private static final String PL = "nice.usePlCompatibility();\nimport com.nice.mm.runtime.PlPlusMenuChecks;\n";
    private static final String A = PL + """
        Object front, tail;
        void accept(Object page) { PlPlusMenuChecks.clicked(page); }
        void onLoad() {
            PlPlusMenuChecks.beforeRegister();
            tail = registerPlusMenu("A-tail", new Consumer() {
                public void accept(Object page) { removeMenu(tail); }
            });
            PlPlusMenuChecks.record(0, tail);
            front = registerPlusMenu("A-front", "icon.png", true, this);
            PlPlusMenuChecks.record(1, front);
            PlPlusMenuChecks.record(2, registerPlusMenu("A-front2", true, new Consumer() {
                public void accept(android.app.Activity page) { PlPlusMenuChecks.clicked(page); front.remove(); }
            }));
            PlPlusMenuChecks.record(3, registerPlusMenu("A-bad-icon", "../not-private.png", this));
            try { registerPlusMenu("excess", this); } catch (Exception e) { PlPlusMenuChecks.deniedCapacity(); }
        }
        """;
    private static final String B = PL + """
        void accept(Object page) { PlPlusMenuChecks.clicked(page); }
        void onLoad() {
            removeMenu(PlPlusMenuChecks.otherHandle());
            try { PlPlusMenuChecks.otherHandle().unregister(); } catch (Exception e) { PlPlusMenuChecks.deniedForeign(); }
            PlPlusMenuChecks.record(4, registerPlusMenu("B", true, this));
        }
        """;
    private static final String SIMPLE = PL + """
        void accept(Object page) { PlPlusMenuChecks.clicked(page); }
        void onLoad() { PlPlusMenuChecks.record(5, registerPlusMenu("Cycle", true, this)); }
        """;
    private static void write(Path root, String id, String script) throws Exception {
        Path dir = Files.createDirectories(root.resolve(id));
        Files.writeString(dir.resolve("info.prop"), "runtime=host\napi=2\nprocess=main\n");
        Files.writeString(dir.resolve("main.java"), script);
    }
    private static void waitFor(BooleanSupplier condition, String message) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(6);
        do {
            Handler.drain();
            if (condition.getAsBoolean()) return;
            Thread.sleep(5);
        } while (System.nanoTime() < deadline);
        throw new AssertionError(message);
    }
    private static HostPluginRuntime runtime;
    private static void register(QuickSettingsChecks.Session session, Path source) throws Exception {
        var open = HostPluginRuntime.class.getDeclaredMethod("open", FeatureContext.class, android.app.Application.class, Path.class);
        open.setAccessible(true);
        var definition = FeatureDefinitions.all().stream().filter(d -> d.id().equals(ScriptPluginSettings.ID)).findFirst().orElseThrow();
        session.registry.register(definition, feature -> runtime = (HostPluginRuntime) open.invoke(null, feature, session.app, source));
    }
    private static void selected(QuickSettingsChecks.Session session, String ids, boolean enable) {
        session.values.put(ScriptPluginSettings.SELECTED.id(), ids);
        session.enabled(ScriptPluginSettings.ID, enable);
        HostPluginRuntime.configure(session.values);
    }
    private static List<String> titles(wg menu) {
        var list = new ArrayList<String>();
        for (int i = 0; i < menu.s.size(); i++) {
            check(i == menu.s.keyAt(i), "exact position-key storage");
            list.add(menu.s.get(i).b.a);
        }
        return list;
    }
    private static boolean registered(int id) {
        Object handle = HANDLES.get(id);
        if (handle == null) return false;
        try { return (Boolean) handle.getClass().getMethod("isRegistered").invoke(handle); }
        catch (ReflectiveOperationException failure) { throw new AssertionError(failure); }
    }
    private static boolean activeMenuHooks() throws Exception {
        return nativeHooks.keySet().equals(java.util.Set.of(SHOW, CLICK, RENDER, Activity.class.getMethod("onResume")));
    }
    private static void clickView(wg menu, View view, int position) { onMain(CLICK, menu, null, view, position, 0L); }
    private static void stop(QuickSettingsChecks.Session session) throws Exception {
        session.enabled(ScriptPluginSettings.ID, false);
        waitFor(() -> runtime.cleanupComplete(), "PL runtime cleanup debt did not drain: " + session.errors);
        session.apply();
    }

    private static void behavior(Path root) throws Exception {
        entered = new CountDownLatch(1); proceed = new CountDownLatch(1);
        write(root, "alpha", A); write(root, "beta", B);
        Files.write(root.resolve("alpha/icon.png"), new byte[]{7});
        try (var s = new QuickSettingsChecks.Session()) {
            register(s, root);
            s.enabled(QuickTerminateSettings.ID, true);
            selected(s, "alpha", true);
            check(entered.await(4, TimeUnit.SECONDS), "PL plugin reached install boundary: " + s.errors);
            var original = original(); var menu = new wg(original);
            Activity activity = new Activity(); menu.t = activity; runtime.resumed(activity);
            show(menu);
            int nativePosition = position(menu, "扫一扫");
            View nativeOld = render(menu.r, nativePosition, null);
            check(!registered(1) && activeMenuHooks(), "tracked already-open popup: registered=" + registered(1) + ", hooks=" + nativeHooks.keySet() + ", errors=" + s.errors);
            proceed.countDown();
            waitFor(() -> capDenied && position(menu,"A-bad-icon") >= 0, "real worker/load, capacity and visible refresh failed: titles=" + titles(menu) + ", handles=" + HANDLES.keySet() + ", errors=" + s.errors);
            check(titles(menu).subList(0, 2).equals(List.of("A-front","A-front2")), "front registration order");
            check(titles(menu).equals(List.of("A-front","A-front2","扫一扫","收付款","一键强停","Nice","A-tail","A-bad-icon")), "registration and native ordering: " + titles(menu));
            check(original.size() == 2 && menu.s != original, "no edit to aliased native config");
            clickView(menu, nativeOld, nativePosition);
            check(CLICKS.isEmpty() && menu.clicks == 0, "old native view cannot select a newly inserted PL action");
            int p = position(menu,"A-front"); View first = render(menu.r,p,null);
            check(icon(first).getDrawable().getClass().getSimpleName().equals("PlPlusIcon") && BitmapFactory.decodedOffMain,
                    "icon staged on the worker and rendered from memory");
            int decodes = BitmapFactory.plusDecodes;
            render(menu.r,p,first);
            check(decodes == BitmapFactory.plusDecodes, "binding must never decode an icon");
            clickView(menu,first,p); clickView(menu,first,p);
            check(CLICKS.equals(List.of(activity)) && menu.dismisses == 1, "script callback Activity, dismiss, and same-ID dedup");
            selected(s,"alpha\nbeta",true);
            waitFor(() -> foreignDenied && registered(4) && position(menu,"B") >= 0,"foreign handle attempts/second PL owner: " + s.errors);
            check(registered(1) && titles(menu).subList(0, 3).equals(List.of("A-front","A-front2","B")), "owner isolation and global registration order");
            int b = position(menu,"B"); menu.t = new Activity(); clickView(menu,render(menu.r,b,null),b);
            check(CLICKS.equals(List.of(activity,"null")), "only the matching resumed Activity or null enters BeanShell callback");
            int self = position(menu,"A-front2"); menu.t = activity;
            clickView(menu,render(menu.r,self,null),self);
            check(!registered(1),"owned direct handle remove is supported inside script callback");
            clickView(menu,first,p); Handler.drain(); clickView(menu,first,p);
            check(CLICKS.size() == 3 && menu.clicks == 0 && SettingsEntry.opens == 0 && Process.kills == 0,
                    "retired view cannot reach script/native/sibling actions before or after compaction");
            int tail = position(menu,"A-tail");
            clickView(menu,render(menu.r,tail,null),tail); Handler.drain();
            check(!registered(0) && position(menu,"A-tail") < 0, "removeMenu removes its own plus handle");
            int old = position(menu,"A-front2"); View late = render(menu.r,old,null);
            menu.r.failing = true; s.enabled(ScriptPluginSettings.ID,false); Handler.drain();
            check(!runtime.cleanupComplete() && !registered(2), "notify failure keeps detach debt charged and entry inactive");
            clickView(menu,late,old);
            check(CLICKS.size() == 3 && menu.clicks == 0,"failed cleanup still blocks late click");
            menu.r.failing = false; stop(s);
            check(titles(menu).size() == 4 && nativeHooks.size() == 3,"PL failure retry releases only PL, retaining both Quick actions");
            var fresh = render(menu.r,position(menu,"Nice"),late);
            clickView(menu,fresh,position(menu,"Nice"));
            clickView(menu,render(menu.r,position(menu,"一键强停"),null),position(menu,"一键强停"));
            check(SettingsEntry.opens == 1 && Process.kills == 1 && menu.clicks == 0,"both prior actions still work");
        } finally { proceed.countDown(); }
    }

    private static void cycles(Path root) throws Exception {
        write(root,"cycle",SIMPLE);
        try (var s = new QuickSettingsChecks.Session()) {
            register(s,root);
            var menu = new wg(original());
            s.enabled(QuickSettingsSettings.ID,false);
            for (int i = 0; i < 20; i++) {
                String first = (i & 1) == 0 ? QuickSettingsSettings.ID : QuickTerminateSettings.ID;
                String second = (i & 1) == 0 ? QuickTerminateSettings.ID : QuickSettingsSettings.ID;
                if (i % 3 == 0) s.enabled(first,true);
                if (i % 3 == 1) { s.enabled(second,true); s.enabled(first,true); }
                HANDLES.remove(5); selected(s,"cycle",true);
                waitFor(() -> registered(5),"PL worker failed to register on cycle " + i);
                check(activeMenuHooks(),"PL alone or shared uses exactly the three native targets");
                s.enabled(first,true); s.enabled(second,true);
                show(menu);
                check(titles(menu).size()==5 && position(menu,"Cycle")==0 && activeMenuHooks(),"three owners coexist independently");
                if (i % 3 == 0) s.enabled(first,false);
                if (i % 3 == 1) s.enabled(second,false);
                if (i % 3 == 2) {
                    // PL observed this row first, before its Quick owner could bind the generation.
                    String title = first.equals(QuickSettingsSettings.ID) ? "Nice" : "一键强停";
                    int old = position(menu, title), callbacks = CLICKS.size();
                    View retired = render(menu.r, old, null);
                    s.values.put(first + ".enabled", false);
                    s.registry.apply(s.values, QuickSettingsChecks.HOST);
                    check(Handler.pending() > 0 && position(menu, title) == old, "Quick row awaiting main detach");
                    clickView(menu, retired, old);
                    Handler.drain(); s.apply();
                    check(position(menu, title) < 0, "Quick row removed after main detach");
                    clickView(menu, retired, old);
                    check(menu.clicks == 0 && SettingsEntry.opens == 0 && Process.kills == 0 && CLICKS.size() == callbacks,
                            "PL-first observation cannot dispatch a retired Quick row during or after detach");
                    s.enabled(first,true); show(menu);
                    check(titles(menu).size() == 5 && activeMenuHooks(), "Quick reopens beside both other owners");
                }
                check(registered(5) && position(menu,"Cycle")==0,"disabling siblings preserves the script row");
                stop(s);
                check(position(menu,"Cycle")<0,"feature disable removes its exact rows");
                s.enabled(first,false);s.enabled(second,false);
                check(nativeHooks.isEmpty() && titles(menu).size()==2,"all three owners release all hooks and rows");
            }
            check(s.errors.isEmpty(),"no unexpected errors in 20 mixed lifecycle cycles: " + s.errors);
        }
    }
    private static void soleContributorDebt(Path root) throws Exception {
        write(root, "single", SIMPLE);
        try (var s = new QuickSettingsChecks.Session()) {
            register(s, root);
            s.enabled(QuickSettingsSettings.ID, false);
            try {
                s.services.exclusiveModification(SHOW, ScriptPluginSettings.ID, call -> null);
                throw new AssertionError("generic plugin hooks cannot enter managed menu lane");
            } catch (IllegalArgumentException expected) { }
            HANDLES.remove(5);
            selected(s, "single", true);
            waitFor(() -> registered(5), "standalone PL binding");
            var menu = new wg(original()); show(menu);
            var old = render(menu.r, 0, null);
            menu.r.failing = true;
            s.enabled(ScriptPluginSettings.ID, false);
            check(nativeHooks.keySet().equals(java.util.Set.of(CLICK)), "only physical stale guard survives failed detach");
            int clicks = CLICKS.size();
            clickView(menu, old, 0);
            check(CLICKS.size() == clicks && menu.clicks == 0, "standalone stale click cannot dispatch to native after compaction");
            menu.r.failing = false;
            stop(s);
            check(nativeHooks.isEmpty() && titles(menu).size() == 2, "standalone retry releases last physical hook");
        }
    }
    public static void main(String[] args) throws Exception {
        var work = Files.createTempDirectory("nice-pl-plus-checks-");
        try {
            behavior(work.resolve("main"));
            cycles(work.resolve("cycles"));
            soleContributorDebt(work.resolve("sole-debt"));
            System.out.println("PASS four PL overloads, opened-menu refresh, positions/icons/Activity, cross-owner handles, dedup, PL-first stale Quick clicks, failure retry, and 20 mixed enable/disable cycles");
        } finally {
            try (var paths = Files.walk(work)) {
                for (Path path : paths.sorted(java.util.Comparator.reverseOrder()).toList()) Files.deleteIfExists(path);
            }
        }
    }
}
