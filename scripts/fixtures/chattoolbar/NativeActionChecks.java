package fixture;

import android.app.Application;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.GridView;
import android.widget.LinearLayout;
import android.widget.ListAdapter;
import android.widget.TextView;
import com.nice.mm.core.config.ConfigSchema;
import com.nice.mm.core.feature.*;
import com.nice.mm.core.host.*;
import com.nice.mm.core.lifecycle.DeferredCleanup;
import com.nice.mm.core.lifecycle.KeyedCallbacks;
import com.nice.mm.core.lifecycle.ResourceBudget;
import com.nice.mm.runtime.RuntimeServices;
import com.nice.mm.runtime.host.HostDomains;
import com.nice.mm.runtime.host.HostDirectory;
import com.nice.mm.runtime.host.versions.HostCapabilityManifest;
import com.nice.mm.runtime.host.chattoolbar.ChatToolbarRuntime;
import com.tencent.mm.pluginsdk.ui.chat.AppPanel;
import com.tencent.mm.pluginsdk.ui.chat.ChatFooter;
import com.tencent.mm.pluginsdk.ui.chat.ChattingUILayout;
import com.tencent.mm.ui.LauncherUI;
import io.github.libxposed.api.XposedInterface;
import java.lang.ref.WeakReference;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;

/** Real owner/installers/managers; Android, native declarations and API102 bodies are doubles. */
public final class NativeActionChecks {
    private static final String ID = ChatToolbarSettings.ID;
    private static final boolean MODERN = Boolean.getBoolean("nice.toolbar.modern");
    private static final HostProfile PROFILE = MODERN ? HostProfile.V8080_3220 : HostProfile.V8078_3180;
    private static final boolean CANDIDATE = MODERN && Boolean.getBoolean("nice.candidate");
    private static final FeatureEnvironment PUBLISHED = HostCapabilityManifest.environment(PROFILE);
    private static final FeatureEnvironment ENV = CANDIDATE
            ? new FeatureEnvironment(PROFILE, Set.of(HostCapability.DEX, HostCapability.DIRECTORY, HostCapability.CHAT_TOOLBAR))
            : PUBLISHED;
    private static final Map<Executable, XposedInterface.Hooker> HOOKS = new LinkedHashMap<>();
    private static int assertions, attempts, failAt = -1;
    private static Executable failUnhook;
    private static void check(boolean yes, String detail) {
        assertions++;
        if (!yes) throw new AssertionError(detail);
    }
    @FunctionalInterface private interface Action { void run() throws Throwable; }
    private static void mainThread(Action action) throws Throwable {
        Throwable[] failure = {null};
        Looper.onMain(() -> { try { action.run(); } catch (Throwable next) { failure[0] = next; } });
        if (failure[0] != null) throw failure[0];
    }
    private static Object proxy(Class<?> type, InvocationHandler body) {
        return Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, body);
    }
    private static XposedInterface api() {
        return (XposedInterface) proxy(XposedInterface.class, (self, method, args) -> {
            if (!method.getName().equals("hook")) throw new AssertionError(method);
            Executable target = (Executable) args[0];
            return proxy(XposedInterface.HookBuilder.class, (builder, option, values) -> {
                if (!option.getName().equals("intercept")) return builder;
                if (++attempts == failAt) throw new IllegalStateException("fixture hook installation failure");
                check(HOOKS.putIfAbsent(target, (XposedInterface.Hooker) values[0]) == null, "one native physical hook per target");
                return proxy(XposedInterface.HookHandle.class, (handle, event, ignored) -> {
                    if (event.getName().equals("unhook")) {
                        if (target.equals(failUnhook)) throw new IllegalStateException("fixture unhook failure");
                        HOOKS.remove(target);
                    }
                    return event.getName().equals("getExecutable") ? target : null;
                });
            });
        });
    }
    private static Object field(Object value, String name) throws ReflectiveOperationException {
        Class<?> start = value instanceof Class<?> type ? type : value.getClass();
        for (Class<?> type = start; type != null; type = type.getSuperclass()) {
            try { Field field = type.getDeclaredField(name); field.setAccessible(true); return field.get(value instanceof Class<?> ? null : value); }
            catch (NoSuchFieldException ignored) { }
        }
        throw new NoSuchFieldException(start + "." + name);
    }
    private static Object call(Object value, String name, Object... args) throws Throwable {
        Method found = null;
        for (Method method : value.getClass().getDeclaredMethods()) {
            if (!method.getName().equals(name) || method.getParameterCount() != args.length) continue;
            boolean match = true;
            for (int i = 0; i < args.length; i++) {
                Class<?> expected = method.getParameterTypes()[i];
                if (args[i] != null && !expected.isInstance(args[i]) && !(expected == boolean.class && args[i] instanceof Boolean)
                        && !(expected.isPrimitive() && args[i] instanceof Number)) match = false;
            }
            if (match) { check(found == null, "unambiguous actual owner method " + name); found = method; }
        }
        if (found == null) throw new NoSuchMethodException(value.getClass() + "." + name);
        found.setAccessible(true);
        try { return found.invoke(value, args); }
        catch (InvocationTargetException failure) { throw failure.getCause(); }
    }
    private static List<?> list(Object value, String name) throws ReflectiveOperationException { return (List<?>) field(value, name); }
    private static ResourceBudget budget(Session session, String name) throws ReflectiveOperationException {
        return (ResourceBudget) field(session.services, name);
    }
    private static Object binding(Session session, ChatFooter footer) throws ReflectiveOperationException {
        return list(session.owner, "bindings").stream().filter(item -> {
            try { return ((WeakReference<?>) field(item, "footer")).get() == footer; }
            catch (ReflectiveOperationException failure) { throw new AssertionError(failure); }
        }).findFirst().orElseThrow(() -> new AssertionError("actual owner binding not registered"));
    }
    private static List<String> locate(DexQuery query) {
        return switch (query.id()) {
            case "chat_toolbar.init_grid", "chat_toolbar.init_grid_0" -> MODERN
                    ? List.of("Lcom/tencent/mm/pluginsdk/ui/chat/AppPanel;->r(Lcom/tencent/mm/pluginsdk/ui/chat/AppPanel;)V",
                            "Lcom/tencent/mm/pluginsdk/ui/chat/AppPanel;->initAppGrid()V")
                    : List.of("Lcom/tencent/mm/pluginsdk/ui/chat/AppPanel;->initAppGrid()V");
            case "chat_toolbar.measure", "chat_toolbar.measure_0" -> MODERN
                    ? List.of("Lcom/tencent/mm/pluginsdk/ui/chat/g;->a(II)V", "Lcom/tencent/mm/pluginsdk/ui/chat/AppPanel;->onMeasure(II)V")
                    : List.of("Lcom/tencent/mm/pluginsdk/ui/chat/AppPanel;->onMeasure(II)V");
            case "chat_toolbar.init_grid_1", "chat_toolbar.measure_1" -> List.of();
            default -> throw new AssertionError("unexpected native lookup " + query.id());
        };
    }
    private static final class Session implements AutoCloseable {
        final List<Throwable> errors = new java.util.concurrent.CopyOnWriteArrayList<>();
        final RuntimeServices services = new RuntimeServices(api(), errors::add);
        final ConfigSchema schema = ConfigSchema.standard();
        final FeatureRegistry registry = new FeatureRegistry(schema, services, "com.tencent.mm", errors::add);
        final Map<String,Object> values = new HashMap<>(schema.defaults());
        final Application app = new Application();
        FeatureContext context;
        ChatToolbarRuntime owner;
        int installs;
        Session(boolean enabled) throws Exception {
            check(HOOKS.isEmpty() && Handler.pending() == 0, "previous real generation fully released");
            ((HostCapabilities) field(services, "capabilities")).register(HostDomains.DEX, () -> new DexLocator(
                    new HostIdentity("com.tencent.mm", "com.tencent.mm", PROFILE.versionCode(), 1, getClass().getClassLoader(),
                            List.of(new HostIdentity.Source("toolbar-fixture.dex", 1, 1))),
                    source -> new DexLocator.Backend() {
                        public List<String> methods(DexQuery query) { return locate(query); }
                        public void close() { }
                    }, () -> {}, 32));
            ((HostCapabilities) field(services, "capabilities")).register(HostDomains.DIRECTORY,
                    () -> new HostDirectory(getClass().getClassLoader(), PROFILE));
            gp0.j1.account = "fixture-account"; gp0.j1.storage.f = new gp0.j1.Database();
            com.tencent.mm.modelbase.r1.allowSend = false; com.tencent.mm.modelbase.r1.failAfterSend = null;
            com.tencent.mm.modelbase.r1.sent.clear(); android.content.Context.launched = null; android.content.Context.failLaunch = false;
            FeatureDefinition definition = FeatureDefinitions.all().stream().filter(item -> item.id().equals(ID)).findFirst().orElseThrow();
            registry.register(definition, next -> {
                context = next; installs++;
                com.nice.mm.runtime.features.chattoolbar.ChatToolbarFeature.install(next, app);
                owner = (ChatToolbarRuntime) ((WeakReference<?>) field(ChatToolbarRuntime.class, "current")).get();
                check(owner != null, "actual installer publishes this owned generation");
            });
            values.put(ChatToolbarSettings.ENABLED.id(), enabled);
            values.put(ChatToolbarSettings.DISPLAY_MODE.id(), ChatToolbarSettings.DISPLAY_TEXT);
            values.put(ChatToolbarSettings.ITEMS.id(), ChatToolbarSettings.saveItems(ChatToolbarSettings.defaultItems().stream()
                    .map(item -> new ChatToolbarSettings.Item(item.id(), item.id().equals("album") || item.id().equals("system_camera"))).toList()));
        }
        void apply() { registry.apply(values, ENV); }
        void enable() {
            apply();
            check("ENABLED".equals(registry.states().get(ID)), "actual owner installer enabled " + registry.states() + errors);
            check(context.hostProfile() == PROFILE && (!MODERN || !context.supports(HostCapability.LEGACY_CONTRACTS)), "exact toolbar profile");
            Handler.drain();
        }
        void configure(boolean enabled) {
            values.put(ChatToolbarSettings.ENABLED.id(), enabled);
            apply(); ChatToolbarRuntime.configure(values); Handler.drain();
        }
        void empty() throws ReflectiveOperationException {
            check(HOOKS.isEmpty() && Handler.pending() == 0 && app.callbacks() == 0, "hooks, platform callbacks and lifecycle registrations released");
            for (String name : List.of("handles", "ownedHandles", "capabilityLeases", "cacheBytes", "cacheEntries", "afterSubscriptions"))
                check(budget(this, name).used() == 0, "actual resource domain zero: " + name);
        }
        @Override public void close() throws Exception {
            failAt = -1; failUnhook = null; Handler.rejecting = false; Handler.failRemove = false; ViewGroup.failRemove = false;
            app.failUnregister = false; app.failUnregisterOnce = false; app.failRegisterAfterAdd = false;
            for (int round = 0; round < 6; round++) { registry.close(); Handler.drain(); }
            services.close(); empty();
        }
    }
    private static final class Adapter implements ListAdapter {
        int count = 5, views, ids;
        long base = 7300;
        boolean failView;
        View result;
        ViewGroup parent;
        Adapter(android.content.Context context) { TextView title = new TextView(context); title.setText("相册"); result = title; }
        public int getCount() { return count; }
        public long getItemId(int position) { ids++; return base + position; }
        public View getView(int position, View recycled, ViewGroup group) {
            views++; parent = group;
            check(recycled == null, "native getView receives no foreign recycled item");
            if (failView) throw new IllegalStateException("fixture getView failure");
            return result;
        }
    }
    private static final class Tree {
        final LauncherUI activity = new LauncherUI();
        final ChattingUILayout layout = new ChattingUILayout(activity, null);
        final ChatFooter footer = new ChatFooter(activity, null);
        final LinearLayout host = new LinearLayout(activity);
        final AppPanel panel = new AppPanel(activity);
        final GridView grid = new GridView(activity);
        final Adapter adapter = new Adapter(activity);
        final Object[] seen = new Object[4];
        int clicks, longs;
        final AdapterView.OnItemClickListener click = (parent, item, position, id) -> { clicks++; seen[0]=parent;seen[1]=item;seen[2]=position;seen[3]=id; };
        final AdapterView.OnItemLongClickListener longClick = (parent, item, position, id) -> { longs++;seen[0]=parent;seen[1]=item;seen[2]=position;seen[3]=id;return true; };
        Tree() {
            if (MODERN) host.setId(0x7f0a0f9b);
            activity.fragment.root=layout;
            ((ViewGroup) activity.getWindow().getDecorView()).addView(layout);
            layout.addView(footer); LinearLayout shell = new LinearLayout(activity); footer.addView(shell);
            shell.addView(new View(activity)); shell.addView(host); shell.addView(panel);
            panel.addView(grid); grid.adapter = adapter; grid.setOnItemClickListener(click); grid.setOnItemLongClickListener(longClick);
        }
        void attach(Session session) throws Throwable {
            session.app.resume(activity);
            call(session.owner, "attachFooter", footer);
        }
    }
    private static Object tool(Tree tree, int position, AdapterView.OnItemClickListener click,
                               AdapterView.OnItemLongClickListener longClick, WeakReference<GridView> reference) throws Exception {
        Class<?> type = Class.forName("com.nice.mm.runtime.host.chattoolbar.ChatToolbarRuntime$NativeTool");
        Constructor<?> constructor = type.getDeclaredConstructor(String.class, WeakReference.class, WeakReference.class, int.class,
                long.class, AdapterView.OnItemClickListener.class, AdapterView.OnItemLongClickListener.class);
        constructor.setAccessible(true);
        return constructor.newInstance("album", reference, new WeakReference<>(tree.grid.adapter), position,
                tree.grid.adapter.getItemId(position), click, longClick);
    }
    private static void invoke(Session session, Object binding, Object tool, boolean longClick) throws Throwable {
        mainThread(() -> call(session.owner, "invokeNative", binding, tool, longClick));
    }
    private static void actions() throws Throwable {
        for (int round = 0; round < 20; round++) try (Session session = new Session(true)) {
            session.enable(); Tree tree = new Tree(); mainThread(() -> tree.attach(session));
            Object binding = binding(session, tree.footer); tree.grid.firstVisiblePosition = 1;
            View visible = tree.adapter.result; tree.grid.visible.put(1, visible);
            WeakReference<GridView> weak = new WeakReference<>(tree.grid);
            Object tool = tool(tree, 2, tree.click, tree.longClick, weak);
            invoke(session, binding, tool, false);
            check(tree.clicks == 1 && tree.longs == 0 && tree.seen[0] == tree.grid && tree.seen[1] == visible
                    && tree.seen[2].equals(2) && tree.seen[3].equals(7302L) && tree.adapter.views == 0,
                    "real owner retains visible grid/item/position/id and invokes captured click once");
            Adapter replacement = new Adapter(tree.activity); replacement.base = 9100; tree.grid.adapter = replacement;
            AtomicInteger foreign = new AtomicInteger();
            tree.grid.setOnItemClickListener((parent,item,position,id) -> foreign.incrementAndGet());
            tree.grid.setOnItemLongClickListener((parent,item,position,id) -> {foreign.incrementAndGet();return true;});
            invoke(session, binding, tool, true);
            check(tree.longs == 1 && tree.clicks == 1 && foreign.get() == 0 && tree.seen[1] == visible && tree.seen[3].equals(9102L),
                    "source semantics: real owner uses captured listener and current adapter itemId after replacement");
            tree.grid.visible.clear(); invoke(session, binding, tool, false); invoke(session, binding, tool, true);
            check(tree.clicks == 2 && tree.longs == 2 && replacement.views == 2 && replacement.parent == tree.grid && tree.seen[1] == replacement.result,
                    "source semantics: offscreen item is current native getView identity for click and long action");
            ((TextView) replacement.result).setText("宿主当前项目"); replacement.base++;
            invoke(session, binding, tool, false);
            check(tree.clicks == 3 && tree.seen[3].equals(9103L), "current native item and id dispatch without a second toolbar recognition gate");
            Object noLong = tool(tree, 2, tree.click, null, weak); invoke(session, binding, noLong, true);
            check(tree.longs == 2, "absent captured long action cannot synthesize system camera");
            replacement.count = 2; invoke(session, binding, tool, false); invoke(session, binding, tool, true);
            check(tree.clicks == 3 && tree.longs == 2, "out-of-range native position does not dispatch");
            replacement.count = 5; tree.grid.adapter = null; invoke(session, binding, tool, false);
            check(tree.clicks == 3, "absent current adapter does not dispatch");
            tree.grid.adapter = replacement; weak.clear(); invoke(session, binding, tool, false);
            check(tree.clicks == 3, "released grid weak reference rejects late native action");
            RuntimeException sentinel = new IllegalArgumentException("fixture listener error identity");
            Object throwing = tool(tree, 2, (p,v,n,id) -> {throw sentinel;}, (p,v,n,id) -> {throw sentinel;}, new WeakReference<>(tree.grid));
            for (boolean longClick : new boolean[]{false,true}) {
                try { invoke(session, binding, throwing, longClick); throw new AssertionError("listener error swallowed"); }
                catch (RuntimeException actual) { check(actual == sentinel, "exact native listener failure propagates once"); }
            }
            mainThread(() -> session.app.pause(tree.activity)); invoke(session, binding, throwing, false);
            check(tree.clicks == 3, "paused Activity cannot receive a retained native action");
            mainThread(() -> session.app.resume(tree.activity)); tree.activity.finishing = true; invoke(session, binding, throwing, false);tree.activity.finishing = false;
            tree.activity.destroyed = true; invoke(session, binding, throwing, false);tree.activity.destroyed = false;
            session.configure(false); invoke(session, binding, throwing, false);
            check(session.installs == 1 && list(session.owner,"bindings").size() == 1, "hot disable preserves one real base generation and footer binding");
            check(tree.clicks == 3, "disabled toolbar suppresses retained listener action");
        }
        System.out.println("PASS real owner invokeNative: 20 rounds; captured listeners/current native adapter-view-itemId, visible/offscreen identities, errors, weak release, Activity and hot-disable gates");
    }
    private static void systemCamera() throws Throwable {
        for (int round = 0; round < 20; round++) try (Session session = new Session(true)) {
            session.enable(); Tree tree = new Tree(); tree.adapter.count = 1;
            tree.grid.setOnItemLongClickListener((parent, item, position, id) -> {
                boolean consumed = tree.longClick.onItemLongClick(parent, item, position, id);
                session.app.pause(tree.activity); // External Activity handoff, not a camera or LMK simulation.
                return consumed;
            });
            mainThread(() -> { tree.attach(session); call(session.owner,"snapshotToolsNow",tree.panel); });
            Object binding = binding(session,tree.footer); LinearLayout row = (LinearLayout) field(binding,"row");
            check(row.getChildCount() == 2, "actual row renders album and system camera from one native album snapshot");
            mainThread(() -> { row.getChildAt(0).performClick(); row.getChildAt(1).performClick(); });
            check(tree.clicks == 1 && tree.longs == 1 && tree.seen[0] == tree.grid && tree.seen[1] == tree.adapter.result && tree.seen[3].equals(7300L),
                    "actual system_camera button invokes album long listener exactly once");

            int beforeReturn = tree.panel.initCalls;
            mainThread(() -> session.app.resume(tree.activity));
            Handler.drain(); Handler.expire();
            check(tree.panel.initCalls == beforeReturn, "camera return must not reinitialize an already usable native AppGrid");
            check(tree.longs == 1 && row.getChildCount() == 2, "resume preserves toolbar actions without replaying capture");

            Method nativeInit = MODERN ? AppPanel.class.getDeclaredMethod("r", AppPanel.class) : AppPanel.class.getDeclaredMethod("initAppGrid");
            if (MODERN) {
                AppPanel.class.getField("onMeasured").set(tree.panel, (Runnable) () -> {
                    try { nativeSignal(nativeInit, null, tree.panel); }
                    catch (Throwable failure) { throw new AssertionError(failure); }
                });
            }
            mainThread(() -> gridSignal(nativeInit, tree.panel));
            check(tree.panel.initCalls == beforeReturn + 1, "host-requested initialization is still executed once");
            check(tree.panel.measureCalls == 1 && tree.panel.lastWidth == 1080 && tree.panel.lastHeight == 193,
                    "one portrait measurement even with synchronous 3220 re-entry: " + session.errors);
            mainThread(() -> {
                session.app.pause(tree.activity);
                tree.grid.adapter = null;
                session.app.resume(tree.activity);
            });
            check(tree.panel.initCalls == beforeReturn + 2, "an uninitialized native adapter still gets recovery initialization");
            mainThread(() -> {
                tree.grid.adapter = tree.adapter;
                tree.grid.setOnItemLongClickListener(null);
                call(session.owner,"snapshotToolsNow",tree.panel);
            });
            check(row.getChildCount() == 1, "native album without long listener has no synthetic camera button");
            session.configure(false);
            int measure = tree.panel.measureCalls, init = tree.panel.initCalls;
            mainThread(() -> gridSignal(nativeInit, tree.panel));
            check(HOOKS.containsKey(nativeInit) && tree.panel.initCalls == init + 1 && tree.panel.measureCalls == measure,
                    "user disable keeps the grid hook but does not measure or reinitialize twice");
        }
        System.out.println("PASS 20 camera handoffs: native action once, warm resume reuses grids, missing adapter recovers, host init and no-listener semantics preserved");
    }
    private static void gridSignal(Method target, AppPanel panel) throws Throwable {
        if (MODERN) nativeSignal(target, null, panel); else nativeSignal(target, panel);
    }
    private static void nativeSignal(Method target, Object receiver, Object... arguments) throws Throwable {
        int[] calls={0};
        var chain=(XposedInterface.Chain)proxy(XposedInterface.Chain.class,(self,method,args)->switch(method.getName()){
            case "getThisObject" -> receiver;
            case "getArgs" -> Arrays.asList(arguments);
            case "proceed", "proceedWith" -> {check(++calls[0]==1,"native signal executes once");yield target.invoke(receiver,arguments);}
            default -> throw new AssertionError(method);
        });
        var hook=HOOKS.get(target);
        if(hook==null)target.invoke(receiver,arguments);else hook.intercept(chain);
    }
    private static void nativeRecovery() throws Throwable {
        String scenario=System.getProperty("nice.recovery.case","all");
        for(String path:scenario.equals("all")?List.of("resume","attached","remount"):List.of(scenario))
        for(int round=0;round<20;round++)try(Session session=new Session(true)){
            session.enable();Tree tree=new Tree();tree.adapter.count=1;
            // Existing content becomes visible between native enter-begin and doResume, without Activity resume.
            Method begin=tree.activity.fragment.getClass().getDeclaredMethod(MODERN ? "Z0" : "a1");
            Method enter=tree.activity.fragment.getClass().getDeclaredMethod(MODERN ? "K0" : "L0");
            Method exit=tree.activity.fragment.getClass().getDeclaredMethod(MODERN ? "b1" : "c1");
            check(HOOKS.keySet().containsAll(List.of(begin,enter,exit)), "distinct chat lifecycle signals installed");
            Method attached=ChatFooter.class.getDeclaredMethod("onAttachedToWindow");
            mainThread(()->{tree.layout.setVisibility(View.GONE);nativeSignal(enter,tree.activity.fragment);});
            check(list(session.owner,"bindings").isEmpty(),"hidden native resume cannot adopt a footer");
            mainThread(()->{tree.layout.setVisibility(View.VISIBLE);tree.layout.fixtureAttach(false);nativeSignal(enter,tree.activity.fragment);});
            check(list(session.owner,"bindings").isEmpty(),"detached native resume cannot adopt a footer");
            mainThread(()->tree.layout.fixtureAttach(true));
            nativeSignal(enter,tree.activity.fragment);
            check(list(session.owner,"bindings").isEmpty(),"off-main native resume cannot adopt a footer");
            if(path.equals("remount")) mainThread(()->tree.attach(session));
            else if(path.equals("attached")) mainThread(()->nativeSignal(attached,tree.footer));
            else mainThread(()->{
                tree.layout.setVisibility(View.GONE);nativeSignal(begin,tree.activity.fragment);
                tree.layout.setVisibility(View.VISIBLE);nativeSignal(enter,tree.activity.fragment);
            });
            Handler.drain();Handler.expire();Handler.expire();
            check(tree.host.findViewWithTag(ChatToolbarRuntime.TOOLBAR_TAG)!=null,
                    "successful native "+path+" adopts late footer without resume/reconstruction");
            Object first=binding(session,tree.footer);View root=(View)field(first,"root");
            // Native host recreation removes the Nice child; its old attach listener cannot reattach itself.
            mainThread(()->{root.fixtureAttach(false);tree.host.removeView(root);nativeSignal(enter,tree.activity.fragment);});
            Handler.drain();Handler.expire();Handler.expire();
            check(root.getParent()==tree.host&&Boolean.FALSE.equals(field(first,"detached"))&&list(session.owner,"bindings").size()==1,
                    "native enter remounts same owned root instead of retaining a detached binding");
            LinearLayout row=(LinearLayout)field(first,"row");
            check(row.getChildCount()==2&&root.getVisibility()==View.VISIBLE,"remounted row restores native album and camera actions");
            mainThread(()->{session.app.pause(tree.activity);row.getChildAt(0).performClick();});
            check(tree.clicks==0,"late recovery never grants actions to a paused Activity");
            mainThread(()->{session.app.resume(tree.activity);row.getChildAt(0).performClick();});
            check(tree.clicks==1,"recovered native row dispatches once after its own Activity resumes");
            int installs=session.installs;mainThread(()->nativeSignal(enter,tree.activity.fragment));Handler.drain();
            check(session.installs==installs&&list(session.owner,"bindings").size()==1,"repeated entry is idempotent with same owner");
            session.configure(false);mainThread(()->nativeSignal(enter,tree.activity.fragment));
            check(root.getVisibility()==View.GONE,"native recovery never re-enables user-disabled toolbar");
            session.configure(true);Handler.expire();Handler.expire();
            check(root.getVisibility()==View.VISIBLE,"same generation enables again without losing mounted footer");
            check(session.errors.isEmpty(),"native recovery has no owner errors "+session.errors);
        }
        System.out.println("PASS native "+scenario+" recovery/remount and visibility/thread/Activity gates: "+(scenario.equals("all")?60:20)+" owner cycles; explicit native doubles only");
    }
    private static void unifiedComposerMount() throws Throwable {
        for (int round = 0; round < 20; round++) try (Session session = new Session(true)) {
            session.enable();
            Tree tree = new Tree();
            var shell = (ViewGroup) tree.host.getParent();
            var strip = new LinearLayout(tree.activity);
            var row = new LinearLayout(tree.activity);
            tree.host.setId(MODERN ? 0x7f0a0f9b : 0x7f0a0f94); // t8/bl8
            if (MODERN) strip.setId(0x7f0a0f94); // old ID is not a modern composer
            mainThread(() -> {
                shell.removeView(shell.getChildAt(0));
                shell.addView(strip, 0, new LinearLayout.LayoutParams(300, 0));
                shell.removeView(tree.panel);
                tree.host.addView(row);
                tree.host.addView(tree.panel);
            });
            Action move = () -> {
                tree.host.removeView(tree.panel);
                shell.addView(tree.panel, 0, new LinearLayout.LayoutParams(300, 100));
            };
            if (round % 2 == 0) mainThread(move); // Floating ownership before toolbar mount.
            mainThread(() -> tree.attach(session));
            if (round % 2 != 0) mainThread(move); // Toolbar ownership before native reparent.
            mainThread(() -> call(session.owner, "attachFooter", tree.footer));
            View toolbar = (View) field(binding(session, tree.footer), "root");
            check(toolbar.getParent() == tree.host && tree.host.getChildAt(0) == toolbar
                    && tree.host.getChildAt(1) == row && strip.getChildCount() == 0,
                    "After either mount order the toolbar stays in bl8, never in the displaced blr strip");
            mainThread(() -> { shell.removeView(tree.panel); tree.host.addView(tree.panel); });
            mainThread(() -> call(session.owner, "attachFooter", tree.footer));
            check(toolbar.getParent() == tree.host && tree.host.getChildAt(1) == row,
                    "Restoring the panel position keeps the live toolbar and the native input row in place");
            mainThread(() -> session.app.destroy(tree.activity));
            check(toolbar.getParent() == null && row.getParent() == tree.host,
                    "Closing toolbar releases only the injected row");
        }
        System.out.println("PASS toolbar mounts in rounded input in both reparent orders (20 cycles)");
    }
    private static void cachedFooter() throws Throwable {
        unifiedComposerMount();
        for (int round = 0; round < 20; round++) try (Session session = new Session(true)) {
            session.enable(); Tree tree = new Tree(); tree.adapter.count = 1;
            mainThread(() -> { tree.attach(session);call(session.owner,"snapshotToolsNow",tree.panel); });
            Object binding = binding(session,tree.footer); View root = (View) field(binding,"root");
            LinearLayout row = (LinearLayout) field(binding,"row"); View.OnClickListener stale = row.getChildAt(0).mListenerInfo.mOnClickListener;
            int installs = session.installs;
            mainThread(() -> tree.footer.fixtureAttach(false));
            check(tree.host.findViewWithTag(ChatToolbarRuntime.TOOLBAR_TAG) != null,
                    "cached Footer detach preserves the owned row for its real attach callback");
            mainThread(() -> stale.onClick(root));
            check(tree.clicks == 0, "detached Footer suppresses stale button action");
            mainThread(() -> tree.footer.fixtureAttach(true)); Handler.drain(); Handler.expire(); Handler.expire();
            check(session.installs == installs && tree.host.findViewWithTag(ChatToolbarRuntime.TOOLBAR_TAG) != null,
                    "cached Footer reattach restores row without Activity resume, constructor or reinstall");
            Object current = binding(session,tree.footer); LinearLayout currentRow = (LinearLayout) field(current,"row");
            mainThread(() -> currentRow.getChildAt(0).performClick());
            check(tree.clicks == 1 && list(session.owner,"bindings").size() == 1,
                    "cached native Footer remains actionable with one binding after detach and attach");
            mainThread(() -> session.app.destroy(tree.activity));
            check(list(session.owner,"bindings").isEmpty() && tree.host.findViewWithTag(ChatToolbarRuntime.TOOLBAR_TAG) == null,
                    "Activity destroy retires only its owned root and binding");
        }
        System.out.println("PASS actual cached Footer detach/reattach: 20 rounds, no resume/reconstruct/reinstall, late action gate and destroy cleanup");
    }
    private static void closeOnce() throws Throwable {
        try (Session session = new Session(false)) {
            session.enable(); Tree tree = new Tree(); mainThread(() -> tree.attach(session));
            check(HOOKS.size() == 6 && budget(session,"capabilityLeases").used(ID) == 0,
                    "default off installs only the six base targets, no lazy leases");
            check(((View)field(binding(session,tree.footer),"root")).getVisibility() == View.GONE,
                    "default-off root is present but hidden");
            List<Runnable> late = Handler.allSnapshot();
            session.owner.close(); Handler.drain();
            check(session.owner.cleanupComplete(), "first worker close completes after one queued UI cleanup");
            check(Handler.pending() == 0, "no callback remains after first UI cleanup");
            for (int round = 0; round < 20; round++) session.owner.close();
            check(Handler.pending() == 0 && session.owner.cleanupComplete(), "completed worker close is idempotent and never requeues UI cleanup");
            for (Runnable runnable : late) mainThread(runnable::run);
            check(list(session.owner,"bindings").isEmpty() && Handler.pending() == 0,
                    "captured cancelled callbacks cannot repopulate a closed owner");
        }
        System.out.println("PASS actual worker close idempotence: 20 repeated closes, cancelled callback replay and zero queued cleanup");
    }
    private static void boundaries() throws Throwable {
        try (Session session = new Session(false)) {
            session.enable(); List<Tree> trees = new ArrayList<>();
            for (int index=0;index<ChatToolbarRuntime.MAX_BINDINGS;index++) {
                Tree tree=new Tree();trees.add(tree);mainThread(() -> tree.attach(session));
            }
            check(list(session.owner,"bindings").size()==32 && list(session.owner,"panelStates").size()==32, "actual owner admits exactly 32 footer/panel objects");
            Tree extra=new Tree();
            try { mainThread(() -> call(session.owner,"attachFooter",extra.footer));throw new AssertionError("33rd Footer admitted"); }
            catch (IllegalStateException expected) { check(expected.getMessage().contains("capacity"),"33rd Footer rejected at exact owner boundary"); }
            check(extra.host.getChildCount()==0 && list(session.owner,"bindings").size()==32,"capacity rejection creates no unowned root or extra slot");
            Object first=binding(session,trees.get(0).footer);View failed=(View)field(first,"root");failed.failDetach=true;
            mainThread(() -> session.app.destroy(trees.get(0).activity));
            check(list(session.owner,"bindings").size()==32 && Boolean.TRUE.equals(field(first,"retiring")),"failed retirement remains in the same charged 32-slot ledger");
            try { mainThread(() -> call(session.owner,"attachFooter",extra.footer));throw new AssertionError("cleanup debt bypassed capacity"); }
            catch (IllegalStateException expected) { check(list(session.owner,"bindings").size()==32,"cleanup debt prevents slot reuse"); }
            failed.failDetach=false;mainThread(() -> session.app.destroy(trees.get(0).activity));
            mainThread(() -> call(session.owner,"attachFooter",extra.footer));
            check(list(session.owner,"bindings").size()==32 && list(session.owner,"panelStates").size()==32,"explicit retirement retry returns exactly one footer/panel slot");
            check(budget(session,"cacheBytes").used(ID)==ChatToolbarSettings.STATE_BYTES,"real owner/cache charged at declared 8MiB through live state and cleanup debt");
            session.errors.clear();
        }
        try (Session session=new Session(false)) {
            session.enable();KeyedCallbacks callbacks=(KeyedCallbacks)field(session.owner,"updates");
            for(int index=0;index<ChatToolbarRuntime.MAX_CALLBACKS;index++)check(callbacks.post("boundary-"+index,10,()->{}),"callback at exact declared capacity");
            check(callbacks.outstandingCount()==104 && !callbacks.post("boundary-extra",10,()->{}),"104 callbacks accepted and 105th refused");
            session.errors.clear();
        }
        System.out.println("PASS actual owner limits: 32/33 footer+panel slots including failed retirement, explicit retry, real 8MiB cache charge and 104/105 callback refusal");
    }
    private static void cleanupDebt() throws Throwable {
        try (Session session=new Session(false)) {
            session.enable();Tree tree=new Tree();mainThread(() -> tree.attach(session));
            Object binding=binding(session,tree.footer);View root=(View)field(binding,"root");root.failDetach=true;
            session.registry.close();Handler.drain();
            check(!session.owner.cleanupComplete() && budget(session,"cacheBytes").used(ID)==ChatToolbarSettings.STATE_BYTES
                    && budget(session,"ownedHandles").used(ID)>0,"failed UI cleanup retains actual owned/cache reservations");
            int installs=session.installs;session.apply();
            check(session.installs==installs,"old generation cleanup debt prevents a new actual owner installation");
            root.failDetach=false;Handler.drain();session.registry.close();Handler.drain();session.registry.close();Handler.drain();
            check(session.owner.cleanupComplete(),"explicit UI cleanup retry completes the old real owner");
        }
        System.out.println("PASS actual owner deferred cleanup: failed listener removal keeps cache/owned charge and blocks replacement until retry completes");
    }
    private static void installationFailures() throws Throwable {
        for(int failed=1;failed<=7;failed++)try(Session session=new Session(true)) {
            attempts=0;failAt=failed;session.apply();failAt=-1;
            check("FAILED".equals(session.registry.states().get(ID))&&!session.errors.isEmpty(),"actual install failure surfaces at hook "+failed);
            for(int retry=0;retry<3;retry++){session.registry.close();Handler.drain();}
            session.empty();
            session.enable();check(session.installs==2,"explicit install retry succeeds after native rollback");
        } finally {failAt=-1;}
        try(Session session=new Session(false)) {
            session.app.failRegisterAfterAdd=true;session.apply();session.app.failRegisterAfterAdd=false;
            check("FAILED".equals(session.registry.states().get(ID)),"register-then-throw installation is failed");
            for(int retry=0;retry<3;retry++){session.registry.close();Handler.drain();}session.empty();
            session.enable();
        }
        try(Session session=new Session(false)) {
            Handler.rejecting=true;session.apply();Handler.rejecting=false;
            check("FAILED".equals(session.registry.states().get(ID)),"bootstrap enqueue refusal invalidates actual installation");
            for(int retry=0;retry<3;retry++){session.registry.close();Handler.drain();}session.empty();session.enable();
        }
        System.out.println("PASS actual partial installation rollback: every native hook position, lifecycle register-then-throw and bootstrap refusal; zero resources then explicit retry");
    }
    private static void await(Session session, java.util.function.BooleanSupplier condition) throws Throwable {
        long end = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(5);
        while (true) {
            Handler.drain();
            if (condition.getAsBoolean()) return;
            if (System.nanoTime() >= end) { session.errors.forEach(Throwable::printStackTrace); throw new AssertionError("bounded actual worker/protocol condition timed out: " + session.errors); }
            java.util.concurrent.locks.LockSupport.parkNanos(1_000_000);
        }
    }
    private static void settled(Session session) throws Throwable {
        int[] stable = {0};
        await(session, () -> {
            try {
                Object pending = ((java.util.concurrent.atomic.AtomicReference<?>) field(session.owner,"work")).get();
                com.nice.mm.core.lifecycle.TaskOwner tasks = (com.nice.mm.core.lifecycle.TaskOwner) field(session.context,"tasks");
                boolean quiet = pending == null && (tasks == null || tasks.size() == 0) && Handler.immediateCount() == 0;
                if (!quiet) stable[0] = 0;
                else stable[0]++;
                return stable[0] >= 2;
            } catch (ReflectiveOperationException failure) { throw new AssertionError(failure); }
        });
    }
    private static final class Dismiss extends android.os.ResultReceiver {
        int calls; boolean fail;
        Dismiss() { super(null); }
        @Override protected void onReceiveResult(int code, android.os.Bundle data) {
            if (fail) throw new IllegalStateException("fixture dismiss transport failure");
            check(code == 0,"owned capsule dismiss protocol code"); calls++;
        }
    }
    private static android.os.ResultReceiver openReply(Session session, Tree tree) throws Throwable {
        session.values.put(ChatToolbarSettings.QUICK_REPLIES.id(), " [\"first\",\"duplicate\",\"duplicate\"] ");
        session.apply(); ChatToolbarRuntime.configure(session.values); Handler.drain();
        mainThread(() -> call(session.owner,"showQuickReplies",binding(session,tree.footer)));
        await(session, () -> android.content.Context.launched != null);
        settled(session);
        android.content.Intent intent = android.content.Context.launched;
        check(intent.className.equals("com.nice.mm.ChatToolbarChoiceActivity"),"real owner opens the Nice capsule Activity");
        check(Arrays.equals(intent.getByteArrayExtra("chat_toolbar_replies"), ((String)session.values.get(ChatToolbarSettings.QUICK_REPLIES.id())).getBytes(java.nio.charset.StandardCharsets.UTF_8)),
                "real owner forwards original reply JSON bytes and duplicate entries without canonical rewrite");
        check(intent.getExtras().getBinder("com.nice.mm.HOST_SESSION") != null,"real owner carries an owned host-session Binder");
        check(list(field(session.owner,"replyRequest"),"replies").equals(List.of("first","duplicate","duplicate")),"reply request retains read-time duplicate index semantics");
        android.os.ResultReceiver result = intent.getParcelableExtra("chat_toolbar_choice");
        check(result != null,"framework receiver transported by real ReceiverTransport");
        com.tencent.mm.modelbase.r1.allowSend = true;
        return result;
    }
    private static Dismiss handshake(android.os.ResultReceiver result) {
        Dismiss dismiss = new Dismiss(); android.os.Bundle data = new android.os.Bundle();data.putParcelable("dismiss",dismiss);
        result.send(-2,data);Handler.drain();return dismiss;
    }
    private static void replyOrders() throws Throwable {
        for (int round=0;round<20;round++) for(boolean indexFirst:new boolean[]{true,false}) try(Session session=new Session(true)) {
            session.enable();Tree tree=new Tree();mainThread(() -> tree.attach(session));
            android.os.ResultReceiver result=openReply(session,tree);Dismiss dismiss=handshake(result);
            mainThread(() -> {session.app.pause(tree.activity);nativeSignal(tree.activity.fragment.getClass().getDeclaredMethod(MODERN?"b1":"c1"), tree.activity.fragment);});
            if(indexFirst) {result.send(2,null);Handler.drain();check(com.tencent.mm.modelbase.r1.sent.isEmpty(),"selected index waits for the original host resume");}
            mainThread(() -> {nativeSignal(tree.activity.fragment.getClass().getDeclaredMethod(MODERN?"Z0":"a1"), tree.activity.fragment);session.app.resume(tree.activity);});
            if(!indexFirst) {check(com.tencent.mm.modelbase.r1.sent.isEmpty(),"host resume waits for its selected index");result.send(2,null);Handler.drain();}
            settled(session);result.send(2,null);result.send(1,null);Handler.drain();settled(session);
            check(com.tencent.mm.modelbase.r1.sent.size()==1 && com.tencent.mm.modelbase.r1.sent.get(0).text.equals("duplicate")
                            && com.tencent.mm.modelbase.r1.sent.get(0).talker.equals("fixture-room@chatroom"),
                    "reply-first/resume-first and repeated indices dispatch exactly one real native text request");
            check(field(session.owner,"replyRequest")==null && dismiss.calls==0,"selected reply clears its content snapshot and consumes no cancellation");
            check(session.errors.isEmpty(),"normal protocol order has no reported failures: "+session.errors);
        }
        System.out.println("PASS real reply bridge: 40 result/resume order cycles, exact raw duplicate JSON, paused same-chat signals, one native-double text request and duplicate-index suppression");
    }
    private static void replyRefusals() throws Throwable {
        for(String change:List.of("config","target","account","database","footer","destroy","cancel","close","start-failure")) try(Session session=new Session(true)) {
            session.enable();Tree tree=new Tree();mainThread(() -> tree.attach(session));
            if(change.equals("start-failure")) {
                android.content.Context.failLaunch=true;
                session.values.put(ChatToolbarSettings.QUICK_REPLIES.id(),"[\"first\"]");session.apply();ChatToolbarRuntime.configure(session.values);Handler.drain();
                mainThread(() -> call(session.owner,"showQuickReplies",binding(session,tree.footer)));settled(session);
                check(field(session.owner,"replyRequest")==null&&!session.errors.isEmpty(),"Activity launch failure drops the owned request without a send");
                android.content.Context.failLaunch=false;session.errors.clear();continue;
            }
            android.os.ResultReceiver result=openReply(session,tree);Dismiss dismiss=handshake(result);
            mainThread(() -> session.app.pause(tree.activity));
            switch(change) {
                case "config" -> session.configure(false);
                case "target" -> {tree.activity.fragment.talker="other@chatroom";mainThread(() -> call(session.owner,"onChatTransition"));}
                case "account" -> gp0.j1.account="other-account";
                case "database" -> gp0.j1.storage.f=new gp0.j1.Database();
                case "footer" -> mainThread(() -> tree.footer.fixtureAttach(false));
                case "destroy" -> mainThread(() -> session.app.destroy(tree.activity));
                case "cancel" -> {result.send(-1,null);Handler.drain();}
                case "close" -> {session.owner.close();Handler.drain();}
                default -> throw new AssertionError(change);
            }
            result.send(0,null);Handler.drain();mainThread(() -> session.app.resume(tree.activity));settled(session);
            result.send(1,null);Handler.drain();settled(session);
            check(com.tencent.mm.modelbase.r1.sent.isEmpty(),"changed "+change+" refuses stale selection/native dispatch");
            if(Set.of("config","target","destroy","close").contains(change))check(dismiss.calls==1,"changed "+change+" actively dismisses the owned capsule");
            Dismiss late=handshake(result);check(late.calls==1,"late handshake after "+change+" actively dismisses its remote window");
        }
        try(Session session=new Session(true)) {
            session.enable();Tree tree=new Tree();mainThread(() -> tree.attach(session));
            android.os.ResultReceiver result=openReply(session,tree);Dismiss dismiss=handshake(result);
            result.send(-5,null);result.send(3,null);Handler.drain();check(field(session.owner,"replyRequest")!=null,"invalid index is ignored within the same bounded request");
            com.tencent.mm.modelbase.r1.failAfterSend=new IllegalStateException("fixture network outcome unknown");
            result.send(1,null);Handler.drain();settled(session);result.send(1,null);Handler.drain();settled(session);
            check(com.tencent.mm.modelbase.r1.sent.size()==1,"native outcome exception never replays an already attempted reply");
            session.errors.clear();
        }
        try(Session session=new Session(true)) {
            session.enable();Tree tree=new Tree();mainThread(() -> tree.attach(session));
            android.os.ResultReceiver result=openReply(session,tree);Dismiss dismiss=handshake(result);dismiss.fail=true;
            session.owner.close();Handler.drain();
            check(!session.owner.cleanupComplete() && budget(session,"cacheBytes").used(ID)==ChatToolbarSettings.STATE_BYTES,
                    "failed remote dismiss retains actual owner and cache charge until explicit cleanup retry");
            check(field(field(session.owner,"replyRequest"),"replies")==null,"failed dismiss drops the retained reply text snapshot immediately");
            result.send(0,null);Handler.drain();check(com.tencent.mm.modelbase.r1.sent.isEmpty(),"failed dismiss cannot admit a late selected reply");
            Dismiss late=handshake(result);check(late.calls==1,"late handshake actively dismisses its own window during cleanup debt");
            dismiss.fail=false;session.registry.close();Handler.drain();session.registry.close();Handler.drain();
            check(session.owner.cleanupComplete() && dismiss.calls==1,"explicit retry finishes the original failed dismiss exactly once");
            session.errors.clear();
        }
        System.out.println("PASS real reply bridge refusals: config/target/account/database/footer/destroy/cancel/close/launch, invalid and repeated indices, failed-dismiss charged retry, late dismiss handshakes and no replay after native outcome exception");
    }
    private static void replyInFlightTransition() throws Throwable {
        for(boolean changedTarget:new boolean[]{false,true}) try(Session session=new Session(true)) {
            session.enable();Tree tree=new Tree();mainThread(() -> tree.attach(session));
            android.os.ResultReceiver result=openReply(session,tree);handshake(result);
            mainThread(() -> session.app.pause(tree.activity));result.send(1,null);Handler.drain();
            Object pool=field(session.services,"tasks");java.util.concurrent.ThreadPoolExecutor executor=(java.util.concurrent.ThreadPoolExecutor)field(pool,"executor");
            int threads=executor.getCorePoolSize();
            java.util.concurrent.CountDownLatch entered=new java.util.concurrent.CountDownLatch(threads),release=new java.util.concurrent.CountDownLatch(1);
            try(com.nice.mm.core.lifecycle.TaskOwner blocker=session.services.tasks("auto_redpacket",session.errors::add)) {
                for(int index=0;index<threads;index++)blocker.submit(() -> {
                    entered.countDown();try {if(!release.await(5,java.util.concurrent.TimeUnit.SECONDS))throw new AssertionError("fixture worker gate timeout");}
                    catch(InterruptedException failure){Thread.currentThread().interrupt();}
                });
                check(entered.await(5,java.util.concurrent.TimeUnit.SECONDS),"all actual shared workers gated before reply submission");
                mainThread(() -> session.app.resume(tree.activity));
                check(field(session.owner,"replyRequest")==null && ((java.util.concurrent.atomic.AtomicReference<?>)field(session.owner,"work")).get()!=null,
                        "selected reply is consumed and queued before its actual worker enters");
                mainThread(() -> {
                    if(changedTarget)tree.activity.fragment.talker="other@chatroom";
                    call(session.owner,"onChatTransition");
                });
                release.countDown();settled(session);
                if(changedTarget) {
                    check(com.tencent.mm.modelbase.r1.sent.isEmpty(),"different target after reply queued refuses the stale in-flight send");
                    tree.activity.fragment.talker="fixture-room@chatroom";
                    mainThread(() -> call(session.owner,"onChatTransition"));result.send(1,null);Handler.drain();settled(session);
                    check(com.tencent.mm.modelbase.r1.sent.isEmpty(),"returning to old target and repeating index never replays invalidated in-flight selection");
                } else {
                    check(com.tencent.mm.modelbase.r1.sent.size()==1 && com.tencent.mm.modelbase.r1.sent.get(0).text.equals("duplicate")
                                    && com.tencent.mm.modelbase.r1.sent.get(0).talker.equals("fixture-room@chatroom"),
                            "same native Activity/Footer/talker a1/c1 after selected reply queued preserves exactly one in-flight send");
                }
                check(session.errors.isEmpty(),"in-flight lifecycle order has no transport/worker errors: "+session.errors);
            } finally {release.countDown();}
        }
        System.out.println("PASS conditional owner ordering: index then resume then same-chat transition before worker entry sends once, changed target refuses and never replays; device ordering unverified");
    }
    private static void profileGates() throws Throwable {
        check(PUBLISHED.supports(HostCapability.CHAT_TOOLBAR) != CANDIDATE, "candidate and published toolbar runs are distinct");
        check(!MODERN || !PUBLISHED.supports(HostCapability.LEGACY_CONTRACTS), "no blanket legacy contract");
        for (boolean enabled : new boolean[]{false,true}) try (Session session = new Session(enabled)) {
            for (var missing : List.of(HostCapability.CHAT_TOOLBAR, HostCapability.DIRECTORY, HostCapability.DEX)) {
                var caps = new HashSet<>(ENV.capabilities());
                caps.remove(missing);
                session.registry.apply(session.values, new FeatureEnvironment(PROFILE, caps));
                check("UNSUPPORTED".equals(session.registry.states().get(ID)) && session.installs == 0,
                        "missing " + missing + " rejects even the base owner");
                session.empty();
            }
            session.enable();
            var first = session.context;
            var unknown = HostCapabilityManifest.environment(HostProfile.UNKNOWN);
            session.registry.apply(session.values, unknown);
            check(!first.isActive() && HOOKS.isEmpty() && budget(session,"cacheBytes").used(ID) == ChatToolbarSettings.STATE_BYTES,
                    "on profile loss old owner is inactive but remains charged until UI cleanup");
            Handler.drain();
            session.registry.apply(session.values, unknown);
            check("UNSUPPORTED".equals(session.registry.states().get(ID)) && !first.isActive(), "profile loss closes old toolbar");
            session.empty();
            session.enable();
            check(session.context != first && session.installs == 2, "restored profile uses a fresh owner");
        }
    }
    public static void main(String[] args) throws Throwable {
        System.out.println("Testing " + PROFILE + (CANDIDATE ? " toolbar candidate" : " published toolbar"));
        String suite=args.length==0?"all":args[0];
        switch(suite) {
            case "actions" -> {actions();systemCamera();}
            case "recovery" -> nativeRecovery();
            case "cached" -> cachedFooter();
            case "close" -> closeOnce();
            case "replies" -> {replyOrders();replyRefusals();}
            case "inflight" -> replyInFlightTransition();
            case "owner" -> {profileGates();cachedFooter();closeOnce();boundaries();cleanupDebt();installationFailures();}
            case "all" -> {profileGates();actions();systemCamera();cachedFooter();closeOnce();boundaries();cleanupDebt();installationFailures();replyOrders();replyRefusals();replyInFlightTransition();}
            default -> throw new IllegalArgumentException(suite);
        }
        System.out.println("PASS "+PROFILE+" "+assertions+" actual ChatToolbarRuntime owner assertions; Android/host/API102 bodies are explicit JVM doubles, no ART/R8/pixels/sends/performance acceptance");
    }
}
