package com.nice.mm.runtime;

import android.app.Activity;
import android.content.pm.ApplicationInfo;
import android.content.res.AssetManager;
import android.graphics.Canvas;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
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
import com.nice.mm.runtime.host.voice.FloatingVoiceBallet;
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

    static void awaitArt(Session s, View view) throws Throwable {
        long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(5);
        do {
            s.pump();
            onUi(view::fixtureLayout);
            if (view.getWidth() == 104 && view.getHeight() == 130) return;
            Thread.sleep(2);
        } while (System.nanoTime() < deadline);
        throw new AssertionError("No floating character after load: " + s.errors);
    }
    static void figureOnly(Canvas canvas) {
        check(canvas.meshes.size() == 6 && canvas.arrows == 0 && canvas.lines == 2 && canvas.crossLines == 2
                && canvas.circles.size() == 2 && canvas.badgeX == 90 && canvas.badgeY == 14,
                "Only the character and the close badge are drawn");
        for (var circle : canvas.circles) check(circle[0] == 90 && circle[1] == 14, "No floating play disk");
    }
    static void iconRim(Canvas canvas) {
        check(canvas.circles.size() == 7 && canvas.gradients == 0, "Raised icon and close badge");
        var shadow = canvas.circles.get(0);
        var light = canvas.circles.get(2);
        check(shadow[1] > 26 && light[0] < 26 && light[1] < 26, "Upper-left light and dropped shadow");
        for (int i = 0; i < 5; i++) {
            var circle = canvas.circles.get(i);
            check(Math.abs(circle[0] - 26) + circle[2] <= 26 && Math.abs(circle[1] - 26) + circle[2] <= 26,
                    "Rim is inside the icon");
        }
    }
    static void exercise(Path file) throws Throwable {
        try (var s = new Session(false)) {
            setup(s);
            s.values.put(PREVIEW + ".enabled", true);
            s.values.put(TAP + ".enabled", true);
            configure(s);
            for (int round = 0; round < 26; round++) {
                // Original lifecycle matrix, then close each style while playing and paused.
                boolean ballet = round >= 20 ? (round - 20) % 3 == 2 : round >= 16;
                boolean capsule = !ballet && (round >= 20 ? (round - 20) % 3 == 1 : round % 2 == 1);
                String style = ballet ? "ballet" : capsule ? "capsule" : "icon";
                int buttonX = ballet ? 52 : 22, buttonY = ballet ? 50 : 20;
                int closeX = ballet ? 90 : capsule ? 179 : 42, closeY = ballet ? 14 : capsule ? 26 : 10;
                var source = new Activity();
                var root = window(source);
                ForwardPickerChecks.Client client;
                if (round % 4 < 2) client = preview(s, 10000 + round, source);
                else {
                    var row = new View(source);
                    row.setTag(new ps());
                    client = open(row, message(10000 + round, "friend"));
                    client.action(ForwardPickerProtocol.VOICE_PREVIEW, 0);
                }
                awaitVoice(s, client, 0);
                check(client.pages.get(0).getBoolean(ForwardPickerProtocol.FLOAT_CONTROL), "Preview supports handoff");
                s.values.put(FLOAT, true);
                s.values.putAll(VoicePlaybackTakeoverSettings.styleUpdate(style));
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
                if (ballet) awaitArt(s, view);
                check(view.getWidth() == (ballet ? 104 : capsule ? 198 : 52), "Chosen style has its own width");
                var playing = new Canvas();
                view.draw(playing);
                check(playing.arrows == 0 && playing.lines == (ballet ? 2 : 4 + (capsule ? 2 : 0)) && view.frames == (capsule || ballet ? 1 : 0),
                        "Only the playing capsule and ballet animate");
                check(playing.depth == 0 && playing.crossLines == 2 && playing.badgeX == closeX && playing.badgeY == closeY,
                        "Drawn close badge matches the target");
                if (ballet) {
                    figureOnly(playing);
                    check(view.floatingFrame != null, "One outstanding frame");
                    gesture(view, 19, 111, 19, 111, false);
                    gesture(view, 52, 50, 52, 50, true);
                    check(player.getPlaying() && media.pauses == 0, "No hidden button; cancelled tap stays inert");
                    view.draw(new Canvas());
                    check(view.frames == 1, "Duplicate invalidation coalesced");
                    var frame = view.floatingFrame; view.floatingFrame = null; frame.run();
                    view.draw(new Canvas());
                    check(view.frames == 2, "Animation continues while playing");
                }
                if (!ballet && !capsule) iconRim(playing);
                if (capsule) check(playing.circles.size() == 3, "Capsule has thumb and badge, no icon rim");
                gesture(view, closeX, closeY, closeX, closeY, true);
                check(!media.released && player.getPlaying(), "Cancelled close is inert");
                if (capsule) check(playing.gradients == 1 && playing.clock.equals("0:01 / 0:02"), "Gradient, elapsed and total");
                gesture(view, closeX, closeY, -500, 1100, false);
                int bottom = ballet ? 638 : 716;
                check(view.getX() == 0 && view.getY() == bottom && player.getPlaying(), "Drag from badge clamps without closing or toggling");
                if (ballet) gesture(view, 52, 55, 141, 3, false);
                else gesture(view, 15, 40, 104, -12, false);
                check(view.getX() == 89 && view.getY() == bottom - 52 && player.getPlaying(), "No snapping on release");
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
                gesture(view, buttonX, buttonY, buttonX + 1, buttonY, false);
                var paused = new Canvas();
                int frames = view.frames;
                view.draw(paused);
                check(!player.getPlaying() && paused.arrows == (ballet ? 0 : 1) && view.floatingFrame == null && view.frames == frames && paused.gradients == (capsule ? 1 : 0),
                        "Only standard styles draw Play; pause cancels frames");
                if (ballet) {
                    figureOnly(paused);
                    gesture(view, 19, 111, 19, 111, false);
                    gesture(view, 8, 8, 8, 8, false);
                    check(!player.getPlaying() && media.pauses == 1 && player.getPosition() == 1100,
                            "Transparent space cannot resume playback or reset the cursor");
                } else if (!capsule) iconRim(paused);
                if (capsule) {
                    gesture(view, 80, 19, 107, 19, true);
                    check(media.position == 1100, "Cancelled scrub is not committed");
                    gesture(view, 80, 19, 107, 19, false);
                    check(media.position == 1160 && !player.getPlaying() && view.getX() == 89, "Seek is independent of drag and playback");
                }
                gesture(view, buttonX, buttonY, buttonX, buttonY, false);
                check(player.getPlaying(), "Resume from control");
                if (ballet) {
                    check(media.position == 1100 && media.speed == 1.5f && media.starts == 1 && !media.released,
                            "Resume on the same player, at the same position and speed");
                    media.position = 1630;
                    gesture(view, 55, 55, 55, 55, false);
                    check(!player.getPlaying() && player.getPosition() == 1630, "Second pause samples the new position");
                    view.draw(new Canvas());
                    gesture(view, 55, 120, 55, 120, false);
                    check(player.getPlaying() && media.position == 1630, "The visible foot also resumes playback");
                    view.draw(new Canvas());
                }
                int decoded = BitmapFactory.decoded;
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
                check(decoded == BitmapFactory.decoded, "Window migration reuses textures");
                gesture(view, closeX, closeY, closeX, closeY, false);
                check(view.floatingFrame == null && !media.released && player.getPlaying(), "Old window cannot close the new control");
                // Relative placement divides and rescales by the available span. Allow one float ULP.
                check(Math.abs(migrated.getX() - 89f) <= Math.ulp(89f) &&
                        Math.abs(migrated.getY() - (bottom - 52)) <= Math.ulp((float) bottom - 52),
                        "Position survives an Activity change: " + migrated.getX() + "," + migrated.getY());
                if (round == 1 || round == 2) {
                    BitmapFactory.release = new java.util.concurrent.CountDownLatch(1);
                    BitmapFactory.entered = new java.util.concurrent.CountDownLatch(1);
                    try {
                        s.values.putAll(VoicePlaybackTakeoverSettings.styleUpdate("ballet"));
                        configure(s);
                        check(BitmapFactory.entered.await(4, java.util.concurrent.TimeUnit.SECONDS), "Background load entered");
                        onUi(migrated::fixtureLayout);
                        check(migrated.getWidth() == 52 && player.getPlaying(), "Still usable during loading");
                        var fallback = new Canvas();
                        migrated.draw(fallback);
                        check(fallback.circles.size() == 2 && fallback.lines == 4, "No raised rim on loading fallback");
                        s.values.putAll(VoicePlaybackTakeoverSettings.styleUpdate("capsule"));
                        configure(s);
                        if (round == 2) {
                            s.values.putAll(VoicePlaybackTakeoverSettings.styleUpdate("ballet"));
                            configure(s);
                        }
                    } finally {
                        BitmapFactory.release.countDown();
                        BitmapFactory.entered = null;
                    }
                    if (round == 2) awaitArt(s, migrated);
                    s.pump();
                    onUi(migrated::fixtureLayout);
                    check(migrated.getWidth() == (round == 2 ? 104 : 198) && BitmapFactory.decoded == decoded + 7,
                            "A stale load cannot restore a cancelled style, the same request coalesces");
                }
                if (round == 0) {
                    s.values.putAll(VoicePlaybackTakeoverSettings.styleUpdate("ballet"));
                    configure(s);
                    awaitArt(s, migrated);
                    migrated.draw(new Canvas());
                    check(migrated.getWidth() == 104 && migrated.floatingFrame != null, "Live switch to ballet");
                    s.values.putAll(VoicePlaybackTakeoverSettings.styleUpdate("capsule"));
                    configure(s);
                    onUi(migrated::fixtureLayout);
                    check(destination.getChildCount() == 1 && migrated.getWidth() == 198 && migrated.floatingFrame == null && player.getPlaying(),
                            "Restyle reuses the same view and player");
                }
                if (round >= 20) {
                    if (round >= 23) gesture(migrated, buttonX, buttonY, buttonX, buttonY, false);
                    check(player.getPlaying() == (round < 23), "Expected state before close");
                    migrated.draw(new Canvas());
                    gesture(migrated, closeX, closeY, closeX, closeY, false);
                    check(media.released && migrated.floatingFrame == null && destination.getChildCount() == 0,
                            "Close releases player and frame, removes control");
                    check(VoicePlaybackTakeoverSettings.floatingIn(s.values) && style.equals(VoicePlaybackTakeoverSettings.styleIn(s.values)),
                            "Close leaves all playback preferences unchanged");
                    enabled(s, TAP); enabled(s, PREVIEW);
                } else if (round % 4 == 0) onUi(media::completePlayback);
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

    static void incompleteHandoffs(Path file, Class<? extends java.io.IOException> artError) throws Throwable {
        try (var s = new Session(false)) {
            setup(s);
            s.values.put(PREVIEW + ".enabled", true);
            s.values.put(TAP + ".enabled", true);
            s.values.put(FLOAT, true);
            configure(s);
            for (int i = 0; i < 4; i++) {
                if (i == 3) {
                    s.values.putAll(VoicePlaybackTakeoverSettings.styleUpdate("ballet"));
                    configure(s);
                }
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
                if (i >= 2) {
                    check(!player.getPlaying() && root.getChildCount() == 1, "Paused handoff stays paused");
                    var button = root.getChildAt(0);
                    if (i == 3 && artError != null) {
                        s.pump(); onUi(button::fixtureLayout);
                        check(button.getWidth() == 52 && s.errors.size() == 1 && artError.isInstance(s.errors.get(0)),
                                "Failed art leaves a usable icon and one expected error: " + s.errors);
                        s.errors.clear();
                    }
                    if (i == 3 && artError == null) {
                        awaitArt(s, button);
                        button.draw(new Canvas());
                        gesture(button, 52, 50, 52, 50, false);
                    } else gesture(button, 18, 18, 18, 18, false);
                    check(player.getPlaying(), "Previously idle preview can be started from the floating control");
                    if (i == 2) {
                        onUi(() -> check(button.performAccessibilityAction(
                                android.view.accessibility.AccessibilityNodeInfo.ACTION_DISMISS, null),
                                "Accessible dismiss accepted"));
                        Handler.drain();
                    } else {
                        s.values.put(PREVIEW + ".enabled", false);
                        configure(s);
                    }
                } else {
                    check(root.getChildCount() == 0, "A stale revision or missing attach reply cannot publish a view");
                    Handler.expire();
                }
                check(root.getChildCount() == 0 && media.released && s.errors.isEmpty(),
                        "Rejected revision, pre-attach completion and parent close retire playback");
            }
        }
    }
    private static void writeArchive(Path archive, String entry, byte[] content) throws java.io.IOException {
        try (var zip = new java.util.zip.ZipOutputStream(Files.newOutputStream(archive, java.nio.file.StandardOpenOption.CREATE_NEW))) {
            zip.putNextEntry(new java.util.zip.ZipEntry(entry));
            zip.write(content);
        }
    }
    private static void readTruncated(byte[] bytes) throws java.io.IOException {
        FloatingVoiceBallet.read(new java.io.ByteArrayInputStream(bytes, 0, bytes.length - 1), false);
    }
    public static void main(String[] args) throws Throwable {
        Path clip = Files.writeString(Path.of(System.getProperty("nice.install.files"), "floating.amr"), "#!AMR\nfixture");
        wb0.b.voicePath = clip.toString();
        if (args.length == 1) {
            String entry = "assets/" + FloatingVoiceBallet.ASSET;
            check(FloatingVoiceBallet.class.getResource("/" + entry) == null, "No loader asset");
            Path archive = clip.resolveSibling("module.zip");
            check(archive.equals(Path.of(System.getProperty("nice.install.source"))), "Isolated test path");
            try {
                byte[] art = Files.readAllBytes(Path.of(args[0]));
                writeArchive(archive, entry, art);
                incompleteHandoffs(clip, null);
                check(AssetManager.opens == 0, "Readable module archive needs no package lookup");
                AssetManager.asset = Path.of(args[0]);
                // Keep the archive readable so this exercises the API failure, not a missing file.
                ApplicationInfo.unsupportedModulePath = true;
                try { incompleteHandoffs(clip, null); }
                finally { ApplicationInfo.unsupportedModulePath = false; }
                check(AssetManager.opens == 1, "Unsupported module path recovered through Nice assets");
                Files.delete(archive);
                incompleteHandoffs(clip, null);
                check(AssetManager.opens == 2, "Stale module path recovered through Nice assets");
                writeArchive(archive, "assets/unrelated", new byte[0]);
                incompleteHandoffs(clip, null);
                check(AssetManager.opens == 3, "Readable ZIP without an art entry uses Nice assets once");
                Files.delete(archive);
                // A valid package asset is still available. A broken NVB must not be hidden by it.
                writeArchive(archive, entry, java.util.Arrays.copyOf(art, 3));
                incompleteHandoffs(clip, java.io.EOFException.class);
                check(AssetManager.opens == 3, "Truncated NVB is a decoder error, not a path failure");
                Files.delete(archive);
                AssetManager.asset = archive;
                incompleteHandoffs(clip, java.nio.file.NoSuchFileException.class);
                check(AssetManager.opens == 4, "No retry loop when both sources are missing");
            } finally { wb0.b.voicePath = ""; Files.deleteIfExists(clip); }
            System.out.println("PASS DEX-only loader: valid archive, stale/unsupported path and absent entry recovery, corrupt NVB rejection, missing resources and icon playback");
            return;
        }
        byte[] bytes;
        try (var in = FloatingVoiceBallet.class.getResourceAsStream("/assets/" + FloatingVoiceBallet.ASSET)) {
            bytes = java.util.Objects.requireNonNull(in).readAllBytes();
        }
        var ballet = FloatingVoiceBallet.read(new java.io.ByteArrayInputStream(bytes), false);
        int samples = Bitmap.samples;
        var card = FloatingVoiceBallet.read(new java.io.ByteArrayInputStream(bytes), true);
        var idle = new Canvas();
        card.draw(idle, false, 500);
        figureOnly(idle);
        int decoded = BitmapFactory.decoded;
        var poses = new java.util.HashSet<Integer>();
        for (int i = 0; i <= 130; i++) {
            var play = new Canvas(); var rest = new Canvas();
            ballet.draw(play, true, i * 40L);
            ballet.draw(rest, false, i * 40L);
            figureOnly(play);
            figureOnly(rest);
            check(java.util.Arrays.deepEquals(idle.meshes.toArray(), rest.meshes.toArray()), "Pause always returns to card pose");
            if (i == 130 || i == 0) check(java.util.Arrays.deepEquals(idle.meshes.toArray(), play.meshes.toArray()), "Seamless loop");
            poses.add(java.util.Arrays.deepHashCode(play.meshes.toArray()));
        }
        check(samples > 0 && Bitmap.samples == samples, "No pixel sampling in preview or frame draws");
        check(poses.size() == 130 && BitmapFactory.decoded == decoded, "All 130 poses; no per-frame decoding");
        try {
            readTruncated(bytes);
            throw new AssertionError("Truncated mesh accepted");
        } catch (java.io.EOFException expected) { /* no partial animation */ }
        try { exercise(clip); incompleteHandoffs(clip, null); }
        finally { wb0.b.voicePath = ""; Files.deleteIfExists(clip); }
        System.out.println("PASS 26 preview/tap handoffs, figure-only resume and standalone icon rim, three styles, six close gestures, resting and moving ballet, drag/seek/cancel, paused draw, foreground migration, completion/error/off, stale revision, missing attach and paused handoff");
    }
}
