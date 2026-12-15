package com.nice.mm.runtime.host.frienddirect;

import android.app.Activity;
import android.app.Dialog;
import android.content.ContextWrapper;
import android.os.Looper;
import android.view.View;
import android.widget.FrameLayout;
import androidx.fragment.app.FragmentActivity;
import com.nice.mm.core.config.ConfigSchema;
import com.nice.mm.core.feature.*;
import com.nice.mm.core.host.HostCapabilities;
import com.nice.mm.core.host.HostProfile;
import com.nice.mm.runtime.host.versions.HostCapabilityManifest;
import com.nice.mm.runtime.RuntimeServices;
import com.nice.mm.runtime.host.HostDirectory;
import com.nice.mm.runtime.host.HostDomains;
import com.tencent.mm.api.IEmojiInfo;
import com.tencent.mm.pluginsdk.ui.chat.hg;
import com.tencent.mm.pluginsdk.ui.k0;
import com.tencent.mm.storage.emotion.EmojiInfo;
import com.tencent.mm.view.SmileyPanelImpl;
import friendemoji.HostState;
import io.github.libxposed.api.XposedInterface;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;

/** Runs the current Nice adapter/store/reflection and real feature lifetime; native/Android bodies are doubles. */
public final class FriendDirectNativeEmojiChecks {
    private static final HostProfile PROFILE = HostProfile.valueOf(System.getProperty("nice.friend.profile", "V8078_3180"));
    private static FeatureEnvironment environment() {
        var published = HostCapabilityManifest.environment(PROFILE);
        if (!Boolean.getBoolean("nice.friend.candidate")) return published;
        var caps = EnumSet.copyOf(published.capabilities());
        caps.add(com.nice.mm.core.host.HostCapability.FRIEND_DIRECT);
        return new FeatureEnvironment(PROFILE, caps);
    }
    private static final String TARGET = "fixed-friend";
    private static final String MD5 = "0123456789abcdef0123456789abcdef";
    private static final String OTHER = "fedcba9876543210fedcba9876543210";
    private static int checks, scenarios;
    @FunctionalInterface private interface Action { void run() throws Exception; }
    private static void check(boolean value, String label) {
        checks++;
        if (!value) throw new AssertionError(label);
    }
    private static void mainThread(Action action) throws Exception {
        Throwable[] thrown = {null};
        Looper.onMain(() -> { try { action.run(); } catch (Throwable failure) { thrown[0] = failure; } });
        if (thrown[0] instanceof Exception failure) throw failure;
        if (thrown[0] instanceof Error failure) throw failure;
    }
    private static void rejected(Action action, String label) throws Exception {
        try { action.run(); } catch (RuntimeException expected) { check(true, label); return; }
        throw new AssertionError(label);
    }
    private static Object field(Object owner, String name) throws Exception {
        Field value = owner.getClass().getDeclaredField(name);
        value.setAccessible(true);
        return value.get(owner);
    }
    private static final class Sink implements FriendDirectNativeEmoji.Callbacks {
        final List<String> texts = new ArrayList<>();
        int deletes, closed, selected;
        FriendDirectNativeEmoji.Selection value;
        public void text(String value) { texts.add(value); }
        public void delete() { deletes++; }
        public void selected(FriendDirectNativeEmoji.Selection value) { this.value = value; selected++; }
        public void closed() { closed++; }
        int events() { return texts.size() + deletes + closed + selected; }
    }
    private static final class Session implements AutoCloseable {
        final List<Throwable> errors = new CopyOnWriteArrayList<>();
        final RuntimeServices services;
        final FeatureRegistry registry;
        final Map<String,Object> values = new HashMap<>(ConfigSchema.standard().defaults());
        final AtomicBoolean current = new AtomicBoolean(true);
        final Sink sink = new Sink();
        final Activity activity = new FragmentActivity() {
            private final android.content.res.Resources.Theme theme = new android.content.res.Resources.Theme();
            @Override public android.content.res.Resources.Theme getTheme() { return theme; }
        };
        FeatureContext context;
        FriendDirectStore store;
        FriendDirectNativeEmoji adapter;
        FriendDirectNativeEmoji.Panel panel;
        SmileyPanelImpl nativePanel;
        Session() throws Exception {
            HostState.reset();
            gp0.j1.ready = true;
            gp0.j1.storage.f = new gp0.j1.Db();
            b41.y1.account = "self";
            XposedInterface api = (XposedInterface) Proxy.newProxyInstance(getClass().getClassLoader(),
                    new Class<?>[]{XposedInterface.class}, (self, method, args) -> {
                        throw new AssertionError("Native emoji must not install Hooks: " + method);
                    });
            services = new RuntimeServices(api, errors::add);
            HostCapabilities capabilities = (HostCapabilities) field(services, "capabilities");
            capabilities.register(HostDomains.DIRECTORY, () -> new HostDirectory(getClass().getClassLoader(), PROFILE));
            registry = new FeatureRegistry(ConfigSchema.standard(), services, "com.tencent.mm", errors::add);
            FeatureDefinition definition = FeatureDefinitions.all().stream().filter(item -> item.id().equals("friend_direct")).findFirst().orElseThrow();
            registry.register(definition, feature -> context = feature);
            values.put(definition.enabled().id(), true);
            registry.apply(values, environment());
            check(context != null && context.isActive(), "Real feature generation active");
            store = new FriendDirectStore(context, getClass().getClassLoader());
            adapter = new FriendDirectNativeEmoji(context, context.hostProfile(), getClass().getClassLoader(), store);
        }
        void open(boolean dark) throws Exception {
            activity.getResources().getConfiguration().uiMode = dark ? 32 : 16;
            mainThread(() -> panel = adapter.open(activity, TARGET, current::get, sink));
            nativePanel = (SmileyPanelImpl) panel.getView();
        }
        FriendDirectNativeEmoji.Selection select(IEmojiInfo info) throws Exception {
            if (panel == null) open(false);
            mainThread(() -> { panel.setVisible(true); nativePanel.select(info); });
            check(sink.value != null, "Native selection returned an opaque token");
            return sink.value;
        }
        boolean send(FriendDirectNativeEmoji.Selection token) { return adapter.send(TARGET, token, current::get); }
        public void close() throws Exception {
            Dialog.failDismiss = false;
            android.view.ViewGroup.failRemove = false;
            mainThread(adapter::close);
            check(adapter.cleanupComplete(), "Adapter cleanup actually complete");
            store.close();
            registry.close();
            services.close();
            check(HostState.opened == HostState.closed, "Every emoji SQL cursor closed");
            check(gp0.j1.Db.opens.get() == gp0.j1.Db.closes.get(), "All directory and emoji cursors closed");
        }
    }
    private static EmojiInfo info() {
        EmojiInfo info = new EmojiInfo(MD5);
        info.field_name = "完整贴纸";
        info.fixturePayload = Map.of("cdn", "synthetic-cdn", "aes", "synthetic-key", "strategy", 7);
        return info;
    }
    private static HostState.Row row(long id, String talker, int type, int send, String content, String path) {
        return new HostState.Row(HostState.partition, id, talker, type, send, content, path);
    }
    private static void panelCallbacks() throws Exception {
        scenarios++;
        try (Session session = new Session()) {
            SmileyPanelImpl group = new SmileyPanelImpl(new Activity(), false);
            group.setTalkerName("original@chatroom");
            int[] groupSends = {0};
            k0 groupText = new k0() {
                public void a(String value) { }
                public void b() { }
                public void c(boolean value) { }
                public void d() { groupSends[0]++; }
            };
            group.setOnTextOperationListener(groupText);
            session.open(true);
            SmileyPanelImpl view = session.nativePanel;
            check(view != group, "Native reply panel is independent of existing group panel");
            check(view.nativeContext.getClass() == ContextWrapper.class, "Independent plain ContextWrapper passed to native constructor");
            check(((ContextWrapper) view.nativeContext).getBaseContext() == session.activity, "Wrapper retains exact hosting activity");
            check(view.nativeContext.getResources() == session.activity.getResources(), "Wrapper delegates host resources");
            check(view.nativeContext.getTheme() == session.activity.getTheme(), "Wrapper delegates host theme");
            check(view.darkMode && SmileyPanelImpl.implicitObservers == 0, "Dark-mode argument and no implicit FragmentActivity observer");
            check(view.getVisibility() == View.GONE && view.resumes == 0, "Panel starts hidden without native resume");
            check(view.callback instanceof com.tencent.mm.pluginsdk.ui.chat.g7, "Selection Proxy implements hg extending g7");
            check(view.smiley && view.custom && view.favorites && view.store && view.search && view.close && !view.send && !view.expandable,
                    "Native smiley/favorites/store/search retained; native Send hidden");
            check(TARGET.equals(view.talker), "Panel is bound to fixed friend, never group");
            hg lateSelect = view.callback;
            k0 lateText = view.text;
            EmojiInfo selected = info();
            mainThread(() -> { lateText.a("hidden"); lateText.b(); lateSelect.b(selected); });
            check(session.sink.events() == 0 && HostState.attempts == 0, "Hidden initialization callbacks neither edit nor send");
            mainThread(() -> {
                session.panel.setVisible(true);
                lateText.a("[微笑]😀"); lateText.b(); lateText.c(true); lateText.d();
                lateSelect.a(true, 1); lateSelect.b(selected); lateSelect.c();
            });
            check(view.getVisibility() == View.VISIBLE && view.resumes == 1, "First show is not blocked by prior hidden state");
            check(session.sink.texts.equals(List.of("[微笑]😀")) && session.sink.deletes == 1 && session.sink.closed == 1,
                    "Native text/delete/close forwarded; state/send callbacks ignored");
            check(session.sink.selected == 1 && HostState.attempts == 0 && HostState.queries == 0, "Selection never submits or queries messages");
            int before = session.sink.events();
            lateText.a("off-main"); lateText.b(); lateSelect.b(info()); lateSelect.c();
            check(session.sink.events() == before, "Off-main native callbacks ignored");
            view.onHide = () -> { lateText.a("sync-hide"); lateText.b(); lateSelect.b(info()); lateSelect.c(); };
            mainThread(() -> session.panel.setVisible(false));
            check(session.sink.events() == before, "Synchronous callbacks during hiding ignored before native hide");
            mainThread(() -> { lateText.a("late-hidden"); lateSelect.b(info()); });
            check(session.sink.events() == before, "Late callbacks from hidden panel ignored");
            mainThread(() -> session.panel.setVisible(true));
            session.current.set(false);
            mainThread(() -> { lateText.a("stale"); lateText.b(); lateSelect.b(info()); lateSelect.c(); session.panel.setVisible(false); });
            check(session.sink.events() == before && view.getVisibility() == View.GONE, "Stale reply callbacks rejected; invalid reply can still hide");
            session.current.set(true);
            mainThread(session.panel::close);
            mainThread(() -> { lateText.a("closed"); lateSelect.b(info()); });
            check(session.panel.cleanupComplete() && session.sink.events() == before, "Retained old Proxy cannot mutate a closed panel");
            session.open(false);
            check(session.nativePanel != view && !session.nativePanel.darkMode && SmileyPanelImpl.implicitObservers == 0,
                    "Light theme uses a new independently owned instance");
            check(group.text == groupText && groupSends[0] == 0 && group.destroyed == 0 && "original@chatroom".equals(group.talker),
                    "Reply native Send and close never touch original group callbacks or lifetime");
            var last = session.select(info());
            int activeEvents = session.sink.events();
            session.values.put("friend_direct.enabled", false);
            session.registry.apply(session.values, environment());
            check(!session.context.isActive(), "Real feature generation was disabled");
            mainThread(() -> {session.nativePanel.text.a("inactive");session.nativePanel.select(info());});
            check(session.sink.events() == activeEvents && !session.send(last), "Inactive feature rejects native callbacks and send");
        }
        System.out.println("PASS panel-context-theme-callbacks");
    }
    private static void explicitSend() throws Exception {
        scenarios++;
        try (Session session = new Session()) {
            EmojiInfo original = info();
            var token = session.select(original);
            HostState.rows.add(row(90, TARGET, 47, 1, "self:1:0:" + MD5 + ":0", ""));
            HostState.rows.add(new HostState.Row("other_partition", 900, TARGET, 47, 1, "", MD5));
            check(!session.adapter.send("another-friend", token, session.current::get), "Wrong explicit recipient rejected");
            check(!session.adapter.send("group@chatroom", token, session.current::get), "Group recipient rejected");
            check(HostState.attempts == 0, "Recipient rejection does not reach native Y");
            mainThread(() -> rejected(() -> session.send(token), "Main-thread native send rejected"));
            check(session.send(token), "New native body-md5 row accepted after explicit worker send");
            check(HostState.attempts == 1 && TARGET.equals(HostState.lastRecipient), "Exactly one Y call to fixed recipient");
            check(HostState.lastInfo == original && HostState.lastInfo.fixturePayload == original.fixturePayload,
                    "Complete native object identity and metadata retained through Y");
            check(HostState.lastBaseline == 90 && TARGET.equals(HostState.lastQueryTalker), "Actual partition baseline and exact query recipient used");
            check(session.send(token) && HostState.attempts == 1, "Repeated explicit send only verifies retained checkpoint");
            session.adapter.discard(token);
            check(!session.send(token) && HostState.attempts == 1, "Discarded token cannot submit");
        }
        try (Session session = new Session()) {
            IEmojiInfo raw = new IEmojiInfo() {public String getMd5(){return MD5;}public String getName(){return "raw-info";}};
            var token = session.select(raw);
            check(session.send(token) && HostState.lastInfo.copiedFrom == raw, "Non-EmojiInfo selection uses exact IEmojiInfo copy constructor");
        }
        System.out.println("PASS explicit-send-full-info");
    }
    private static void checkpoints() throws Exception {
        String[] cases = {"content", "imgPath", "old-only", "other-talker", "wrong-type", "incoming", "wrong-md5",
                          "wrong-field", "other-table", "duplicate", "eight", "nine"};
        for (String test : cases) {
            scenarios++;
            try (Session session = new Session()) {
                var token = session.select(info());
                HostState.rows.add(row(100, TARGET, 47, 1, "self:1:0:" + MD5 + ":0", ""));
                HostState.onSend = (talker, info) -> {
                    String content = "self:1:0:" + MD5 + ":0";
                    switch (test) {
                        case "content" -> HostState.rows.add(row(101, talker, 47, 1, content, ""));
                        case "imgPath" -> HostState.rows.add(row(101, talker, 47, 1, "", MD5));
                        case "old-only" -> { }
                        case "other-talker" -> HostState.rows.add(row(101, "group@chatroom", 47, 1, content, MD5));
                        case "wrong-type" -> HostState.rows.add(row(101, talker, 3, 1, content, MD5));
                        case "incoming" -> HostState.rows.add(row(101, talker, 47, 0, content, MD5));
                        case "wrong-md5" -> HostState.rows.add(row(101, talker, 47, 1, "self:1:0:" + OTHER + ":0", OTHER));
                        case "wrong-field" -> HostState.rows.add(row(101, talker, 47, 1, MD5 + ":1:0:" + OTHER + ":0", ""));
                        case "other-table" -> HostState.rows.add(new HostState.Row("other", 101, talker, 47, 1, content, MD5));
                        case "duplicate" -> {HostState.rows.add(row(101, talker, 47, 1, content, MD5));HostState.rows.add(row(102, talker, 47, 1, content, MD5));}
                        case "eight", "nine" -> {for (int i=0;i<(test.equals("eight")?8:9);i++)HostState.rows.add(row(101+i, talker, 47, 1, "self:1:0:" + (i==0?MD5:OTHER) + ":0", ""));}
                        default -> throw new AssertionError(test);
                    }
                };
                boolean expected = Set.of("content", "imgPath", "eight").contains(test);
                check(session.send(token) == expected, "Checkpoint case " + test);
                check(HostState.attempts == 1 && HostState.lastBaseline == 100, "Checkpoint uses one send and existing row baseline: " + test);
            }
        }
        System.out.println("PASS checkpoint-new-row-type-talker-md5-bounds");
    }
    private static void uncertainAttempt() throws Exception {
        scenarios++;
        try (Session session = new Session()) {
            var token = session.select(info());
            HostState.failNative = true;
            check(!session.send(token) && HostState.attempts == 1, "Native exception reports unverified submission");
            check(session.errors.size() == 1, "Native failure remains observable");
            HostState.failNative = false;
            check(!session.send(token) && HostState.attempts == 1, "Native failure retry never invokes Y again");
            HostState.insert(TARGET, HostState.lastInfo);
            check(session.send(token) && HostState.attempts == 1, "Late matching local row can satisfy original checkpoint");
        }
        try (Session session = new Session()) {
            var token = session.select(info());
            HostState.failVerificationOnce = true;
            rejected(() -> session.send(token), "Verification failure remains a failure");
            check(HostState.attempts == 1 && session.send(token) && HostState.attempts == 1,
                    "After-read failure clears busy; retry only verifies prior native attempt");
            HostState.partition = "replaced_partition";
            check(!session.send(token) && HostState.attempts == 1, "Changed native partition cannot reuse checkpoint");
        }
        System.out.println("PASS uncertain-attempt-no-replay");
    }
    private static void cleanupRetry() throws Exception {
        scenarios++;
        try (Session session = new Session()) {
            session.select(info());
            SmileyPanelImpl view = session.nativePanel;
            FrameLayout host = new FrameLayout(session.activity);
            hg late = view.callback;
            mainThread(() -> {host.addView(view);view.f.F = new Dialog(session.activity);view.f.F.show();});
            int before = session.sink.events();
            view.onDestroy = () -> late.b(info());
            view.failDestroyCount = 2;
            mainThread(() -> rejected(session.panel::close, "Native destroy failure retained"));
            check(!session.panel.cleanupComplete() && view.h && view.destroyed == 0, "Early native h marker does not falsely complete cleanup");
            check(view.callback == null && view.text == null && view.getParent() == null && !view.f.F.isShowing(),
                    "Failed destroy still clears callbacks, detaches own view and dismisses search");
            check(session.sink.events() == before, "Destroy-time callback rejected before cleanup");
            int constructions = SmileyPanelImpl.constructions;
            mainThread(() -> rejected(() -> session.adapter.open(session.activity, TARGET, session.current::get, session.sink),
                    "Failed old cleanup blocks new native panel"));
            check(SmileyPanelImpl.constructions == constructions && !session.panel.cleanupComplete(), "No second panel admitted while cleanup fails");
            mainThread(session.panel::close);
            check(session.panel.cleanupComplete() && view.destroyed == 1 && view.destroyCalls == 3,
                    "Retry resets only own native marker and actually completes destroy");
        }
        try (Session session = new Session()) {
            session.select(info());
            mainThread(() -> {session.nativePanel.f.F = new Dialog(session.activity);session.nativePanel.f.F.show();});
            Dialog.failDismiss = true;
            mainThread(() -> rejected(session.panel::close, "Search dismiss failure retained"));
            check(!session.panel.cleanupComplete() && session.nativePanel.destroyed == 1, "Search cleanup debt retained after successful native destroy");
            Dialog.failDismiss = false;
            mainThread(session.panel::close);
            check(session.panel.cleanupComplete() && session.nativePanel.destroyCalls == 1, "Dismiss retry succeeds without duplicate native destroy");
        }
        System.out.println("PASS cleanup-failure-retained-retry");
    }
    public static void main(String[] args) throws Exception {
        panelCallbacks();
        explicitSend();
        checkpoints();
        uncertainAttempt();
        cleanupRetry();
        System.out.println("PASS FriendDirectNativeEmojiChecks assertions=" + checks + " scenarios=" + scenarios + "; current Nice production, Android/" + PROFILE + "/SQL doubles only");
    }
}
