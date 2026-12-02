package com.nice.mm.runtime;

import android.app.*;
import android.graphics.Bitmap;
import android.os.*;
import android.view.*;
import android.widget.*;
import androidx.appcompat.widget.ActionBarContainer;
import androidx.appcompat.widget.Toolbar;
import com.nice.mm.core.config.ConfigSchema;
import com.nice.mm.core.feature.*;
import com.nice.mm.core.host.*;
import com.nice.mm.core.lifecycle.*;
import com.nice.mm.runtime.features.floating.FloatingGroupStatisticsFeature;
import com.nice.mm.runtime.features.floating.FloatingExtensionFeature;
import com.nice.mm.runtime.features.frienddirect.FriendDirectFeature;
import com.nice.mm.runtime.host.*;
import com.nice.mm.runtime.host.frienddirect.*;
import com.nice.mm.runtime.config.FriendDirectMediaProtocol;
import com.nice.mm.runtime.platform.HostRecoverySignals;
import com.tencent.mm.pluginsdk.ui.chat.*;
import com.tencent.mm.ui.chatting.*;
import gp0.j1.Db;
import io.github.libxposed.api.XposedInterface;
import java.io.File;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import kotlin.Unit;

/** Current production classes only; Android and host entry bodies are explicit timing/UI doubles. */
public final class FriendDirectRuntimeChecks {
    private static final String ID = FloatingGroupStatisticsSettings.FRIEND_DIRECT_ID;
    private static final String STATS = FloatingGroupStatisticsSettings.ID;
    private static final String HEADER = FloatingChatHeaderSettings.ID;
    private static final long BYTES = FloatingGroupStatisticsSettings.FRIEND_DIRECT_STATE_BYTES;
    private static final Map<Executable, XposedInterface.Hooker> HOOKS = FloatingInstallerChecks.hooks;
    private static int checks, cycles;
    @FunctionalInterface private interface Action { void run() throws Throwable; }
    @FunctionalInterface private interface Condition { boolean get() throws Exception; }
    private static void check(boolean value, String label) { checks++; if (!value) throw new AssertionError(label); }
    private static void mainThread(Action action) throws Exception {
        Throwable[] failure = {null};
        Looper.onMain(() -> { try { action.run(); } catch (Throwable value) { failure[0] = value; } });
        if (failure[0] instanceof Exception value) throw value;
        if (failure[0] instanceof Error value) throw value;
        if (failure[0] != null) throw new AssertionError(failure[0]);
    }
    private static Object field(Object owner, String name) throws Exception { return FloatingInstallerChecks.field(owner, name); }
    private static Object call(Object owner, String name, Object... args) throws Exception {
        Method found = null;
        for (Method method : owner.getClass().getDeclaredMethods()) {
            if (!method.getName().equals(name) || method.getParameterCount() != args.length) continue;
            if (found != null) throw new AssertionError("Ambiguous production method " + name);
            found = method;
        }
        if (found == null) throw new NoSuchMethodException(name);
        found.setAccessible(true);
        try { return found.invoke(owner, args); }
        catch (InvocationTargetException failure) {
            if (failure.getCause() instanceof Exception value) throw value;
            if (failure.getCause() instanceof Error value) throw value;
            throw failure;
        }
    }
    private static Object nativeField(String type, String name) throws Exception { return Class.forName(type).getField(name).get(null); }
    private static void nativeSet(String type, String name, Object value) throws Exception { Class.forName(type).getField(name).set(null, value); }
    @SuppressWarnings("unchecked") private static List<Object> nativeList(String type, String name) throws Exception { return (List<Object>) nativeField(type, name); }
    @SuppressWarnings("unchecked") private static Map<Object, Object> nativeMap(String type, String name) throws Exception { return (Map<Object, Object>) nativeField(type, name); }
    private static void awaitWithoutMain(Condition condition, String label) throws Exception {
        long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        do { if (condition.get()) return; Thread.sleep(2); } while (System.nanoTime() < until);
        throw new AssertionError(label);
    }
    private static void resetReplyNative() throws Exception {
        nativeList("com.tencent.mm.modelbase.r1", "sent").clear();
        ((AtomicInteger) nativeField("com.tencent.mm.modelbase.r1", "attempts")).set(0);
        nativeSet("com.tencent.mm.modelbase.r1", "failSend", false); nativeSet("com.tencent.mm.modelbase.r1", "resolved", null);
        nativeSet("com.tencent.mm.modelbase.r1", "entered", null); nativeSet("com.tencent.mm.modelbase.r1", "release", null);
        nativeList("qs5.v5", "recipients").clear(); nativeList("qs5.v5", "paths").clear(); nativeSet("qs5.v5", "fail", false);
        nativeSet("ph5.n0", "resolved", null); nativeList("qs5.d2", "prepared").clear(); nativeSet("qs5.d2", "completed", 0);
        nativeSet("qs5.d2", "fail", false); nativeSet("qs5.d2", "entered", null); nativeSet("qs5.d2", "release", null); nativeSet("s61.d3", "fail", false);
        check(nativeMap("s61.d3", "records").isEmpty(), "Previous native video records were actually released");
    }
    private static <T> T worker(Callable<T> action) throws Exception {
        FutureTask<T> task = new FutureTask<>(action); Thread thread = new Thread(task, "friend-direct-test-worker");
        thread.setDaemon(true); thread.start(); return task.get(5, TimeUnit.SECONDS);
    }
    private static void setPrivate(Object target, String name, Object value) throws Exception {
        Field found = target.getClass().getDeclaredField(name); found.setAccessible(true); found.set(target, value);
    }
    private static FeatureDefinition definition(String id) {
        return FeatureDefinitions.all().stream().filter(value -> value.id().equals(id)).findFirst().orElseThrow();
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
                check(!HOOKS.containsKey(target), "No native target overwritten");
                HOOKS.put(target, (XposedInterface.Hooker) values[0]);
                return proxy(XposedInterface.HookHandle.class, (handle, event, ignored) -> {
                    if (event.getName().equals("unhook")) HOOKS.remove(target);
                    if (event.getName().equals("getExecutable")) return target;
                    return null;
                });
            });
        });
    }
    private static final class Session implements AutoCloseable {
        final List<Throwable> errors = new CopyOnWriteArrayList<>();
        final RuntimeServices services = new RuntimeServices(api(), errors::add);
        final FeatureRegistry registry = new FeatureRegistry(ConfigSchema.standard(), services, "com.tencent.mm", errors::add);
        final Map<String, Object> values = new HashMap<>(ConfigSchema.standard().defaults());
        final Map<String, FeatureContext> contexts = new HashMap<>();
        final Application app = new Application();
        final AtomicInteger requests = new AtomicInteger();
        final HostRecoverySignals signals;
        Session() throws Exception {
            check(HOOKS.isEmpty(), "Previous native targets cleared");
            gp0.j1.ready = true; b41.y1.account = "self"; gp0.j1.storage.f = new Db();
            Db.entered = null; Db.release = null; Db.avatarEntered = null; Db.avatarRelease = null; Db.friendTotal = 75; Db.unavailableCount = false; Db.nullPage = false; Db.avatarUrl = "";
            Db.calls.set(0); Db.friendQueries.set(0); Db.opens.set(0); Db.closes.set(0); Db.running.set(0); Db.peak.set(0); Db.trace.clear();
            HostCapabilities capabilities = (HostCapabilities) field(services, "capabilities");
            capabilities.register(HostDomains.DIRECTORY, () -> new HostDirectory(getClass().getClassLoader()));
            capabilities.register(HostDomains.DEX, () -> new DexLocator(
                    new HostIdentity("com.tencent.mm", "com.tencent.mm", 3180, 1, getClass().getClassLoader(),
                            List.of(new HostIdentity.Source("friend-direct-fixture.dex", 1, 1))),
                    source -> new DexLocator.Backend() {
                        public List<String> methods(DexQuery query) { return List.of(switch (query.id()) {
                            case "floating_header.tips_expand" -> "Lcom/tencent/mm/ui/tipsbar/g;->onAnimationUpdate(Landroid/animation/ValueAnimator;)V";
                            case "floating_header.tips_fold" -> "Lcom/tencent/mm/ui/tipsbar/j;->onAnimationUpdate(Landroid/animation/ValueAnimator;)V";
                            case "floating_header.tips_count" -> "Lcom/tencent/mm/ui/tipsbar/n;->F()I";
                            default -> throw new AssertionError("Unexpected production DEX request " + query.id());
                        }); }
                        public void close() { }
                    }, () -> { }, 32));
            services.setRecovery(requests::incrementAndGet);
            signals = HostRecoverySignals.open(app, registry::needsRecovery, requests::incrementAndGet);
            registry.register(definition(STATS), context -> { contexts.put(STATS, context); FloatingGroupStatisticsFeature.install(context, app); });
            registry.register(definition(ID), context -> { contexts.put(ID, context); FriendDirectFeature.install(context, app); });
            registry.register(definition(HEADER), context -> { contexts.put(HEADER, context); FloatingExtensionFeature.installHeader(context, app); });
        }
        ResourceBudget budget(String name) throws Exception { return (ResourceBudget) field(services, name); }
        int resourceCount() throws Exception { return ((ResourceScope) field(field(contexts.get(ID), "session"), "resources")).size(); }
        void apply() { registry.apply(values, 3180); }
        void set(String id, boolean value) { values.put(definition(id).enabled().id(), value); apply(); }
        void enabled(String id) { check("ENABLED".equals(registry.states().get(id)), "Production owner enabled " + id + ": " + registry.states() + errors); }
        Object owner() throws Exception { return FloatingInstallerChecks.owner(contexts.get(ID), "FriendDirectRuntime"); }
        void settle() throws Exception {
            for (int i = 0; i < 200; i++) {
                Handler.drain(); apply();
                if (!registry.needsRecovery()) return;
                Thread.sleep(2);
            }
            throw new AssertionError("Cleanup did not settle " + registry.states() + errors);
        }
        void zero() throws Exception {
            check(HOOKS.isEmpty(), "All native targets released");
            for (String name : List.of("handles", "ownedHandles", "cacheBytes", "cacheEntries", "capabilityLeases", "afterSubscriptions", "observations", "scopedSubscriptions"))
                check(budget(name).used() == 0, "Actual reservation returned: " + name + "=" + budget(name).used());
            check(Db.running.get() == 0 && Db.opens.get() == Db.closes.get(), "All SQL ended and every cursor closed");
            check(Handler.pending() == 0, "No Android callback retained");
        }
        @Override public void close() throws Exception {
            Dialog.failDismiss = false; Dialog.failShow = false; ViewGroup.failRemove = false; Handler.rejecting = false; Handler.failRemove = false;
            app.failUnregister = false; app.failUnregisterOnce = false; app.failRegisterAfterAdd = false;
            if (Db.release != null) Db.release.countDown();
            if (Db.avatarRelease != null) Db.avatarRelease.countDown();
            values.put(definition(ID).enabled().id(), false); values.put(definition(STATS).enabled().id(), false); values.put(definition(HEADER).enabled().id(), false);
            settle(); signals.close(); registry.close(); Handler.drain(); services.close();
            check(((SharedTasks) field(services, "tasks")).awaitTermination(5, TimeUnit.SECONDS), "Managed workers terminated");
            zero(); check(app.lifecycleSnapshot().isEmpty(), "Every lifecycle registration released");
        }
    }
    private static final class Tree {
        final ChattingUI activity = new ChattingUI();
        final ChattingUIFragment fragment = new ChattingUIFragment();
        final FrameLayout decor = (FrameLayout) activity.getWindow().getDecorView();
        final RelativeLayout root = new RelativeLayout(activity);
        final ChattingUILayout layout = new ChattingUILayout(activity, null);
        final ActionBarContainer header = new ActionBarContainer(activity);
        final TextView title = new TextView(activity);
        final ChattingContent content = new ChattingContent(activity);
        final ChattingScrollLayout scroll = new ChattingScrollLayout(activity);
        final com.tencent.mm.ui.chatting.view.MMChattingListView listHost = new com.tencent.mm.ui.chatting.view.MMChattingListView(activity);
        final androidx.recyclerview.widget.RecyclerView recycler = new androidx.recyclerview.widget.RecyclerView(activity);
        final ChatFooter footer = new ChatFooter(activity, null);
        final View.OnClickListener nativeTitle = view -> { throw new AssertionError("Native title should not be invoked by friend target"); };
        Tree() {
            activity.fragment = fragment;
            decor.layout(0, 0, 400, 1200);
            decor.addView(root, new FrameLayout.LayoutParams(300, 1000)); root.layout(0, 0, 300, 1000);
            root.addView(layout, new RelativeLayout.LayoutParams(300, 900)); layout.layout(0, 0, 300, 900);
            layout.addView(header, new LinearLayout.LayoutParams(300, 66)); header.layout(0, 0, 300, 66);
            header.addView(title, new FrameLayout.LayoutParams(300, 44)); title.layout(0, 16, 300, 60); title.setText("原生标题"); title.setId(1001); title.setOnClickListener(nativeTitle);
            layout.addView(content, new LinearLayout.LayoutParams(300, 800)); content.setId(1002);
            content.addView(scroll, new FrameLayout.LayoutParams(300, 800)); scroll.height = 800;
            scroll.addView(listHost, new FrameLayout.LayoutParams(300, 800)); listHost.layout(0, 0, 300, 800);
            listHost.addView(recycler, new FrameLayout.LayoutParams(300, 700)); recycler.setPadding(3, 11, 5, 7);
            scroll.addView(footer, new FrameLayout.LayoutParams(300, 100)); footer.setId(1003);
        }
        void separated() {
            header.removeView(title);
            Toolbar toolbar = new Toolbar(activity); toolbar.layout(0, 0, 300, 66);
            RelativeLayout cards = new RelativeLayout(activity); cards.layout(0, 3, 300, 53);
            toolbar.addView(cards, new ViewGroup.LayoutParams(300, 66));
            header.addView(toolbar, new FrameLayout.LayoutParams(300, 66));
            RelativeLayout.LayoutParams titleParams = new RelativeLayout.LayoutParams(100, 44);
            titleParams.addRule(RelativeLayout.CENTER_IN_PARENT);
            title.layout(100, 3, 200, 47);
            View left = new View(activity);
            RelativeLayout.LayoutParams leftParams = new RelativeLayout.LayoutParams(32, 50);
            leftParams.addRule(RelativeLayout.ALIGN_PARENT_LEFT);
            cards.addView(left, leftParams); cards.addView(title, titleParams);
            View right = new View(activity);
            RelativeLayout.LayoutParams rightParams = new RelativeLayout.LayoutParams(32, 50);
            rightParams.addRule(RelativeLayout.ALIGN_PARENT_RIGHT);
            cards.addView(right, rightParams);
        }
        void enter(String room) throws Exception {
            fragment.room = room;
            invoke(ChattingUIFragment.class.getDeclaredMethod("a1"), fragment, new Object[0]);
            invoke(com.tencent.mm.ui.KeyboardLinearLayout.class.getDeclaredMethod("onLayout", boolean.class, int.class, int.class, int.class, int.class), layout, new Object[]{true, 0, 0, 300, 900});
        }
        TextView label() {
            if (header.getParent() instanceof ViewGroup host)
                for (View view : host.getOverlay().views) if (view instanceof TextView label) return label;
            for (int i = 0; i < header.getChildCount(); i++) if (header.getChildAt(i) instanceof TextView label && label != title) return label;
            return null;
        }
    }
    private static void invoke(Method method, Object receiver, Object[] args) throws Exception {
        mainThread(() -> FloatingInstallerChecks.invoke(method, receiver, args, () -> null));
    }
    private static void preDraw(View view) {
        for (var callback : List.copyOf(view.getViewTreeObserver().pre)) callback.onPreDraw();
        if (view instanceof ViewGroup group) for (int i = 0; i < group.getChildCount(); i++) preDraw(group.getChildAt(i));
    }
    private static void pump(Tree tree) throws Exception { Handler.drain(); if (tree != null) mainThread(() -> preDraw(tree.root)); Handler.drain(); }
    private static void await(Tree tree, Condition condition, String label) throws Exception {
        long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        do { pump(tree); if (condition.get()) return; Thread.sleep(2); } while (System.nanoTime() < until);
        throw new AssertionError(label + "; SQL=" + Db.trace);
    }
    private static Tree showing(Session session) throws Exception {
        Tree tree = new Tree(); mainThread(() -> session.app.resume(tree.activity)); tree.enter("one@chatroom");
        await(tree, () -> tree.label() != null && tree.label().getText().toString().contains("好友 2"), "Statistics reached real production row");
        return tree;
    }
    private static View hit(Session session) throws Exception {
        View target = (View) field(session.owner(), "hit");
        if (target != null) { FrameLayout.LayoutParams p = (FrameLayout.LayoutParams) target.getLayoutParams(); target.layout(p.leftMargin, p.topMargin, p.leftMargin + p.width, p.topMargin + p.height); }
        return target;
    }
    private static Object shownDialog(Session session, Tree tree) throws Exception {
        await(tree, () -> hit(session) != null, "Current generation main-thread bootstrap exposes its label target");
        mainThread(() -> hit(session).performClick());
        await(tree, () -> field(session.owner(), "dialog") != null, "Current list opened after real managed query");
        return field(session.owner(), "dialog");
    }
    private static ListView list(Object owner) throws Exception { return (ListView) ((ViewGroup) ((ViewGroup) ((Dialog) field(owner, "dialog")).content).getChildAt(1)).getChildAt(0); }
    private static void standaloneAndNavigation() throws Exception {
        try (Session session = new Session()) {
            session.apply(); check(HOOKS.isEmpty() && Db.calls.get() == 0, "Both default off acquire nothing");
            session.set(ID, true); session.enabled(ID); Handler.drain();
            check(HOOKS.isEmpty() && field(session.owner(), "hit") == null && Db.friendQueries.get() == 0, "Friend alone is independently enabled without carrier/hooks/roster query");
            FeatureBudget declared = definition(ID).budget();
            check(definition(ID).resourceLimit() == 7 && declared.handles() == 5 && declared.ownedHandles() == 5 &&
                            declared.taskSlots() == 1 && declared.cacheEntries() == 2 && declared.cacheBytes() == BYTES &&
                            declared.capabilityLeases() == 1 && declared.modifyingTargets() == 0,
                    "Reply lifetime declares five owned/general handles, seven scope resources and the original one worker/two-cache/one-directory limits");
            check(session.budget("handles").used(ID) == 5 && session.budget("ownedHandles").used(ID) == 5 &&
                            session.budget("capabilityLeases").used(ID) == 1 && session.resourceCount() == 6,
                    "Actual idle installation owns directory/runtime/sender/video/main queue plus one two-entry cache");
            session.set(STATS, true); Tree tree = showing(session);
            check(HOOKS.size() == 4 && hit(session) != null, "Friend adds no physical hook to statistics");
            TextView label = tree.label(); FrameLayout.LayoutParams p = (FrameLayout.LayoutParams) hit(session).getLayoutParams();
            check(p.width == label.getWidth() && p.height == label.getHeight(), "Target covers exactly label dimensions");
            check(tree.title.mListenerInfo.mOnClickListener == tree.nativeTitle && !label.isClickable(), "Native listener and statistics label remain untouched");
            check(session.budget("cacheBytes").used(ID) == BYTES && session.budget("cacheEntries").used(ID) == 2, "Actual two fixed claims equal independent 17MiB declaration");
            try { session.budget("cacheBytes").reserve(ID, 1); throw new AssertionError("Overrun accepted"); } catch (RejectedExecutionException expected) { checks++; }
            try { session.budget("cacheEntries").reserve(ID, 1); throw new AssertionError("Entry overrun accepted"); } catch (RejectedExecutionException expected) { checks++; }
            Object owner = shownDialog(session, tree); ListView list = list(owner); BaseAdapter adapter = (BaseAdapter) list.getAdapter();
            check(session.resourceCount() == 7 && session.budget("handles").used(ID) == 5 && session.budget("ownedHandles").used(ID) == 5,
                    "First real worker creates only the seventh scope resource without another owned/general handle");
            check(adapter.getCount() == 75 && adapter.getItem(0) instanceof FriendDirectQuery.Entry, "75 real production rows expose page-backed adapter");
            Dialog nativeDialog = (Dialog) field(owner, "dialog");
            check(nativeDialog.getWindow().getAttributes().gravity == Gravity.CENTER && nativeDialog.getWindow().getAttributes().windowAnimations == 0, "Nice window centered before show without host slide animation");
            int rowHeight = (int) (64 * tree.activity.getResources().getDisplayMetrics().density);
            ViewGroup body = (ViewGroup) ((ViewGroup) nativeDialog.content).getChildAt(1);
            check(body.getLayoutParams().height == rowHeight * 5, "Viewport shows at most five full rows");
            list.layout(0, 0, 220, rowHeight * 5);
            View styledRow = adapter.getView(0, null, list);
            LinearLayout row = (LinearLayout) styledRow;
            check((row.getGravity() & (Gravity.CENTER_VERTICAL | Gravity.START)) ==
                            (Gravity.CENTER_VERTICAL | Gravity.START) && row.getChildCount() == 3,
                    "Friend row is left aligned with a dedicated trailing quick-reply target");
            check(((android.widget.AbsListView.LayoutParams) row.getLayoutParams()).height == rowHeight - 6 &&
                    list.dividerHeight == 6 && 5 * (rowHeight - 6) + 4 * list.dividerHeight <= body.getLayoutParams().height,
                    "Card spacing preserves five complete visible row slots");
            android.graphics.drawable.RippleDrawable rowRipple = (android.graphics.drawable.RippleDrawable) row.getBackground();
            android.graphics.drawable.GradientDrawable card = (android.graphics.drawable.GradientDrawable) rowRipple.content;
            check(card.strokeWidth == 1 && card.cornerRadius == 12f && card.color != 0 && card.strokeColor != 0,
                    "Each row has its own themed rounded outline and ripple");
            ImageView avatar = (ImageView) row.getChildAt(0);
            android.graphics.drawable.GradientDrawable avatarShape = (android.graphics.drawable.GradientDrawable) avatar.getBackground();
            check(avatar.getClipToOutline() && avatarShape.cornerRadius == 20f &&
                    ((LinearLayout.LayoutParams) avatar.getLayoutParams()).width == 40 &&
                    avatar.getScaleType() == ImageView.ScaleType.CENTER_CROP,
                    "40dp avatar clips to the circular drawable outline");
            TextView name = (TextView) row.getChildAt(1);
            check(((LinearLayout.LayoutParams) name.getLayoutParams()).width == 0 &&
                            ((LinearLayout.LayoutParams) name.getLayoutParams()).weight == 1f &&
                            name.getMaxLines() == 1 && name.getEllipsize() == android.text.TextUtils.TruncateAt.END,
                    "Name consumes only available space before the fixed trailing reply button");
            check(row.getChildAt(2) instanceof TextView && "快捷回复".contentEquals(((TextView) row.getChildAt(2)).getText()),
                    "Reply action is a separate right-side row item");
            String longName = "好友".repeat(80);
            List<FriendDirectQuery.Entry> constrainedReplies = new ArrayList<>();
            FriendDirectDialog constrained = new FriendDirectDialog(tree.activity, 32,
                    List.of(new FriendDirectQuery.Entry("friend-long", longName)), () -> true, () -> Unit.INSTANCE,
                    ignored -> Unit.INSTANCE, ignored -> Unit.INSTANCE, ignored -> Unit.INSTANCE, entry -> { constrainedReplies.add(entry); return Unit.INSTANCE; });
            ListView constrainedList = list(constrained);
            constrainedList.layout(0, 0, 220, rowHeight * 5);
            BaseAdapter constrainedAdapter = (BaseAdapter) constrainedList.getAdapter();
            LinearLayout longRow = (LinearLayout) constrainedAdapter.getView(0, null, constrainedList);
            TextView longLabel = (TextView) longRow.getChildAt(1);
            check(longLabel.getText().toString().equals(longName) && longLabel.getMaxLines() == 1 &&
                            longLabel.getEllipsize() == android.text.TextUtils.TruncateAt.END &&
                            ((LinearLayout.LayoutParams) longLabel.getLayoutParams()).width == 0 &&
                            ((LinearLayout.LayoutParams) longLabel.getLayoutParams()).weight == 1f,
                    "Long nickname remains single-line ellipsized in space left by the trailing action");
            mainThread(() -> ((TextView) longRow.getChildAt(2)).performClick());
            check(constrainedReplies.equals(List.of(new FriendDirectQuery.Entry("friend-long", longName))),
                    "Dedicated quick-reply button captures the bound recipient identity");
            mainThread(constrained::close);
            mainThread(() -> ((TextView) longRow.getChildAt(2)).performClick());
            check(constrainedReplies.size() == 1, "Closed list row cannot replay a quick-reply action");
            mainThread(() -> { for (int i = 0; i < 5; i++) adapter.getView(i, null, list); });
            await(tree, () -> field(session.owner(), "work") == null, "Avatar misses finish on managed worker");
            mainThread(() -> list.performItemClick(null, 0, 0));
            check(tree.activity.startedActivities.size() == 1, "One selected friend opens one private chat");
            android.content.Intent intent = tree.activity.startedActivities.get(0);
            check("com.tencent.mm.ui.chatting.ChattingUI".equals(intent.className) && "friend000".equals(intent.getStringExtra("Chat_User")) && intent.getBooleanExtra("finish_direct", false), "Reviewed native navigation component/extras preserved");
            check(field(session.owner(), "dialog") == null && ((DeferredCleanup) session.owner()).cleanupComplete() == false, "Navigation closes only list, feature stays installed");
            check(session.errors.isEmpty(), "Normal production path has no failures: " + session.errors);
        }
        System.out.println("PASS default-off/friend-alone, exact label target, no new hooks, real cache rejection, five-row Nice list, background avatar misses and private navigation");
    }
    private static void touchGate() throws Exception {
        FriendDirectHitTarget target = new FriendDirectHitTarget(new Activity()); target.layout(0, 0, 200, 24); target.setClickable(true);
        AtomicInteger clicks = new AtomicInteger(); target.setOnClickListener(view -> clicks.incrementAndGet());
        for (int cycle = 0; cycle < 20; cycle++) {
            target.onTouchEvent(MotionEvent.point(0, 50, 12)); target.onTouchEvent(MotionEvent.point(2, 53, 12)); target.onTouchEvent(MotionEvent.point(1, 53, 12));
            check(clicks.get() == cycle + 1, "Ordinary one-pointer tap clicks once");
            for (MotionEvent event : List.of(MotionEvent.point(2, 70, 12), MotionEvent.point(2, 56, 18), MotionEvent.point(2, 50, 30), MotionEvent.point(3, 50, 12),
                    new MotionEvent(5, new int[]{7, 8}, new float[]{50, 55}, new float[]{12, 12}))) {
                target.onTouchEvent(MotionEvent.point(0, 50, 12)); target.onTouchEvent(event); target.onTouchEvent(MotionEvent.point(1, 50, 12));
                check(clicks.get() == cycle + 1, "Slop/diagonal/leaving bounds/cancel/multitouch cannot click");
            }
            check(!target.onTouchEvent(MotionEvent.point(0, 201, 12)), "Outside label down is not captured");
        }
        System.out.println("PASS20 touch cycles: ordinary tap, radial slop, bounds, cancel, additional pointer and outside target");
    }
    private static void independentOrders() throws Exception {
        for (boolean statisticsFirst : new boolean[]{true, false}) for (boolean friendClosesFirst : new boolean[]{true, false})
            for (int cycle = 0; cycle < 20; cycle++) try (Session session = new Session()) {
                session.set(statisticsFirst ? STATS : ID, true); session.set(statisticsFirst ? ID : STATS, true);
                Tree tree = showing(session); session.enabled(STATS); session.enabled(ID); check(hit(session) != null, "Either enable order attaches own target");
                if (friendClosesFirst) {
                    TextView label = tree.label(); String text = label.getText().toString();
                    session.set(ID, false); session.settle(); pump(tree);
                    check(tree.label() == label && text.equals(label.getText().toString()) && HOOKS.size() == 4, "Closing friend keeps statistics exact row/text/hooks");
                    check(session.budget("cacheBytes").used(ID) == 0, "Closed friend returns its cache claims");
                } else {
                    Object owner = session.owner(); shownDialog(session, tree); session.set(STATS, false); session.settle(); pump(tree);
                    check(tree.label() == null && field(owner, "hit") == null && field(owner, "dialog") == null, "Closing statistics withdraws click carrier and active friend list");
                    session.enabled(ID); check(session.budget("cacheBytes").used(ID) == BYTES && HOOKS.isEmpty(), "Friend independently remains enabled after carrier closes");
                }
                check(tree.title.mListenerInfo.mOnClickListener == tree.nativeTitle, "Original native title listener retained in both close orders");
                check(session.errors.isEmpty(), "Independent lifecycle has no failures " + session.errors); cycles++;
            }
        System.out.println("PASS80 actual installer cycles: both enable orders, both independent close orders, 20 repetitions each");
    }
    private static void lateAndAccount() throws Exception {
        try (Session session = new Session()) {
            session.set(STATS, true); session.set(ID, true); Tree tree = showing(session);
            Db.entered = new CountDownLatch(1); Db.release = new CountDownLatch(1); CountDownLatch entered = Db.entered;
            Object old = session.owner(); mainThread(() -> hit(session).performClick());
            int shows; int requestsBeforeExit;
            try {
                check(entered.await(5, TimeUnit.SECONDS), "Actual native read reached gate");
                shows = Dialog.shows; session.set(ID, false); Handler.drain(); session.apply();
                check(session.budget("cacheBytes").used(ID) == BYTES && !((DeferredCleanup) old).cleanupComplete(), "Cancellation retains cache debt until actual read exits");
                check(tree.label() != null && HOOKS.size() == 4, "Statistics survives blocked friend close");
                session.set(ID, true); check(session.owner() == old, "New generation cannot overtake unexited old owner");
                requestsBeforeExit = session.requests.get();
            } finally { Db.release.countDown(); }
            await(tree, () -> {
                // The fixture's refresh callback records requests; emulate the existing control worker only after that signal.
                if (session.requests.get() > requestsBeforeExit) session.apply();
                return "ENABLED".equals(session.registry.states().get(ID)) && session.owner() != old;
            }, "Actual exit signals refresh and permits fresh generation");
            check(Dialog.shows == shows, "Late old read never opens replacement dialog");
            Object list = shownDialog(session, tree); ListView view = list(list);
            b41.y1.account = "another";
            mainThread(() -> view.performItemClick(null, 0, 0));
            check(tree.activity.startedActivities.isEmpty() && session.requests.get() > 0, "Old account roster cannot navigate and requests reinstallation");
        }
        try (Session session = new Session()) {
            session.set(STATS, true); session.set(ID, true); Tree tree = showing(session);
            Db.entered = new CountDownLatch(1); Db.release = new CountDownLatch(1); CountDownLatch entered = Db.entered;
            mainThread(() -> hit(session).performClick()); check(entered.await(5, TimeUnit.SECONDS), "Old group read blocked");
            tree.enter("two@chatroom"); int shows = Dialog.shows; Db.release.countDown();
            await(tree, () -> field(session.owner(), "work") == null, "Old group read actually exits");
            check(Dialog.shows == shows && field(session.owner(), "dialog") == null, "Switched group discards late roster");
            Object current = shownDialog(session, tree);
            check(((FriendDirectQuery.Entry) ((BaseAdapter) list(current).getAdapter()).getItem(0)).id().startsWith("two"), "Fresh click reads latest group only");
            View oldTarget = hit(session); View.OnClickListener listener = oldTarget.mListenerInfo.mOnClickListener;
            mainThread(() -> session.app.pause(tree.activity)); int reads = Db.friendQueries.get();
            mainThread(() -> listener.onClick(oldTarget)); pump(tree);
            check(field(session.owner(), "dialog") == null && field(session.owner(), "hit") == null && reads == Db.friendQueries.get(), "Pause removes UI and rejects replayed click before SQL");
        }
        System.out.println("PASS actual unexited-worker debt, blocked reenable, late result, switched group, account change and paused stale click isolation");
    }
    private static void unavailableAndCleanupFailure() throws Exception {
        for (boolean missingCount : new boolean[]{true, false}) try (Session session = new Session()) {
            session.set(STATS, true); session.set(ID, true); Tree tree = showing(session);
            Db.unavailableCount = missingCount; Db.nullPage = !missingCount;
            mainThread(() -> hit(session).performClick());
            await(tree, () -> field(session.owner(), "work") == null && "".equals(field(session.owner(), "selectedRoom")), "Unavailable result retires attempted session");
            check(field(session.owner(), "dialog") == null && tree.label() != null, "Unavailable count/page never masquerades as verified empty roster");
            check(session.errors.isEmpty(), "Expected unavailable state is not a NullPointerException " + session.errors);
        }
        try (Session session = new Session()) {
            session.set(STATS, true); session.set(ID, true); Tree tree = showing(session); shownDialog(session, tree);
            Object owner = session.owner(); Dialog.failDismiss = true; session.set(ID, false); Handler.drain(); session.apply();
            check(session.budget("cacheBytes").used(ID) == BYTES && !((DeferredCleanup) owner).cleanupComplete(), "Native dismiss failure retains actual UI/cache debt");
            check(tree.label() != null && HOOKS.size() == 4 && !session.errors.isEmpty(), "Cleanup failure reported without disrupting statistics");
            Dialog.failDismiss = false; session.settle(); check(session.budget("cacheBytes").used(ID) == 0, "Native dismiss retry finally returns claims");
        }
        try (Session session = new Session()) {
            session.app.failRegisterAfterAdd = true; session.set(ID, true); session.app.failRegisterAfterAdd = false;
            session.set(ID, false); session.settle();
            check(session.app.lifecycleSnapshot().size() == 1 && session.budget("cacheBytes").used(ID) == 0, "Partially registered native lifecycle callback rolls back");
        }
        System.out.println("PASS unavailable count/null page distinction, native dismiss debt/retry and partial lifecycle registration rollback");
    }
    private static List<FriendDirectQuery.Entry> entries(int start, int count) {
        List<FriendDirectQuery.Entry> result = new ArrayList<>();
        for (int i = start; i < start + count; i++) result.add(new FriendDirectQuery.Entry("friend" + i, "昵称" + i));
        return List.copyOf(result);
    }
    private static void replyRowBindings() throws Exception {
        Activity activity = new Activity(); boolean[] usable = {true};
        List<FriendDirectQuery.Entry> replies = new ArrayList<>(); List<String> navigation = new ArrayList<>();
        FriendDirectDialog roster = new FriendDirectDialog(activity, 64, entries(0, 32), () -> usable[0], () -> Unit.INSTANCE,
                page -> Unit.INSTANCE, id -> Unit.INSTANCE,
                id -> { navigation.add(id); return Unit.INSTANCE; }, entry -> { replies.add(entry); return Unit.INSTANCE; });
        mainThread(() -> {
            roster.show(); ListView view = list(roster); BaseAdapter adapter = (BaseAdapter) view.getAdapter();
            LinearLayout row = (LinearLayout) adapter.getView(0, null, view); TextView reply = (TextView) row.getChildAt(2);
            check(row.getGravity() == (Gravity.START | Gravity.CENTER_VERTICAL) && row.getChildCount() == 3,
                    "Roster reserves a separate trailing action in its existing left-aligned row");
            TextView label = (TextView) row.getChildAt(1); LinearLayout.LayoutParams labelParams = (LinearLayout.LayoutParams) label.getLayoutParams();
            check(labelParams.width == 0 && labelParams.weight == 1f && label.getMaxLines() == 1 &&
                            label.getEllipsize() == android.text.TextUtils.TruncateAt.END,
                    "The name uses remaining width and keeps native single-line end ellipsis");
            reply.performClick();
            check(replies.equals(List.of(new FriendDirectQuery.Entry("friend0", "昵称0"))) && navigation.isEmpty() &&
                            ((Dialog) field(roster, "dialog")).isShowing(),
                    "Reply button binds recipient without navigating or dismissing the roster");
            check(adapter.getView(32, row, view) == row && !adapter.isEnabled(32) && !reply.isEnabled() && reply.getVisibility() == View.INVISIBLE,
                    "A recycled placeholder has no enabled reply or row selection");
            reply.performClick(); view.performItemClick(row, 32, 32);
            check(replies.size() == 1 && navigation.isEmpty(), "Placeholder cannot replay the recycled friend's identity");
            roster.page(1, entries(32, 32)); adapter.getView(32, row, view); reply.performClick();
            check(replies.get(1).id().equals("friend32") && "快捷回复 昵称32".contentEquals(reply.getContentDescription()),
                    "Loaded recycled row updates both the reply identity and accessibility label");
            usable[0] = false; reply.performClick(); view.performItemClick(row, 32, 32);
            check(replies.size() == 2 && navigation.isEmpty(), "Stale account/session gate rejects both reply and ordinary navigation");
            usable[0] = true; view.performItemClick(row, 32, 32);
            check(navigation.equals(List.of("friend32")) && replies.size() == 2, "Ordinary row navigation keeps its original recipient behavior");
            roster.close(); reply.performClick(); view.performItemClick(row, 32, 32);
            check(replies.size() == 2 && navigation.size() == 1 && roster.cleanupComplete(), "Closed roster rejects cached row and reply clicks");
        });
        System.out.println("PASS actual roster reply target, recycled placeholder/current recipient, stale/closed gates and ordinary navigation separation");
    }
    private static void pickerReplyCycle(boolean queuedBeforeResume) throws Exception {
        try (Session session = new Session()) {
            session.set(STATS, true); session.set(ID, true); Tree tree = showing(session);
            Object roster = shownDialog(session, tree); ListView rosterView = list(roster);
            LinearLayout row = (LinearLayout) ((BaseAdapter) rosterView.getAdapter()).getView(0, null, rosterView);
            mainThread(() -> ((TextView) row.getChildAt(2)).performClick());
            Object reply = field(session.owner(), "reply"), ui = field(reply, "ui");
            check("friend000".equals(field(reply, "recipient")) && ((Dialog) field(ui, "dialog")).isShowing(),
                    "Reply operation fixes recipient from the current roster entry");
            mainThread(() -> ((TextView) field(ui, "imageButton")).performClick());
            check(tree.activity.startedActivities.size() == 1, "Image selection opens the separate media Activity without closing roster");
            android.content.Intent pickerIntent = tree.activity.startedActivities.get(0);
            check("com.nice.mm.FriendDirectMediaActivity".equals(pickerIntent.className), "Picker uses the production app Activity contract");
            ResultReceiver receiver = pickerIntent.getParcelableExtra(FriendDirectMediaProtocol.EXTRA_REPLY);
            check(receiver != null, "Picker carries the one-shot result receiver");
            Bundle ready = new Bundle(); ready.putParcelable("remote", new ResultReceiver(null));
            receiver.send(FriendDirectMediaProtocol.READY, ready); Handler.drain();
            session.app.getFilesDir().mkdirs();
            File source = File.createTempFile("friend-picker-", ".jpg", session.app.getFilesDir());
            java.nio.file.Files.write(source.toPath(), new byte[]{11, 22, 33, 44, 55, 66});
            ParcelFileDescriptor descriptor = ParcelFileDescriptor.open(source, ParcelFileDescriptor.MODE_READ_ONLY);
            Bundle selected = new Bundle(); selected.putParcelable("fd", descriptor); selected.putInt("kind", FriendDirectMediaProtocol.IMAGE);
            selected.putString("mime", "image/jpeg");
            CountDownLatch entered = new CountDownLatch(1), release = new CountDownLatch(1);
            nativeSet("android.os.ParcelFileDescriptor", "readEntered", entered);
            nativeSet("android.os.ParcelFileDescriptor", "readRelease", release);
            mainThread(() -> session.app.pause(tree.activity));
            if (queuedBeforeResume) mainThread(() -> receiver.send(FriendDirectMediaProtocol.SELECTED, selected));
            mainThread(() -> session.app.resume(tree.activity));
            if (!queuedBeforeResume) mainThread(() -> receiver.send(FriendDirectMediaProtocol.SELECTED, selected));
            Handler.drain();
            EditText editor = (EditText) field(ui, "editor"); TextView send = (TextView) field(ui, "sendButton");
            try {
                boolean copiedStarted = entered.await(5, TimeUnit.SECONDS);
                check(copiedStarted, "Selected descriptor reached actual production prepare copy; incoming=" + field(reply, "incoming") +
                        ", pickerAway=" + field(reply, "pickerAway") + ", pickerReturning=" + field(reply, "pickerReturning") +
                        ", pickerWaiting=" + field(reply, "pickerWaiting") + ", work=" + field(session.owner(), "work") +
                        ", resumed=" + HostRecoverySignals.resumedActivity() + ", activity=" + tree.activity + ", errors=" + session.errors);
                check(!editor.isEnabled() && !send.isEnabled() && ((Dialog) field(ui, "dialog")).isShowing() &&
                                field(reply, "incoming") == null && field(session.owner(), "work") != null &&
                                field(field(session.owner(), "work"), "incoming") != null,
                        "While received media is still copied on the sole worker, editing/sending remain gated and the draft window stays open");
            } finally { release.countDown(); }
            await(tree, () -> field(reply, "attachment") != null && field(session.owner(), "work") == null,
                    "Production media preparation exits before publishing the attachment");
            check(editor.isEnabled() && send.isEnabled() && ((Dialog) field(ui, "dialog")).isShowing() && descriptorOpenedCount() == 0,
                    "Completed prepare closes incoming PFD, publishes attachment, and restores reply controls");
            FriendDirectReplySender.Attachment attachment = (FriendDirectReplySender.Attachment) field(reply, "attachment");
            File retainedFile = new File(attachment.getPath());
            check(retainedFile.isFile() && retainedFile.length() == 6 && attachment.getKind() == FriendDirectReplySender.Kind.IMAGE &&
                            attachment.getDisplayName().equals("已选图片"),
                    "Production sender owns the copied image path independently from provider PFD");
            String draft = queuedBeforeResume ? "跨进程已先回传" : "恢复后才回传";
            mainThread(() -> editor.setText(draft));
            nativeSet("com.tencent.mm.modelbase.r1", "failSend", true);
            mainThread(() -> send.performClick());
            await(tree, () -> !((Boolean) field(reply, "sending")) && field(session.owner(), "work") == null,
                    "Native text rejection completes and restores editable reply");
            check(editor.getText().toString().equals(draft) && field(reply, "attachment") == attachment &&
                            retainedFile.isFile() && ((Dialog) field(ui, "dialog")).isShowing(),
                    "Send failure preserves text draft, same attachment file, and reply window");
            nativeSet("com.tencent.mm.modelbase.r1", "failSend", false);
            int textAttemptsBeforePartial = ((AtomicInteger) nativeField("com.tencent.mm.modelbase.r1", "attempts")).get();
            check(retainedFile.delete(), "Test can force a deterministic pre-native image validation refusal");
            mainThread(() -> send.performClick());
            await(tree, () -> !((Boolean) field(reply, "sending")) && field(session.owner(), "work") == null &&
                            ((TextView) field(ui, "status")).getText().toString().contains("附件未发送"),
                    "Text success plus attachment validation failure returns without closing the reply");
            int attemptsAfterTextOnly = ((AtomicInteger) nativeField("com.tencent.mm.modelbase.r1", "attempts")).get();
            check(attemptsAfterTextOnly == textAttemptsBeforePartial + 1 && field(reply, "sentText") != null &&
                            field(reply, "attachment") == attachment && ((Dialog) field(ui, "dialog")).isShowing(),
                    "Partial send marks only text success while retaining the selected attachment for retry");
            java.nio.file.Files.write(retainedFile.toPath(), new byte[]{11, 22, 33, 44, 55, 66});
            nativeList("com.tencent.mm.modelbase.r1", "sent").clear(); // verify retry content once, independent of the earlier rejected attempt
            mainThread(() -> send.performClick());
            await(tree, () -> field(session.owner(), "reply") == null && field(session.owner(), "work") == null,
                    "Retry sends the retained attachment and closes only the reply dialog");
            int attemptsAfterRetry = ((AtomicInteger) nativeField("com.tencent.mm.modelbase.r1", "attempts")).get();
            check(attemptsAfterRetry == attemptsAfterTextOnly && nativeList("com.tencent.mm.modelbase.r1", "sent").isEmpty(),
                    "Successful retry does not resubmit text already accepted by native sender");
            check(nativeList("qs5.v5", "recipients").equals(List.of("friend000")) &&
                            nativeList("qs5.v5", "paths").equals(List.of(retainedFile.getAbsolutePath())),
                    "Image native dispatch stays fixed to the selected friend and uses the prepared file");
            check(field(session.owner(), "dialog") == roster && ((Dialog) field(roster, "dialog")).isShowing(),
                    "Successful send closes only quick reply and leaves the roster visible");
            check(session.errors.isEmpty(), "Expected validation/text rejection is handled without lifecycle errors: " + session.errors);
            source.delete();
        }
        resetReplyNative();
    }
    private static int descriptorOpenedCount() throws Exception { return ((AtomicInteger) nativeField("android.os.ParcelFileDescriptor", "opened")).get(); }
    private static FriendDirectReplySender.Attachment prepareImage(FriendDirectReplySender sender, File source) throws Exception {
        ParcelFileDescriptor descriptor = ParcelFileDescriptor.open(source, ParcelFileDescriptor.MODE_READ_ONLY);
        return worker(() -> sender.prepare(FriendDirectReplySender.Kind.IMAGE, descriptor, "容量测试", "image/jpeg", () -> true));
    }
    private static void senderCapacity() throws Exception {
        try (Session session = new Session()) {
            session.set(STATS, true); session.set(ID, true); Tree tree = showing(session);
            FriendDirectReplySender sender = (FriendDirectReplySender) field(session.owner(), "sender");
            session.app.getFilesDir().mkdirs();
            File source = File.createTempFile("friend-capacity-", ".jpg", session.app.getFilesDir());
            java.nio.file.Files.write(source.toPath(), new byte[]{1, 2, 3, 4});
            for (int i = 0; i < 70; i++) {
                FriendDirectReplySender.Attachment attachment = prepareImage(sender, source);
                File prepared = new File(attachment.getPath());
                check(prepared.isFile() && prepared.length() == 4, "Actual prepare published a bounded independent file at cycle " + i);
                worker(() -> { sender.discard(attachment); return null; });
                check(!prepared.exists() && descriptorOpenedCount() == 0,
                        "Actual discard deletes the unhanded file, closes PFD, and returns byte/file capacity at cycle " + i);
            }
            List<FriendDirectReplySender.Attachment> full = new ArrayList<>();
            for (int i = 0; i < 64; i++) full.add(prepareImage(sender, source));
            File directory = (File) field(sender, "directory");
            check(directory.listFiles() != null && directory.listFiles().length == 64,
                    "Production inbox accepts exactly its 64-file limit");
            ParcelFileDescriptor overflow = ParcelFileDescriptor.open(source, ParcelFileDescriptor.MODE_READ_ONLY);
            boolean refused = false;
            try {
                worker(() -> sender.prepare(FriendDirectReplySender.Kind.IMAGE, overflow, "超限", "image/jpeg", () -> true));
            } catch (ExecutionException failure) {
                refused = failure.getCause() instanceof java.io.IOException &&
                        failure.getCause().getMessage().contains("capacity");
            }
            check(refused && descriptorOpenedCount() == 0 && directory.listFiles().length == 64,
                    "65th concurrent retained input is rejected and its unhanded descriptor is closed");
            for (FriendDirectReplySender.Attachment attachment : full)
                worker(() -> { sender.discard(attachment); return null; });
            check(directory.listFiles().length == 0 && descriptorOpenedCount() == 0,
                    "Releasing all 64 real prepared inputs restores the inbox to empty");
            FriendDirectReplySender.Attachment reopened = prepareImage(sender, source);
            worker(() -> { sender.discard(reopened); return null; });
            check(!new File(reopened.getPath()).exists(), "After hard-cap refusal, production preparation admits and releases a new input");
            source.delete();
            System.out.println("PASS production Sender.prepare/discard: 70 real copy/delete cycles; exactly-64 admission, 65th refusal, descriptor closure, and capacity reopens after cleanup");
        }
    }
    private static Object nativeVideoRecord(String name) throws Exception { return nativeMap("s61.d3", "records").get(name); }
    private static void videoReplyCycle() throws Exception {
        try (Session session = new Session()) {
            session.set(STATS, true); session.set(ID, true); Tree tree = showing(session);
            Object roster = shownDialog(session, tree);
            LinearLayout row = (LinearLayout) ((BaseAdapter) list(roster).getAdapter()).getView(0, null, list(roster));
            mainThread(() -> ((TextView) row.getChildAt(2)).performClick());
            Object reply = field(session.owner(), "reply"), ui = field(reply, "ui");
            FriendDirectReplySender sender = (FriendDirectReplySender) field(session.owner(), "sender");
            mainThread(() -> ((TextView) field(ui, "videoButton")).performClick());
            android.content.Intent pickerIntent = tree.activity.startedActivities.get(0);
            ResultReceiver receiver = pickerIntent.getParcelableExtra(FriendDirectMediaProtocol.EXTRA_REPLY);
            check(receiver != null, "Video picker carries a one-shot receiver");
            Bundle ready = new Bundle(); ready.putParcelable("remote", new ResultReceiver(null));
            receiver.send(FriendDirectMediaProtocol.READY, ready); Handler.drain();
            session.app.getFilesDir().mkdirs();
            File source = File.createTempFile("friend-video-", ".mp4", session.app.getFilesDir());
            java.nio.file.Files.write(source.toPath(), new byte[]{71, 72, 73, 74, 75});
            ParcelFileDescriptor descriptor = ParcelFileDescriptor.open(source, ParcelFileDescriptor.MODE_READ_ONLY);
            Bundle selected = new Bundle(); selected.putParcelable("fd", descriptor);
            selected.putInt("kind", FriendDirectMediaProtocol.VIDEO); selected.putString("mime", "video/mp4");
            mainThread(() -> session.app.pause(tree.activity));
            mainThread(() -> receiver.send(FriendDirectMediaProtocol.SELECTED, selected));
            mainThread(() -> session.app.resume(tree.activity)); Handler.drain();
            await(tree, () -> field(reply, "attachment") != null && field(session.owner(), "work") == null,
                    "Production video selection copy and attachment publication finish");
            FriendDirectReplySender.Attachment attachment = (FriendDirectReplySender.Attachment) field(reply, "attachment");
            File retainedFile = new File(attachment.getPath());
            check(attachment.getKind() == FriendDirectReplySender.Kind.VIDEO && retainedFile.isFile() && retainedFile.length() == 5 && descriptorOpenedCount() == 0,
                    "Video selection closes provider descriptor and retains an independent sender-owned file");
            EditText editor = (EditText) field(ui, "editor"); TextView send = (TextView) field(ui, "sendButton");
            String draft = "视频本地记录校验"; mainThread(() -> editor.setText(draft));
            int textAttempts = ((AtomicInteger) nativeField("com.tencent.mm.modelbase.r1", "attempts")).get();
            nativeSet("qs5.d2", "noRow", true);
            CountDownLatch nativeEntered = new CountDownLatch(1), nativeRelease = new CountDownLatch(1);
            nativeSet("qs5.d2", "entered", nativeEntered); nativeSet("qs5.d2", "release", nativeRelease);
            try {
                mainThread(() -> send.performClick());
                check(nativeEntered.await(5, TimeUnit.SECONDS), "Checked video sender reaches native background prepare on the sole production worker");
                check(!editor.isEnabled() && !send.isEnabled() && ((Dialog) field(ui, "dialog")).isShowing() && field(session.owner(), "work") != null,
                        "Video preparation keeps reply busy and its draft window open");
            } finally { nativeRelease.countDown(); }
            await(tree, () -> !((Boolean) field(reply, "sending")) && field(session.owner(), "work") == null &&
                            ((TextView) field(ui, "status")).getText().toString().contains("附件未发送"),
                    "Native completion without a new local video record is rejected");
            check(editor.getText().toString().equals(draft) && field(reply, "attachment") == attachment && retainedFile.isFile() &&
                            nativeVideoRecord("video1") == null && ((Dialog) field(ui, "dialog")).isShowing(),
                    "No-row verification refusal preserves the draft, attachment, and reply window");
            nativeSet("qs5.d2", "noRow", false); nativeSet("qs5.d2", "wrongRecipient", true);
            mainThread(() -> send.performClick());
            await(tree, () -> !((Boolean) field(reply, "sending")) && field(session.owner(), "work") == null &&
                            ((TextView) field(ui, "status")).getText().toString().contains("附件未发送"),
                    "Native completion with a mismatched recipient is rejected after local-record verification");
            check(editor.getText().toString().equals(draft) && field(reply, "attachment") == attachment && retainedFile.isFile() &&
                            nativeVideoRecord("video2") != null && ((Dialog) field(ui, "dialog")).isShowing(),
                    "Video verification refusal preserves draft/attachment and does not delete the unrelated native row");
            Object mismatched = nativeVideoRecord("video2");
            check("other".equals(Class.forName("s61.v2").getMethod("i").invoke(mismatched)) &&
                            ((AtomicInteger) nativeField("com.tencent.mm.modelbase.r1", "attempts")).get() == textAttempts + 1,
                    "Mismatch evidence is the row's actual recipient; preceding text was accepted once");
            nativeSet("qs5.d2", "wrongRecipient", false);
            mainThread(() -> send.performClick());
            await(tree, () -> field(session.owner(), "reply") == null && field(session.owner(), "work") == null,
                    "Matching new local video record completes the explicit send and closes only reply");
            int textAttemptsAfterRetry = ((AtomicInteger) nativeField("com.tencent.mm.modelbase.r1", "attempts")).get();
            Object matching = nativeVideoRecord("video3");
            check(matching != null && "friend000".equals(Class.forName("s61.v2").getMethod("i").invoke(matching)) &&
                            "video3".equals(Class.forName("s61.v2").getField("a").get(matching)) &&
                            Class.forName("s61.v2").getField("n").getLong(matching) > 0,
                    "Success requires the new local record filename, fixed recipient, and positive native message ID");
            check(textAttemptsAfterRetry == textAttempts + 1 && nativeList("qs5.d2", "prepared").size() == 3 &&
                            retainedFile.isFile() && field(session.owner(), "dialog") == roster &&
                            ((Dialog) field(roster, "dialog")).isShowing() && session.errors.isEmpty(),
                    "Video retry verifies the same immutable source without resending accepted text; roster remains visible");
            source.delete();
            nativeMap("s61.d3", "records").clear();
        }
        resetReplyNative();
    }
    private static void replyRuntime() throws Exception {
        resetReplyNative();
        senderCapacity();
        pickerReplyCycle(true);
        pickerReplyCycle(false);
        videoReplyCycle();
        System.out.println("PASS actual reply Runtime: selected callback queued before-resume vs received after-resume; gated prepare disables editor/send; text failure retains draft/media; image validation retry deduplicates accepted text; checked video mismatch refuses without deleting native row; matching filename/recipient/messageId success retry; only reply closes; roster remains");
    }
    @SuppressWarnings("unchecked") private static void replyUi() throws Exception {
        String[] tokens = {"[微笑]", "[呲牙]", "[偷笑]", "[憨笑]", "[调皮]", "[流泪]", "[捂脸]", "[拥抱]", "[强]", "[握手]", "[抱拳]", "[爱心]"};
        for (int cycle = 0; cycle < 20; cycle++) mainThread(() -> {
            Activity activity = new Activity(); List<String> sent = new ArrayList<>(); int[] picks = {0, 0}, dismisses = {0}, clears = {0};
            FriendDirectReplyDialog reply = new FriendDirectReplyDialog(activity, "当前好友",
                    text -> { sent.add(text); return Unit.INSTANCE; }, () -> { picks[0]++; return Unit.INSTANCE; },
                    () -> { picks[1]++; return Unit.INSTANCE; }, () -> { dismisses[0]++; return Unit.INSTANCE; },
                    () -> { clears[0]++; return Unit.INSTANCE; });
            reply.show(); Dialog nativeDialog = (Dialog) field(reply, "dialog"); EditText editor = (EditText) field(reply, "editor");
            TextView send = (TextView) field(reply, "sendButton"), image = (TextView) field(reply, "imageButton"), video = (TextView) field(reply, "videoButton");
            TextView emoji = (TextView) field(reply, "emojiButton"), remove = (TextView) field(reply, "removeButton"), status = (TextView) field(reply, "status");
            List<TextView> buttons = (List<TextView>) field(reply, "emojiButtons"); LinearLayout panel = (LinearLayout) field(reply, "emojiPanel");
            check(nativeDialog.isShowing() && !send.isEnabled() && !editor.isSaveEnabled() && editor.getFilters().length == 1 &&
                            ((android.text.InputFilter.LengthFilter) editor.getFilters()[0]).max == 4096,
                    "Reply starts with a local bounded draft and cannot send empty content");
            send.performClick(); editor.setText("   "); send.performClick();
            check(sent.isEmpty(), "Blank draft does not submit through a direct or repeated click");
            editor.setText("文字🙂"); image.performClick(); video.performClick();
            check(Arrays.equals(picks, new int[]{1, 1}) && sent.isEmpty() && editor.getText().toString().equals("文字🙂"),
                    "Image/video actions only request selection and keep the typed draft");
            reply.picking(true); image.performClick(); video.performClick(); send.performClick(); emoji.performClick();
            check(!editor.isEnabled() && !send.isEnabled() && !image.isEnabled() && !video.isEnabled() && sent.isEmpty() &&
                            Arrays.equals(picks, new int[]{1, 1}) && panel.getVisibility() == View.GONE,
                    "Picker state rejects edits, duplicate selection and sends");
            reply.picking(false); check(editor.isEnabled() && send.isEnabled() && sent.isEmpty(), "Cancelled picker restores same draft without sending");
            emoji.performClick(); check(panel.getVisibility() == View.VISIBLE && emoji.isSelected() && buttons.size() == tokens.length,
                    "Common emoji panel contains the twelve production insertion actions");
            for (int index = 0; index < tokens.length; index++) {
                editor.setText("左右"); editor.setSelection(1); buttons.get(index).performClick();
                check(editor.getText().toString().equals("左" + tokens[index] + "右") && editor.getSelectionStart() == 1 + tokens[index].length(),
                        "Emoji token inserts at the draft cursor without replacing other text");
            }
            editor.setText("左右中"); editor.setSelection(1, 2); buttons.get(0).performClick();
            check(editor.getText().toString().equals("左[微笑]中"), "Emoji replaces only the selected draft span");
            editor.setText("字".repeat(4095)); buttons.get(0).performClick();
            check(editor.getText().length() == 4095 && status.getVisibility() == View.VISIBLE, "Emoji overflow preserves the bounded existing draft");
            String draft = "中文🙂[微笑]\n原样发送"; editor.setText(draft); reply.attachment("图片：" + "名".repeat(100));
            check(((TextView) field(reply, "attachmentName")).getText().length() == 80, "Attachment UI retains only its bounded display label");
            send.performClick(); send.performClick(); image.performClick(); video.performClick(); buttons.get(0).performClick(); remove.performClick();
            check(sent.equals(List.of(draft)) && !editor.isEnabled() && !send.isEnabled() && clears[0] == 0 &&
                            editor.getText().toString().equals(draft) && Arrays.equals(picks, new int[]{1, 1}),
                    "Busy state blocks duplicate submit, mutation, attachment removal and picker reentry");
            reply.failure("发送失败");
            check(editor.isEnabled() && send.isEnabled() && editor.getText().toString().equals(draft) &&
                            ((LinearLayout) field(reply, "attachmentRow")).getVisibility() == View.VISIBLE && nativeDialog.isShowing(),
                    "Failure restores controls while preserving draft, attachment and reply window");
            remove.performClick(); check(clears[0] == 1, "Attachment removal is delegated once when editable"); reply.attachment(null);
            editor.setText(""); check(!send.isEnabled(), "Removing attachment from an empty draft disables send");
            reply.attachment("视频：测试"); send.performClick();
            check(sent.equals(List.of(draft, "")), "A selected attachment can submit with an empty text draft");
            reply.close(); reply.close();
            check(reply.cleanupComplete() && !nativeDialog.isShowing() && editor.getText().length() == 0 &&
                            ((TextView) field(reply, "attachmentName")).getText().length() == 0 && dismisses[0] == 1,
                    "Successful close clears local draft/label and notifies dismissal once");
            send.performClick(); image.performClick(); video.performClick(); reply.attachment("迟到"); reply.show();
            check(sent.size() == 2 && Arrays.equals(picks, new int[]{1, 1}) && !nativeDialog.isShowing() && reply.cleanupComplete(),
                    "Closed reply cannot reopen or execute replayed actions");
        });
        mainThread(() -> {
            int[] dismissed = {0}; FriendDirectReplyDialog reply = new FriendDirectReplyDialog(new Activity(), "好友", text -> Unit.INSTANCE,
                    () -> Unit.INSTANCE, () -> Unit.INSTANCE, () -> { dismissed[0]++; return Unit.INSTANCE; }, () -> Unit.INSTANCE);
            reply.show(); EditText editor = (EditText) field(reply, "editor"); editor.setText("失败清理保留"); Dialog.failDismiss = true;
            try { reply.close(); throw new AssertionError("Native dismiss should fail"); } catch (IllegalStateException expected) { checks++; }
            finally { Dialog.failDismiss = false; }
            check(!reply.cleanupComplete() && editor.getText().toString().equals("失败清理保留") && dismissed[0] == 0,
                    "Native close failure keeps the owned window and draft until retry");
            reply.close(); check(reply.cleanupComplete() && editor.getText().length() == 0 && dismissed[0] == 1,
                    "Retry after native dismiss recovery clears local state and completes cleanup");
        });
        System.out.println("PASS20 actual reply UI cycles: Unicode/12 emoji tokens, selection, bounded draft, picker cancellation, busy gating, failure retention and native close debt/retry");
    }
    @SuppressWarnings("unchecked") private static void pagingAndImages() throws Exception {
        Activity activity = new Activity(); List<Integer> requested = new ArrayList<>(); List<String> avatars = new ArrayList<>();
        List<FriendDirectQuery.Entry> replyTargets = new ArrayList<>();
        FriendDirectDialog owner = new FriendDirectDialog(activity, 160, entries(0, 32), () -> true, () -> Unit.INSTANCE,
                page -> { requested.add(page); return Unit.INSTANCE; }, id -> { avatars.add(id); return Unit.INSTANCE; },
                id -> Unit.INSTANCE, entry -> { replyTargets.add(entry); return Unit.INSTANCE; });
        ListView list = list(owner); BaseAdapter adapter = (BaseAdapter) list.getAdapter();
        mainThread(() -> {
            for (int page = 1; page < 5; page++) {
                adapter.getView(page * 32, null, list); owner.page(page, entries(page * 32, 32));
            }
        });
        check(((Map<?, ?>) field(owner, "pages")).size() == 3 && requested.equals(List.of(1, 2, 3, 4)), "Sequential scroll retains three pages while reaching rows beyond first five");
        mainThread(() -> owner.page(4, entries(128, 3)));
        check(adapter.getCount() == 131, "Roster shrinking between count/page trims trailing placeholders");
        int reads = requested.size(); mainThread(() -> { for (int i = 0; i < 20; i++) adapter.getView(130, null, list); });
        check(requested.size() == reads, "Short terminal page cannot cause empty-page retry loop");
        mainThread(() -> { adapter.getView(0, null, list); owner.pageFailed(0); for (int i = 0; i < 20; i++) adapter.getView(0, null, list); });
        check(requested.size() == reads + 1 && ((Set<?>) field(owner, "waiting")).isEmpty(), "Failed page does not retry on rebind or consume request slots");
        mainThread(owner::close); check(owner.cleanupComplete(), "Paging metadata and list close completely");
        FriendDirectDialog images = new FriendDirectDialog(activity, 32, entries(0, 32), () -> true, () -> Unit.INSTANCE,
                page -> Unit.INSTANCE, id -> { avatars.add(id); return Unit.INSTANCE; }, id -> Unit.INSTANCE, entry -> { replyTargets.add(entry); return Unit.INSTANCE; });
        BaseAdapter imageAdapter = (BaseAdapter) list(images).getAdapter(); List<Bitmap> produced = new ArrayList<>();
        mainThread(() -> {
            View recycled = null;
            for (int i = 0; i < 9; i++) {
                View previous = recycled;
                recycled = imageAdapter.getView(i, recycled, list(images));
                if (previous != null) check(recycled == previous, "ListView reuses the full outlined member row");
                LinearLayout boundRow = (LinearLayout) recycled;
                check((boundRow.getGravity() & (Gravity.CENTER_VERTICAL | Gravity.START)) ==
                                (Gravity.CENTER_VERTICAL | Gravity.START) && boundRow.getChildCount() == 3 &&
                                boundRow.getBackground() instanceof android.graphics.drawable.RippleDrawable &&
                                ((ImageView) boundRow.getChildAt(0)).getClipToOutline() &&
                                ("昵称" + i).equals(boundRow.getContentDescription()),
                        "Rebinding preserves left-aligned avatar/name/reply card and current member identity");
                ((TextView) boundRow.getChildAt(2)).performClick();
                check(replyTargets.get(replyTargets.size() - 1).id().equals("friend" + i),
                        "Recycled reply button captures the currently bound recipient, not its previous row");
                Bitmap image = new Bitmap(96, 96, 0); produced.add(image); images.avatar("friend" + i, image);
            }
        });
        check(((Map<?, ?>) field(images, "images")).size() == 8 && produced.get(0).isRecycled(), "Ninth avatar evicts and recycles oldest within eight-image cap");
        int attempts = avatars.size(); mainThread(() -> imageAdapter.getView(0, null, list(images)));
        check(avatars.size() == attempts + 1, "Scrolling back can request evicted avatar again");
        Bitmap stale = new Bitmap(96, 96, 0); mainThread(() -> images.avatar("never-visible", stale)); check(stale.isRecycled(), "Nonvisible incoming avatar recycled immediately");
        Map<ImageView, String> targets = (Map<ImageView, String>) field(images, "targets");
        ImageView victim = targets.entrySet().stream().filter(entry -> entry.getValue().equals("friend0")).map(Map.Entry::getKey).findFirst().orElseThrow(); victim.failImageWrite = true;
        Bitmap incoming = new Bitmap(96, 96, 0);
        mainThread(() -> {
            try { images.avatar("friend0", incoming); throw new AssertionError("Image write fixture should fail"); }
            catch (IllegalStateException expected) { checks++; }
            try { images.close(); throw new AssertionError("Cleanup fixture should fail"); }
            catch (IllegalStateException expected) { checks++; }
        });
        check(!images.cleanupComplete() && (field(images, "incoming") == incoming || ((Map<?, ?>) field(images, "images")).containsValue(incoming)) && !incoming.isRecycled(), "Failed image write retains bitmap in incoming/cache ownership and cleanup debt");
        victim.failImageWrite = false; mainThread(images::close);
        check(images.cleanupComplete() && incoming.isRecycled() && produced.stream().allMatch(Bitmap::isRecycled), "Successful cleanup retry recycles cached and incoming avatars");
        Bitmap late = new Bitmap(96, 96, 0); mainThread(() -> images.avatar("friend0", late)); check(late.isRecycled(), "Closed dialog recycles late avatar");
        FriendDirectDialog empty = new FriendDirectDialog(activity, 0, List.of(), () -> true, () -> Unit.INSTANCE,
                page -> Unit.INSTANCE, id -> Unit.INSTANCE, id -> Unit.INSTANCE);
        check(((BaseAdapter) list(empty).getAdapter()).getCount() == 0, "Verified empty roster is represented distinctly"); mainThread(empty::close);
        System.out.println("PASS recycled scrolling beyond five rows, 3-page/8-image bounds, shrinking/failed page, avatar revisit, stale result and failed cleanup ownership");
    }
    private static void cancelledAvatarRetry() throws Exception {
        try (Session session = new Session()) {
            session.set(STATS, true); session.set(ID, true); Tree tree = showing(session); Object owner = shownDialog(session, tree);
            BaseAdapter adapter = (BaseAdapter) list(owner).getAdapter();
            Db.avatarEntered = new CountDownLatch(1); Db.avatarRelease = new CountDownLatch(1); CountDownLatch entered = Db.avatarEntered;
            View[] row = {null}; mainThread(() -> row[0] = adapter.getView(0, null, list(owner)));
            check(entered.await(5, TimeUnit.SECONDS), "First avatar occupies sole native worker");
            mainThread(() -> { row[0] = adapter.getView(1, row[0], list(owner)); row[0] = adapter.getView(2, row[0], list(owner)); });
            Db.avatarRelease.countDown(); await(tree, () -> field(session.owner(), "work") == null, "Visible avatar queue drains after first exits");
            mainThread(() -> row[0] = adapter.getView(1, row[0], list(owner)));
            check(((Set<?>) field(session.owner(), "pendingAvatars")).contains("friend001") || field(session.owner(), "work") != null,
                    "Recycled pending avatar can be requested when row becomes visible again");
            await(tree, () -> field(session.owner(), "work") == null, "Retried avatar actually exits");
            int queryCalls = Db.calls.get(); mainThread(() -> adapter.getView(1, row[0], list(owner))); pump(tree);
            check(queryCalls == Db.calls.get(), "Genuine null avatar failure is not automatically retried on rebind");
        }
        Activity activity = new Activity(); List<String> requested = new ArrayList<>();
        FriendDirectDialog owner = new FriendDirectDialog(activity, 32, entries(0, 32), () -> true, () -> Unit.INSTANCE,
                page -> Unit.INSTANCE, id -> { requested.add(id); return Unit.INSTANCE; }, id -> Unit.INSTANCE);
        BaseAdapter adapter = (BaseAdapter) list(owner).getAdapter(); View[] row = {null};
        mainThread(() -> { row[0] = adapter.getView(0, null, list(owner)); row[0] = adapter.getView(1, row[0], list(owner)); owner.avatar("friend0", new Bitmap(96, 96, 0)); row[0] = adapter.getView(0, row[0], list(owner)); });
        check(Collections.frequency(requested, "friend0") == 2, "Decoded but no-longer-visible avatar clears attempt for a later visible rebind");
        mainThread(owner::close);
        System.out.println("PASS cancelled/offscreen avatar retry while true null failure remains suppressed");
    }
    private static void headerCoexistence() throws Exception {
        for (String style : List.of("INTEGRATED", "SEPARATED"))
            for (boolean friendFirst : new boolean[]{true, false})
                for (boolean headerClosesFirst : new boolean[]{true, false})
                    for (int cycle = 0; cycle < 20; cycle++) try (Session session = new Session()) {
                        session.values.put(FloatingChatHeaderSettings.LAYOUT_STYLE.id(), style);
                        if (friendFirst) { session.set(ID, true); session.set(STATS, true); }
                        session.set(HEADER, true);
                        if (!friendFirst) { session.set(STATS, true); session.set(ID, true); }
                        Tree tree = new Tree(); tree.header.setBackground(new android.graphics.drawable.ColorDrawable(-1));
                        if (style.equals("SEPARATED")) tree.separated();
                        mainThread(() -> session.app.resume(tree.activity)); tree.enter("one@chatroom");
                        await(tree, () -> tree.header.getParent() == tree.root && tree.label() != null && hit(session) != null,
                                "Real " + style + " header/statistics/friend installers share a visible carrier");
                        session.enabled(HEADER); session.enabled(STATS); session.enabled(ID);
                        check(HOOKS.size() == 13, "Friend adds no physical hook to real floating header/statistics union");
                        tree.header.layout(17, 23, 317, 89); tree.header.setTranslationX(4); tree.header.setTranslationY(7);
                        for (int pass = 0; pass < 20; pass++) {
                            tree.enter("one@chatroom"); pump(tree);
                            TextView label = tree.label(); View target = hit(session);
                            FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) target.getLayoutParams();
                            int[] host = new int[2], decor = new int[2]; tree.root.getLocationInWindow(host); tree.decor.getLocationInWindow(decor);
                            check(params.width == label.getWidth() && params.height == label.getHeight() &&
                                            params.leftMargin == host[0] - decor[0] + label.getLeft() && params.topMargin == host[1] - decor[1] + label.getTop(),
                                    "Translated " + style + " overlay label alone defines exact friend touch rectangle");
                        }
                        Object owner = session.owner(); Object roster = shownDialog(session, tree);
                        check(((BaseAdapter) list(roster).getAdapter()).getCount() == 75, "Real title mode opens current production roster");
                        if (headerClosesFirst) {
                            session.set(HEADER, false); session.settle(); tree.enter("one@chatroom");
                            await(tree, () -> tree.header.getParent() == tree.layout && tree.label() != null && hit(session) != null,
                                    "Closing floating header returns friend/statistics to native title geometry");
                            session.enabled(ID); session.enabled(STATS);
                            check(HOOKS.size() == 4, "Header close returns only header targets");
                        } else {
                            TextView label = tree.label(); String text = label.getText().toString();
                            session.set(ID, false); session.settle(); pump(tree);
                            check(field(owner, "hit") == null && field(owner, "dialog") == null && tree.header.getParent() == tree.root &&
                                            tree.label() == label && text.equals(label.getText().toString()) && HOOKS.size() == 13,
                                    "Closing friend preserves real title mode, statistics row and all peer hooks");
                            session.enabled(HEADER); session.enabled(STATS);
                        }
                        check(tree.title.mListenerInfo.mOnClickListener == tree.nativeTitle && session.errors.isEmpty(),
                                "Real header coexistence preserves original listener without isolated failures " + session.errors);
                        cycles++;
                    }
        System.out.println("PASS160 actual friend/statistics/integrated-or-separated-header cycles: both activation/close orders, 20 repeats and translated label layouts");
    }
    private static void multipleWindows() throws Exception {
        try (Session session = new Session()) {
            session.set(STATS, true); session.set(ID, true); Tree current = showing(session);
            Object owner = session.owner(); check(hit(session) != null, "Current resumed window initially owns target");
            Tree other = new Tree(); TextView second = new TextView(other.activity); second.layout(0, 70, 300, 94);
            mainThread(() -> {
                other.layout.getOverlay().add(second);
                com.nice.mm.runtime.host.floating.FloatingStatisticsInteraction.INSTANCE.publish(second, other.layout, other.layout, "two@chatroom");
            });
            check(hit(session) != null && hit(session).getParent() == current.decor, "Newer visible source in another window cannot hide resumed window's existing carrier");
            mainThread(() -> session.app.resume(other.activity));
            check(hit(session) != null && hit(session).getParent() == other.decor, "Resume selects source belonging to new decor");
            mainThread(() -> session.app.resume(current.activity));
            check(hit(session) != null && hit(session).getParent() == current.decor, "Returning to older source picks its decor without needing republish");
            mainThread(() -> com.nice.mm.runtime.host.floating.FloatingStatisticsInteraction.INSTANCE.withdraw(second));
            check(field(owner, "dialog") == null && current.label() != null, "Withdrawing other window leaves current carrier/statistics intact");
        }
        System.out.println("PASS multiwindow source selection follows resumed decor regardless of publish order");
    }
    public static void main(String[] args) throws Exception {
        if (args.length > 0 && args[0].equals("ui")) { replyRowBindings(); replyUi(); pagingAndImages(); return; }
        if (args.length > 0 && args[0].equals("multiwindow")) { multipleWindows(); return; }
        if (args.length > 0 && args[0].equals("avatar")) { cancelledAvatarRetry(); return; }
        if (args.length > 0 && args[0].equals("header")) { headerCoexistence(); return; }
        standaloneAndNavigation(); replyRowBindings(); replyUi(); replyRuntime(); touchGate(); independentOrders(); lateAndAccount(); unavailableAndCleanupFailure(); pagingAndImages(); cancelledAvatarRetry(); multipleWindows(); headerCoexistence();
        System.out.println("PASS friend-direct runtime: " + checks + " assertions; " + cycles + " actual coexistence cycles; Android/3180 doubles, not ART/R8/pixels/performance");
    }
}
