package com.nice.mm.runtime;

import android.app.Activity;
import android.graphics.Canvas;
import android.media.MediaPlayer;
import android.os.Handler;
import android.os.ParcelFileDescriptor;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import com.nice.mm.FloatingVoiceSession;
import com.nice.mm.ForwardVoicePlayer;
import com.nice.mm.core.feature.VoicePlaybackTakeoverSettings;
import com.nice.mm.runtime.config.ForwardPickerProtocol;
import com.nice.mm.runtime.host.voice.VoicePreviewRuntime;
import com.tencent.mm.ui.chatting.viewitems.ps;
import java.nio.file.Files;
import java.nio.file.Path;
import static com.nice.mm.runtime.ForwardChecks.*;
import static com.nice.mm.runtime.VoiceExtensionRuntimeChecks.*;
import static com.nice.mm.runtime.VoicePlaybackChecks.*;

/** Production Java/Kotlin and transport protocol, with Android and WeChat API bodies supplied by the fixtures. */
public final class FloatingVoiceChecks {
    private static final String FLOAT = VoicePlaybackTakeoverSettings.FLOATING.id();
    private static final String STYLE = VoicePlaybackTakeoverSettings.STYLE.id();

    static ViewGroup window(Activity activity) {
        var root = new ViewGroup(activity);
        root.width = 400;
        root.height = 800;
        activity.window.decor = root;
        return root;
    }

    static void configure(Session s) {
        s.apply();
        VoicePreviewRuntime.configure(s.values);
        Handler.drain();
    }

    static void gesture(View view, float x, float y, float endX, float endY, boolean cancel) throws Throwable {
        onUi(() -> {
            view.onTouchEvent(new MotionEvent(0, 0, x, y));
            view.onTouchEvent(new MotionEvent(2, 50, endX, endY));
            view.onTouchEvent(new MotionEvent(cancel ? 3 : 1, 100, endX, endY));
        });
        Handler.drain();
    }

    static void exercise(Path file) throws Throwable {
        try (var s = new Session(false)) {
            setup(s);
            s.values.put(PREVIEW + ".enabled", true);
            s.values.put(TAP + ".enabled", true);
            configure(s);
            for (int round = 0; round < 20; round++) {
                boolean capsule = round % 2 == 1;
                var source = new Activity();
                var root = window(source);
                ForwardPickerChecks.Client client;
                if (round % 4 < 2) client = preview(s, 10000 + round, source);
                else {
                    // A panel opened by a tap can enable floating during this same preview.
                    s.values.put(FLOAT, false);
                    configure(s);
                    var row = new View(source);
                    row.setTag(new ps());
                    client = open(row, message(10000 + round, "friend"));
                    client.action(ForwardPickerProtocol.VOICE_PREVIEW, 0);
                }
                awaitVoice(s, client, 0);
                check(client.pages.get(0).getBoolean(ForwardPickerProtocol.FLOAT_CONTROL), "Preview supports handoff");
                s.values.put(FLOAT, true);
                s.values.put(STYLE, capsule ? "capsule" : "icon");
                if (round != 0) configure(s);
                check(client.dismissed == 0, "Editing style does not tear down either open panel");
                var previous = MediaPlayer.last;
                var player = new ForwardVoicePlayer();
                onUi(() -> player.load(ParcelFileDescriptor.open(file.toFile(), ParcelFileDescriptor.MODE_READ_ONLY), 2320, false));
                var media = ForwardVoicePlayerChecks.ready(previous);
                onUi(() -> {
                    player.selectRate(1.5f);
                    player.toggle();
                    media.position = 1100;
                    check(FloatingVoiceSession.Companion.transfer(player, client.remote, 0), "Handoff sent");
                });
                client.action(ForwardPickerProtocol.DISMISS, 0);
                if (round == 0) {
                    check(root.getChildCount() == 0, "Wait for host configuration before display");
                    configure(s);
                }
                check(root.getChildCount() == 1 && !media.released && media.pauses == 0 && media.speedStarts == 1,
                        "The same player and speed survive panel dismissal");
                var view = root.getChildAt(0);
                check(view.getWidth() == (capsule ? 198 : 52), "Chosen style has its own width");
                var playing = new Canvas();
                view.draw(playing);
                check(playing.arrows == 0 && playing.lines >= 2 && view.frames == (capsule ? 1 : 0), "Only the playing capsule animates");
                if (capsule) check(playing.gradients == 1 && playing.clock.equals("0:01 / 0:02"), "Gradient, elapsed and total");
                gesture(view, 12, 12, -500, 1100, false);
                check(view.getX() == 0 && view.getY() == 716 && player.getPlaying(), "Clamp both shapes, suppress accidental toggle");
                gesture(view, 15, 40, 104, -12, false);
                check(view.getX() == 89 && view.getY() == 664 && player.getPlaying(), "No snapping on release");
                int reads = root.frameReads;
                onUi(() -> {
                    for (var listener : view.getViewTreeObserver().global) listener.onGlobalLayout();
                    view.onTouchEvent(new MotionEvent(0, 0, 20, 20));
                    view.onTouchEvent(new MotionEvent(5, 10, 20, 20));
                    view.onTouchEvent(new MotionEvent(1, 15, 20, 20));
                });
                Handler.drain();
                check(player.getPlaying() && root.frameReads == reads && view.getX() == 89,
                        "A second pointer cancels the tap and an unchanged chat layout does not reread the frame");
                gesture(view, 22, 20, 23, 20, false);
                var paused = new Canvas();
                int frames = view.frames;
                view.draw(paused);
                check(!player.getPlaying() && paused.arrows == 1 && view.frames == frames && paused.gradients == (capsule ? 1 : 0),
                        "Pause shows Play and stops scheduling frames");
                if (capsule) {
                    gesture(view, 80, 19, 117, 19, true);
                    check(media.position == 1100, "Cancelled scrub is not committed");
                    gesture(view, 80, 19, 117, 19, false);
                    check(media.position == 1160 && !player.getPlaying() && view.getX() == 89, "Seek is independent of drag and playback");
                }
                gesture(view, 22, 20, 22, 20, false);
                check(player.getPlaying(), "Resume from control");
                var other = new Activity();
                var destination = window(other);
                onUi(() -> s.app.lifecycle.forEach(callback -> {
                    callback.onActivityPaused(source);
                    callback.onActivityResumed(other);
                    callback.onActivityStopped(source);
                    callback.onActivityDestroyed(source);
                }));
                check(root.getChildCount() == 0 && destination.getChildCount() == 1 && player.getPlaying(), "One foreground WeChat decor");
                var migrated = destination.getChildAt(0);
                // Relative placement divides and rescales by the available span. Allow one float ULP.
                check(Math.abs(migrated.getX() - 89f) <= Math.ulp(89f) &&
                        Math.abs(migrated.getY() - 664f) <= Math.ulp(664f),
                        "Position survives an Activity change: " + migrated.getX() + "," + migrated.getY());
                if (round == 0) {
                    s.values.put(STYLE, "capsule");
                    configure(s);
                    onUi(migrated::fixtureLayout);
                    check(destination.getChildCount() == 1 && migrated.getWidth() == 198 && player.getPlaying(),
                            "Restyle reuses the same view and player");
                }
                if (round % 4 == 0) onUi(media::completePlayback);
                else if (round % 4 == 1) onUi(media::failPlayback);
                else if (round % 4 == 2) {
                    s.values.put(FLOAT, false);
                    configure(s);
                    enabled(s, TAP);
                } else if (round == 3) {
                    switchTo(s, TAP, false);
                    enabled(s, PREVIEW);
                    check(media.released && destination.getChildCount() == 0, "Tap owner retirement closes the floating player");
                    switchTo(s, TAP, true);
                    configure(s);
                } else {
                    onUi(() -> s.app.lifecycle.forEach(callback -> {
                        callback.onActivityPaused(other);
                        callback.onActivityStopped(other);
                    }));
                    Handler.drain();
                    check(!player.getPlaying() && destination.getChildCount() == 0, "No window or sound outside WeChat");
                    if (round == 7) {
                        onUi(() -> s.app.lifecycle.forEach(callback -> callback.onActivityDestroyed(other)));
                        Handler.drain();
                        check(media.released, "Destroying the last paused window releases the player");
                    }
                    switchTo(s, PREVIEW, false);
                    check(Boolean.TRUE.equals(s.values.get(FLOAT)), "Master off preserves floating preferences");
                    switchTo(s, PREVIEW, true);
                    configure(s);
                }
                Handler.drain();
                check(media.released && destination.getChildCount() == 0 && view.getViewTreeObserver().global.isEmpty(),
                        "Completion, failure and switch-off release control and playback");
                onUi(view::performClick);
                check(!player.getPlaying() && s.errors.isEmpty(), "Late click cannot restart playback");
            }
        }
    }

    static void incompleteHandoffs(Path file) throws Throwable {
        try (var s = new Session(false)) {
            setup(s);
            s.values.put(PREVIEW + ".enabled", true);
            s.values.put(TAP + ".enabled", true);
            s.values.put(FLOAT, true);
            configure(s);
            for (int i = 0; i < 3; i++) {
                var source = new Activity();
                var root = window(source);
                var client = preview(s, 12000 + i, source);
                awaitVoice(s, client, 0);
                var previous = MediaPlayer.last;
                var player = new ForwardVoicePlayer();
                onUi(() -> player.load(ParcelFileDescriptor.open(file.toFile(), ParcelFileDescriptor.MODE_READ_ONLY), 2320, false));
                var media = ForwardVoicePlayerChecks.ready(previous);
                int revision = i == 0 ? 7 : 0;
                onUi(() -> check(FloatingVoiceSession.Companion.transfer(player, client.remote, revision), "Transfer offered"));
                if (i == 1) onUi(media::completePlayback);
                client.action(ForwardPickerProtocol.DISMISS, 0);
                if (i == 2) {
                    check(!player.getPlaying() && root.getChildCount() == 1, "Paused handoff stays paused");
                    var button = root.getChildAt(0);
                    gesture(button, 18, 18, 18, 18, false);
                    check(player.getPlaying(), "Previously idle preview can be started from the floating control");
                    s.values.put(PREVIEW + ".enabled", false);
                    configure(s);
                } else {
                    check(root.getChildCount() == 0, "A stale revision or missing attach reply cannot publish a view");
                    Handler.expire();
                }
                check(root.getChildCount() == 0 && media.released && s.errors.isEmpty(),
                        "Rejected revision, pre-attach completion and parent close retire playback");
            }
        }
    }
    public static void main(String[] args) throws Throwable {
        Path clip = Files.writeString(Path.of(System.getProperty("nice.install.files"), "floating.amr"), "#!AMR\nfixture");
        wb0.b.voicePath = clip.toString();
        try { exercise(clip); incompleteHandoffs(clip); }
        finally { wb0.b.voicePath = ""; Files.deleteIfExists(clip); }
        System.out.println("PASS 20 preview/tap handoffs, two styles, drag/seek/cancel, paused draw, foreground migration, completion/error/off, stale revision, missing attach and paused handoff");
    }
}
