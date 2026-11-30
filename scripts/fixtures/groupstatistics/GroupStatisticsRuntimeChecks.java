package com.nice.mm.runtime;

import android.app.Activity;
import android.app.Application;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.RelativeLayout;
import android.widget.TextView;
import androidx.appcompat.widget.ActionBarContainer;
import androidx.appcompat.widget.Toolbar;
import com.nice.mm.core.config.ConfigSchema;
import com.nice.mm.core.feature.*;
import com.nice.mm.core.host.*;
import com.nice.mm.core.lifecycle.*;
import com.nice.mm.runtime.features.floating.FloatingExtensionFeature;
import com.nice.mm.runtime.features.floating.FloatingGroupStatisticsFeature;
import com.nice.mm.runtime.host.HostDirectory;
import com.nice.mm.runtime.host.HostDomains;
import com.nice.mm.runtime.platform.HostRecoverySignals;
import com.tencent.mm.pluginsdk.ui.chat.*;
import com.tencent.mm.ui.chatting.ChattingUI;
import com.tencent.mm.ui.chatting.ChattingUIFragment;
import com.tencent.mm.ui.chatting.view.MMChattingListView;
import gp0.j1.Db;
import io.github.libxposed.api.XposedInterface;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

/** Real Nice classes throughout. Android/3180/API102 entry bodies are explicit JVM doubles. */
public final class GroupStatisticsRuntimeChecks {
    private static final String STATS = FloatingGroupStatisticsSettings.ID;
    private static final String HEADER = FloatingChatHeaderSettings.ID, FOOTER = FloatingChatFooterSettings.ID;
    private static final String ONE = "男 2 · 女 1 · 未知 1 · 好友 2";
    private static final String TWO = "男 1 · 女 1 · 未知 1 · 好友 1";
    private static final long STATE_BYTES = FloatingGroupStatisticsSettings.STATE_BYTES;
    private static final Map<Executable, XposedInterface.Hooker> HOOKS = FloatingInstallerChecks.hooks;
    private static final Method ENTER, EXIT, LAYOUT, ATTACH;
    private static int attempts, failAt = -1, checks, cycles, failurePositions;
    private static Executable failedUnhook;
    static {
        try {
            ENTER = ChattingUIFragment.class.getDeclaredMethod("a1");
            EXIT = ChattingUIFragment.class.getDeclaredMethod("c1");
            LAYOUT = com.tencent.mm.ui.KeyboardLinearLayout.class.getDeclaredMethod("onLayout",
                    boolean.class, int.class, int.class, int.class, int.class);
            ATTACH = ChatFooter.class.getDeclaredMethod("onAttachedToWindow");
        } catch (ReflectiveOperationException failure) { throw new ExceptionInInitializerError(failure); }
    }
    @FunctionalInterface private interface Action { void run() throws Throwable; }
    @FunctionalInterface private interface Condition { boolean get() throws Exception; }
    private static void check(boolean value, String label) {
        checks++;
        if (!value) throw new AssertionError(label);
    }
    private static void mainThread(Action action) throws Exception {
        Throwable[] failure = {null};
        Looper.onMain(() -> { try { action.run(); } catch (Throwable next) { failure[0] = next; } });
        if (failure[0] instanceof Exception next) throw next;
        if (failure[0] instanceof Error next) throw next;
        if (failure[0] != null) throw new AssertionError(failure[0]);
    }
    private static Object field(Object object, String name) throws Exception {
        return FloatingInstallerChecks.field(object, name);
    }
    private static Object proxy(Class<?> type, InvocationHandler handler) {
        return Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, handler);
    }
    private static XposedInterface api() {
        return (XposedInterface) proxy(XposedInterface.class, (self, method, args) -> {
            if (!method.getName().equals("hook")) throw new AssertionError(method);
            Executable target = (Executable) args[0];
            return proxy(XposedInterface.HookBuilder.class, (builder, operation, values) -> {
                if (!operation.getName().equals("intercept")) return builder;
                if (++attempts == failAt) throw new IllegalStateException("statistics native install fixture");
                check(!HOOKS.containsKey(target), "Native target cannot be overwritten: " + target);
                HOOKS.put(target, (XposedInterface.Hooker) values[0]);
                return proxy(XposedInterface.HookHandle.class, (handle, event, ignored) -> {
                    if (event.getName().equals("unhook")) {
                        if (target.equals(failedUnhook)) throw new IllegalStateException("statistics native unhook fixture");
                        HOOKS.remove(target);
                    }
                    if (event.getName().equals("getExecutable")) return target;
                    return null;
                });
            });
        });
    }
    private static FeatureDefinition definition(String id) {
        return FeatureDefinitions.all().stream().filter(next -> next.id().equals(id)).findFirst().orElseThrow();
    }
    private static List<String> locate(DexQuery query) {
        return List.of(switch (query.id()) {
            case "floating_header.tips_expand" -> "Lcom/tencent/mm/ui/tipsbar/g;->onAnimationUpdate(Landroid/animation/ValueAnimator;)V";
            case "floating_header.tips_fold" -> "Lcom/tencent/mm/ui/tipsbar/j;->onAnimationUpdate(Landroid/animation/ValueAnimator;)V";
            case "floating_header.tips_count" -> "Lcom/tencent/mm/ui/tipsbar/n;->F()I";
            case "floating_footer.refresh" -> "Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->C1(I)V";
            case "floating_footer.switch" -> "Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->s2(IZI)V";
            case "floating_footer.config" -> "Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->Q(IZI)V";
            case "floating_footer.keyboard" -> "Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->n2()V";
            case "floating_footer.scroll" -> "Lcom/tencent/mm/pluginsdk/ui/chat/ChattingScrollLayout;->b(IZII)V";
            case "floating_footer.fullscreen" -> "Lcom/tencent/mm/pluginsdk/ui/chat/b9;->v()V";
            case "floating_footer.drag" -> "Llv5/f0;->b(III)V";
            default -> throw new AssertionError("Unexpected production DEX request " + query.id());
        });
    }
    private static final class Session implements AutoCloseable {
        final List<Throwable> errors = new CopyOnWriteArrayList<>();
        final RuntimeServices services = new RuntimeServices(api(), errors::add);
        final FeatureRegistry registry = new FeatureRegistry(ConfigSchema.standard(), services, "com.tencent.mm", errors::add);
        final Map<String, Object> values = new HashMap<>(ConfigSchema.standard().defaults());
        final Map<String, FeatureContext> contexts = new HashMap<>();
        final Application application = new Application();
        final AtomicInteger recoveryRequests = new AtomicInteger();
        final HostRecoverySignals signals;
        Session() throws Exception {
            check(HOOKS.isEmpty(), "Previous session left no native hooks");
            gp0.j1.ready = true; b41.y1.account = "self"; gp0.j1.storage.f = new Db();
            Db.entered = null; Db.release = null;
            Db.calls.set(0); Db.members.set(0); Db.contacts.set(0); Db.running.set(0); Db.peak.set(0);
            Db.opens.set(0); Db.closes.set(0); Db.trace.clear();
            HostCapabilities capabilities = (HostCapabilities) field(services, "capabilities");
            capabilities.register(HostDomains.DIRECTORY, () -> new HostDirectory(getClass().getClassLoader()));
            capabilities.register(HostDomains.DEX, () -> new DexLocator(
                    new HostIdentity("com.tencent.mm", "com.tencent.mm", 3180, 1, getClass().getClassLoader(),
                            List.of(new HostIdentity.Source("statistics-fixture.dex", 1, 1))),
                    source -> new DexLocator.Backend() {
                        public List<String> methods(DexQuery query) { return locate(query); }
                        public void close() { }
                    }, () -> { }, 32));
            services.setRecovery(recoveryRequests::incrementAndGet);
            signals = HostRecoverySignals.open(application, registry::needsRecovery, recoveryRequests::incrementAndGet);
            for (String id : List.of(STATS, HEADER, FOOTER)) registry.register(definition(id), context -> {
                contexts.put(id, context);
                if (id.equals(STATS)) FloatingGroupStatisticsFeature.install(context, application);
                else if (id.equals(HEADER)) FloatingExtensionFeature.installHeader(context, application);
                else FloatingExtensionFeature.installFooter(context, application);
            });
        }
        ResourceBudget budget(String name) throws Exception { return (ResourceBudget) field(services, name); }
        void apply() { registry.apply(values, 3180); }
        void set(String id, boolean enabled) { values.put(definition(id).enabled().id(), enabled); apply(); }
        void enabled(String id) {
            check("ENABLED".equals(registry.states().get(id)), "Production installer enabled " + id + ": " + registry.states() + errors);
        }
        void settled() throws Exception {
            for (int step = 0; step < 100; step++) {
                Handler.drain(); apply();
                if (!registry.needsRecovery()) return;
                Thread.sleep(2);
            }
            throw new AssertionError("Control cleanup did not settle: " + registry.states() + errors);
        }
        void disableAll() throws Exception {
            for (String id : List.of(STATS, HEADER, FOOTER)) values.put(definition(id).enabled().id(), false);
            for (int step = 0; step < 100; step++) {
                apply(); Handler.drain();
                if (registry.states().values().stream().allMatch("DISABLED"::equals)) return;
                Thread.sleep(2);
            }
            String debt = "";
            try {
                Object owner = FloatingInstallerChecks.owner(contexts.get(STATS), "FloatingGroupStatisticsRuntime");
                Object callbacks = field(owner, "cleanupQueue"), recovery = field(owner, "recovery");
                debt = "; closed=" + field(owner, "closed") + "; uiCleaned=" + field(owner, "uiCleaned") +
                        "; cleanupCallbacks=" + ((KeyedCallbacks) callbacks).outstandingCount() +
                        "; recoveryComplete=" + ((DeferredCleanup) recovery).cleanupComplete() +
                        "; ownerComplete=" + ((DeferredCleanup) owner).cleanupComplete() + "; pending=" + Handler.pending();
            } catch (Exception unavailable) { debt = "; diagnostic=" + unavailable.getClass().getSimpleName(); }
            throw new AssertionError("Native/UI cleanup did not finish: " + registry.states() + errors + debt);
        }
        void zero() throws Exception {
            check(HOOKS.isEmpty(), "No native target survives complete cleanup");
            for (String name : List.of("handles", "ownedHandles", "cacheBytes", "cacheEntries", "capabilityLeases",
                    "afterSubscriptions", "observations", "scopedSubscriptions"))
                check(budget(name).used() == 0, "No reservation survives complete cleanup: " + name + "=" + budget(name).used());
            RuntimeServices.ModificationTargets targets = (RuntimeServices.ModificationTargets) field(services, "modifying");
            check(targets.size() == 0 && targets.observationSize() == 0, "Both native target registries are empty");
            check(Handler.pending() == 0, "No queued Android callback survives complete cleanup");
            check(Db.opens.get() == Db.closes.get(), "Every actual production SQL cursor closed");
            check(Db.running.get() == 0, "No SQL call survives complete cleanup");
        }
        @Override public void close() throws Exception {
            failAt = -1; failedUnhook = null; Handler.rejecting = false; Handler.failRemove = false;
            ViewGroup.failRemove = false; application.failRegisterAfterAdd = false;
            application.failUnregister = false; application.failUnregisterOnce = false;
            CountDownLatch gate = Db.release;
            if (gate != null) gate.countDown();
            disableAll(); signals.close(); registry.close(); Handler.drain(); services.close();
            check(((SharedTasks) field(services, "tasks")).awaitTermination(5, TimeUnit.SECONDS), "Managed worker pool terminates");
            zero();
            check(application.lifecycleSnapshot().isEmpty(), "All lifecycle registrations released");
        }
    }
    private static final class Tree {
        final ChattingUI activity = new ChattingUI();
        final ChattingUIFragment fragment = new ChattingUIFragment();
        final RelativeLayout root = new RelativeLayout(activity);
        final ChattingUILayout layout = new ChattingUILayout(activity, null);
        final ActionBarContainer header = new ActionBarContainer(activity);
        final TextView title = new TextView(activity);
        final ChattingContent content = new ChattingContent(activity);
        final ChattingScrollLayout scroll = new ChattingScrollLayout(activity);
        final MMChattingListView listHost = new MMChattingListView(activity);
        final androidx.recyclerview.widget.RecyclerView recycler = new androidx.recyclerview.widget.RecyclerView(activity);
        final ChatFooter footer = new ChatFooter(activity, null);
        final RelativeLayout footerRoot = new RelativeLayout(activity);
        final LinearLayout input = new LinearLayout(activity);
        final ChatFooterBottom panel = new ChatFooterBottom(activity);
        final AppPanel app = new AppPanel(activity);
        final View panelBody = new View(activity);
        ViewGroup.LayoutParams originalHeader = new LinearLayout.LayoutParams(300, 66);
        ViewGroup originalHeaderParent = layout;
        androidx.appcompat.widget.ActionBarOverlayLayout windowHeaderHost;
        ViewGroup.LayoutParams originalTitle = new FrameLayout.LayoutParams(300, 44);
        Toolbar splitToolbar;
        RelativeLayout splitRoot;
        final LinearLayout.LayoutParams originalPanel = new LinearLayout.LayoutParams(300, 900);
        Tree() {
            activity.fragment = fragment;
            ((ViewGroup) activity.getWindow().getDecorView()).addView(root, new FrameLayout.LayoutParams(300, 1000));
            root.addView(layout, new RelativeLayout.LayoutParams(300, 900)); layout.layout(0, 0, 300, 900);
            layout.addView(header, originalHeader); header.layout(0, 0, 300, 66);
            header.addView(title, originalTitle); title.layout(0, 16, 300, 60); title.setText("Native title"); title.setId(1001);
            layout.addView(content, new LinearLayout.LayoutParams(300, 800)); content.setId(1002);
            content.addView(scroll, new FrameLayout.LayoutParams(300, 800)); scroll.height = 800;
            scroll.addView(listHost, new FrameLayout.LayoutParams(300, 800)); listHost.layout(0, 0, 300, 800);
             listHost.addView(recycler, new FrameLayout.LayoutParams(300, 700)); recycler.setPadding(3, 11, 5, 7);
            scroll.addView(footer, new FrameLayout.LayoutParams(300, 100)); footer.setId(1003);
            footer.addView(footerRoot, new LinearLayout.LayoutParams(300, 100));
            footerRoot.addView(input, new RelativeLayout.LayoutParams(300, 100)); input.height = 100;
            View inputRow = new View(activity); inputRow.height = 100;
            input.addView(inputRow, new LinearLayout.LayoutParams(300, 100));
            input.addView(panel, originalPanel); panel.setId(121);
            panel.addView(app, new FrameLayout.LayoutParams(300, 900));
            app.addView(panelBody, new FrameLayout.LayoutParams(300, 900)); footer.app = app;
            footer.rootInsets(new android.view.WindowInsets(24, 0, 0));
        }
        void useWindowHeader() {
            layout.removeView(header);
            windowHeaderHost = new androidx.appcompat.widget.ActionBarOverlayLayout(activity);
            root.addView(windowHeaderHost, new RelativeLayout.LayoutParams(300, 150));
            windowHeaderHost.layout(13, 19, 313, 169);
            originalHeader = new FrameLayout.LayoutParams(300, 66);
            originalHeaderParent = windowHeaderHost;
            windowHeaderHost.addView(header, originalHeader);
        }
        void useSeparatedHeader(int top, int height) {
            header.removeView(title);
            splitToolbar = new Toolbar(activity);
            splitToolbar.layout(0, 0, 300, 66);
            splitRoot = new RelativeLayout(activity);
            splitRoot.layout(0, top, 300, top + height);
            splitToolbar.addView(splitRoot, new ViewGroup.LayoutParams(300, 66));
            header.addView(splitToolbar, new FrameLayout.LayoutParams(300, 66));
            RelativeLayout.LayoutParams titleParams = new RelativeLayout.LayoutParams(100, 44);
            titleParams.addRule(RelativeLayout.CENTER_IN_PARENT);
            originalTitle = titleParams;
            title.setLayoutParams(titleParams);
            title.layout(100, 3, 200, 47);
            View left = new View(activity);
            RelativeLayout.LayoutParams leftParams = new RelativeLayout.LayoutParams(32, height);
            leftParams.addRule(RelativeLayout.ALIGN_PARENT_LEFT);
            splitRoot.addView(left, leftParams);
            splitRoot.addView(title, titleParams);
            View right = new View(activity);
            RelativeLayout.LayoutParams rightParams = new RelativeLayout.LayoutParams(32, height);
            rightParams.addRule(RelativeLayout.ALIGN_PARENT_RIGHT);
            splitRoot.addView(right, rightParams);
        }
        void enter(String room) throws Exception {
            fragment.room = room;
            invoke(ENTER, fragment, new Object[0]);
        }
        void exit() throws Exception { invoke(EXIT, fragment, new Object[0]); }
        void layoutEvent() throws Exception { invoke(LAYOUT, layout, new Object[]{true, 0, 0, 300, 900}); }
        void attach() throws Exception { invoke(ATTACH, footer, new Object[0]); }
        TextView label() {
            TextView found = null;
            for (int index = 0; index < header.getChildCount(); index++) {
                View child = header.getChildAt(index);
                if (child instanceof TextView text && child != title) {
                    check(found == null, "At most one production statistics row per header"); found = text;
                }
            }
            if (header.getParent() instanceof ViewGroup host) {
                for (View child : host.getOverlay().views) if (child instanceof TextView text) {
                    check(found == null, "At most one production statistics row across native/overlay hosts"); found = text;
                }
            }
            return found;
        }
        int rowTopInHost() {
            TextView label = label();
            if (label == null) return -1;
            if (header.getParent() instanceof ViewGroup host && host.getOverlay().views.contains(label)) return label.getTop();
            if (label.getLayoutParams() instanceof FrameLayout.LayoutParams params) return params.topMargin;
            return label.getTop();
        }
        String text() { TextView label = label(); return label == null ? "" : label.getText().toString(); }
        void restored() {
            check(label() == null && header.getParent() == originalHeaderParent && header.getLayoutParams() == originalHeader,
                    "Native header parent and exact LayoutParams identity restored");
            check(originalHeader.height == 66 && originalTitle.height == 44 && title.getLayoutParams() == originalTitle,
                    "Statistics/header restore original native title and header heights");
            check("Native title".contentEquals(title.getText()), "Native title is never replaced by statistics");
            check(panel.getParent() == input && panel.getLayoutParams() == originalPanel && input.indexOfChild(panel) == 1,
                    "Real FloatingFooter restores native composer geometry");
            check(app.p0 == 900 && !app.W && panelBody.getLayoutParams().height == 900,
                    "Real FloatingFooter restores native panel fields");
            check(layout.attaches.isEmpty() && layout.layouts.isEmpty() && footer.attaches.isEmpty() && footer.layouts.isEmpty(),
                    "All generation-owned view listeners removed");
        }
    }
    private static void invoke(Method target, Object receiver, Object[] args) throws Exception {
        mainThread(() -> FloatingInstallerChecks.invoke(target, receiver, args, () -> null));
    }
    private static void preDraw(View view) {
        for (var callback : List.copyOf(view.getViewTreeObserver().pre)) callback.onPreDraw();
        if (view instanceof ViewGroup group)
            for (int index = 0; index < group.getChildCount(); index++) preDraw(group.getChildAt(index));
    }
    private static void pump(Tree tree) throws Exception {
        Handler.drain();
        if (tree != null) mainThread(() -> preDraw(tree.root));
        Handler.drain();
    }
    private static void await(Tree tree, Condition condition, String label) throws Exception {
        long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        do {
            pump(tree);
            if (condition.get()) return;
            Thread.sleep(2);
        } while (System.nanoTime() < until);
        throw new AssertionError(label + "; text=" + (tree == null ? "" : tree.text()) + "; SQL=" + Db.trace);
    }
    private static void gate() { Db.entered = new CountDownLatch(1); Db.release = new CountDownLatch(1); }
    private static void entered(CountDownLatch signal) throws Exception {
        check(signal.await(5, TimeUnit.SECONDS), "Actual managed SQL worker entered blocking native boundary");
    }
    private static void baselineAndTriggers() throws Exception {
        try (Session session = new Session()) {
            session.apply(); check(HOOKS.isEmpty() && Db.calls.get() == 0, "All three default-off installers acquire nothing");
            session.set(STATS, true); session.enabled(STATS);
            check(HOOKS.size() == 4 && HOOKS.keySet().containsAll(List.of(ENTER, EXIT, LAYOUT, ATTACH)),
                    "Statistics alone installs exact a1/c1/layout/footer targets");
            check(session.budget("cacheBytes").used(STATS) == STATE_BYTES && session.budget("cacheEntries").used(STATS) == 2,
                    "Serial query and UI reservations match actual production declaration");
            Tree tree = new Tree();
            tree.enter(" one@chatroom "); pump(tree);
            check(Db.members.get() == 0 && tree.label() == null, "a1 selects group but does not query an unbound page");
            tree.layoutEvent();
            await(tree, () -> ONE.equals(tree.text()), "a1 + actual inherited layout triggers real production query/count display");
            check(Db.members.get() == 1 && Db.contacts.get() == 1 && Db.opens.get() == Db.closes.get(),
                    "One group read plus exact source contact query; every cursor closes");
            TextView label = tree.label(); int writes = label.textWrites, measures = label.measures;
            for (int event = 0; event < 100; event++) {
                tree.enter("one@chatroom"); tree.layoutEvent(); tree.attach(); pump(tree);
            }
            check(tree.label() == label && Db.members.get() == 1 && label.textWrites == writes && label.measures == measures,
                    "100 same-page a1/layout/footer bursts neither requery nor rewrite/remeasure stable row");
            tree.enter("friend"); pump(tree);
            check(tree.label() == null && Db.members.get() == 1 && tree.originalHeader.height == 66 && tree.originalTitle.height == 44,
                    "Private chat withdraws statistics and restores native heights without SQL");
            tree.enter("two@im.chatroom"); tree.attach();
            await(tree, () -> TWO.equals(tree.text()), "Enterprise group is triggered by actual footer-attached entry");
            check(Db.members.get() == 2, "New real group gets one new query");
            tree.exit(); pump(tree); check(tree.label() == null, "Actual c1 exit withdraws statistics");
            session.disableAll(); tree.restored(); session.zero();
            check(session.errors.isEmpty(), "Normal actual runtime events have no isolated failures " + session.errors);
        }
        System.out.println("PASS standalone/default-off, actual a1/layout/footer/c1, 100 same-page deduplicated bursts, private/enterprise chat, exact UI restore");
    }
    private static void switchWhileReading() throws Exception {
        try (Session session = new Session()) {
            session.set(STATS, true); Tree tree = new Tree(); gate(); CountDownLatch signal = Db.entered;
            tree.enter("one@chatroom"); tree.layoutEvent(); entered(signal);
            tree.enter("two@chatroom"); tree.layoutEvent(); pump(tree);
            check(Db.members.get() == 1 && Db.running.get() == 1 && tree.text().contains("—"),
                    "Switch defers replacement SQL while old native read is still running");
            Db.release.countDown();
            await(tree, () -> TWO.equals(tree.text()), "Late old-group result must never repaint replacement group");
            check(Db.members.get() == 2 && Db.contacts.get() == 1 && Db.peak.get() == 1,
                    "Stale read stops before contact cursor; latest group executes once and never overlaps SQL");
            check(Db.trace.equals(List.of("one@chatroom", "two@chatroom")), "Exactly the old and latest real group reached SQL");
            check(session.errors.isEmpty(), "Switch/late-read path has no isolated errors");
        }
        System.out.println("PASS switched group with blocked SQL: stale snapshot discarded, latest replacement serialized, every cursor closes");
    }
    private static void combinations() throws Exception {
        for (String peer : List.of(HEADER, FOOTER, "both")) {
            for (boolean statisticsFirst : new boolean[]{true, false}) {
                for (boolean statisticsClosesFirst : new boolean[]{true, false}) {
                    for (int cycle = 0; cycle < 20; cycle++) try (Session session = new Session()) {
                        Tree tree = new Tree();
                        List<String> peers = peer.equals("both") ? List.of(HEADER, FOOTER) : List.of(peer);
                        if (statisticsFirst) session.set(STATS, true);
                        for (String id : peers) { session.set(id, true); session.enabled(id); }
                        if (!statisticsFirst) session.set(STATS, true);
                        session.enabled(STATS);
                        tree.enter("one@chatroom"); tree.attach(); tree.layoutEvent();
                        await(tree, () -> ONE.equals(tree.text()), "Production statistics and floating peer reach visible result");
                        check(HOOKS.size() == (peer.equals(HEADER) ? 13 : peer.equals(FOOTER) ? 16 : 24),
                                "Exact union of production statistics/header/footer physical targets");
                        check(Db.members.get() == 1 && Db.peak.get() == 1, "Shared entry targets retain one actual query");
                        if (peers.contains(HEADER)) {
                            check(tree.header.getParent() == tree.root, "Actual FloatingHeader reparents native header");
                            check(tree.header.getLayoutParams().height == 66 && tree.recycler.getPaddingTop() >= 92,
                                    "Statistics preserves native title height while requested geometry still reserves message-list space; headerHeight=" +
                                             tree.header.getLayoutParams().height + ", measured=" + tree.header.getHeight() +
                                             ", rowTop=" + (tree.label() == null ? -1 : tree.label().getTop()) +
                                             ", rowMeasured=" + (tree.label() == null ? -1 : tree.label().getMeasuredHeight()) +
                                             ", listPaddingTop=" + tree.recycler.getPaddingTop());
                        }
                        if (peers.contains(FOOTER)) check(tree.panel.getParent() == tree.footerRoot, "Actual FloatingFooter moves native panel");
                        if (statisticsClosesFirst) {
                            session.set(STATS, false); session.settled(); pump(tree);
                            check(tree.label() == null, "Independent statistics close removes its row");
                            for (String id : peers) session.enabled(id);
                            if (peers.contains(HEADER)) check(tree.header.getParent() == tree.root, "Remaining header retains real reparent");
                            if (peers.contains(FOOTER)) check(tree.panel.getParent() == tree.footerRoot, "Remaining footer retains real panel");
                        } else {
                            for (String id : peers) session.set(id, false);
                            session.settled();
                            await(tree, () -> ONE.equals(tree.text()), "Statistics survives peer close and returns to native title geometry");
                            session.enabled(STATS);
                            check(tree.header.getParent() == tree.layout && tree.panel.getParent() == tree.input,
                                    "Closing floating peers restores native geometry while statistics remains enabled");
                        }
                        session.disableAll(); tree.restored(); session.zero();
                        check(session.errors.isEmpty(), "Independent combinations have no isolated failures " + session.errors);
                        cycles++;
                    }
                }
            }
        }
        System.out.println("PASS240 actual statistics/header/footer coexistence cycles: each peer/pair, both enable orders, both close orders, 20 repetitions");
    }
    private static void checkFloatingGap(Tree tree, String style) {
        ViewGroup host = (ViewGroup) tree.header.getParent();
        TextView row = tree.label();
        int[] hostPosition = new int[2], headerPosition = new int[2], cardPosition = new int[2];
        host.getLocationInWindow(hostPosition); tree.header.getLocationInWindow(headerPosition);
        View card = style.equals("SEPARATED") ? tree.splitRoot : tree.header;
        card.getLocationInWindow(cardPosition);
        int gap = Math.round(2f * tree.header.getResources().getDisplayMetrics().density);
        int visibleBottom = cardPosition[1] - hostPosition[1] + card.getHeight();
        check(host.getOverlay().views.contains(row) && row.getParent() != tree.header,
                style + " row belongs to the parent overlay outside title round-corner clipping");
        check(row.getTop() == visibleBottom + gap &&
                        row.getLeft() == headerPosition[0] - hostPosition[0] + (tree.header.getWidth() - row.getMeasuredWidth()) / 2,
                style + " overlay follows actual title/card position and translation at exactly +2dp; bottom=" +
                        visibleBottom + ", rowTop=" + row.getTop());
        check(tree.header.getHeight() == 66 && tree.header.getLayoutParams().height == 66 && tree.originalTitle.height == 44,
                style + " statistics never enlarges the native title View or its background/outline bounds");
        if (style.equals("INTEGRATED")) {
            android.graphics.Outline outline = new android.graphics.Outline();
            tree.header.getOutlineProvider().getOutline(tree.header, outline);
            android.graphics.Rect rect = new android.graphics.Rect();
            check(outline.getRect(rect) && rect.bottom == 66 && tree.header.getClipToOutline() &&
                            tree.header.getBackground().getBounds().bottom == 66,
                    "Real integrated title outline and background remain at native card bottom");
        }
    }
    private static void actualHeaderGap() throws Exception {
        for (boolean windowHeader : new boolean[]{false, true})
            for (String style : List.of("INTEGRATED", "SEPARATED"))
                for (boolean statisticsFirst : new boolean[]{true, false})
                    for (boolean headerClosesFirst : new boolean[]{true, false}) {
                        Tree tree = new Tree();
                        tree.header.setBackground(new android.graphics.drawable.ColorDrawable(-1));
                        if (windowHeader) tree.useWindowHeader();
                        if (style.equals("SEPARATED")) tree.useSeparatedHeader(3, 50);
                        try (Session session = new Session()) {
                            session.values.put(FloatingChatHeaderSettings.LAYOUT_STYLE.id(), style);
                            if (statisticsFirst) session.set(STATS, true);
                            session.set(HEADER, true);
                            if (!statisticsFirst) session.set(STATS, true);
                            session.enabled(HEADER); session.enabled(STATS);
                            tree.enter("one@chatroom"); tree.attach(); tree.layoutEvent();
                            try {
                                await(tree, () -> ONE.equals(tree.text()), "Production floating header and statistics become visible: window=" +
                                        windowHeader + ", style=" + style + ", statisticsFirst=" + statisticsFirst +
                                        ", headerClosesFirst=" + headerClosesFirst);
                            } catch (AssertionError failure) {
                                Object owner = FloatingInstallerChecks.owner(session.contexts.get(STATS), "FloatingGroupStatisticsRuntime");
                                System.err.println("gap diagnostic: errors=" + session.errors + ", text=" + field(owner, "text") +
                                        ", boundRoom=" + field(owner, "boundRoom") + ", surfaceStates=" +
                                        field(field(owner, "surfaces"), "states") + ", headerParent=" + tree.header.getParent() +
                                        ", titleParent=" + tree.title.getParent() + ", headerHeight=" + tree.header.getHeight());
                                for (Throwable error : session.errors) error.printStackTrace();
                                throw failure;
                            }
                            check(tree.header.getParent() == (windowHeader ? tree.windowHeaderHost : tree.root) &&
                                            tree.layout.getOverlay().views.isEmpty(),
                                    "Window header retains its parent; normal reparent removes the old overlay row");
                            tree.header.layout(17, 23, 317, 89);
                            tree.header.setTranslationX(4f); tree.header.setTranslationY(7f);
                            if (tree.splitRoot != null) {
                                tree.splitToolbar.setTranslationY(2.5f); tree.splitRoot.setTranslationY(3.5f);
                            }
                            tree.layoutEvent(); pump(tree); checkFloatingGap(tree, style);
                            TextView row = tree.label(); ViewGroup overlayHost = (ViewGroup) tree.header.getParent();
                            for (int pass = 0; pass < 20; pass++) {
                                tree.layoutEvent(); pump(tree); checkFloatingGap(tree, style);
                                check(tree.label() == row && overlayHost.getOverlay().views.size() == 1,
                                        "Repeated layout retains one overlay row without accumulating height");
                            }
                            if (headerClosesFirst) {
                                session.set(HEADER, false); session.settled();
                                await(tree, () -> ONE.equals(tree.text()), "Statistics remains active after header closes");
                                check(tree.header.getParent() == tree.originalHeaderParent && overlayHost.getOverlay().views.isEmpty(),
                                        "Header close clears the previous overlay before statistics returns to native geometry");
                                session.set(STATS, false); session.settled();
                            } else {
                                session.set(STATS, false); session.settled();
                                check(tree.label() == null && overlayHost.getOverlay().views.isEmpty() &&
                                                tree.header.getParent() == (windowHeader ? tree.windowHeaderHost : tree.root),
                                        "Statistics close removes only its overlay while floating header remains active");
                                session.set(HEADER, false); session.settled();
                            }
                            tree.restored(); session.zero();
                            check(session.errors.isEmpty(), "Gap/independent-close scenario has no isolated failures " + session.errors);
                        }
                    }
        System.out.println("PASS normal/window integrated/separated title + statistics: unchanged actual card/outline +2dp, translated overlay, 20 layout reentries, both activation/close orders");
    }
    private static void resumedBootstrapAndIdentity() throws Exception {
        try (Session session = new Session()) {
            Tree tree = new Tree(); tree.fragment.room = "one@chatroom";
            mainThread(() -> session.application.resume(tree.activity));
            session.set(STATS, true);
            await(tree, () -> ONE.equals(tree.text()), "Late install bootstraps actual resumed ChattingUI fragment/footer");
            for (boolean accountChange : new boolean[]{true, false}) {
                FeatureContext previous = session.contexts.get(STATS); int before = session.recoveryRequests.get();
                int reads = Db.members.get();
                if (accountChange) b41.y1.account = "next-account";
                else gp0.j1.storage.f = new Db();
                tree.layoutEvent(); pump(tree);
                check(!previous.isActive() && session.recoveryRequests.get() > before,
                        "Native account/database identity loss invalidates generation and requests real control recovery");
                check(tree.label() == null, "Identity loss withdraws old-account row before reinstallation");
                session.settled();
                await(tree, () -> ONE.equals(tree.text()), "Fresh store reopens current account/database and bootstrap restores row");
                check(session.contexts.get(STATS) != previous && Db.members.get() == reads + 1,
                        "Fresh identity gets exactly one new generation and read");
            }
            check(session.errors.isEmpty(), "Real identity loss and worker recovery are clean " + session.errors);
        }
        System.out.println("PASS actual resumed-activity bootstrap; account and database replacement retire old store and reinstall with current identity");
    }
    private static void installFailures() throws Exception {
        for (int position = 1; position <= 4; position++) try (Session session = new Session()) {
            attempts = 0; failAt = position;
            session.set(STATS, true); failAt = -1;
            check("FAILED".equals(session.registry.states().get(STATS)) && !session.errors.isEmpty(),
                    "Every native statistics install position fails closed: " + position);
            session.disableAll(); session.zero(); failurePositions++;
        }
        for (String peer : List.of(HEADER, FOOTER)) for (int position = 1; position <= (peer.equals(HEADER) ? 11 : 13); position++) {
            try (Session session = new Session()) {
                session.set(STATS, true); Tree tree = new Tree(); tree.enter("one@chatroom"); tree.layoutEvent();
                await(tree, () -> ONE.equals(tree.text()), "Healthy statistics before peer failure");
                attempts = 0; failAt = position;
                session.set(peer, true); failAt = -1;
                // Shared targets already owned by statistics do not install a second physical hook.
                if (!session.errors.isEmpty()) {
                    check("FAILED".equals(session.registry.states().get(peer)), "Peer fails independently at native position");
                    failurePositions++;
                }
                session.enabled(STATS);
                pump(tree); check(ONE.equals(tree.text()), "Peer rollback preserves the actual statistics row");
            }
        }
        for (String peer : List.of(HEADER, FOOTER)) for (int position = 1; position <= 2; position++) {
            try (Session session = new Session()) {
                session.set(peer, true); session.enabled(peer);
                Tree tree = new Tree(); if (peer.equals(HEADER)) tree.layoutEvent(); else tree.attach(); pump(tree);
                int healthyTargets = HOOKS.size();
                attempts = 0; failAt = position;
                session.set(STATS, true); failAt = -1;
                check("FAILED".equals(session.registry.states().get(STATS)), "Statistics-only native position fails with healthy peer");
                session.set(STATS, false); session.settled(); pump(tree);
                session.enabled(peer);
                check(HOOKS.size() == healthyTargets && tree.label() == null,
                        "Statistics rollback preserves every healthy peer target and removes only its own row");
                if (peer.equals(HEADER)) check(tree.header.getParent() == tree.root, "Healthy header geometry survives failed statistics install");
                else check(tree.panel.getParent() == tree.footerRoot, "Healthy footer geometry survives failed statistics install");
                failurePositions++;
            }
        }
        for (int mode = 0; mode < 2; mode++) try (Session session = new Session()) {
            if (mode == 0) session.application.failRegisterAfterAdd = true;
            else Handler.rejecting = true;
            session.set(STATS, true);
            session.application.failRegisterAfterAdd = false; Handler.rejecting = false;
            check("FAILED".equals(session.registry.states().get(STATS)), "Partial Android registration/bootstrap rejection fails closed");
            session.disableAll(); session.zero();
        }
        System.out.println("PASS native install failure/rollback positions=" + failurePositions + "; partial Android registration and queue rejection; healthy peer isolation");
    }
    private static void retries() throws Exception {
        try (Session session = new Session()) {
            session.set(STATS, true); failedUnhook = ENTER;
            session.set(STATS, false); Handler.drain();
            check("FAILED".equals(session.registry.states().get(STATS)) && HOOKS.containsKey(ENTER) && session.budget("handles").used(STATS) > 0,
                    "Failed native unhook retains original hook and owner charge");
            session.set(STATS, true); check("FAILED".equals(session.registry.states().get(STATS)), "Reopen cannot bypass failed native cleanup");
            failedUnhook = null; session.disableAll(); session.zero();
        }
        try (Session session = new Session()) {
            session.set(STATS, true); Tree tree = new Tree(); tree.enter("one@chatroom"); tree.layoutEvent();
            await(tree, () -> ONE.equals(tree.text()), "Visible statistics row before Android restore failure");
            Object owner = FloatingInstallerChecks.owner(session.contexts.get(STATS), "FloatingGroupStatisticsRuntime");
            ViewGroup.failRemove = true;
            session.set(STATS, false); Handler.drain();
            check("FAILED".equals(session.registry.states().get(STATS)) && !((DeferredCleanup) owner).cleanupComplete() && tree.label() != null,
                    "Failed actual header.removeView preserves exact UI recovery record");
            check(session.budget("cacheBytes").used(STATS) == STATE_BYTES && session.budget("cacheEntries").used(STATS) == 2 &&
                            session.budget("handles").used(STATS) > 0,
                    "UI restore debt retains the query/UI envelope and owner charge");
            FeatureContext old = session.contexts.get(STATS);
            session.set(STATS, true); Handler.drain();
            check(session.contexts.get(STATS) == old && !old.isActive(), "Failed UI restoration prevents replacement generation");
            ViewGroup.failRemove = false;
            session.disableAll(); tree.restored(); session.zero();
        }
        try (Session session = new Session()) {
            session.set(STATS, true); Tree tree = new Tree(); tree.enter("one@chatroom"); tree.layoutEvent();
            await(tree, () -> ONE.equals(tree.text()), "Visible row before listener failure");
            tree.layout.failDetach = true; session.set(STATS, false); Handler.drain();
            check(session.budget("cacheBytes").used(STATS) == STATE_BYTES && !tree.layout.attaches.isEmpty(),
                    "Listener cleanup failure retains charged UI owner and exact listener");
            tree.layout.failDetach = false; session.disableAll(); tree.restored(); session.zero();
        }
        System.out.println("PASS native unhook, actual UI row removal and view-listener restore failures retain ownership/charges; reopen blocked until explicit retry");
    }
    private static void overlayCleanupDebt() throws Exception {
        for (boolean orphaned : new boolean[]{false, true}) try (Session session = new Session()) {
            session.set(HEADER, true); session.set(STATS, true);
            Tree tree = new Tree(); tree.enter("one@chatroom"); tree.layoutEvent();
            await(tree, () -> ONE.equals(tree.text()), "Visible overlay before removal failure");
            Object owner = FloatingInstallerChecks.owner(session.contexts.get(STATS), "FloatingGroupStatisticsRuntime");
            Object surface = field(owner, "surfaces");
            List<?> cleanup = (List<?>) field(surface, "floatingCleanup");
            ViewGroup host = (ViewGroup) tree.header.getParent(); TextView row = tree.label();
            if (orphaned) {
                // Model the two weak references being cleared deterministically, without relying on GC timing.
                ((java.lang.ref.WeakReference<?>) field(cleanup.get(0), "header")).clear();
                ((Map<?, ?>) field(surface, "states")).clear();
            }
            host.getOverlay().failRemove = true;
            try {
                session.set(STATS, false); Handler.drain();
                check("FAILED".equals(session.registry.states().get(STATS)) && cleanup.size() == 1 &&
                                host.getOverlay().views.contains(row) && !((DeferredCleanup) owner).cleanupComplete(),
                        "Overlay remove failure retains exact cleanup debt even after weak header retirement=" + orphaned);
                check(session.budget("cacheBytes").used(STATS) == STATE_BYTES && session.budget("cacheEntries").used(STATS) == 2,
                        "Failed overlay cleanup retains the original query/UI reservation");
                FeatureContext old = session.contexts.get(STATS);
                session.set(STATS, true); Handler.drain();
                check(session.contexts.get(STATS) == old && !old.isActive(),
                        "Pending overlay debt blocks replacement statistics generation");
            } finally { host.getOverlay().failRemove = false; }
            session.set(STATS, false); session.settled();
            check(cleanup.isEmpty() && host.getOverlay().views.isEmpty(), "Explicit retry removes orphan/owned overlay and returns cleanup slot");
            session.enabled(HEADER);
            session.disableAll(); tree.restored(); session.zero();
        }
        System.out.println("PASS overlay removal failure/weak-header retirement retain cleanup ledger and budget; explicit retry clears debt and blocks stale generation replacement");
    }
    private static void capacityAndUncooperativeTail() throws Exception {
        try (Session session = new Session()) {
            ResourceBudget bytes = session.budget("cacheBytes");
            try (AutoCloseable full = bytes.reserve(STATS, STATE_BYTES)) {
                session.set(STATS, true); Handler.drain();
                check("FAILED".equals(session.registry.states().get(STATS)) && HOOKS.isEmpty(), "Full cache envelope rejects actual installer before hook registration");
                session.disableAll();
                check(bytes.used(STATS) == STATE_BYTES && session.budget("cacheEntries").used(STATS) == 0,
                        "Rejected admission returns its temporary slot without releasing existing charge");
            }
            session.zero();
        }
        try (Session session = new Session()) {
            session.set(STATS, true); Tree tree = new Tree();
            FeatureContext old = session.contexts.get(STATS);
            gate(); CountDownLatch signal = Db.entered;
            tree.enter("one@chatroom"); tree.layoutEvent(); entered(signal);
            TaskOwner tasks = (TaskOwner) field(old, "tasks");
            check(tasks.size() == 1, "One actual production SQL read owns one of two declared task slots");
            CountDownLatch secondEntered = new CountDownLatch(1), secondRelease = new CountDownLatch(1);
            old.submit(() -> {
                secondEntered.countDown();
                try { secondRelease.await(); }
                catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); }
            });
            entered(secondEntered);
            check(tasks.size() == definition(STATS).budget().taskSlots(), "Both declared task slots are actually occupied");
            boolean rejected = false;
            try { old.submit(() -> { throw new AssertionError("Rejected over-capacity task executed"); }); }
            catch (RejectedExecutionException expected) { rejected = true; }
            check(rejected && tasks.size() == 2, "At-limit task admission refuses a third task without losing existing charges");
            secondRelease.countDown();
            await(tree, () -> tasks.size() == 1, "Second task returns its charge while native SQL remains blocked");
            tree.enter("one@chatroom");
            List<Runnable> lateCallbacks = Handler.snapshot();
            check(!lateCallbacks.isEmpty(), "A real old-generation main callback is retained for replay after reinstallation");
            session.set(STATS, false); Handler.drain();
            check(!old.isActive() && tasks.size() == 1 && Db.running.get() == 1 && tree.label() == null,
                    "Cancel request immediately invalidates UI but noncooperative native SQL still owns its running task");
            check(session.budget("cacheBytes").used(STATS) == STATE_BYTES && session.budget("cacheEntries").used(STATS) == 2 &&
                            session.budget("handles").used(STATS) > 0,
                    "Native SQL tail retains query scratch, UI envelope and production owner charge until exit");
            session.set(STATS, true); Handler.drain();
            check(session.contexts.get(STATS) == old && "FAILED".equals(session.registry.states().get(STATS)),
                    "Reopen cannot acquire fresh generation while old SQL is still inside native code");
            boolean reopened = false;
            try { session.services.tasks(STATS, session.errors::add); }
            catch (RejectedExecutionException expected) { reopened = true; }
            check(reopened, "Actual SharedTasks independently rejects old owner with a still-running native tail");
            Db.release.countDown();
            await(tree, () -> tasks.size() == 0 && Db.running.get() == 0, "Native SQL exit eventually releases running task charge");
            session.disableAll(); session.zero(); tree.restored();
            session.set(STATS, true); tree.enter("two@chatroom"); tree.layoutEvent();
            await(tree, () -> TWO.equals(tree.text()), "Fresh generation may reopen after actual tail exit");
            for (Runnable callback : lateCallbacks) mainThread(callback::run);
            pump(tree);
            check(TWO.equals(tree.text()) && Db.peak.get() == 1, "Cancelled old main callbacks cannot modify new group or overlap native SQL");
            check(session.errors.isEmpty(), "Capacity rejection/cancelled query need no production error suppression " + session.errors);
        }
        System.out.println("PASS cache admission and exact task-slot refusal; noncooperative native SQL remains charged before exit, blocks reopen, then releases and isolates late callbacks");
    }
    public static void main(String[] args) throws Exception {
        check(Looper.myLooper() == null, "All production installers execute on worker boundary");
        baselineAndTriggers(); switchWhileReading(); combinations(); actualHeaderGap(); resumedBootstrapAndIdentity();
        installFailures(); retries(); overlayCleanupDebt(); capacityAndUncooperativeTail();
        System.out.println("PASS actual statistics runtime: assertions=" + checks + " coexistenceCycles=" + cycles + " installFailurePositions=" + failurePositions);
        System.out.println("BOUNDARY Android/3180/API102 entry bodies are doubles; production RuntimeServices/FeatureRegistry/installers/query/store/surfaces/header/footer are real; no ART, R8, device pixels or long-term performance claim");
    }
}
