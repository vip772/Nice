package fixture;

import android.app.Application;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import com.nice.mm.core.config.ConfigCodec;
import com.nice.mm.core.config.ConfigSchema;
import com.nice.mm.runtime.host.entryvisibility.EntryVisibilityRuntime;
import com.nice.mm.core.feature.*;
import com.nice.mm.core.lifecycle.*;
import com.nice.mm.runtime.features.entryvisibility.MeEntryVisibilityFeature;
import com.nice.mm.runtime.platform.HostRecoverySignals;
import com.tencent.mm.pluginsdk.ui.SpeechInputLayout;
import com.tencent.mm.pluginsdk.ui.chat.ChatFooter;
import com.tencent.mm.ui.MoreTabUI;
import com.tencent.mm.ui.base.preference.g0;
import com.tencent.mm.ui.conversation.MainUI;
import java.lang.reflect.Executable;
import java.util.*;
import java.util.function.Consumer;

/** Actual FeatureRegistry/Context, cache/handle budgets and production installer; explicit host doubles. */
public final class EntryVisibilityChecks {
    static final FeatureDefinition DEF = FeatureDefinitions.all().stream()
            .filter(d -> d.id().equals(MeEntryVisibilitySettings.ID)).findFirst().orElseThrow()
            .withRequirements(FeatureRequirements.required("Explicit hidden-entry installer fixture",
                    com.nice.mm.core.host.HostCapability.ENTRY_VISIBILITY));
    static final ConfigSchema SCHEMA = ConfigSchema.standard();
    static int assertions;
    static boolean v8080;
    static int voiceId() { return v8080 ? 0x7f0a6372 : 0x7f0a64c1; }
    static int pcIcon() { return v8080 ? 0x7f110295 : 0x7f11028b; }
    static int lockedIcon() { return v8080 ? 0x7f110293 : 0x7f110289; }
    static FeatureEnvironment environment() {
        return new FeatureEnvironment(v8080 ? com.nice.mm.core.host.HostProfile.V8080_3220
                : com.nice.mm.core.host.HostProfile.V8078_3180,
                Set.of(com.nice.mm.core.host.HostCapability.ENTRY_VISIBILITY));
    }
    static void status(SpeechInputLayout view) { view.update(); }
    static void check(boolean value, String message) {
        assertions++;
        if (!value) throw new AssertionError(message);
    }
    static void ui(Runnable work) {
        boolean old = Looper.ui; Looper.ui = true;
        try { work.run(); } finally { Looper.ui = old; }
    }
    static Map<String,Object> values(boolean enabled) {
        Map<String,Object> result = new HashMap<>(SCHEMA.defaults());
        for (var setting : MeEntryVisibilitySettings.SWITCHES) result.put(setting.id(), enabled);
        return result;
    }
    static final class Resources implements FeatureResources {
        final ResourceBudget handles = new ResourceBudget(11, 11, 1);
        final ResourceBudget bytes;
        final ResourceBudget entries = new ResourceBudget(1, 1, 1);
        int installations, failAt, failUnhook;
        final Set<Executable> blockedUnhooks = new HashSet<>();
        final Application application = new Application();
        final List<Throwable> failures = new ArrayList<>();
        Resources() { this(MeEntryVisibilitySettings.STATE_BYTES); }
        Resources(long maximum) { bytes = new ResourceBudget(maximum, maximum, 1); }
        @Override public TaskOwner tasks(String id, Consumer<Throwable> errors) { throw new AssertionError("No worker tasks"); }
        @Override public <K,V> BudgetCache<K,V> cache(String id) { return new BudgetCache<>(bytes, entries, id, 1); }
        @Override public AutoCloseable observe(Executable m, String id, Consumer<Executable> cb) { throw new AssertionError("No observation mutation"); }
        @SuppressWarnings("try")
        @Override public AutoCloseable own(String id, AutoCloseable owned) throws Exception {
            AutoCloseable permit;
            try { permit = handles.reserve(id, 1); }
            catch (RuntimeException failure) { owned.close(); throw failure; }
            return new DeferredCleanup() {
                boolean complete;
                public void close() throws Exception {
                    if (complete) return;
                    owned.close();
                    if (owned instanceof DeferredCleanup deferred && !deferred.cleanupComplete()) return;
                    permit.close(); complete = true;
                }
                public boolean cleanupComplete() { return complete; }
            };
        }
        @Override public AutoCloseable modify(Executable method, String id, FeatureInterceptor callback) throws Exception {
            if (++installations == failAt) throw new IllegalStateException("Fixture install failure");
            AutoCloseable permit = handles.reserve(id, 1);
            if (Native.hooks.putIfAbsent(method, callback) != null) { permit.close(); throw new AssertionError("Duplicate hook"); }
            return () -> {
                if (blockedUnhooks.contains(method) || failUnhook > 0) {
                    if (failUnhook > 0) failUnhook--;
                    throw new IllegalStateException("Fixture unhook failure");
                }
                Native.hooks.remove(method); Native.retired.add(callback); permit.close();
            };
        }
        FeatureRegistry registry() {
            FeatureRegistry r = new FeatureRegistry(SCHEMA, this, "com.tencent.mm", failures::add);
            r.register(DEF, feature -> MeEntryVisibilityFeature.install(feature, application));
            return r;
        }
        void zero() {
            check(handles.used() == 0, "Handles released");
            check(bytes.used() == 0 && entries.used() == 0, "Deferred cache released");
            check(Native.hooks.isEmpty(), "Physical fixture hooks released");
        }
    }
    static SpeechInputLayout voice(ChatFooter footer) {
        SpeechInputLayout v = new SpeechInputLayout(); v.setId(voiceId()); footer.addView(v); return v;
    }
    static void finish(Resources resources, FeatureRegistry registry) {
        registry.close(); Handler.drain(); registry.close(); resources.zero();
    }
    static void semantics() throws Exception {
        Resources resources = new Resources(); FeatureRegistry registry = resources.registry();
        var on = values(true);
        registry.apply(on, environment()); Handler.drain();
        check(Native.hooks.size() == 10 && resources.handles.used() == 11, "All ten selected hooks and owner fit exact budget");
        check(resources.bytes.used() == 128*1024, "State reservation admitted");
        MoreTabUI page = new MoreTabUI(); g0 adapter = (g0) page.s;
        adapter.g.add("settings_emoji_store");
        g0 unrelated = new g0();
        ui(() -> {
            unrelated.q(); check(unrelated.visible.size() == 7, "Other preference pages untouched");
            page.onResume(); check(adapter.visible.isEmpty(), "Seven native keys filtered");
            check(adapter.g.equals(Set.of("settings_emoji_store")), "Native hidden set restored");
            adapter.fail = true;
            try { adapter.q(); throw new AssertionError("Host failure expected"); }
            catch (IllegalArgumentException expected) { check(adapter.g.equals(Set.of("settings_emoji_store")), "Overlay removed after native failure"); }
            adapter.fail = false;
        });
        ChatFooter footer = new ChatFooter(); SpeechInputLayout button = voice(footer);
        View left = new View(); left.setId(42); footer.addView(left);
        SpeechInputLayout unrelatedVoice = new SpeechInputLayout(); unrelatedVoice.setId(voiceId());
        MainUI home = new MainUI(); home.helper().banner.p.setTag(pcIcon());
        ui(() -> {
            footer.onAttachedToWindow(); check(button.getVisibility() == View.GONE && left.getVisibility() == View.VISIBLE, "Only right voice hidden");
            button.next = View.INVISIBLE; status(button); check(button.getVisibility() == View.GONE, "Native update reapplied");
            status(unrelatedVoice); check(unrelatedVoice.getVisibility() == View.VISIBLE, "Shared search input untouched");
            home.onResume(); check(home.helper().banner.n.getVisibility() == View.GONE, "Computer banner hidden");
            check(!home.helper().banner.i() && home.helper().banner.f.getVisibility() == View.GONE && home.helper().banner.h.getVisibility() == View.GONE, "Shared header bool/container state hidden");
            home.helper().banner.p.setTag(0x12345678); check(home.helper().banner.i(), "Tablet/watch tags not intercepted");
            check(home.helper().banner.n.getVisibility() == View.VISIBLE, "Non-PC row remains native");
            home.helper().banner.p.setTag(lockedIcon()); check(!home.helper().banner.i(), "Locked computer icon covered");
            button.next = View.VISIBLE; button.fail = true;
            try { status(button); throw new AssertionError("Host voice failure expected"); }
            catch (IllegalArgumentException expected) { check(button.getVisibility() == View.VISIBLE, "Native failure skips re-hide"); }
            button.fail = false; footer.onAttachedToWindow();
            left.setVisibility(View.INVISIBLE);
        });
        int helperCalls = home.helper().rebuilds;
        registry.close();
        check(resources.bytes.used() == 128*1024, "Main cleanup remains charged");
        registry.close(); // Must not cancel an already queued cleanup.
        Handler.drain(); registry.close(); resources.zero();
        check(button.getVisibility() == View.VISIBLE && left.getVisibility() == View.INVISIBLE, "Disable restores only owned right control");
        check(adapter.visible.size() == 6 && !adapter.visible.contains("settings_emoji_store"), "Disable keeps native hidden entry");
        check(home.helper().rebuilds == helperCalls+1 && home.helper().banner.n.getVisibility() == View.VISIBLE, "Disable rebuilds shared banner helper after unhook");
        int[] nativeCalls = {0};
        ui(() -> {
            try { for (FeatureInterceptor old : Native.retired) old.invoke(Native.call(footer, new Object[0], () -> { nativeCalls[0]++; return null; })); }
            catch (Throwable failure) { throw new AssertionError(failure); }
        });
        check(nativeCalls[0] == Native.retired.size() && button.getVisibility() == View.VISIBLE, "Late retired callbacks native passthrough");
        Native.retired.clear();
    }
    static void lifecycle() throws Exception {
        Resources resources = new Resources(); FeatureRegistry registry = resources.registry();
        for (int round=0; round<20; round++) {
            registry.apply(values(true), environment()); Handler.drain();
            ChatFooter footer = new ChatFooter(); SpeechInputLayout button = voice(footer);
            ui(footer::onAttachedToWindow);
            check(button.getVisibility() == View.GONE, "Repeated generation hides");
            finish(resources, registry);
            check(button.getVisibility() == View.VISIBLE, "Repeated generation restores");
        }
        registry.apply(values(true), 3179L); check(Native.hooks.isEmpty(), "Unsupported host never installs");
        var justVoice = values(false); justVoice.put(MeEntryVisibilitySettings.VOICE.id(), true);
        registry.apply(justVoice, environment()); Handler.drain();
        check(Native.hooks.size() == 4, "Only selected subfeature targets installed");
        ChatFooter footer = new ChatFooter(); SpeechInputLayout button = voice(footer);
        ui(footer::onAttachedToWindow);
        button.failRestore = true;
        registry.close(); Handler.drain(); registry.close(); Handler.drain();
        check(resources.bytes.used() == 128*1024 && resources.handles.used() == 1, "Failed restore keeps cache and owner charged");
        registry.apply(values(true), environment()); Handler.drain();
        check(Native.hooks.isEmpty(), "Old cleanup debt blocks new generation");
        button.failRestore = false;
        finish(resources, registry);
        registry.apply(values(true), environment()); Handler.drain();
        check(Native.hooks.size() == 10, "Reopens once old generation released");
        resources.failUnhook = 1;
        registry.close();
        check(!Native.hooks.isEmpty() && resources.handles.used() >= 1, "Failed unhook remains charged");
        Handler.drain(); registry.close(); resources.zero();
        Native.retired.clear();
    }
    static void liveConfiguration() throws Exception {
        Resources resources = new Resources(); FeatureRegistry registry = resources.registry();
        var config = values(false);
        config.put(MeEntryVisibilitySettings.FAVORITE.id(), true);
        config.put(MeEntryVisibilitySettings.VOICE.id(), true);
        config.put(MeEntryVisibilitySettings.COMPUTER.id(), true);
        config = new HashMap<>(ConfigCodec.decodeCurrentOrLegacy(ConfigCodec.encode(SCHEMA, config, true), true));
        registry.apply(config, environment()); EntryVisibilityRuntime.configure(config); Handler.drain();
        MoreTabUI page = new MoreTabUI(); g0 adapter = (g0) page.s;
        ChatFooter footer = new ChatFooter(); SpeechInputLayout button = voice(footer);
        MainUI home = new MainUI(); home.helper().banner.p.setTag(pcIcon());
        ui(() -> { page.onResume(); footer.onAttachedToWindow(); home.onResume(); });
        check(!adapter.visible.contains("settings_mm_favorite") && adapter.visible.contains("settings_my_album"), "Restored nondefault backup drives selected Me filter");
        check(button.getVisibility() == View.GONE && home.helper().banner.n.getVisibility() == View.GONE, "Restored backup drives voice and computer runtime behavior");
        FeatureInterceptor identity = Native.hooks.get(g0.class.getMethod("q"));
        config.put(MeEntryVisibilitySettings.FAVORITE.id(), false);
        config.put(MeEntryVisibilitySettings.MOMENTS.id(), true);
        registry.apply(config, environment());
        com.nice.mm.runtime.host.entryvisibility.EntryVisibilityRuntime.configure(config);
        Handler.drain();
        check(Native.hooks.get(g0.class.getMethod("q")) == identity, "Selection update retains same managed generation");
        check(adapter.visible.contains("settings_mm_favorite") && !adapter.visible.contains("settings_my_album"), "Already-owned Me adapter refreshes without another resume");
        check(button.getVisibility() == View.GONE && home.helper().banner.n.getVisibility() == View.GONE, "Other two source owners survive Me selection update");
        for (int i=0;i<20;i++) {
            config.put(MeEntryVisibilitySettings.VOICE.id(), false);
            registry.apply(config, environment()); com.nice.mm.runtime.host.entryvisibility.EntryVisibilityRuntime.configure(config); Handler.drain();
            check(Native.hooks.size() == 6 && button.getVisibility() == View.VISIBLE, "Voice off releases only its four subscriptions and restores view");
            config.put(MeEntryVisibilitySettings.VOICE.id(), true);
            registry.apply(config, environment()); com.nice.mm.runtime.host.entryvisibility.EntryVisibilityRuntime.configure(config); Handler.drain();
            ui(footer::onAttachedToWindow);
            check(Native.hooks.size() == 10 && button.getVisibility() == View.GONE && resources.handles.used() == 11, "Dynamic leases reuse exact capacity over twenty toggles");
        }
        config.put(MeEntryVisibilitySettings.COMPUTER.id(), false);
        registry.apply(config, environment()); com.nice.mm.runtime.host.entryvisibility.EntryVisibilityRuntime.configure(config); Handler.drain();
        check(Native.hooks.size() == 7 && home.helper().banner.n.getVisibility() == View.VISIBLE, "Computer off rebuilds header while voice and Me remain active");
        finish(resources, registry); Native.retired.clear();
    }
    static void dynamicInstallFailures() throws Exception {
        for (var setting : List.of(MeEntryVisibilitySettings.VOICE, MeEntryVisibilitySettings.COMPUTER)) {
            int targets = setting == MeEntryVisibilitySettings.VOICE ? 4 : 3;
            for (int offset = 1; offset <= targets; offset++) {
                Resources resources = new Resources(); FeatureRegistry registry = resources.registry();
                var config = values(true); config.put(setting.id(), false);
                registry.apply(config, environment()); Handler.drain();
                MoreTabUI page = new MoreTabUI(); g0 adapter = (g0) page.s;
                ChatFooter footer = new ChatFooter(); SpeechInputLayout button = voice(footer);
                MainUI home = new MainUI(); home.helper().banner.p.setTag(pcIcon());
                ui(() -> { page.onResume(); footer.onAttachedToWindow(); home.onResume(); });
                FeatureInterceptor identity = Native.hooks.get(g0.class.getMethod("q"));
                int installed = resources.installations;
                check(installed == 10 - targets && adapter.visible.isEmpty(), "Existing Me and other subfeature installed before dynamic failure");
                resources.failAt = installed + offset;
                config.put(setting.id(), true); registry.apply(config, environment());
                check(Native.hooks.get(g0.class.getMethod("q")) == identity && resources.installations == installed,
                        "New subfeature requested within existing managed generation");
                try { EntryVisibilityRuntime.configure(config); throw new AssertionError("Dynamic install failure expected"); }
                catch (IllegalStateException expected) { check(expected.getMessage().equals("Fixture install failure"), "Exact dynamic target failure propagated"); }
                check(resources.installations == installed + offset && Native.hooks.isEmpty(), "All partially installed and existing hooks rolled back");
                check(registry.states().get(DEF.id()).equals("FAILED") && registry.needsRecovery(), "Dynamic installation abort invalidates registry generation");
                check(resources.handles.used() == 1 && resources.bytes.used() == MeEntryVisibilitySettings.STATE_BYTES,
                        "Dynamic rollback retains only deferred owner and state until main cleanup");
                int calls = adapter.calls; ui(adapter::q);
                check(adapter.calls == calls + 1 && adapter.visible.size() == 7, "Aborted owner no longer filters native Me work");
                registry.apply(config, environment());
                check(resources.installations == installed + offset && Native.hooks.isEmpty(), "Deferred rollback blocks premature reinstallation");
                Handler.drain(); registry.close(); resources.zero();
                check(button.getVisibility() == View.VISIBLE && home.helper().banner.n.getVisibility() == View.VISIBLE,
                        "Dynamic failure restores previously owned voice and computer views");
                registry.apply(config, environment()); EntryVisibilityRuntime.configure(config); Handler.drain();
                check(Native.hooks.size() == 10 && resources.handles.used() == 11
                        && Native.hooks.get(g0.class.getMethod("q")) != identity, "Cleaned dynamic failure reopens one fresh fully bounded generation");
                ui(() -> { page.onResume(); footer.onAttachedToWindow(); home.onResume(); });
                check(adapter.visible.isEmpty() && button.getVisibility() == View.GONE && home.helper().banner.n.getVisibility() == View.GONE,
                        "Reopened generation resumes all three source behaviors");
                finish(resources, registry); Native.retired.clear();
            }
        }
    }
    static List<Executable> subfeatureHooks(boolean voice) {
        return Native.hooks.keySet().stream().filter(method -> voice
                ? method.getDeclaringClass() == ChatFooter.class || method.getDeclaringClass() == SpeechInputLayout.class
                : method.getDeclaringClass() == MainUI.class || method.getDeclaringClass() == com.tencent.mm.ui.conversation.banner.l0.class)
                .sorted(Comparator.comparing(Executable::toString)).toList();
    }
    static void dynamicUnhookFailures() throws Exception {
        for (var setting : List.of(MeEntryVisibilitySettings.VOICE, MeEntryVisibilitySettings.COMPUTER)) {
            boolean isVoice = setting == MeEntryVisibilitySettings.VOICE;
            int count = isVoice ? 4 : 3;
            for (int target = 0; target < count; target++) {
                Resources resources = new Resources(); FeatureRegistry registry = resources.registry();
                var config = values(true); registry.apply(config, environment()); Handler.drain();
                MoreTabUI page = new MoreTabUI(); g0 adapter = (g0) page.s;
                ChatFooter footer = new ChatFooter(); SpeechInputLayout button = voice(footer);
                MainUI home = new MainUI(); home.helper().banner.p.setTag(pcIcon());
                ui(() -> { page.onResume(); footer.onAttachedToWindow(); home.onResume(); });
                List<Executable> selected = subfeatureHooks(isVoice);
                check(selected.size() == count, "Every dynamically released source target enumerated");
                Executable blocked = selected.get(target); resources.blockedUnhooks.add(blocked);
                FeatureInterceptor identity = Native.hooks.get(g0.class.getMethod("q"));
                FeatureInterceptor stale = Native.hooks.get(blocked);
                int installed = resources.installations;
                config.put(setting.id(), false); registry.apply(config, environment());
                check(Native.hooks.get(g0.class.getMethod("q")) == identity, "Subfeature disable first retains the active owner");
                try { EntryVisibilityRuntime.configure(config); throw new AssertionError("Dynamic unhook failure expected"); }
                catch (IllegalStateException expected) { check(expected.getMessage().equals("Fixture unhook failure"), "Dynamic release failure propagated"); }
                check(Native.hooks.keySet().equals(Set.of(blocked)) && resources.handles.used() == 2,
                        "Only failed physical unhook and deferred owner remain charged");
                check(resources.bytes.used() == MeEntryVisibilitySettings.STATE_BYTES && resources.entries.used() == 1,
                        "Failed dynamic release retains pending restoration state");
                Handler.drain();
                check(button.getVisibility() == View.VISIBLE && home.helper().banner.n.getVisibility() == View.VISIBLE && adapter.visible.size() == 7,
                        "Failed unhook callbacks become inert while main restores all owned native state");
                Object marker = new Object(); int[] calls = {0};
                ui(() -> {
                    try {
                        Object result = stale.invoke(Native.call(new Object(), new Object[blocked.getParameterCount()], () -> { calls[0]++; return marker; }));
                        check(result == marker && calls[0] == 1, "Still-installed stale callback preserves native result exactly once");
                    } catch (Throwable failure) { throw new AssertionError(failure); }
                });
                config.put(setting.id(), true); registry.apply(config, environment());
                check(resources.installations == installed && Native.hooks.keySet().equals(Set.of(blocked))
                        && registry.states().get(DEF.id()).equals("FAILED"), "Unhook debt blocks new generation even after UI restoration");
                check(resources.handles.used() == 1 && resources.bytes.used() == 0 && resources.entries.used() == 0,
                        "Completed UI cleanup releases state while failed physical hook stays charged");
                resources.blockedUnhooks.clear();
                registry.apply(config, environment()); EntryVisibilityRuntime.configure(config); Handler.drain();
                check(Native.hooks.size() == 10 && resources.handles.used() == 11
                        && Native.hooks.get(g0.class.getMethod("q")) != identity, "Successful unhook retry permits one fresh full generation");
                ui(() -> { page.onResume(); footer.onAttachedToWindow(); home.onResume(); });
                check(adapter.visible.isEmpty() && button.getVisibility() == View.GONE && home.helper().banner.n.getVisibility() == View.GONE,
                        "Fresh generation restores selected behavior after each failed release target");
                check(!resources.failures.isEmpty(), "Failed dynamic unhook is reported");
                finish(resources, registry); Native.retired.clear();
            }
        }
    }
    static final class FaultyHiddenSet extends HashSet<String> {
        private static final long serialVersionUID = 1L;
        final String operation;
        final IllegalStateException failure = new IllegalStateException("Fixture overlay failure");
        boolean failing;
        FaultyHiddenSet(String operation) { this.operation = operation; }
        @Override public boolean contains(Object value) {
            if (failing && operation.equals("contains")) throw failure;
            return super.contains(value);
        }
        @Override public boolean add(String value) {
            if (failing && operation.equals("add")) throw failure;
            return super.add(value);
        }
        @Override public boolean removeAll(Collection<?> values) {
            boolean result = super.removeAll(values);
            // Model cleanup that mutates successfully, then throws; native outcomes must survive.
            if (failing && operation.equals("removeAll")) throw failure;
            return result;
        }
    }
    static void overlayFailures() {
        for (String operation : List.of("contains", "add", "removeAll")) {
            Resources resources = new Resources(); FeatureRegistry registry = resources.registry();
            var config = values(false); config.put(MeEntryVisibilitySettings.FAVORITE.id(), true);
            registry.apply(config, environment()); Handler.drain();
            MoreTabUI page = new MoreTabUI(); g0 adapter = (g0) page.s; ui(page::onResume);
            FaultyHiddenSet hidden = new FaultyHiddenSet(operation);
            hidden.add("settings_emoji_store"); hidden.failing = true; adapter.g = hidden;
            Object marker = new Object(); IllegalArgumentException nativeFailure = new IllegalArgumentException("Native sentinel");
            int[] calls = {0};
            ui(() -> {
                Object result = Native.invoke(g0.class, "q", new Class<?>[0], adapter, new Object[0], () -> { calls[0]++; return marker; });
                check(result == marker && calls[0] == 1, operation + " failure preserves exact native result and single proceed");
                try {
                    Native.invoke(g0.class, "q", new Class<?>[0], adapter, new Object[0], () -> { calls[0]++; throw nativeFailure; });
                    throw new AssertionError("Native sentinel expected");
                } catch (IllegalArgumentException expected) {
                    check(expected == nativeFailure && calls[0] == 2, operation + " failure preserves original native exception identity");
                }
            });
            check(resources.failures.size() == 1 && resources.failures.get(0) == hidden.failure,
                    operation + " overlay failure is reported once without invalidating the owner");
            hidden.failing = false;
            check(hidden.equals(Set.of("settings_emoji_store")), "Overlay failure does not remove preexisting native hidden entry");
            finish(resources, registry); Native.retired.clear();
        }
    }
    static void failures() throws Exception {
        for (int target=1;target<=10;target++) {
            Resources resources = new Resources(); resources.failAt = target;
            FeatureRegistry registry = resources.registry(); registry.apply(values(true), environment());
            finish(resources, registry);
            check(!resources.failures.isEmpty(), "Partial install failure reported");
        }
        Resources small = new Resources(128*1024-1); FeatureRegistry rejected = small.registry();
        rejected.apply(values(true), environment()); finish(small, rejected);
        check(!small.failures.isEmpty(), "State over capacity rejected before hooks");
        Resources resources = new Resources(); FeatureRegistry registry = resources.registry();
        Handler.accept = false; registry.apply(values(true), environment());
        check(resources.bytes.used() == 128*1024, "Rejected main dispatch keeps cleanup debt");
        Handler.accept = true; finish(resources, registry);
        Native.retired.clear();
    }
    static void bootstrap() {
        Application app = new Application();
        HostRecoverySignals signals = HostRecoverySignals.open(app, () -> false, () -> {});
        android.app.Activity activity = new android.app.Activity();
        ChatFooter footer = new ChatFooter(); SpeechInputLayout button = voice(footer);
        ((android.view.ViewGroup)activity.window.root).addView(footer);
        signals.onActivityResumed(activity);
        Resources resources = new Resources(); FeatureRegistry registry = resources.registry();
        var config = values(false); config.put(MeEntryVisibilitySettings.VOICE.id(), true);
        registry.apply(config, environment()); Handler.drain();
        check(button.getVisibility() == View.GONE, "One bounded enable lookup adopts current footer");
        ui(() -> button.setVisibility(View.INVISIBLE));
        finish(resources, registry);
        check(button.getVisibility() == View.INVISIBLE, "Independent later visibility write preserved");
        signals.close();
    }
    static void coldMeBootstrap() throws Exception {
        for (int round = 0; round < 20; round++) {
            Resources resources = new Resources(); FeatureRegistry registry = resources.registry();
            com.tencent.mm.ui.LauncherUI launcher = new com.tencent.mm.ui.LauncherUI();
            launcher.application = resources.application;
            MoreTabUI page = new MoreTabUI(); g0 adapter = (g0) page.s;
            adapter.g.add("settings_emoji_store"); ui(adapter::q);
            int calls = adapter.calls;
            launcher.home.tabs.o.put(3, page); launcher.home.tabs.e = 1;
            com.tencent.mm.ui.LauncherUI.instance = launcher;
            com.tencent.mm.ui.LauncherUI.lookups = 0;
            var config = values(false); config.put(MeEntryVisibilitySettings.FAVORITE.id(), true);
            registry.apply(config, environment()); Handler.drain();
            check(!adapter.visible.contains("settings_mm_favorite"), "Existing cold page adopted without another native resume");
            check(page.resumes == 0 && adapter.calls == calls + 1, "One native rebuild, no synthetic page lifecycle");
            check(com.tencent.mm.ui.LauncherUI.lookups == 1, "Single main-thread existing-Launcher lookup, no polling");
            check(adapter.g.equals(Set.of("settings_emoji_store")), "Cold bootstrap does not permanently alter native hidden set");
            EntryVisibilityRuntime.configure(config); Handler.drain();
            check(adapter.calls == calls + 1, "Unchanged configuration does not re-bootstrap");
            config.put(MeEntryVisibilitySettings.MOMENTS.id(), true);
            EntryVisibilityRuntime.configure(config); Handler.drain();
            check(!adapter.visible.contains("settings_my_album") && !adapter.visible.contains("settings_mm_favorite"), "Live configuration preserves adoption");
            com.tencent.mm.ui.LauncherUI.instance = null;
            finish(resources, registry);
            check(adapter.visible.contains("settings_mm_favorite") && !adapter.visible.contains("settings_emoji_store"), "Closing cold-adopted owner restores only its hidden keys");
            Native.retired.clear();
        }
        for (String unavailable : List.of("absent", "no_page", "finishing", "destroyed", "foreign_app")) {
            Resources resources = new Resources(); FeatureRegistry registry = resources.registry();
            com.tencent.mm.ui.LauncherUI launcher = new com.tencent.mm.ui.LauncherUI();
            launcher.application = unavailable.equals("foreign_app") ? new Application() : resources.application;
            launcher.finishing = unavailable.equals("finishing"); launcher.destroyed = unavailable.equals("destroyed");
            MoreTabUI page = new MoreTabUI(); g0 adapter = (g0) page.s; ui(adapter::q); int calls = adapter.calls;
            if (!unavailable.equals("no_page")) launcher.home.tabs.o.put(3, page);
            com.tencent.mm.ui.LauncherUI.instance = unavailable.equals("absent") ? null : launcher;
            var config = values(false); config.put(MeEntryVisibilitySettings.FAVORITE.id(), true);
            registry.apply(config, environment()); Handler.drain();
            check(adapter.calls == calls, unavailable + " does not create/adopt an invalid page");
            check(resources.failures.isEmpty(), unavailable + " remains available for a future native lifecycle");
            ui(page::onResume);
            check(!adapter.visible.contains("settings_mm_favorite"), unavailable + " later native lifecycle still works");
            com.tencent.mm.ui.LauncherUI.instance = null;
            finish(resources, registry); Native.retired.clear();
        }
        Resources resources = new Resources(); FeatureRegistry registry = resources.registry();
        com.tencent.mm.ui.LauncherUI launcher = new com.tencent.mm.ui.LauncherUI(); launcher.application = resources.application;
        MoreTabUI page = new MoreTabUI(); g0 adapter = (g0) page.s; ui(adapter::q); int calls = adapter.calls;
        launcher.home.tabs.o.put(3, page); com.tencent.mm.ui.LauncherUI.instance = launcher;
        var config = values(false); config.put(MeEntryVisibilitySettings.FAVORITE.id(), true);
        registry.apply(config, environment()); registry.close(); Handler.drain(); registry.close();
        check(adapter.calls == calls, "Closed queued bootstrap cannot mutate the native adapter");
        resources.zero(); com.tencent.mm.ui.LauncherUI.instance = null; Native.retired.clear();
    }
    public static void main(String[] args) throws Exception {
        v8080 = args.length > 0 && args[0].equals("8080");
        Native.v8080 = v8080;
        // Each compilation exposes just one native profile's declarations.
        Resources manifestResources = new Resources(); FeatureRegistry manifestRegistry = manifestResources.registry();
        manifestRegistry.apply(values(true), com.nice.mm.runtime.host.versions.HostCapabilityManifest.environment(environment().profile()));
        Handler.drain(); check(Native.hooks.size() == 10, "Real manifest admits complete profile");
        finish(manifestResources, manifestRegistry);
        for (FeatureEnvironment denied : List.of(new FeatureEnvironment(environment().profile(), Set.of()),
                new FeatureEnvironment(com.nice.mm.core.host.HostProfile.UNKNOWN,
                        Set.of(com.nice.mm.core.host.HostCapability.ENTRY_VISIBILITY)))) {
            Resources resources = new Resources(); FeatureRegistry registry = resources.registry();
            registry.apply(values(true), denied); Handler.drain();
            check(Native.hooks.isEmpty(), "Missing contract or unknown profile cannot acquire hooks");
            finish(resources, registry);
        }
        coldMeBootstrap(); semantics(); lifecycle(); liveConfiguration(); dynamicInstallFailures(); dynamicUnhookFailures(); overlayFailures(); failures(); bootstrap();
        System.out.println("PASS hidden entries: "+assertions+" assertions; 10 initial and 7 dynamic install rollback points, 7 persistent dynamic unhook failures/reopens, backup-restored behavior, overlay/native outcomes, 20 generations and exact deferred budgets; Android/"+(v8080?"3220":"3180")+" are doubles");
    }
}
