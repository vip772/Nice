package com.nice.mm.runtime;

import android.app.Activity;
import android.app.Application;
import android.graphics.Rect;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.RelativeLayout;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.feature.FloatingChatFooterSettings;
import com.nice.mm.core.lifecycle.ControlScheduler;
import com.nice.mm.core.lifecycle.DeferredCleanup;
import com.nice.mm.runtime.host.floating.FloatingMutationLedger;
import com.nice.mm.runtime.platform.HostRecoverySignals;
import com.tencent.mm.pluginsdk.ui.chat.AppPanel;
import com.tencent.mm.pluginsdk.ui.chat.ChatFooter;
import com.tencent.mm.pluginsdk.ui.chat.ChatFooterBottom;
import com.tencent.mm.pluginsdk.ui.chat.ChattingScrollLayout;
import com.tencent.mm.pluginsdk.ui.chat.ChattingUILayout;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import kotlin.Unit;

/** Actual FeatureRegistry/installer lifecycle recovery; Android lifecycle and view bodies are fixtures. */
public final class FloatingFooterRecoveryChecks {
    private static final String FOOTER = "floating_chat_footer";
    private static int cases;
    private static void check(boolean value, String message) { if (!value) throw new AssertionError(message); }
    @FunctionalInterface private interface MainAction { void run() throws Throwable; }
    private static void main(MainAction action) throws Exception {
        Throwable[] failure = {null};
        Looper.onMain(() -> { try { action.run(); } catch (Throwable next) { failure[0] = next; } });
        if (failure[0] instanceof Exception next) throw next;
        if (failure[0] instanceof Error next) throw next;
    }
    private static Object field(Object owner, String name) throws Exception {
        for (Class<?> type = owner.getClass(); type != null; type = type.getSuperclass()) try {
            Field value = type.getDeclaredField(name); value.setAccessible(true); return value.get(owner);
        } catch (NoSuchFieldException ignored) { }
        throw new NoSuchFieldException(name);
    }
    private static Object call(Object owner, String name, Object... args) throws Exception {
        for (Method method : owner.getClass().getDeclaredMethods()) {
            if (!method.getName().equals(name) || method.getParameterCount() != args.length) continue;
            method.setAccessible(true);
            try { return method.invoke(owner, args); }
            catch (InvocationTargetException failure) {
                if (failure.getCause() instanceof Exception next) throw next;
                if (failure.getCause() instanceof Error next) throw next;
                throw failure;
            }
        }
        throw new NoSuchMethodException(name);
    }
    @SuppressWarnings("unchecked") private static List<Object> states(Object owner) throws Exception {
        return (List<Object>) field(owner, "states");
    }
    private static int margin(ChatFooter footer) {
        return ((ViewGroup.MarginLayoutParams) footer.getLayoutParams()).leftMargin;
    }
    private static final class Tree {
        final Activity activity = new Activity();
        final ChattingUILayout layout = new ChattingUILayout(activity, null);
        final ChattingScrollLayout scroll = new ChattingScrollLayout(activity);
        final ChatFooter footer = new ChatFooter(activity, null);
        final RelativeLayout root = new RelativeLayout(activity);
        final LinearLayout input = new LinearLayout(activity);
        final ChatFooterBottom panel = new ChatFooterBottom(activity);
        final AppPanel app = new AppPanel(activity);
        Tree() {
            layout.setLayoutParams(new RelativeLayout.LayoutParams(300, 800));
            layout.addView(scroll, new LinearLayout.LayoutParams(300, 800));
            scroll.addView(footer, new FrameLayout.LayoutParams(300, 100));
            footer.addView(root, new LinearLayout.LayoutParams(300, 100));
            root.addView(input, new RelativeLayout.LayoutParams(300, 100));
            input.addView(new View(activity), new LinearLayout.LayoutParams(300, 100));
            input.addView(panel, new LinearLayout.LayoutParams(300, 900));
            panel.addView(app, new FrameLayout.LayoutParams(300, 900));
            footer.app = app;
            ((ViewGroup) activity.getWindow().getDecorView()).addView(layout, new FrameLayout.LayoutParams(300, 900));
            check(footer.isAttachedToWindow(), "Cached Footer fixture is attached under the resumed Activity decor");
        }
    }
    private static HostRecoverySignals runtime(Application app) {
        return HostRecoverySignals.open(app, () -> false, () -> { });
    }
    private static void resume(Application app, Activity activity) throws Exception {
        main(() -> app.resume(activity));
    }
    private static void drain() throws Exception { main(Handler::drain); }
    private static void lifecycleOrder() throws Exception {
        // Runtime resume first: an already-open chat must be adopted by a newly enabled owner.
        try (FloatingInstallerChecks.Session session = new FloatingInstallerChecks.Session()) {
            HostRecoverySignals signals = runtime(session.app);
            Tree tree = new Tree();
            resume(session.app, tree.activity);
            session.set(FOOTER, true); session.enabled(FOOTER);
            Object owner = FloatingInstallerChecks.owner(session.contexts.get(FOOTER), "FloatingChatFooter");
            drain();
            check(states(owner).size() == 1 && margin(tree.footer) == 12,
                "Enable after runtime resume adopts the already attached chat Footer");
            check(tree.footer.attaches.size() == 1 && tree.footer.layouts.size() == 1,
                "Adoption owns exactly one attach and layout listener");
            session.disableAll(); signals.close();
            cases++;
        }
        // Owner first: no scan before a genuine resume, then the callback adopts the existing tree.
        try (FloatingInstallerChecks.Session session = new FloatingInstallerChecks.Session()) {
            HostRecoverySignals signals = runtime(session.app);
            Tree tree = new Tree();
            com.tencent.mm.ui.LauncherUI.instance = (com.tencent.mm.ui.LauncherUI) null;
            session.set(FOOTER, true); session.enabled(FOOTER);
            Object owner = FloatingInstallerChecks.owner(session.contexts.get(FOOTER), "FloatingChatFooter");
            drain();
            check(states(owner).isEmpty(), "Install without a resumed identity does not scan cached Launcher state");
            resume(session.app, tree.activity);
            check(states(owner).size() == 1, "Late real resume immediately adopts the attached Footer");
            check(margin(tree.footer) == 12, "Late-resume adoption applies this generation's settings");
            session.disableAll(); signals.close();
            cases++;
        }
        // A stale singleton is not evidence of resumed state; pause clears only its exact identity.
        try (FloatingInstallerChecks.Session session = new FloatingInstallerChecks.Session()) {
            HostRecoverySignals signals = runtime(session.app);
            Tree tree = new Tree();
            com.tencent.mm.ui.LauncherUI.instance = new com.tencent.mm.ui.LauncherUI();
            main(() -> session.app.resume(tree.activity));
            main(() -> session.app.pause(tree.activity));
            session.set(FOOTER, true); session.enabled(FOOTER);
            Object owner = FloatingInstallerChecks.owner(session.contexts.get(FOOTER), "FloatingChatFooter");
            drain();
            check(states(owner).isEmpty(), "Paused cached Launcher singleton cannot masquerade as foreground");
            resume(session.app, tree.activity);
            check(states(owner).size() == 1, "Same cached chat is recovered only after a new real resume");
            session.disableAll(); signals.close();
            cases++;
        }
        System.out.println("PASS recovery resume order: resumed-before-install, install-before-resume, paused cached singleton rejection");
    }
    private static void await(CountDownLatch latch) {
        try { check(latch.await(5, TimeUnit.SECONDS), "Controlled recovery worker reached its boundary"); }
        catch (InterruptedException failure) { Thread.currentThread().interrupt(); throw new AssertionError(failure); }
    }
    /** Real coalesced control worker; hold it only while deterministic Android queue bodies run. */
    private static final class RecoveryControl implements AutoCloseable {
        final AtomicInteger requests = new AtomicInteger(), applies = new AtomicInteger();
        final Queue<Throwable> failures = new ConcurrentLinkedQueue<>();
        final ControlScheduler worker = new ControlScheduler(8, () -> { }, failures::add);
        final HostRecoverySignals signals;
        RecoveryControl(FloatingInstallerChecks.Session session) {
            signals = HostRecoverySignals.open(session.app, session.registry::needsRecovery, () -> {
                requests.incrementAndGet();
                worker.submit("refresh", () -> { applies.incrementAndGet(); session.apply(); });
            });
        }
        void settle() {
            CountDownLatch done = new CountDownLatch(1);
            worker.submit(null, done::countDown); await(done);
            check(failures.isEmpty(), "Recovery control operations completed without failures: " + failures);
        }
        void drainMain() throws Exception {
            CountDownLatch entered = new CountDownLatch(1), release = new CountDownLatch(1);
            worker.submit(null, () -> { entered.countDown(); await(release); }); await(entered);
            try { drain(); } finally { release.countDown(); }
            settle();
        }
        @Override public void close() throws Exception {
            signals.close(); worker.close();
            check(worker.awaitTermination(5, TimeUnit.SECONDS) && failures.isEmpty(), "Recovery worker closes without residual work");
        }
    }
    private static void automaticCompletionRecovery() throws Exception {
        try (FloatingInstallerChecks.Session session = new FloatingInstallerChecks.Session();
             RecoveryControl control = new RecoveryControl(session)) {
            Tree tree = new Tree(); resume(session.app, tree.activity);
            session.set(FOOTER, true); session.enabled(FOOTER); control.drainMain();
            Object previous = FloatingInstallerChecks.owner(session.contexts.get(FOOTER), "FloatingChatFooter");
            session.values.put(FloatingChatFooterSettings.SIDE_MARGIN.id(), 23); session.apply();
            check("FAILED".equals(session.registry.states().get(FOOTER)), "Changed settings wait for old main-thread cleanup");
            // Return occurs before cleanup. Its one early control retry must still fail.
            resume(session.app, tree.activity); control.settle();
            check("FAILED".equals(session.registry.states().get(FOOTER)) && control.applies.get() == 1,
                "Early return cannot release old UI resources prematurely");
            List<Runnable> retiredCleanup = Handler.snapshot();
            control.drainMain(); session.enabled(FOOTER);
            check(((DeferredCleanup) previous).cleanupComplete() && control.requests.get() == 2 && control.applies.get() == 2,
                "Completed cleanup schedules exactly one successor without another resume or manual registry apply");
            Object current = FloatingInstallerChecks.owner(session.contexts.get(FOOTER), "FloatingChatFooter");
            control.drainMain();
            check(current != previous && states(current).size() == 1 && margin(tree.footer) == 23,
                "Automatic successor adopts the already resumed cached chat with the new parameter");
            main(() -> retiredCleanup.forEach(Runnable::run)); control.settle();
            check(control.requests.get() == 2 && tree.footer.attaches.size() == 1 && tree.footer.layouts.size() == 1,
                "A captured old cleanup cannot notify twice or duplicate new listeners");
            session.set(FOOTER, false); control.drainMain();
            check("DISABLED".equals(session.registry.states().get(FOOTER)) && control.requests.get() == 3 && control.applies.get() == 3,
                "Completion reads the latest disabled config and never resurrects the Footer");
            control.drainMain(); check(control.requests.get() == 3, "Idle completed generation does not keep refreshing");
            cases++;
        }
        System.out.println("PASS automatic recovery: return-before-cleanup, one coalesced completion retry, cached chat adoption, stale cleanup and disabled config");
    }
    private static void failedCleanupAndInstallRetry() throws Exception {
        try (FloatingInstallerChecks.Session session = new FloatingInstallerChecks.Session();
             RecoveryControl control = new RecoveryControl(session)) {
            Tree tree = new Tree(); resume(session.app, tree.activity);
            session.set(FOOTER, true); control.drainMain();
            Object previous = FloatingInstallerChecks.owner(session.contexts.get(FOOTER), "FloatingChatFooter");
            tree.footer.failDetach = true;
            session.values.put(FloatingChatFooterSettings.SIDE_MARGIN.id(), 19); session.apply(); control.drainMain();
            check(!((DeferredCleanup) previous).cleanupComplete() && control.requests.get() == 0 && session.handles().used(FOOTER) > 0,
                "Failed UI release retains charged owner and sends no completion notification");
            tree.footer.failDetach = false; resume(session.app, tree.activity); control.settle(); control.drainMain();
            session.enabled(FOOTER); control.drainMain();
            check(margin(tree.footer) == 19 && control.requests.get() == 2 && control.applies.get() == 2,
                "Explicit lifecycle retry releases failed debt, then completion alone performs the final reinstallation");
            control.signals.close(); session.set(FOOTER, false); int before = control.requests.get();
            control.drainMain();
            check(control.requests.get() == before, "Runtime shutdown ignores late old UI completion");
            cases++;
        }
        try (FloatingInstallerChecks.Session session = new FloatingInstallerChecks.Session();
             RecoveryControl control = new RecoveryControl(session)) {
            Tree tree = new Tree(); resume(session.app, tree.activity);
            session.set(FOOTER, true); control.drainMain();
            session.app.failRegisterAfterAdd = true;
            session.values.put(FloatingChatFooterSettings.SIDE_MARGIN.id(), 21); session.apply(); control.drainMain();
            check("FAILED".equals(session.registry.states().get(FOOTER)) && control.requests.get() == 1,
                "Completed old generation attempts a new install once even when platform registration keeps failing");
            control.drainMain(); control.drainMain();
            check(control.requests.get() == 1 && control.applies.get() == 1,
                "Failed installation rollback cannot produce a self-sustaining cleanup/refresh loop");
            session.app.failRegisterAfterAdd = false; resume(session.app, tree.activity); control.settle();
            session.enabled(FOOTER); control.drainMain();
            check(margin(tree.footer) == 21 && control.requests.get() == 2,
                "Persistent failure remains retryable by a later genuine lifecycle event");
            cases++;
        }
        System.out.println("PASS cleanup/install failure retry: retained debt, explicit retry, runtime close isolation and no automatic installation-failure loop");
    }
    private static final class TailView extends View {
        boolean failRestore;
        TailView(Activity activity) { super(activity); }
        @Override public void setAlpha(float value) {
            if (failRestore) throw new IllegalStateException("Explicit tail restore fixture");
            super.setAlpha(value);
        }
    }
    private static void ledgerTailCompletion() throws Exception {
        for (boolean failTail : new boolean[]{false, true})
            try (FloatingInstallerChecks.Session session = new FloatingInstallerChecks.Session();
                 RecoveryControl control = new RecoveryControl(session)) {
                Tree tree = new Tree(); resume(session.app, tree.activity);
                session.set(FOOTER, true); control.drainMain();
                Object previous = FloatingInstallerChecks.owner(session.contexts.get(FOOTER), "FloatingChatFooter");
                FloatingMutationLedger ledger = (FloatingMutationLedger) field(previous, "mutations");
                List<TailView> retained = new ArrayList<>();
                main(() -> {
                    for (int index = 0; index < 80; index++) {
                        TailView view = new TailView(tree.activity); retained.add(view);
                        ledger.mutate(view, () -> { view.setAlpha(.2f); return Unit.INSTANCE; });
                    }
                });
                session.values.put(FloatingChatFooterSettings.SIDE_MARGIN.id(), 22); session.apply();
                // Run the first queued Footer cleanup without its ledger continuation. 80 captures
                // exceed CLEAN_BATCH, so the owning Footer must still remain incomplete here.
                List<Runnable> firstBatch = Handler.snapshot();
                check(!firstBatch.isEmpty(), "Worker queued the Footer's first cleanup");
                main(() -> { for (Runnable task : firstBatch) { new Handler(Looper.getMainLooper()).removeCallbacks(task); task.run(); } });
                check(!ledger.cleanupComplete() && !((DeferredCleanup) previous).cleanupComplete() && control.requests.get() == 0,
                    "A completed first slice does not release the Footer before later ledger batches");
                if (failTail) {
                    @SuppressWarnings("unchecked") Map<Object, Object> captures = (Map<Object, Object>) field(ledger, "captures");
                    // Only the still-pending tail receives the platform setter failure.
                    for (TailView view : retained) if (captures.containsKey(view)) view.failRestore = true;
                }
                control.drainMain();
                if (failTail) {
                    check(!ledger.cleanupComplete() && !((DeferredCleanup) previous).cleanupComplete() && control.requests.get() == 0,
                        "A failed tail never completes or notifies its deferred Footer owner");
                    for (TailView view : retained) view.failRestore = false;
                    resume(session.app, tree.activity); control.settle(); control.drainMain();
                }
                session.enabled(FOOTER); control.drainMain();
                check(ledger.cleanupComplete() && ((DeferredCleanup) previous).cleanupComplete() && margin(tree.footer) == 22,
                    "Final successful ledger batch automatically finalizes and reinstalls its owning Footer");
                check(control.requests.get() == (failTail ? 2 : 1), "Ledger completion emits exactly one recovery notification");
                for (View view : retained) check(view.getAlpha() == 1f, "Every retained tail view restores its native alpha");
                session.set(FOOTER, false); control.drainMain(); cases++;
            }
        System.out.println("PASS bounded ledger tail recovery: 80 extra captures, continuation-only finalization, failed tail retained and explicit retry");
    }
    private static void reinstallationAndLateCallbacks() throws Exception {
        try (FloatingInstallerChecks.Session session = new FloatingInstallerChecks.Session()) {
            HostRecoverySignals signals = runtime(session.app);
            Tree tree = new Tree(); resume(session.app, tree.activity);
            session.set(FOOTER, true); session.enabled(FOOTER); drain();
            FeatureContext previousContext = session.contexts.get(FOOTER);
            Object previous = FloatingInstallerChecks.owner(previousContext, "FloatingChatFooter");
            check(states(previous).size() == 1 && margin(tree.footer) == 12, "Initial cached chat generation installed");

            // Reconfigure every persisted Footer field at once. Registry first retires the old
            // generation; after its main-thread cleanup, apply creates exactly one new owner.
            session.values.put(FloatingChatFooterSettings.PANEL_ABOVE.id(), false);
            session.values.put(FloatingChatFooterSettings.CORNER_RADIUS.id(), 7);
            session.values.put(FloatingChatFooterSettings.SIDE_MARGIN.id(), 23);
            session.values.put(FloatingChatFooterSettings.BOTTOM_GAP.id(), 17);
            session.values.put(FloatingChatFooterSettings.ELEVATION.id(), 13);
            session.apply();
            check(!((com.nice.mm.core.lifecycle.DeferredCleanup) previous).cleanupComplete(),
                "Worker invalidates old generation before queued UI cleanup");
            drain();
            check(((com.nice.mm.core.lifecycle.DeferredCleanup) previous).cleanupComplete(), "Old generation cleanup completes before retry");
            session.apply(); session.enabled(FOOTER);
            Object current = FloatingInstallerChecks.owner(session.contexts.get(FOOTER), "FloatingChatFooter");
            List<Runnable> queued = Handler.snapshot();
            check(current != previous, "Changed six-field snapshot receives a new production owner");
            drain();
            check(states(current).size() == 1 && margin(tree.footer) == 23,
                "New generation re-adopts the same attached cached chat with changed side margin");
            check(tree.footer.attaches.size() == 1 && tree.footer.layouts.size() == 1,
                "Configuration reinstallation does not duplicate listeners");


            int before = states(current).size();
            session.set(FOOTER, false); drain();
            main(() -> queued.forEach(Runnable::run));
            check(states(current).isEmpty() && before == 1 && tree.footer.attaches.isEmpty(),
                "Captured bootstrap delivered after close cannot mutate or retain the retired generation");
            check(session.app.lifecycle.size() == 1, "Only runtime recovery remains registered after feature close");
            signals.close();
            cases++;
        }
        System.out.println("PASS configuration reinstall: all six settings, cached chat re-adoption, one listener set, stale bootstrap ignored");
    }
    private static void registrationAndQueueFailures() throws Exception {
        // registerActivityLifecycleCallbacks may add, then throw. The owned adapter retries its
        // unregister debt and prevents installation from leaving hooks or a half-installed state.
        try (FloatingInstallerChecks.Session session = new FloatingInstallerChecks.Session()) {
            HostRecoverySignals signals = runtime(session.app);
            Tree tree = new Tree(); resume(session.app, tree.activity);
            session.app.failRegisterAfterAdd = true;
            session.set(FOOTER, true);
            check("FAILED".equals(session.registry.states().get(FOOTER)), "Partial platform registration fails closed");
            check(session.app.lifecycle.size() == 1 && FloatingInstallerChecks.hooks.isEmpty(),
                "Partial registration rollback removes the failed callback and all native hooks");
            session.app.failRegisterAfterAdd = false;
            drain(); // Installation rollback's deferred UI owner must finish before retry.
            session.apply(); session.enabled(FOOTER); drain();
            Object owner = FloatingInstallerChecks.owner(session.contexts.get(FOOTER), "FloatingChatFooter");
            check(states(owner).size() == 1, "A later install retries cleanly after partial registration");
            session.disableAll(); signals.close(); cases++;
        }
        // Rejected bootstrap is a real install failure, not a silently armed recovery owner.
        try (FloatingInstallerChecks.Session session = new FloatingInstallerChecks.Session()) {
            HostRecoverySignals signals = runtime(session.app);
            Tree tree = new Tree(); resume(session.app, tree.activity);
            Handler.rejecting = true;
            session.set(FOOTER, true);
            Handler.rejecting = false;
            check("FAILED".equals(session.registry.states().get(FOOTER)), "Main-queue rejection fails the current install");
            check(session.app.lifecycle.size() == 1 && FloatingInstallerChecks.hooks.isEmpty(),
                "Rejected bootstrap unregisters partial owner and rolls back hooks");
            session.apply(); // The formerly rejected cleanup can now enter the main queue.
            check("FAILED".equals(session.registry.states().get(FOOTER)), "Old UI owner stays charged until its queued cleanup exits");
            drain();
            session.apply(); session.enabled(FOOTER); drain();
            Object owner = FloatingInstallerChecks.owner(session.contexts.get(FOOTER), "FloatingChatFooter");
            check(states(owner).size() == 1, "Queue rejection is retryable on a later control apply");
            session.disableAll(); signals.close(); cases++;
        }
        System.out.println("PASS recovery failure rollback: register-after-add failure and rejected bootstrap retry without leaked hooks");
    }
    private static void unregisterRetry() throws Exception {
        try (FloatingInstallerChecks.Session session = new FloatingInstallerChecks.Session()) {
            HostRecoverySignals signals = runtime(session.app);
            Tree tree = new Tree(); resume(session.app, tree.activity);
            session.set(FOOTER, true); session.enabled(FOOTER); drain();
            Object recovery = FloatingInstallerChecks.owner(session.contexts.get(FOOTER), "FloatingFooterRecovery");
            session.app.failUnregister = true;
            session.set(FOOTER, false);
            check("FAILED".equals(session.registry.states().get(FOOTER)) &&
                    ((com.nice.mm.core.lifecycle.DeferredCleanup) recovery).cleanupComplete() == false,
                "Unregister failure leaves its owned resource and budget charged");
            check(session.app.lifecycle.size() == 2 && session.handles().used(FOOTER) > 0,
                "Failed unregister retains callback and feature handle reservation");
            session.app.failUnregister = false; drain(); session.apply();
            check("DISABLED".equals(session.registry.states().get(FOOTER)) && session.app.lifecycle.size() == 1,
                "Next control event retries unregister and releases old generation");
            check(tree.footer.attaches.isEmpty() && tree.footer.layouts.isEmpty(),
                "Footer UI cleanup proceeds independently and is complete after retry");
            signals.close(); cases++;
        }
        System.out.println("PASS unregister retry: callback and budget remain owned through failure; next registry apply releases both");
    }
    private static void boundedDiscovery() throws Exception {
        for (int count : new int[]{32, 33}) try (FloatingInstallerChecks.Session session = new FloatingInstallerChecks.Session()) {
            HostRecoverySignals signals = runtime(session.app);
            Activity activity = new Activity();
            ViewGroup decor = (ViewGroup) activity.getWindow().getDecorView();
            for (int i = 0; i < count; i++) {
                ChatFooter footer = new ChatFooter(activity, null);
                footer.setLayoutParams(new FrameLayout.LayoutParams(100, 40));
                decor.addView(footer, footer.getLayoutParams());
            }
            resume(session.app, activity);
            session.set(FOOTER, true); session.enabled(FOOTER); drain();
            Object owner = FloatingInstallerChecks.owner(session.contexts.get(FOOTER), "FloatingChatFooter");
            if (count == 32) {
                check(states(owner).size() == 32 && session.errors.isEmpty(), "Exact 32 Footer target boundary is accepted atomically");
            } else {
                check(states(owner).isEmpty() && session.errors.size() == 1,
                    "33rd Footer refuses complete discovery batch and mutates no prefix");
            }
            session.disableAll(); signals.close(); cases++;
        }
        for (int nodes : new int[]{1024, 1025}) try (FloatingInstallerChecks.Session session = new FloatingInstallerChecks.Session()) {
            HostRecoverySignals signals = runtime(session.app);
            Activity activity = new Activity(); ViewGroup decor = (ViewGroup) activity.getWindow().getDecorView();
            LinearLayout branch = new LinearLayout(activity); decor.addView(branch, new FrameLayout.LayoutParams(100, 100));
            ChatFooter footer = new ChatFooter(activity, null); footer.setLayoutParams(new FrameLayout.LayoutParams(100, 40));
            branch.addView(footer, footer.getLayoutParams());
            for (int i = 0; i < nodes - 3; i++) branch.addView(new View(activity), new LinearLayout.LayoutParams(1, 1));
            check(nodes == countNodes(decor), "Constructed exact node fixture boundary");
            resume(session.app, activity); session.set(FOOTER, true); session.enabled(FOOTER); drain();
            if (nodes == 1024) check(states(FloatingInstallerChecks.owner(session.contexts.get(FOOTER), "FloatingChatFooter")).size() == 1 && session.errors.isEmpty(),
                "Exact 1024 discovered-node boundary is accepted");
            else check(states(FloatingInstallerChecks.owner(session.contexts.get(FOOTER), "FloatingChatFooter")).isEmpty() && session.errors.size() == 1,
                "1025th node refuses the batch before callback");
            session.disableAll(); signals.close(); cases++;
        }
        System.out.println("PASS recovery discovery bounds: 32/33 targets and 1024/1025 nodes");
    }
    private static int countNodes(View root) {
        int count = 0; ArrayDeque<View> queue = new ArrayDeque<>(); queue.add(root);
        while (!queue.isEmpty()) { View next = queue.remove(); count++; if (next instanceof ViewGroup group)
            for (int i = 0; i < group.getChildCount(); i++) queue.add(group.getChildAt(i)); }
        return count;
    }
    public static void main(String[] args) throws Exception {
        check(Looper.myLooper() == null, "Registry and installers run on the control worker");
        lifecycleOrder(); reinstallationAndLateCallbacks(); automaticCompletionRecovery();
        failedCleanupAndInstallRetry(); ledgerTailCompletion();
        registrationAndQueueFailures(); unregisterRetry(); boundedDiscovery();
        System.out.println("PASS actual Footer recovery through FeatureRegistry: scenarios=" + cases);
    }
}
