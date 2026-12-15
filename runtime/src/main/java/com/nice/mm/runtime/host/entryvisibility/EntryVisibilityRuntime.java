package com.nice.mm.runtime.host.entryvisibility;

import android.app.Activity;
import android.app.Application;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.feature.FeatureInvocation;
import com.nice.mm.core.feature.MeEntryVisibilitySettings;
import com.nice.mm.core.host.HostReflection;
import com.nice.mm.core.lifecycle.DeferredCleanup;
import com.nice.mm.runtime.platform.HostRecoverySignals;
import java.lang.ref.WeakReference;
import java.lang.reflect.Method;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/** Source overlay/visibility rules, with Nice-owned dynamic hooks and one coalesced UI refresh. */
public final class EntryVisibilityRuntime implements DeferredCleanup {
    private static final int MAX_OWNERS = 32, MAX_VIEWS = 128, MAX_DISCOVERY = 4096;
    private static volatile EntryVisibilityRuntime active;
    private final FeatureContext feature;
    private final Application application;
    private final EntryVisibilityTargets targets;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final WeakReference<HostRecoverySignals> cleanupToken = HostRecoverySignals.uiCleanupToken();
    // Weak keys/scalar values: no Activity, adapter, View or helper is retained by a value.
    private final Map<Object, Boolean> adapters = new WeakHashMap<>(), helpers = new WeakHashMap<>();
    private final Map<Object, Boolean> voiceOwners = new WeakHashMap<>(), computerOwners = new WeakHashMap<>();
    private final Map<View, Integer> voiceOriginals = new WeakHashMap<>(), computerOriginals = new WeakHashMap<>();
    // These lists only change on the Nice control worker. Leases also remain owned by FeatureContext.
    private final List<AutoCloseable> meHooks = new ArrayList<>(), voiceHooks = new ArrayList<>(), computerHooks = new ArrayList<>();
    private final boolean[] reported = new boolean[5];
    private volatile Selection selection;
    private volatile boolean closed, cleaned;
    private boolean cleanupQueued;
    private volatile boolean bootstrapPending, meBootstrapPending;
    private final Runnable refresh;
    private record Selection(Set<String> meKeys, boolean voice, boolean computer) {
        static Selection read(java.util.function.Function<com.nice.mm.core.config.SettingKey<Boolean>, Boolean> read) {
            return new Selection(MeEntryVisibilitySettings.hiddenKeys(read),
                    read.apply(MeEntryVisibilitySettings.VOICE), read.apply(MeEntryVisibilitySettings.COMPUTER));
        }
    }
    private EntryVisibilityRuntime(FeatureContext feature, Application application) {
        this.feature = feature;
        this.application = application;
        targets = new EntryVisibilityTargets(application.getClassLoader(), feature.hostProfile());
        selection = new Selection(Set.of(), false, false);
        refresh = feature.guard(this::refreshOnMain);
    }
    public static void install(FeatureContext feature, Application application) throws Exception {
        feature.requireHostCapability(com.nice.mm.core.host.HostCapability.ENTRY_VISIBILITY);
        requireWorker();
        if (active != null) throw new IllegalStateException("Previous hidden entries generation still owned");
        EntryVisibilityRuntime runtime = new EntryVisibilityRuntime(feature, application);
        feature.own(runtime);
        // Reservation includes native metadata, all bounded weak ledgers and deferred restoration.
        feature.<String, EntryVisibilityRuntime>cache(runtime).put("entry-state", runtime, MeEntryVisibilitySettings.STATE_BYTES);
        active = runtime;
        runtime.apply(Selection.read(feature::setting));
    }
    /** Called only after FeatureRegistry.apply by the existing coalesced control worker. */
    public static void configure(Map<String, ?> values) throws Exception {
        requireWorker();
        EntryVisibilityRuntime owner = active;
        if (owner != null && !owner.closed && owner.feature.isActive())
            owner.apply(Selection.read(key -> Boolean.TRUE.equals(values.get(key.id()))));
    }
    private static void requireWorker() {
        if (Looper.myLooper() == Looper.getMainLooper())
            throw new IllegalStateException("Hidden entries installation requires worker");
    }
    private void apply(Selection next) throws Exception {
        if (next.equals(selection)) return;
        try {
            targets.resolve(!next.meKeys.isEmpty(), next.voice, next.computer);
            if (!next.meKeys.isEmpty() && meHooks.isEmpty()) installMe();
            if (next.voice && voiceHooks.isEmpty()) { installVoice(); bootstrapPending = true; }
            if (next.computer && computerHooks.isEmpty()) installComputer();
            selection = next;
            // Closing a source subfeature removes only its own leases; callbacks already see the new flags.
            if (!next.voice) release(voiceHooks);
            if (!next.computer) release(computerHooks);
            main.removeCallbacks(refresh);
            if (!main.post(refresh)) throw new IllegalStateException("Hidden entries main queue unavailable");
        } catch (Exception | Error failure) {
            feature.abortInstallation();
            throw failure;
        }
    }
    private void installMe() throws Exception {
        meHooks.add(feature.exclusiveModification(targets.me.rebuild, this::rebuild));
        meHooks.add(feature.exclusiveModification(targets.me.created, this::meLifecycle));
        meHooks.add(feature.exclusiveModification(targets.me.resume, this::meLifecycle));
        meBootstrapPending = true;
    }
    private void installVoice() throws Exception {
        for (Method method : new Method[] {targets.voice.initialize, targets.voice.attached,
                targets.voice.status, targets.voice.window}) {
            voiceHooks.add(feature.exclusiveModification(method, call -> {
                if (voiceActive()) safely(1, () -> restoreVoice(call.receiver()));
                Object result = call.proceed();
                if (voiceActive()) safely(1, () -> applyVoice(call.receiver()));
                return result;
            }));
        }
    }
    private void installComputer() throws Exception {
        for (Method method : new Method[] {targets.computer.refresh, targets.computer.visibility}) {
            computerHooks.add(feature.exclusiveModification(method, call -> {
                if (computerActive()) safely(2, () -> restoreComputer(call.receiver()));
                Object result = call.proceed();
                if (computerActive()) {
                    try {
                        if (applyComputer(call.receiver()) && method.equals(targets.computer.refresh)) return false;
                    } catch (Throwable failure) { report(2, failure); }
                }
                return result;
            }));
        }
        computerHooks.add(feature.exclusiveModification(targets.computer.resume, call -> {
            Object result = call.proceed();
            if (computerActive()) safely(2, () -> {
                Object owner = call.receiver();
                if (!targets.computer.main.isInstance(owner)) return;
                Object helper = targets.computer.helper.get(owner);
                if (helper != null && remember(helpers, helper)) HostReflection.invoke(targets.computer.rebuild, helper);
            });
            return result;
        }));
    }
    private boolean activeOnMain() {
        return !closed && feature.isActive() && Looper.myLooper() == Looper.getMainLooper();
    }
    private boolean voiceActive() { return activeOnMain() && selection.voice; }
    private boolean computerActive() { return activeOnMain() && selection.computer; }
    private Object meLifecycle(FeatureInvocation call) throws Throwable {
        Object result = call.proceed();
        if (activeOnMain()) safely(0, () -> {
            Object fragment = call.receiver();
            if (!targets.me.fragment.isInstance(fragment)) return;
            Object adapter = targets.me.adapterField.get(fragment);
            if (targets.me.adapter.isInstance(adapter) && remember(adapters, adapter)) HostReflection.invoke(targets.me.rebuild, adapter);
        });
        return result;
    }
    private Object rebuild(FeatureInvocation call) throws Throwable {
        Set<String> requested = selection.meKeys;
        if (!activeOnMain() || requested.isEmpty() || !adapters.containsKey(call.receiver())) return call.proceed();
        Set<String> hidden = null;
        Set<String> added = new HashSet<>();
        try {
            hidden = hiddenSet(call.receiver());
            if (hidden != null) for (String key : requested)
                if (!hidden.contains(key)) { added.add(key); hidden.add(key); }
        } catch (Throwable failure) { report(0, failure); }
        // Always run native once. Cleanup errors must never replace a native exception or result.
        try { return call.proceed(); }
        finally {
            if (hidden != null) try { hidden.removeAll(added); }
            catch (Throwable failure) { report(0, failure); }
        }
    }
    @SuppressWarnings("unchecked") private Set<String> hiddenSet(Object adapter) throws IllegalAccessException {
        Object value = targets.me.hidden.get(adapter);
        return value instanceof Set<?> ? (Set<String>) value : null;
    }
    private boolean remember(Map<Object, Boolean> owners, Object owner) {
        if (!owners.containsKey(owner)) {
            if (owners.size() >= MAX_OWNERS) { report(3, new IllegalStateException("Hidden entries owner capacity")); return false; }
            owners.put(owner, Boolean.TRUE);
        }
        return true;
    }
    private View rightVoice(Object owner) {
        if (!(owner instanceof View view)) return null;
        if (view.getClass().getName().equals(EntryVisibilityTargets.FOOTER)) {
            View found = view.findViewById(targets.voice.rightVoiceId);
            return found != null && found.getClass().getName().equals(EntryVisibilityTargets.SPEECH) ? found : null;
        }
        if (!view.getClass().getName().equals(EntryVisibilityTargets.SPEECH) || view.getId() != targets.voice.rightVoiceId) return null;
        for (android.view.ViewParent parent = view.getParent(); parent instanceof View ancestor; parent = ancestor.getParent())
            if (ancestor.getClass().getName().equals(EntryVisibilityTargets.FOOTER)) return view;
        return null;
    }
    private void applyVoice(Object owner) {
        View view = rightVoice(owner);
        if (view != null && remember(voiceOwners, owner)) hide(voiceOriginals, view);
    }
    private void restoreVoice(Object owner) {
        View view = rightVoice(owner);
        if (view != null) restore(voiceOriginals, view);
    }
    private boolean applyComputer(Object owner) throws Exception {
        if (!targets.computer.banner.isInstance(owner)) return false;
        View icon = (View) targets.computer.icon.get(owner);
        if (!targets.computer.computerIcon(icon == null ? null : icon.getTag())) { restoreComputer(owner); return false; }
        if (!remember(computerOwners, owner)) return false;
        for (java.lang.reflect.Field field : targets.computer.rows) {
            View view = (View) field.get(owner);
            if (view != null) hide(computerOriginals, view);
        }
        return true;
    }
    private void restoreComputer(Object owner) throws Exception {
        if (!targets.computer.banner.isInstance(owner)) return;
        for (java.lang.reflect.Field field : targets.computer.rows) {
            View view = (View) field.get(owner);
            if (view != null) restore(computerOriginals, view);
        }
    }
    private void hide(Map<View,Integer> originals, View view) {
        if (!originals.containsKey(view)) {
            if (voiceOriginals.size() + computerOriginals.size() >= MAX_VIEWS)
                throw new IllegalStateException("Hidden entries view capacity");
            originals.put(view, view.getVisibility());
        }
        if (view.getVisibility() != View.GONE) view.setVisibility(View.GONE);
    }
    private void restore(Map<View,Integer> originals, View view) {
        Integer original = originals.get(view);
        if (original == null) return;
        if (view.getVisibility() == View.GONE) view.setVisibility(original);
        originals.remove(view);
    }
    private void refreshOnMain() {
        if (!activeOnMain()) return;
        if (meBootstrapPending && !selection.meKeys.isEmpty()) {
            meBootstrapPending = false;
            bootstrapMe();
        }
        for (Object adapter : new ArrayList<>(adapters.keySet())) safely(0, () -> HostReflection.invoke(targets.me.rebuild, adapter));
        if (selection.voice) {
            for (Object owner : new ArrayList<>(voiceOwners.keySet())) safely(1, () -> applyVoice(owner));
            if (bootstrapPending) { bootstrapPending = false; bootstrapVoice(); }
        } else { restoreAll(voiceOriginals); if (voiceOriginals.isEmpty()) voiceOwners.clear(); }
        if (selection.computer) {
            for (Object owner : new ArrayList<>(computerOwners.keySet())) safely(2, () -> applyComputer(owner));
        } else restoreComputerState();
    }
    /** Adopt only the already-created tab; never create a page or replay native lifecycle. */
    private void bootstrapMe() {
        safely(0, () -> {
            Object current = HostReflection.invoke(targets.me.currentLauncher, null);
            if (!(current instanceof Activity activity) || activity.isFinishing()
                    || activity.isDestroyed() || activity.getApplication() != application) return;
            Object home = HostReflection.invoke(targets.me.home, current);
            if (home == null) return;
            Object tabs = HostReflection.invoke(targets.me.tabs, home);
            if (tabs == null) return;
            Object existing = targets.me.pages.get(tabs);
            if (!(existing instanceof Map<?, ?> pages)) return;
            Object fragment = pages.get(3);
            if (!targets.me.fragment.isInstance(fragment)) return;
            Object adapter = targets.me.adapterField.get(fragment);
            if (targets.me.adapter.isInstance(adapter)) remember(adapters, adapter);
        });
    }
    private void bootstrapVoice() {
        safely(1, () -> {
            Activity activity = HostRecoverySignals.resumedActivity();
            if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
            ArrayDeque<View> pending = new ArrayDeque<>();
            pending.add(activity.getWindow().getDecorView());
            int remaining = MAX_DISCOVERY;
            try {
                while (!pending.isEmpty() && remaining-- > 0 && voiceActive()) {
                    View view = pending.removeLast();
                    if (view.getClass().getName().equals(EntryVisibilityTargets.FOOTER)) { applyVoice(view); return; }
                    if (view instanceof ViewGroup group)
                        for (int i = 0; i < group.getChildCount() && pending.size() < remaining; i++) pending.add(group.getChildAt(i));
                }
            } finally { pending.clear(); }
        });
    }
    private void restoreAll(Map<View,Integer> originals) {
        for (View view : new ArrayList<>(originals.keySet())) safely(4, () -> restore(originals, view));
    }
    private void restoreComputerState() {
        restoreAll(computerOriginals);
        for (Object helper : new ArrayList<>(helpers.keySet())) safely(4, () -> {
            HostReflection.invoke(targets.computer.rebuild, helper);
            helpers.remove(helper);
        });
        if (computerOriginals.isEmpty() && helpers.isEmpty()) computerOwners.clear();
    }
    private static void release(List<AutoCloseable> hooks) throws Exception {
        Exception failure = null;
        for (AutoCloseable hook : new ArrayList<>(hooks)) {
            try { hook.close(); hooks.remove(hook); } catch (Exception error) { failure = error; }
        }
        if (failure != null) throw failure;
    }
    @Override public void close() {
        synchronized (this) {
            if (!closed) { closed = true; main.removeCallbacksAndMessages(null); }
        }
        if (cleaned) return;
        if (Looper.myLooper() == Looper.getMainLooper()) cleanOnMain();
        else synchronized (this) {
            if (!cleanupQueued) {
                cleanupQueued = true;
                if (!main.post(this::cleanOnMain)) { cleanupQueued = false; throw new IllegalStateException("Hidden entries cleanup queue unavailable"); }
            }
        }
    }
    private void cleanOnMain() {
        synchronized (this) { cleanupQueued = false; }
        // Session closes hooks before this owner. Failed restorations retain their records and reservation.
        restoreAll(voiceOriginals); restoreComputerState();
        for (Object adapter : new ArrayList<>(adapters.keySet())) safely(4, () -> {
            HostReflection.invoke(targets.me.rebuild, adapter);
            adapters.remove(adapter);
        });
        if (voiceOriginals.isEmpty() && computerOriginals.isEmpty() && adapters.isEmpty() && helpers.isEmpty()) {
            voiceOwners.clear(); computerOwners.clear();
            meHooks.clear(); voiceHooks.clear(); computerHooks.clear();
            if (active == this) active = null;
            cleaned = true;
            HostRecoverySignals.uiCleanupCompleted(cleanupToken);
        }
    }
    @Override public boolean cleanupComplete() { return cleaned; }
    @FunctionalInterface private interface Action { void run() throws Exception; }
    private void safely(int stage, Action action) {
        try { action.run(); } catch (Throwable failure) { report(stage, failure); }
    }
    private void report(int stage, Throwable failure) {
        if (!reported[stage]) { reported[stage] = true; feature.report(failure); }
    }
}
