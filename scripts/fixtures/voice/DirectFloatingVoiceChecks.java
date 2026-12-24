package com.nice.mm.runtime;

import android.app.Activity;
import android.content.Context;
import android.media.MediaPlayer;
import android.os.Handler;
import android.os.ParcelFileDescriptor;
import android.view.View;
import com.nice.mm.core.feature.VoicePlaybackTakeoverSettings;
import com.nice.mm.runtime.config.ForwardPickerProtocol;
import com.tencent.mm.storage.e9;
import com.tencent.mm.ui.chatting.viewitems.bq;
import com.tencent.mm.ui.chatting.viewitems.iq;
import com.tencent.mm.ui.chatting.viewitems.ps;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import static com.nice.mm.runtime.FloatingVoiceChecks.*;
import static com.nice.mm.runtime.ForwardChecks.*;
import static com.nice.mm.runtime.ForwardSharedChecks.dispatch;
import static com.nice.mm.runtime.PaymentInstallationBudgetChecks.nativeHooks;
import static com.nice.mm.runtime.VoiceExtensionRuntimeChecks.*;
import static com.nice.mm.runtime.VoicePlaybackChecks.*;

/** Exercise the installed tap hook, local player and decor without starting a Nice Activity. */
public final class DirectFloatingVoiceChecks {
    private static final String FLOATING = VoicePlaybackTakeoverSettings.FLOATING.id();
    private static final String SHAPE = VoicePlaybackTakeoverSettings.STYLE.id();
    private static int nativeCalls;
    private static long lastNative;

    public static boolean retry(Object owner, View row, gk5.d chat, e9 voice) {
        try {
            var target = method(owner.getClass());
            if (!nativeHooks.containsKey(target)) return true;
            return (Boolean) dispatch(target, owner, new Object[]{row, chat, voice}, args -> {
                nativeCalls++;
                lastNative = voice.field_msgId;
                return true;
            });
        } catch (Throwable failure) { throw new AssertionError(failure); }
    }

    private static final class Bubble {
        final Object owner;
        final gk5.d chat = new gk5.d();
        final View row;
        final e9 voice;
        Bubble(Activity activity, long id) {
            owner = id % 2 == 0 ? new bq() : new iq();
            voice = message(id, "friend");
            voice.field_isSend = (int) (id % 2);
            row = new View(activity);
            row.setTag(new ps(voice));
        }
        void tap() throws Throwable {
            var intent = Context.launched;
            int calls = nativeCalls;
            onUi(() -> check(retry(owner, row, chat, voice), "Tap returns handled"));
            check(intent == Context.launched && calls == nativeCalls, "No panel launch or simultaneous native call");
        }
    }

    private static void until(Session s, BooleanSupplier done) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (!done.getAsBoolean()) {
            s.pump();
            check(System.nanoTime() < deadline, "Missing tap result: " + s.errors);
            if (!done.getAsBoolean()) Thread.sleep(1);
        }
    }
    private static MediaPlayer preparing(Session s, Bubble bubble) throws Throwable {
        var previous = MediaPlayer.last;
        bubble.tap();
        until(s, () -> MediaPlayer.last != previous && MediaPlayer.last.prepareCalls == 1);
        var media = MediaPlayer.last;
        check(media.starts == 0 && !media.descriptor.valid(), "Read-only source released before playback");
        return media;
    }
    private static void enable(Session s) {
        s.values.put(PREVIEW + ".enabled", true);
        s.values.put(TAP + ".enabled", true);
        s.values.put(FLOATING, true);
        configure(s);
        enabled(s, PREVIEW);
        enabled(s, TAP);
    }
    private static void playback() throws Throwable {
        try (var s = new Session(false)) {
            setup(s);
            for (int i = 0; i < 20; i++) {
                boolean wide = i % 2 != 0;
                s.values.put(SHAPE, wide ? "capsule" : "icon");
                enable(s);
                var activity = new Activity();
                var root = window(activity);
                var intent = Context.launched;
                var media = preparing(s, new Bubble(activity, 15000 + i));
                onUi(media::completePreparation);
                Handler.drain();
                check(Context.launched == intent && nativeCalls == 0 && root.getChildCount() == 1 && media.starts == 1,
                        "A single local player starts without a preview or native play");
                var view = root.getChildAt(0);
                check(view.getWidth() == (wide ? 198 : 52), "Direct tap respects the selected control");
                gesture(view, 20, 21, 20, 21, false);
                check(media.pauses == 1, "Direct pause");
                if (wide) {
                    gesture(view, 80, 19, 117, 19, false);
                    check(media.position == 1160, "Seek the actual direct player");
                }
                gesture(view, 20, 21, 20, 21, false);
                check(media.starts == 2, "Resume existing player");
                if (i == 0) {
                    s.values.put(SHAPE, "capsule");
                    configure(s);
                    onUi(view::fixtureLayout);
                    check(view.getWidth() == 198 && !media.released, "Change style in place");
                    var menu = preview(s, 16000, activity);
                    awaitVoice(s, menu, 0);
                    check(Context.launched != intent && menu.pages.get(0).getBoolean("previewOnly") &&
                            menu.voiceStates.stream().anyMatch(b -> b.getParcelable("audio") != null),
                            "Long press still opens the full preview while all switches are enabled");
                    menu.action(ForwardPickerProtocol.DISMISS, 0);
                } else if (i % 5 == 1) onUi(media::completePlayback);
                else if (i % 5 == 2) onUi(media::failPlayback);
                else if (i % 5 == 3) {
                    s.values.put(FLOATING, false);
                    configure(s);
                    enabled(s, TAP);
                    var client = open(new Bubble(activity, 18001).row, message(18001, "friend"));
                    client.action(ForwardPickerProtocol.DISMISS, 0);
                } else if (i % 5 == 4) switchTo(s, TAP, false);
                else {
                    onUi(() -> s.app.lifecycle.forEach(listener -> {
                        listener.onActivityPaused(activity);
                        listener.onActivityStopped(activity);
                    }));
                    check(media.pauses == 2 && root.getChildCount() == 0, "Leaving WeChat pauses and detaches direct playback");
                    switchTo(s, PREVIEW, false);
                }
                Handler.drain();
                check(media.released && root.getChildCount() == 0 && nativeCalls == 0, "No playback restart after retirement");
                switchTo(s, i % 2 == 0 ? TAP : PREVIEW, false);
                switchTo(s, i % 2 == 0 ? PREVIEW : TAP, false);
                check(charged(s, "cacheBytes", TAP) == 0 && ParcelFileDescriptor.opened.get() == 0 && s.errors.isEmpty(),
                        "Both close orders release all direct resources: " + s.errors);
            }
        }
    }

    private static void failures(Path clip) throws Throwable {
        try (var s = new Session(false)) {
            setup(s);
            enable(s);
            var activity = new Activity();
            var root = window(activity);
            var intent = Context.launched;
            var bubble = new Bubble(activity, 19000);
            wb0.b.voicePath = "";
            bubble.tap();
            until(s, () -> nativeCalls > 0);
            check(lastNative == 19000 && nativeCalls == 1, "Missing file retries the same native row exactly once");
            wb0.b.voicePath = clip.toString();
            var broken = preparing(s, bubble);
            onUi(broken::failPlayback);
            onUi(broken::completePreparation);
            check(nativeCalls == 2 && broken.released && broken.starts == 0, "Late prepare after error cannot restart playback");
            var timed = preparing(s, bubble);
            Handler.expire();
            check(timed.released && nativeCalls == 3, "No prepared callback releases and retries once");
            var unattached = preparing(s, bubble);
            activity.window.decor = new View(activity);
            onUi(unattached::completePreparation);
            activity.window.decor = root;
            check(unattached.released && unattached.starts == 0 && nativeCalls == 4 && lastNative == 19000,
                    "Do not start audio if the control cannot be attached: retry only this row");
            var detached = preparing(s, bubble);
            bubble.row.attached = false;
            onUi(detached::failPlayback);
            bubble.row.attached = true;
            check(detached.released && nativeCalls == 4, "Detached rows must not be replayed");
            var recycled = preparing(s, bubble);
            bubble.row.setTag(new ps(message(19001, "friend")));
            onUi(recycled::failPlayback);
            check(recycled.released && nativeCalls == 4, "A rebound row is never retried");
            var pending = preparing(s, new Bubble(activity, 19002));
            onUi(() -> s.app.lifecycle.forEach(it -> it.onActivityPaused(activity)));
            onUi(pending::completePreparation);
            check(pending.released && pending.starts == 0, "Never start after leaving a loading window");
            onUi(() -> s.app.lifecycle.forEach(it -> it.onActivityResumed(activity)));
            var switched = preparing(s, new Bubble(activity, 19003));
            s.values.put(FLOATING, false);
            configure(s);
            onUi(switched::completePreparation);
            check(switched.released && switched.starts == 0, "Switching off cancels preparation");
            enable(s);
            var old = preparing(s, new Bubble(activity, 19004));
            var latest = preparing(s, new Bubble(activity, 19005));
            onUi(old::completePreparation);
            onUi(latest::completePreparation);
            check(old.released && old.starts == 0 && latest.starts == 1 && root.getChildCount() == 1, "Late callback isolated");
            var next = preparing(s, new Bubble(activity, 19006));
            check(latest.released && root.getChildCount() == 0, "Next tap retires current audio and decor");
            onUi(latest::completePlayback);
            onUi(next::completePreparation);
            check(!next.released && next.starts == 1 && root.getChildCount() == 1, "Stale completion leaves replacement intact");
            onUi(next::completePlayback);
            var prior = preparing(s, new Bubble(activity, 19007));
            var recoveries = new java.util.concurrent.atomic.AtomicInteger();
            s.services.setRecovery(recoveries::incrementAndGet);
            String account = b41.y1.current;
            try {
                b41.y1.current = "other-fixture-account";
                onUi(prior::completePreparation);
                check(prior.released && prior.starts == 0 && recoveries.get() == 1,
                        "Account mismatch requests reinstallation without late playback");
            } finally { b41.y1.current = account; }
            check(nativeCalls == 4 && root.getChildCount() == 0 && Context.launched == intent,
                    "No extra retries, orphan controls or preview flashes");
            java.lang.ref.Reference.reachabilityFence(bubble);
        }
    }

    private static void burst(Path clip) throws Throwable {
        nativeCalls = 0;
        var second = Files.writeString(clip.resolveSibling("second.dat"), "ID3second-audio");
        wb0.b.paths.put("second", second.toString());
        try (var s = new Session(false)) {
            setup(s);
            enable(s);
            var activity = new Activity();
            var root = window(activity);
            var intent = Context.launched;
            var previous = MediaPlayer.last;
            var last = new Bubble(activity, 20001);
            last.voice.field_imgPath = "second";
            wb0.b.entered = new CountDownLatch(1);
            wb0.b.release = new CountDownLatch(1);
            try {
                new Bubble(activity, 19900).tap();
                check(wb0.b.entered.await(3, TimeUnit.SECONDS), "Blocked lookup holds the worker slot");
                for (int i = 1; i < 20; i++) new Bubble(activity, 19900 + i).tap();
                last.tap();
            } finally { wb0.b.release.countDown(); }
            until(s, () -> MediaPlayer.last != previous && MediaPlayer.last.prepareCalls == 1);
            var media = MediaPlayer.last;
            onUi(media::completePreparation);
            check(java.util.Arrays.equals(media.header, new byte[]{73,68,51}) && media.starts == 1 &&
                    root.getChildCount() == 1 && Context.launched == intent && nativeCalls == 0,
                    "Only the newest source plays after a burst, without native calls or previews");
            media.failRelease = true;
            switchTo(s, TAP, false);
            check(!s.errors.isEmpty() && charged(s, "cacheBytes", TAP) == VoicePlaybackTakeoverSettings.STATE_BYTES,
                    "Failed MediaPlayer release keeps the owner charged");
            media.failRelease = false;
            switchTo(s, TAP, false);
            check(media.released && charged(s, "cacheBytes", TAP) == 0, "Release retry returns the reservation");
            enable(s);
            wb0.b.entered = new CountDownLatch(1);
            wb0.b.release = new CountDownLatch(1);
            try {
                last.tap();
                check(wb0.b.entered.await(3, TimeUnit.SECONDS), "Direct worker entered");
                switchTo(s, PREVIEW, false);
                check(charged(s, "cacheBytes", TAP) == VoicePlaybackTakeoverSettings.STATE_BYTES, "Worker still owns the slot");
                switchTo(s, PREVIEW, true);
                check(!"ENABLED".equals(s.registry.states().get(TAP)), "No cross-generation overlap");
            } finally { wb0.b.release.countDown(); }
            s.pump();
            switchTo(s, PREVIEW, true);
            enabled(s, TAP);
            check(root.getChildCount() == 0 && Context.launched == intent && nativeCalls == 0 &&
                    ParcelFileDescriptor.opened.get() == 0, "Late conversion cannot revive a closed session");
        } finally {
            wb0.b.entered = null;
            wb0.b.release = null;
            wb0.b.paths.clear();
            Files.deleteIfExists(second);
        }
    }

    public static void main(String[] args) throws Throwable {
        var clip = Files.writeString(Path.of(System.getProperty("nice.install.files"), "tap.dat"), "#!AMR\nfixture");
        wb0.b.voicePath = clip.toString();
        try { playback(); failures(clip); burst(clip); }
        finally { wb0.b.voicePath = ""; Files.deleteIfExists(clip); }
        System.out.println("PASS 20 direct tap cycles, no preview, long press, styles, seek, off, retry, stale callbacks, burst and cleanup");
    }
}
