package com.nice.mm.runtime.host.monet;

import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.WindowManagerImpl;
import com.nice.mm.core.feature.MonetPalette;
import com.nice.mm.core.feature.MonetSettings;
import com.tencent.mm.pluginsdk.ui.tools.ChattingRecyclerView;
import com.tencent.mm.ui.widget.MMNeat7extView;
import static com.nice.mm.runtime.host.monet.MonetRuntimeChecks.check;
import static com.nice.mm.runtime.host.monet.MonetRuntimeChecks.color;

/** Production lifecycle probes. Android dispatch/HWUI remain explicit JVM doubles. */
public final class MonetTransitionLifecycleChecks {
    private static final int NATIVE = 0xffededed;
    private static final int BUBBLE = 0xff95ec69;
    private static final MonetPalette PALETTE = MonetPalette.custom(0xff6750a4, false);
    private interface Probe { void run() throws Throwable; }

    public static void main(String[] args) throws Throwable {
        String[] names = {"unrelated-stopped", "own-window-config", "attached-exit", "resume-recording"};
        Probe[] probes = {MonetTransitionLifecycleChecks::unrelatedStopped,
                MonetTransitionLifecycleChecks::ownWindowConfiguration,
                MonetTransitionLifecycleChecks::attachedExit,
                MonetTransitionLifecycleChecks::resumeRecording};
        int failed = 0;
        for (int i = 0; i < names.length; i++) {
            if (args.length != 0 && !names[i].equals(args[0])) continue;
            try { probes[i].run(); System.out.println("PASS lifecycle " + names[i]); }
            catch (AssertionError failure) {
                failed++;
                System.out.println("FAIL lifecycle " + names[i] + ": " + failure.getMessage());
            }
        }
        check(failed == 0, "lifecycle failed groups=" + failed);
    }

    private static void settings(MonetRuntimeChecks.Case c) {
        c.configuration.put(MonetSettings.SOURCE.id(), MonetSettings.CUSTOM);
        c.configuration.put(MonetSettings.MODE.id(), MonetSettings.LIGHT);
        c.configuration.put(MonetSettings.SEED.id(), "#6750A4");
    }

    private static void unrelatedStopped() {
        try (var c = new MonetRuntimeChecks.Case()) {
            settings(c); c.enable(); c.app.resume(c.activity); c.pump();
            var profile = new com.tencent.mm.plugin.profile.ui.ContactInfoUI(c.app);
            var root = (ViewGroup) profile.getWindow().getDecorView();
            root.setBackground(new ColorDrawable(NATIVE));
            c.app.resume(profile); c.pump();
            check(color(root) != NATIVE, "control profile was themed");
            c.app.stop(profile); c.pump();
            check(color(root) == NATIVE && root.fixtureLayoutWatches() == 0, "ordinary stopped control is native");
            int resumes = c.app.resumeCount;
            new com.tencent.mm.ui.ha().p0(NATIVE); c.pump();
            System.out.printf("stopped profile after unrelated ha.p0: bg=%08x watches=%d resumes=%d/%d%n",
                    color(root), root.fixtureLayoutWatches(), c.app.resumeCount, resumes);
            check(color(root) == NATIVE && root.fixtureLayoutWatches() == 0 && c.app.resumeCount == resumes,
                    "another page's native chrome callback must not reactivate a stopped Activity");
            var chat = new ChattingRecyclerView(c.activity); chat.setId(0x7f0a0f67); c.root.addView(chat);
            chat.setBackground(new ColorDrawable(NATIVE)); c.pump();
            check(color(root) == NATIVE && root.fixtureLayoutWatches() == 0,
                    "another chat's background write must not reactivate the stopped profile");
            new com.tencent.mm.ui.chatting.component.v2().A0(NATIVE); c.pump();
            check(color(root) == NATIVE && root.fixtureLayoutWatches() == 0,
                    "another chat's fallback must not reactivate the stopped profile");
            try {
                var replacement = new android.view.Window(profile);
                var field = android.app.Activity.class.getDeclaredField("window"); field.setAccessible(true); field.set(profile, replacement);
                var newRoot = (ViewGroup) replacement.getDecorView();
                newRoot.setBackground(new ColorDrawable(NATIVE)); c.pump();
                check(color(newRoot) == NATIVE && newRoot.fixtureLayoutWatches() == 0,
                        "a general background write after Decor replacement must preserve the Activity's stopped state");
                c.app.resume(profile); c.pump();
                check(color(newRoot) != NATIVE && newRoot.fixtureLayoutWatches() == 1,
                        "the replacement Decor activates only on its own authoritative return");
            } catch (ReflectiveOperationException failure) { throw new AssertionError(failure); }
        }
    }

    private static void ownWindowConfiguration() {
        try (var c = new MonetRuntimeChecks.Case()) {
            settings(c); c.enable(); c.app.resume(c.activity); c.pump();
            int expected = color(c.root);
            var profile = new com.tencent.mm.plugin.profile.ui.ContactInfoUI(c.app);
            var profileRoot = (ViewGroup) profile.getWindow().getDecorView();
            profileRoot.setBackground(new ColorDrawable(NATIVE));
            c.app.resume(profile); c.pump(); c.app.stop(profile); c.pump();
            c.app.stop(c.activity); c.pump();
            c.activity.nativeWindowChange = () -> c.root.fixtureReplaceBackground(new ColorDrawable(NATIVE));
            int resumes = c.app.resumeCount;
            c.app.activityMultiWindow(c.activity, false); c.pump();
            System.out.printf("own stopped-visible config: bg=%08x watches=%d other=%08x%n",
                    color(c.root), c.root.fixtureLayoutWatches(), color(profileRoot));
            check(color(c.root) == expected && c.root.fixtureLayoutWatches() == 1,
                    "successful own visible multi-window callback must repaint without fabricated start/resume");
            for (int cycle = 0; cycle < 24; cycle++) {
                c.app.stop(c.activity); c.pump();
                c.app.activityMultiWindow(c.activity, cycle % 2 == 0); c.pump();
                check(color(c.root) == expected && c.root.fixtureLayoutWatches() == 1,
                        "24 own-window stop/config transitions retain exact window activation: " + cycle);
                check(c.app.resumeCount == resumes && color(profileRoot) == NATIVE && profileRoot.fixtureLayoutWatches() == 0,
                        "own window callback must not reactivate an unrelated stopped page: " + cycle);
            }
            c.app.stop(c.activity); c.pump(); c.root.setVisibility(View.GONE);
            c.app.activityMultiWindow(c.activity, false); c.pump();
            check(color(c.root) == NATIVE && c.root.fixtureLayoutWatches() == 0,
                    "a hidden stopped own window must not be activated by configuration alone");
            c.root.setVisibility(View.VISIBLE); c.app.resume(c.activity); c.pump();
        }
    }

    private static void attachedExit() {
        for (boolean destroyed : new boolean[]{false, true}) for (boolean foreignWrite : new boolean[]{false, true})
                try (var c = new MonetRuntimeChecks.Case()) {
            settings(c); c.enable(); c.app.resume(c.activity); c.pump();
            int expected = color(c.root);
            c.activity.finishing = true;
            if (destroyed) {
                c.activity.destroyed = true;
                for (var callback : java.util.List.copyOf(c.app.lifecycles)) callback.onActivityDestroyed(c.activity);
            } else c.app.stop(c.activity);
            // Allow the main looper to run while native window removal/exit rendering is deferred.
            Handler.drain(); c.root.getViewTreeObserver().draw();
            System.out.printf("attached exit destroyed=%s: attached=%s shown=%s bg=%08x tags=%d%n",
                    destroyed, c.root.isAttachedToWindow(), c.root.isShown(), color(c.root), c.root.tags());
            check(c.root.isAttachedToWindow() && color(c.root) == expected,
                    "finishing/destroyed attached exit must retain its painted colors until native detach");
            check(Handler.pending() == 0, "waiting for native removal must not poll or post repeated retirement frames");
            var incoming = new com.tencent.mm.plugin.profile.ui.ContactInfoUI(c.app);
            var incomingRoot = (ViewGroup) incoming.getWindow().getDecorView();
            incomingRoot.setBackground(new ColorDrawable(NATIVE));
            c.app.start(incoming); c.app.resume(incoming); c.pump();
            check(color(c.root) == expected && color(incomingRoot) != NATIVE,
                    "registering the entering page must keep the still attached exit owner for native removal");
            if (foreignWrite) c.root.fixtureReplaceBackground(new ColorDrawable(0xff123456));
            new WindowManagerImpl(c.activity.getWindow()).removeView(c.root); Handler.drain();
            check(!c.root.isAttachedToWindow() && color(c.root) == (foreignWrite ? 0xff123456 : NATIVE) && c.root.tags() == 0,
                    "successful native removal compare-restores deferred state without overwriting host replacement");
            check(color(incomingRoot) != NATIVE, "exit removal may not release the entering page's state");
        }
    }

    private static void resumeRecording() {
        try (var c = new MonetRuntimeChecks.Case()) {
            settings(c);
            var translated = new ViewGroup(c.activity); c.root.addView(translated);
            var list = new ChattingRecyclerView(c.activity); list.setId(0x7f0a0f67); translated.addView(list);
            var row = new MMNeat7extView(c.activity); row.setId(0x7f0a0f77);
            var nativeShape = new GradientDrawable(); nativeShape.setCornerRadius(4); nativeShape.setColor(BUBBLE);
            row.setBackground(nativeShape); row.setTextColor(0xff000000); list.addView(row);
            c.enable(); c.app.resume(c.activity); list.onLayout(false, 0, 0, 100, 100); c.pump();
            check(fill(row) == PALETTE.color(MonetPalette.Role.BUBBLE_OUTGOING), "control chat was themed");
            var observer = c.root.getViewTreeObserver();
            for (int cycle = 0; cycle < 24; cycle++) {
                c.app.stop(c.activity); c.pump();
                translated.fixtureOffscreen = true; list.fixtureOffscreen = true; row.fixtureOffscreen = true;
                c.app.resume(c.activity); c.resources.awaitTasks(); Handler.drain(); observer.draw();
                int recorded = fill(row);
                // Same attached row: no new bind, attach, native layout or scroll is fabricated.
                translated.fixtureOffscreen = false; list.fixtureOffscreen = false; row.fixtureOffscreen = false;
                observer.draw();
                if (cycle == 0) System.out.printf("resume off-window recording=%08x revealed=%08x tags=%d%n", recorded, fill(row), row.tags());
                check(recorded == PALETTE.color(MonetPalette.Role.BUBBLE_OUTGOING)
                        && fill(row) == recorded && row.getCurrentTextColor() == PALETTE.color(MonetPalette.Role.ON_BUBBLE_OUTGOING),
                        "same attached chat retains verified list identity across stop/resume recording: " + cycle);
                check(Handler.pending() == 0 && ViewTreeObserver.pending() == 0, "resumed entry must not leave recolor polling");
            }
            int reads = row.fixtureBackgroundReads + row.fixtureVisibleRectReads;
            for (int frame = 0; frame < 120; frame++) observer.draw();
            check(row.fixtureBackgroundReads + row.fixtureVisibleRectReads == reads,
                    "120 stable frames after resumed recording do not rescan rows");
        }
    }

    private static int fill(MMNeat7extView view) {
        return ((GradientDrawable)view.getBackground()).getColor().getDefaultColor();
    }
}
