package com.nice.mm.runtime;

import android.app.Application;
import android.content.*;
import android.os.*;
import androidx.fragment.app.Fragment;
import com.nice.mm.core.config.*;
import com.nice.mm.core.feature.*;
import com.nice.mm.core.host.HostProfile;
import com.nice.mm.runtime.features.media.*;
import com.nice.mm.runtime.host.versions.HostCapabilityManifest;
import com.tencent.mm.ui.chatting.*;
import com.tencent.mm.ui.chatting.component.hm;
import com.tencent.mm.ui.halfscreen.MMHalfScreenDialogFragment;
import io.github.libxposed.api.XposedInterface;
import java.lang.reflect.*;
import java.util.*;
import static com.nice.mm.runtime.PaymentInstallationBudgetChecks.*;
import static com.nice.mm.runtime.MediaFeatureChecks.check;

/** Real registry/API102 dispatcher/installers. Android and WeChat method bodies are boundaries. */
public final class HalfScreenAlbumChecks {
    static final FeatureEnvironment HOST = HostCapabilityManifest.environment(HostProfile.V8078_3180);
    private static final String ID = HalfScreenAlbumSettings.ID, MARK = "com.nice.mm.half_screen_album";
    private static final String SHELL = "com.tencent.mm.ui.halfscreen.HalfScreenTransparentActivity";
    private static final Method ENTRY, SELECT, LAUNCH, RESULT, HEIGHT, SPARE;
    private static Executable failDetach;
    static {
        try {
            ENTRY = v4.class.getDeclaredMethod("c", int.class);
            SELECT = k4.class.getDeclaredMethod("Y", boolean.class, int.class, int.class, int.class, int.class, String.class, String.class, Intent.class);
            LAUNCH = hc5.l.class.getDeclaredMethod("j", Context.class, String.class, String.class, Intent.class, Bundle.class);
            RESULT = hc5.l.class.getDeclaredMethod("p", Fragment.class, String.class, String.class, Intent.class, int.class);
            HEIGHT = MMHalfScreenDialogFragment.class.getDeclaredMethod("C0");
            SPARE = HalfScreenAlbumChecks.class.getDeclaredMethod("spare");
        } catch (Exception failure) { throw new ExceptionInInitializerError(failure); }
    }
    public static void spare() { }
    private static Object proxy(Class<?> type, InvocationHandler handler) {
        return Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, handler);
    }
    private static XposedInterface apiWithDetachFailure() {
        return (XposedInterface) proxy(XposedInterface.class, (self, method, args) -> {
            if (!method.getName().equals("hook")) throw new AssertionError(method);
            Executable target = (Executable) args[0];
            return proxy(XposedInterface.HookBuilder.class, (builder, operation, values) -> {
                if (!operation.getName().equals("intercept")) return builder;
                if (++attempts == failAt) throw new IllegalStateException("Install fixture");
                check(!nativeHooks.containsKey(target), "No duplicate physical hook");
                nativeHooks.put(target, (XposedInterface.Hooker) values[0]);
                return proxy(XposedInterface.HookHandle.class, (handle, event, ignored) -> {
                    if (event.getName().equals("unhook")) {
                        if (target.equals(failDetach)) throw new IllegalStateException("Detach fixture");
                        nativeHooks.remove(target);
                    }
                    if (event.getName().equals("getExecutable")) return target;
                    return null;
                });
            });
        });
    }
    static final class Session implements AutoCloseable {
        final List<Throwable> errors = new ArrayList<>();
        final RuntimeServices services = new RuntimeServices(apiWithDetachFailure(), errors::add);
        final Map<String, Object> values = new HashMap<>(ConfigSchema.standard().defaults());
        final FeatureRegistry registry = new FeatureRegistry(ConfigSchema.standard(), services, "com.tencent.mm", errors::add);
        final Map<String, FeatureContext> contexts = new HashMap<>();
        Session() {
            hm.fail = false; hm.duringRegister = null; hm.sessions.clear();
            for (var d : FeatureDefinitions.all()) if (Set.of(ID, "auto_original_image", "auto_merge", "auto_view_original").contains(d.id())) registry.register(d, c -> {
                contexts.put(d.id(), c);
                switch (d.id()) {
                    case "half_screen_album" -> HalfScreenAlbumFeature.install(c, new Application());
                    case "auto_original_image" -> AutoOriginalImageFeature.install(c, new Application());
                    case "auto_merge" -> AutoMergeFeature.install(c, new Application());
                    case "auto_view_original" -> AutoViewOriginalFeature.install(c, new Application());
                    default -> throw new AssertionError();
                }
            });
        }
        void apply() { registry.apply(values, HOST); }
        void set(String id, boolean enabled) { values.put(id + ".enabled", enabled); apply(); }
        void healthy() { check(errors.isEmpty(), "No unexpected errors " + errors + registry.states()); }
        public void close() throws Exception {
            failAt = -1; failDetach = null; rp5.e.fail = false; rp5.e.duringPack = null;
            hm.fail = false; hm.duringRegister = null; hm.sessions.clear();
            registry.close(); Handler.drain(); registry.close(); services.close(); released(services);
            check(Handler.pending() == 0 && budget(services, RuntimeServices.class, "cacheBytes") == 0, "No page or callback residue");
            check(nativeHooks.isEmpty(), "No residue");
        }
    }
    @FunctionalInterface private interface Body { Object run(Object[] arguments) throws Throwable; }
    private static Object invokeHook(XposedInterface.Hooker hook, Object receiver, Object[] args, Body body) throws Throwable {
        int[] count = {0};
        var chain = (XposedInterface.Chain) proxy(XposedInterface.Chain.class, (self, event, values) -> switch (event.getName()) {
            case "getArgs" -> Arrays.asList(args);
            case "getThisObject" -> receiver;
            case "proceed", "proceedWith" -> {
                check(++count[0] == 1, "Host at most once");
                yield body.run((Object[]) values[values.length - 1]);
            }
            default -> throw new AssertionError(event);
        });
        return hook.intercept(chain);
    }
    private static Object invoke(Method target, Object receiver, Object[] args, Body body) throws Throwable {
        var hook = nativeHooks.get(target);
        return hook == null ? body.run(args) : invokeHook(hook, receiver, args, body);
    }
    private static Intent route(int entry, boolean modern, int request, Intent input, String talker) throws Throwable {
        return (Intent) invoke(ENTRY, new v4(), new Object[]{entry}, e -> invoke(SELECT, new k4(),
                new Object[]{modern, request, 9, 3, 3, "wxid_self", talker, input}, selected -> {
                    if (Boolean.TRUE.equals(selected[0])) return (Intent) selected[7];
                    // l7.g value writes only. Native UI/result delivery are not simulated.
                    Intent intent = (Intent) selected[7];
                    intent.putExtra("GalleryUI_FromUser", (String) selected[5]).putExtra("GalleryUI_ToUser", (String) selected[6]);
                    intent.putExtra("max_select_count", (Integer) selected[2]).putExtra("query_source_type", (Integer) selected[3]).putExtra("query_media_type", (Integer) selected[4]);
                    return launch(request, "gallery", ".ui.AlbumPreviewUI", intent);
                }));
    }
    private static Intent launch(int request, String plugin, String name, Intent intent) throws Throwable {
        Method target = request == -1 ? LAUNCH : RESULT;
        Object owner = request == -1 ? new Context() : new Fragment();
        return (Intent) invoke(target, null, new Object[]{owner, plugin, name, intent, request == -1 ? null : request}, a -> {
            boolean wrapped = ((Intent) a[3]).getBundleExtra("INTENT_KEY_HALFSCREEN_BUNDLE") != null;
            check((wrapped ? SHELL : name).equals(a[2]), "Launcher target and wrapper agree");
            if (request != -1) check(a[4].equals(request), "Outer result request unchanged");
            return a[3];
        });
    }
    private static void presentation() throws Throwable {
        try (var s = new Session()) {
            s.set(ID, true); s.healthy(); check(nativeHooks.size() == 5, "Exact five physical targets");
            for (boolean modern : new boolean[]{false, true}) for (int request : new int[]{-1, 217}) {
                Intent source = new Intent().putExtra("album_query_session_id", "fixture-session").putExtra("key_quote_extcommon", "fixture-quote");
                Intent wrapper = route(1, modern, request, source, "room@chatroom");
                Bundle payload = wrapper.getBundleExtra("INTENT_KEY_HALFSCREEN_BUNDLE");
                check(payload != null && payload.getString("fixture.activity").equals("com.tencent.mm.plugin.gallery.ui.AlbumPreviewUI"), "Old gallery in native shell");
                check(payload.getInt("fixture.request") == request && payload.getInt("fixture.orientation") == 1 && wrapper.getIntExtra("KEY_VAS_START_MODE", -1) == 0, "Native request/orientation");
                Bundle inner = payload.getBundle("KEY_BUNDLE_BUNDLE");
                check(inner.getString("album_query_session_id").equals("fixture-session") && inner.getString("key_quote_extcommon").equals("fixture-quote")
                        && inner.getString("GalleryUI_ToUser").equals("room@chatroom") && inner.getString("GalleryUI_FromUser").equals("wxid_self")
                        && inner.getInt("max_select_count") == 9 && inner.getInt("query_source_type") == 3 && inner.getInt("query_media_type") == 3, "Business/session/media arguments preserved");
                check(!source.getBooleanExtra(MARK, false) && source.getStringExtra("GalleryUI_ToUser") == null, "Caller intent not mutated");
                var dialog = new MMHalfScreenDialogFragment(); dialog.intent.putExtras(inner);
                int[] nativeCalls = {0};
                check(invoke(HEIGHT, dialog, new Object[0], a -> { nativeCalls[0]++; return dialog.C0(); }).equals(952) && nativeCalls[0] == 0, "Marked content half height only");
            }
            Intent plain = new Intent();
            check(route(0, true, 217, plain, "peer") == plain && route(1, true, 217, plain, "") == plain, "Camera/empty talker pass through");
            Object[] select = {true, 217, 9, 3, 3, "self", "peer", plain};
            check(invoke(SELECT, new k4(), select, a -> a[0]).equals(true), "Select outside scope unchanged");
            check(launch(217, "gallery", ".ui.AlbumPreviewUI", plain) == plain, "Friend direct/other album unchanged");
            Intent marked = new Intent().putExtra(MARK, true);
            check(launch(217, "gallery", ".ui.ImagePreviewUI", marked) == marked && launch(217, "other", ".ui.AlbumPreviewUI", marked) == marked, "Preview/other plugin not wrapped");
            var dialog = new MMHalfScreenDialogFragment();
            check(invoke(HEIGHT, dialog, new Object[0], a -> dialog.C0()).equals(1452), "Other half dialog native height");
            var failure = new IllegalArgumentException("Host fixture");
            try { invoke(ENTRY, new v4(), new Object[]{1}, a -> { throw failure; }); throw new AssertionError(); }
            catch (IllegalArgumentException expected) { check(expected == failure, "Original host exception"); }
            check(invoke(SELECT, new k4(), select, a -> a[0]).equals(true), "Entry finally removes scope");
            int[] launches = {0};
            try { invoke(RESULT, null, new Object[]{new Fragment(), "gallery", ".ui.AlbumPreviewUI", marked, 217}, a -> { launches[0]++; throw failure; }); throw new AssertionError(); }
            catch (IllegalArgumentException expected) { check(expected == failure && launches[0] == 1, "Launch exception never retried"); }
            s.healthy();
        }
        System.out.println("PASS half dispatcher: old/new inputs, request -1/217, session/quote/media extras, private copy, height isolation, camera/friend-direct/preview pass-through and host exception/finally");
    }
    private static void callbackRegistration() throws Throwable {
        try (var s = new Session()) {
            s.set(ID, true); s.healthy();
            Intent modern = new Intent().putExtra("album_query_session_id", "modern-session");
            check(route(1, true, -1, modern, "peer").getBundleExtra("INTENT_KEY_HALFSCREEN_BUNDLE") != null,
                    "Modern no-result entry switches only after registering old callback");
            check(hm.sessions.equals(List.of("modern-session")), "Same native session registered exactly once");
            for (boolean nativeModern : new boolean[]{false, true}) for (int request : new int[]{-1, 217}) {
                if (nativeModern && request == -1) continue;
                route(1, nativeModern, request, new Intent().putExtra("album_query_session_id", "already-native"), "peer");
            }
            check(hm.sessions.size() == 1, "Old picker and start-for-result paths do not double-register");
            for (String session : new String[]{null, "", "  "}) {
                Intent input = new Intent();
                if (session != null) input.putExtra("album_query_session_id", session);
                check(route(1, true, -1, input, "peer") == input && !input.getBooleanExtra(MARK, false),
                        "Missing session preserves original modern path and input");
            }
            hm.fail = true;
            for (int i = 0; i < 2; i++) {
                Intent input = new Intent().putExtra("album_query_session_id", "failed-session");
                check(route(1, true, -1, input, "peer") == input && !input.getBooleanExtra(MARK, false),
                        "Registration failure preserves original modern picker, not an unsendable old gallery");
            }
            check(s.errors.size() == 1 && hm.sessions.size() == 1, "Registration errors bounded once, no false success");
            hm.fail = false; s.errors.clear();
            check(route(1, true, -1, modern, "peer").getBundleExtra("INTENT_KEY_HALFSCREEN_BUNDLE") != null
                    && hm.sessions.size() == 2, "Registration can recover without reinstall");
            var old = nativeHooks.get(SELECT);
            hm.duringRegister = () -> s.set(ID, false);
            check(route(1, true, -1, modern, "peer") == modern, "Close during registration cannot switch or mark input");
            hm.duringRegister = null;
            int registrations = hm.sessions.size();
            Object[] args = {true, -1, 9, 3, 3, "self", "peer", modern};
            check(invokeHook(old, new k4(), args, a -> a[0]).equals(true)
                    && registrations == hm.sessions.size(), "Late old selector cannot register or change route");
            check(nativeHooks.isEmpty(), "Registration race leaves no feature hooks");
            s.set(ID, true); s.healthy();
        }
        System.out.println("PASS native callback registration boundary: modern/-1 exact session once, no old/result duplicates, missing/failed session fallback, bounded error/recovery, close/stale isolation; real dispatch/send pending");
    }
    private static void failures() throws Throwable {
        for (int point = 1; point <= 5; point++) try (var s = new Session()) {
            attempts = 0; failAt = point; s.set(ID, true); failAt = -1;
            check(s.registry.states().get(ID).equals("FAILED") && nativeHooks.isEmpty(), "Partial install rollback " + point);
            s.errors.clear(); s.apply(); s.healthy(); check(nativeHooks.size() == 5, "Retry after rollback");
        }
        try (var s = new Session()) {
            var occupied = s.services.modify(SPARE, ID, FeatureInvocation::proceed);
            s.set(ID, true); check(s.registry.states().get(ID).equals("FAILED") && nativeHooks.size() == 1, "Sixth target rejected/partial install restored");
            occupied.close(); s.errors.clear(); s.apply(); s.healthy();
            var old = nativeHooks.get(SELECT);
            rp5.e.fail = true;
            check(route(1, true, 217, new Intent(), "peer").getBundleExtra("INTENT_KEY_HALFSCREEN_BUNDLE") == null, "Prepare failure keeps full-screen old gallery");
            route(1, true, 217, new Intent(), "peer"); check(s.errors.size() == 1, "Prepare error reported once per generation");
            rp5.e.fail = false; s.errors.clear();
            rp5.e.duringPack = () -> s.set(ID, false);
            check(route(1, true, 217, new Intent(), "peer").getBundleExtra("INTENT_KEY_HALFSCREEN_BUNDLE") == null, "Close during prepare prevents late wrapper");
            rp5.e.duringPack = null;
            Object[] select = {true, 217, 9, 3, 3, "self", "peer", new Intent()};
            check(invokeHook(old, new k4(), select, a -> a[0]).equals(true), "Old generation callback pass-through");
            s.set(ID, true); failDetach = HEIGHT; s.set(ID, false);
            check(nativeHooks.size() == 1 && nativeHooks.containsKey(HEIGHT), "Failed detach retains native ownership");
            var dialog = new MMHalfScreenDialogFragment(); dialog.intent.putExtra(MARK, true);
            check(invoke(HEIGHT, dialog, new Object[0], a -> dialog.C0()).equals(1452), "Old hook cannot change height");
            s.set(ID, true); check(nativeHooks.size() == 1, "Reopen cannot bypass cleanup debt");
            failDetach = null; s.errors.clear(); s.apply(); s.healthy(); check(nativeHooks.size() == 5, "Cleanup retry/reopen once");
        }
        System.out.println("PASS five install failures, exact-cap rejection, prepare fallback/rate bound, close-during-prepare, stale callback, failed-detach ownership/reopen gate and retry");
    }
    private static void coexistence() throws Throwable {
        for (String media : List.of("auto_original_image", "auto_merge")) for (boolean halfFirst : new boolean[]{false, true}) for (boolean halfCloseFirst : new boolean[]{false, true}) try (var s = new Session()) {
            String first = halfFirst ? ID : media, second = halfFirst ? media : ID;
            s.set(first, true); var previous = new HashMap<>(nativeHooks); s.set(second, true); s.healthy();
            previous.forEach((m, h) -> check(nativeHooks.get(m) == h, "Other owner handle retained"));
            check(nativeHooks.size() == 7, "Half + media seven independent targets");
            s.set(halfCloseFirst ? ID : media, false); s.healthy();
            check(nativeHooks.size() == (halfCloseFirst ? 2 : 5), "Both close orders preserve other function");
            for (int i = 0; i < 20; i++) {
                s.set(ID, true); s.set(media, true); s.healthy(); s.set(ID, false); s.set(media, false);
                check(nativeHooks.isEmpty(), "20-cycle zero residue");
            }
        }
        try (var s = new Session()) {
            s.set(ID, true); s.set("auto_original_image", true); s.set("auto_merge", true); s.healthy();
            Intent wrapper = route(1, true, -1, new Intent().putExtra("album_query_session_id", "fixture"), "peer");
            var album = new com.tencent.mm.plugin.gallery.ui.AlbumPreviewUI();
            album.getIntent().putExtras(wrapper.getBundleExtra("INTENT_KEY_HALFSCREEN_BUNDLE").getBundle("KEY_BUNDLE_BUNDLE"));
            Method create = album.getClass().getDeclaredMethod("onCreate", Bundle.class);
            invoke(create, album, new Object[]{null}, a -> { album.onCreate(null); return null; });
            check(album.raw && album.created == 1, "Actual raw installer sees gallery business extras");
            for (int i = 0; i < 3; i++) {
                var item = new com.tencent.mm.plugin.gallery.model.GalleryItem$MediaItem(){public int getType(){return 1;}};
                item.e = "fixture" + i; album.m.g.add(item);
            }
            var task = new l93.c0$$f(); task.d = album; Method run = task.getClass().getDeclaredMethod("run");
            Looper.onMain(() -> {
                try { invoke(run, task, new Object[0], a -> { task.run(); return null; }); }
                catch (Throwable failure) { throw new AssertionError(failure); }
            });
            check(album.i2 && album.k2.isChecked() && album.j2.clicks == 1, "Actual merge installer after half wrapper");
            int installed = attempts; s.values.put(ConfigSchema.LOGGING_ENABLED.id(), true); s.apply();
            check(attempts == installed, "Unrelated config does not reinstall");
            var previous = s.contexts.get(ID); s.set(ID, false); s.set(ID, true);
            check(!previous.isActive() && previous != s.contexts.get(ID), "New generation isolated");
            s.healthy();
        }
        System.out.println("PASS half/raw/merge actual installers: two media pairs/both enable-close orders, 160 reopen cycles, wrapped raw/merge behavior and generation isolation; ART/UI/send pending");
    }
    public static void main(String[] args) throws Throwable { presentation(); callbackRegistration(); failures(); coexistence(); }
}
