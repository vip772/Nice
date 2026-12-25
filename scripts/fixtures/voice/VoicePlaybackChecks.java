package com.nice.mm.runtime;

import android.app.Activity;
import android.content.Context;
import android.os.Handler;
import android.os.ParcelFileDescriptor;
import android.view.View;
import com.nice.mm.core.feature.FeatureDefinitions;
import com.nice.mm.core.feature.VoicePlaybackTakeoverSettings;
import com.nice.mm.core.lifecycle.ResourceBudget;
import com.nice.mm.runtime.config.ForwardPickerProtocol;
import com.nice.mm.runtime.config.VoicePlaybackInfo;
import com.nice.mm.runtime.features.voice.VoicePreviewFeature;
import com.nice.mm.runtime.host.voice.VoicePlaybackAudio;
import com.tencent.mm.storage.e9;
import com.tencent.mm.ui.chatting.viewitems.bq;
import com.tencent.mm.ui.chatting.viewitems.iq;
import com.tencent.mm.ui.chatting.viewitems.ps;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import me.yun.silk.SilkCodec;
import kotlin.Unit;
import static com.nice.mm.runtime.ForwardChecks.*;
import static com.nice.mm.runtime.ForwardSharedChecks.dispatch;
import static com.nice.mm.runtime.PaymentInstallationBudgetChecks.*;
import static com.nice.mm.runtime.VoiceExtensionRuntimeChecks.*;

/** Production player/installer with explicit Android extractor, native codec and 3180 call boundaries. */
public final class VoicePlaybackChecks {
    static final String TAP = VoicePlaybackTakeoverSettings.ID;
    static void setup(Session s) {
        register(s);
        FeatureDefinitions.all().stream().filter(d -> d.id().equals(TAP)).forEach(d ->
                s.registry.register(d, c -> VoicePreviewFeature.install(c, s.app)));
    }
    static Method method(Class<?> owner) throws Exception {
        return owner.getDeclaredMethod("T", View.class, gk5.d.class, e9.class);
    }
    static void switchTo(Session s, String id, boolean enabled) {
        s.values.put(id + ".enabled", enabled);
        s.apply(); Handler.drain(); s.apply();
    }
    static void tap(Class<?> owner, View row, e9 voice, AtomicInteger original) throws Throwable {
        var target = method(owner);
        var receiver = owner.getDeclaredConstructor().newInstance();
        onUi(() -> {
            if (!nativeHooks.containsKey(target)) { original.incrementAndGet(); target.invoke(receiver, row, new gk5.d(), voice); return; }
            dispatch(target, receiver, new Object[]{row,new gk5.d(),voice}, argv -> {
                check(argv[0] == row && argv[2] == voice, "Native tap args unchanged");
                original.incrementAndGet(); return true;
            });
        });
    }
    static void runtime(Path root) throws Throwable {
        var clip = root.resolve("voice-with-neutral-extension.dat");
        Files.writeString(clip, "#!AMR\nfixture"); wb0.b.voicePath = clip.toString();
        try (var s = new Session(false)) {
            setup(s); s.apply();
            var row = new View(new Activity()); row.setTag(new ps());
            var voice = message(8100, "room@chatroom");
            voice.field_content = "fixture-sender:\n<voicemsg voicelength=\"500\" filename=\"voice\"/>";
            voice.field_createTime = 1764750060000L;
            var nativeCalls = new AtomicInteger();
            tap(bq.class, row, voice, nativeCalls);
            check(nativeCalls.get() == 1 && nativeHooks.isEmpty(), "Default off leaves native playback only");
            for (int round = 0; round < 20; round++) {
                boolean tapFirst = round % 2 == 0;
                switchTo(s, tapFirst ? TAP : PREVIEW, true);
                if (tapFirst) {
                    check(!nativeHooks.containsKey(method(bq.class)) && charged(s, "cacheBytes", TAP) == 0,
                            "Stored takeover alone cannot install or intercept");
                } else {
                    int calls = nativeCalls.get(); tap(bq.class, row, voice, nativeCalls);
                    check(nativeCalls.get() == calls + 1, "Menu-only must not intercept a bubble tap");
                }
                switchTo(s, tapFirst ? PREVIEW : TAP, true);
                enabled(s, TAP); enabled(s, PREVIEW);
                check(nativeHooks.containsKey(method(bq.class)) && nativeHooks.containsKey(method(iq.class)), "Exact incoming/outgoing targets");
                var menuWindow = preview(s, 8200 + round);
                awaitVoice(s, menuWindow, 0);
                check(menuWindow.voiceStates.stream().anyMatch(b -> b.getParcelable("audio") != null), "Menu still prepares when both switches are on");
                voice.field_isSend = tapFirst ? 0 : 1;
                var priorWindow = Context.launched;
                int calls = nativeCalls.get(); tap(tapFirst ? bq.class : iq.class, row, voice, nativeCalls);
                check(nativeCalls.get() == calls && Context.launched != priorWindow, "Accepted tap opens exactly one panel, without native playback");
                var client = new ForwardPickerChecks.Client(Context.launched);
                client.request(0);
                check(client.voiceStates.isEmpty() && client.pages.get(0).getBoolean("previewOnly"), "Wait for page readiness and use the no-send player");
                client.action(ForwardPickerProtocol.VOICE_PREVIEW, 0); awaitVoice(s, client, 0);
                check(menuWindow.dismissed == 0, "Opening playback does not release the menu's window");
                var state = client.voiceStates.stream().filter(b -> b.getParcelable("audio") != null).findFirst().orElseThrow(
                        () -> new AssertionError("Missing audio: " + client.voiceStates.stream()
                                .map(b -> b.getString("status")).toList() + "; runtime errors=" + s.errors));
                var info = VoicePlaybackInfo.read(state.getBundle("voiceInfo"));
                check(info.getFormat().equals("AMR-NB") && info.getActualMs() == 2320 && info.getDeclaredMs() == 500,
                        "Native format, actual and declared are separate; milliseconds never guessed as seconds");
                check(info.getBytes() == Files.size(clip) && info.getSentAt() == voice.field_createTime &&
                        info.getSender().equals(tapFirst ? "fixture-sender" : "fixture-account"), "Original file/record metadata");
                int states = client.voiceStates.size();
                client.action(ForwardPickerProtocol.VOICE_SEND, 0); s.pump();
                check(client.voiceStates.size() == states, "This panel cannot send");
                if (tapFirst) {
                    switchTo(s, PREVIEW, false);
                    check(menuWindow.dismissed == 1 && client.dismissed == 1 && nativeHooks.isEmpty(),
                            "Closing preview retires both windows and their hooks");
                    check(Boolean.TRUE.equals(s.values.get(TAP + ".enabled")), "Preview keeps the stored tap preference");
                    switchTo(s, PREVIEW, true); enabled(s, TAP);
                    switchTo(s, PREVIEW, false);
                }
                switchTo(s, TAP, false);
                check(client.dismissed == 1 && charged(s, "cacheBytes", TAP) == 0, "Switch off closes its window and releases only its owner");
                tap(bq.class, row, voice, nativeCalls);
                check(nativeCalls.get() == calls + 1, "Switch off restores native exactly once");
                if (!tapFirst) {
                    enabled(s, PREVIEW);
                    check(menuWindow.dismissed == 0, "Closing tap keeps menu's window");
                    int before = menuWindow.voiceStates.size();
                    menuWindow.action(ForwardPickerProtocol.VOICE_PREVIEW, 0); awaitVoice(s, menuWindow, before);
                    switchTo(s, PREVIEW, false);
                }
                check(nativeHooks.isEmpty() && ParcelFileDescriptor.opened.get() == 0 && s.errors.isEmpty(), "Both owners cleanly retired");
            }
            switchTo(s, PREVIEW, true); switchTo(s, TAP, true);
            var invalid = new View(new Activity()); // not the native voice tag
            int old = nativeCalls.get(); tap(iq.class, invalid, voice, nativeCalls);
            check(nativeCalls.get() == old + 1, "Unclaimed view passes through");
            switchTo(s, TAP, false);
        } finally { wb0.b.voicePath = ""; }
    }
    static ForwardPickerChecks.Client open(View row, e9 voice) throws Throwable {
        var prior = Context.launched;
        var nativeCalls = new AtomicInteger();
        tap(bq.class, row, voice, nativeCalls);
        check(Context.launched != prior && nativeCalls.get() == 0, "Active take over accepts this window");
        var client = new ForwardPickerChecks.Client(Context.launched);
        client.request(0);
        return client;
    }
    static void admissionAndRetirement(Path root) throws Throwable {
        for (int position = 1; position <= 2; position++) try (var s = new Session(false)) {
            setup(s); switchTo(s, PREVIEW, true);
            failAt = attempts + position;
            try { s.values.put(TAP + ".enabled", true); s.apply(); }
            finally { failAt = -1; }
            Handler.drain(); switchTo(s, TAP, false);
            check(!s.errors.isEmpty() && charged(s, "cacheBytes", TAP) == 0 && s.app.callbacks() == 1,
                    "Each failed tap installation rolls back its listener, state and partial hooks");
            check(!nativeHooks.containsKey(method(bq.class)) && !nativeHooks.containsKey(method(iq.class)), "No tap Hook survives rollback");
            enabled(s, PREVIEW);
        }
        try (var s = new Session(false)) {
            setup(s); switchTo(s, PREVIEW, true); s.services.setRecovery(() -> {});
            var bytes = (ResourceBudget) field(s.services, RuntimeServices.class, "cacheBytes");
            try (var held = bytes.reserve(TAP, 1)) {
                s.values.put(TAP + ".enabled", true); s.apply(); Handler.drain();
                check(!"ENABLED".equals(s.registry.states().get(TAP)) && !s.errors.isEmpty(), "Takeover refuses one-byte shortage");
                switchTo(s, TAP, false);
                check(bytes.used(TAP) == 1 && nativeHooks.size() == 2 && !nativeHooks.containsKey(method(bq.class)), "Failed admission cannot consume another reservation");
            }
            s.errors.clear(); switchTo(s, TAP, true); enabled(s, TAP);
            var clip = root.resolve("retriable.dat");
            var activity = new Activity(); var row = new View(activity); row.setTag(new ps());
            var voice = message(8900, "friend"); wb0.b.voicePath = clip.toString();
            var client = open(row, voice);
            client.action(ForwardPickerProtocol.VOICE_PREVIEW, 0); awaitVoice(s, client, 0);
            check(client.voiceStates.stream().anyMatch(b -> b.getString("status", "").contains("尚未下载")), "Missing original has actionable status");
            Files.writeString(clip, "#!AMR\nfixture");
            int before = client.voiceStates.size();
            client.action(ForwardPickerProtocol.VOICE_PREVIEW, 0); awaitVoice(s, client, before);
            check(client.voiceStates.get(client.voiceStates.size()-1).getParcelable("audio") != null, "Same window can retry after file arrives");
            wb0.b.entered = new CountDownLatch(1); wb0.b.release = new CountDownLatch(1);
            int past = client.voiceStates.size();
            client.action(ForwardPickerProtocol.VOICE_PREVIEW, 0);
            try {
                check(wb0.b.entered.await(3, TimeUnit.SECONDS), "Takeover work actually entered path lookup");
                onUi(() -> s.app.lifecycle.forEach(it -> it.onActivityDestroyed(activity)));
                check(client.dismissed == 1, "Only source Activity destruction dismisses this session");
                var oldTap = nativeHooks.get(method(bq.class));
                switchTo(s, TAP, false);
                check(bytes.used(TAP) == VoicePlaybackTakeoverSettings.STATE_BYTES, "Retired lane is charged until actual worker exit");
                s.values.put(TAP + ".enabled", true); s.apply(); Handler.drain();
                check(!"ENABLED".equals(s.registry.states().get(TAP)), "Old worker prevents overlapping same-owner generation");
                check(oldTap != null, "Retired work came from installed takeover");
            } finally { wb0.b.release.countDown(); }
            s.await(); Handler.drain(); s.apply(); Handler.drain(); s.apply(); enabled(s, TAP);
            client.action(ForwardPickerProtocol.VOICE_PREVIEW, 0);
            check(client.voiceStates.stream().skip(past).noneMatch(b -> b.getParcelable("audio") != null), "Destroyed window receives no late audio");
            wb0.b.entered = null; wb0.b.release = null;
            var next = new View(new Activity()); next.setTag(new ps());
            b41.y1.current = "updated-fixture-account";
            var nativeCalls = new AtomicInteger(); tap(bq.class, next, voice, nativeCalls);
            check(nativeCalls.get() == 1, "The old account cannot claim another tap");
            Handler.drain(); s.apply(); Handler.drain(); s.apply(); enabled(s, TAP);
            var fresh = open(next, voice); fresh.action(ForwardPickerProtocol.VOICE_PREVIEW, 0); awaitVoice(s, fresh, 0);
            check(fresh.voiceStates.stream().anyMatch(b -> b.getParcelable("audio") != null) && s.errors.isEmpty(), "New account gets a fresh result");
        } finally {
            if (wb0.b.release != null) wb0.b.release.countDown();
            wb0.b.release = null; wb0.b.entered = null; wb0.b.voicePath = ""; b41.y1.current = "fixture-account";
        }
    }
    static void hotTiming(Path root) throws Exception {
        Path clip = Files.write(root.resolve("warm.silk"), framedSilk(3, 40));
        var dir = root.resolve("warm-conversion");
        var cached = new VoicePlaybackAudio.Facts("SILK", 1600, 16000, 800);
        var first = new AtomicReference<VoicePlaybackAudio.Facts>();
        var audio = new VoicePlaybackAudio(dir.toFile(), () -> {
            check(first.get() == cached && !Files.exists(dir), "Warm snapshot before codec and compatibility copy");
            return new SilkCodec();
        });
        try (var fd = audio.prepare(clip.toFile(), () -> true, null, TAP, cached, facts -> {
            check(first.compareAndSet(null, facts), "One early snapshot"); return Unit.INSTANCE;
        }, facts -> Unit.INSTANCE)) {
            check(fd != null && first.get() == cached, "Warm timing still delivers audio");
        } finally { audio.cleanup(); }
    }
    static void awaitHeldResult(Session s) throws Exception {
        // TaskOwner removes a task before afterExit posts the result. Do not advance
        // the fake clock until the UI has actually registered the expiry.
        var delayed = (java.util.List<?>) field(null, Handler.class, "delayed");
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(4);
        while (delayed.isEmpty()) {
            s.pump();
            check(System.nanoTime() < end, "Missing expiry for unacknowledged audio");
            if (delayed.isEmpty()) Thread.sleep(1);
        }
        check(delayed.size() == 1 && ParcelFileDescriptor.opened.get() == 1, "One expiry and one pending FD");
    }
    static void firstFrame(Path root) throws Throwable {
        Path clip = root.resolve("timing.silk");
        int packets = 16242;
        Files.write(clip, framedSilk(3, packets));
        wb0.b.voicePath = clip.toString();
        try (var s = new Session(false)) {
            setup(s); switchTo(s, PREVIEW, true); switchTo(s, TAP, true);
            var row = new View(new Activity()); row.setTag(new ps());
            var voice = message(8311, "friend");
            voice.field_content = "<voicemsg voicelength=\"500\" filename=\"voice\"/>";
            voice.field_createTime = 1764750060000L;
            SilkCodec.timedPackets.set(0);
            int expectedPackets = 0;
            for (int round = 0; round < 4; round++) {
                if (round == 2) {
                    var time = Files.getLastModifiedTime(clip);
                    Path other = root.resolve("other.silk");
                    Files.write(other, framedSilk(2, packets));
                    Files.setLastModifiedTime(other, time);
                    Files.move(other, clip, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                }
                int frames = round < 2 ? 2 : 3;
                SilkCodec.frames = frames;
                SilkCodec.converting = new CountDownLatch(1);
                SilkCodec.finishConversion = new CountDownLatch(1);
                SilkCodec.conversions.set(0);
                var client = open(row, voice);
                try {
                    if (round == 1) client.action(ForwardPickerProtocol.VOICE_PREVIEW, 0);
                    check(SilkCodec.converting.await(4, TimeUnit.SECONDS), "One job starts without a preview round trip");
                    Handler.drain();
                    if (round != 1) {
                        client.action(ForwardPickerProtocol.VOICE_PREVIEW, 1);
                        check(client.voiceStates.isEmpty(), "No metadata is sent before the current page is ready");
                        client.action(ForwardPickerProtocol.VOICE_PREVIEW, 0);
                    }
                    client.action(ForwardPickerProtocol.VOICE_PREVIEW, 0);
                    var state = client.voiceStates.get(client.voiceStates.size()-1);
                    check(state.getBoolean("busy") && state.getParcelable("audio") == null, "Metadata before conversion, no early FD");
                    var info = VoicePlaybackInfo.read(state.getBundle("voiceInfo"));
                    int ms = packets * frames * 20;
                    check(info.getActualMs() == ms && info.getDeclaredMs() == 500 && info.getFormat().equals("SILK") &&
                            info.getSampleRate() == 16000 && info.getSilkBps() == packets * 4 * 8000 / ms &&
                            info.getBytes() == Files.size(clip) && info.getSender().equals("friend") &&
                            info.getSentAt() == voice.field_createTime, "Eight source facts before a blocked transcode: " + info);
                    if (round != 1) expectedPackets += packets;
                    check(SilkCodec.timedPackets.get() == expectedPackets, "Warm clock reused; replacement inode invalidated");
                    if (round == 2) Files.write(clip, framedSilk(2, packets+1));
                    if (round == 3) client.action(ForwardPickerProtocol.DISMISS, 0);
                } finally { SilkCodec.finishConversion.countDown(); }
                if (round == 3) {
                    s.pump();
                    check(client.voiceStates.stream().noneMatch(b -> b.getParcelable("audio") != null), "No late FD after close");
                } else {
                    awaitVoice(s, client, 0);
                    var last = client.voiceStates.get(client.voiceStates.size()-1);
                    if (round == 2) check(last.getParcelable("audio") == null && last.getString("status").contains("变化"),
                            "Changed source cannot deliver a stale FD");
                    else check(last.getParcelable("audio") != null && last.getInt("duration") == 46900 &&
                            VoicePlaybackInfo.read(last.getBundle("voiceInfo")).getActualMs() == packets * frames * 20,
                            "Playback uses its own clock; source duration stays stable");
                }
                check(SilkCodec.conversions.get() == 1 && ParcelFileDescriptor.opened.get() == 0, "Single job and no retained FD");
                if (round == 2) packets++;
            }
            SilkCodec.frames = 0;
            var fallback = open(row, message(8312, "friend"));
            awaitHeldResult(s);
            check(fallback.voiceStates.isEmpty() && ParcelFileDescriptor.opened.get() == 1, "Early result held for this page only");
            fallback.action(ForwardPickerProtocol.VOICE_PREVIEW, 0); awaitVoice(s, fallback, 0);
            check(VoicePlaybackInfo.read(fallback.voiceStates.get(0).getBundle("voiceInfo")).getActualMs() == 46900,
                    "Unmeasurable packet falls back to output, not packet count or label");
            var orphan = open(row, voice);
            awaitHeldResult(s); Handler.expire();
            check(orphan.dismissed == 1 && ParcelFileDescriptor.opened.get() == 0, "Unacknowledged result expires");
            System.out.println("PASS first frame: blocked long SILK, warm, replacement, mutation, dismissal, fallback, orphan");
        } finally {
            if (SilkCodec.finishConversion != null) SilkCodec.finishConversion.countDown();
            SilkCodec.finishConversion = null; SilkCodec.converting = null; SilkCodec.frames = 0; wb0.b.voicePath = "";
        }
    }
    static void codecFailureRecovery(Path root) throws Throwable {
        var clip = root.resolve("silk-link-recovery.data");
        byte[] original = framedSilk(0, 20);
        Files.write(clip, original);
        wb0.b.voicePath = clip.toString();
        try (var s = new Session(false)) {
            setup(s); switchTo(s, TAP, true); switchTo(s, PREVIEW, true);
            var row = new View(new Activity()); row.setTag(new ps());
            var voice = message(9001, "friend");
            SilkCodec.unavailable = true;
            var failing = open(row, voice);
            failing.action(ForwardPickerProtocol.VOICE_PREVIEW, 0); awaitVoice(s, failing, 0);
            var state = failing.voiceStates.get(failing.voiceStates.size() - 1);
            check(state.getString("status").equals("语音解码组件不可用") && state.getParcelable("audio") == null &&
                    VoicePlaybackInfo.read(state.getBundle("voiceInfo")).getFormat().equals("SILK"),
                    "A linking failure reports SILK and transfers no descriptor");
            check(s.errors.stream().anyMatch(UnsatisfiedLinkError.class::isInstance), "Linking failure remains observable");
            enabled(s, PREVIEW); enabled(s, TAP);
            SilkCodec.unavailable = false;
            var again = open(row, voice);
            check(failing.dismissed == 1, "Reopening retires only the previous panel");
            again.action(ForwardPickerProtocol.VOICE_PREVIEW, 0); awaitVoice(s, again, 0);
            check(again.voiceStates.stream().anyMatch(b -> b.getParcelable("audio") != null),
                    "A failed link does not poison later preparation");
            check(java.util.Arrays.equals(Files.readAllBytes(clip), original), "Source audio is never replaced");
        } finally { SilkCodec.unavailable = false; wb0.b.voicePath = ""; }
    }
    static byte[] framedSilk(int marker, int count) {
        var data = new java.io.ByteArrayOutputStream();
        if (marker != 0) data.write(marker);
        data.writeBytes("#!SILK_V3".getBytes(java.nio.charset.StandardCharsets.US_ASCII));
        for (int packet = 0; packet < count; packet++) data.writeBytes(new byte[]{4, 0, (byte)0x88, 0, 0, 0});
        return data.toByteArray();
    }
    static byte[] padded(byte[] base, int end, int zeros) {
        byte[] bytes = java.util.Arrays.copyOf(base, base.length + 2 + zeros);
        bytes[base.length] = (byte)end; bytes[base.length + 1] = (byte)(end >> 8);
        return bytes;
    }
    // Synthetic lengths, not message bytes. Match the observed aggregate packet and payload sizes.
    static byte[] receivedPackets() { return receivedPackets(189, 10331); }
    static byte[] receivedPackets(int count, int payload) {
        var data = new java.io.ByteArrayOutputStream();
        data.writeBytes(framedSilk(2, 0));
        for (int i = 0; i < count; i++) {
            int size = payload / count + (i < payload % count ? 1 : 0);
            data.write(size); data.write(0); data.write(0x88);
            data.writeBytes(new byte[size - 1]);
        }
        return data.toByteArray();
    }
    static byte[] repeatedEnd(byte[] clean) {
        // 61,438 zero bytes, a second little-endian end word and 11,254 more zeros.
        return padded(padded(clean, 0x8000, 61438), 0x8000, 11254);
    }
    static void rejectSilk(VoicePlaybackAudio audio, Path clip, String reason, byte[]... cases) throws Exception {
        for (var bad : cases) {
            Files.write(clip, bad);
            try {
                audio.prepare(clip.toFile(), () -> true, f -> Unit.INSTANCE);
                throw new AssertionError("Unexpected partial playback: " + reason);
            } catch (Exception e) {
                check(e instanceof VoicePlaybackAudio.Unavailable error && error.getNote().contains(reason),
                        "Expected refusal for " + reason + ", got " + e);
            } finally { audio.cleanup(); }
            check(audio.clean() && java.util.Arrays.equals(bad, Files.readAllBytes(clip)), "Bad input left intact");
        }
    }
    static void receivedSilk(Path root) throws Exception {
        var clip = root.resolve("received.amr");
        var dir = root.resolve("received-work");
        var expected = new AtomicReference<byte[]>();
        var calls = new AtomicInteger();
        var packetReads = new AtomicInteger();
        var audio = new VoicePlaybackAudio(dir.toFile(), () -> new SilkCodec() {
            public int packetFrames(byte[] packet, int length) { packetReads.incrementAndGet(); return 1; }
            public int silkToMp3(String path, String out, int hz) {
                calls.incrementAndGet();
                try {
                    check(!Path.of(path).equals(clip) && java.util.Arrays.equals(Files.readAllBytes(Path.of(path)), expected.get()),
                        "Only verified audio, not the tail or a second file, reaches JNI");
                    twoFiles(dir);
                } catch (Exception e) { throw new AssertionError(e); }
                return super.silkToMp3(path, out, hz);
            }
        });
        for (int marker : new int[]{2,3,0}) for (int end : new int[]{0x8000,0xffff,0}) {
            // Put both terminators INSIDE a real packet boundary too: no byte-pattern search.
            var base = marker == 2 ? receivedPackets() : framedSilk(marker, 189);
            int k = base.length - 4; base[k] = 0; base[k+1] = -128; base[k+2] = base[k+3] = -1;
            var clean = base.clone(); if (marker == 3) clean[0] = 2; expected.set(clean);
            byte[] input = padded(base, end, marker == 2 ? 20102 : 1025);
            if (marker == 2) check(input.length == 30823, "Full padded file length");
            Files.write(clip, input); packetReads.set(0);
            var early = new AtomicReference<VoicePlaybackAudio.Facts>();
            try (var fd = audio.prepare(clip.toFile(), () -> true, null, TAP, null,
                    f -> {early.set(f); return Unit.INSTANCE;}, f -> Unit.INSTANCE)) {
                var clock = early.get();
                check(fd != null && clock.getDuration() == 3780 && clock.getSampleRate() == 16000 &&
                        clock.getSilkBps() == (marker == 2 ? 21864 : 1600) && packetReads.get() == 189,
                        "No phantom frames or padded bitrate");
            } finally { audio.cleanup(); }
            check(!Files.exists(dir) && java.util.Arrays.equals(input, Files.readAllBytes(clip)), "Input immutable");
        }
        byte[] clean = receivedPackets(687, 38077), repeated = repeatedEnd(clean);
        check(repeated.length == 112157 && clean.length == 39461, "Aggregate received layout");
        expected.set(clean); packetReads.set(0); Files.write(clip, repeated);
        var timing = new AtomicReference<VoicePlaybackAudio.Facts>();
        try (var fd = audio.prepare(clip.toFile(), () -> true, null, TAP, null,
                f -> { timing.set(f); return Unit.INSTANCE; }, f -> Unit.INSTANCE)) {
            check(fd != null && packetReads.get() == 687 && timing.get().getDuration() == 13740 &&
                    timing.get().getSilkBps() == 38077 * 8000 / 13740, "Repeated end is neither frames nor payload");
        } finally { audio.cleanup(); }
        check(!Files.exists(dir) && java.util.Arrays.equals(repeated, Files.readAllBytes(clip)), "Second end left intact");
        byte[] one = framedSilk(2,1);
        byte[] garbage = padded(one, 0x8000, 20102), second = padded(one, 0xffff, 1025);
        var zeroThenAudio = padded(one, 0, 6); zeroThenAudio[zeroThenAudio.length - 6] = 4;
        garbage[garbage.length - 1] = 1; second[second.length - 1] = 1;
        var afterRepeat = repeated.clone(); afterRepeat[afterRepeat.length - 1] = 1;
        var wrongWord = padded(padded(one, 0x8000, 1024), 0x8001, 12);
        var misaligned = padded(padded(one, 0x8000, 1023), 0x8000, 12);
        var mixedEnd = padded(padded(one, 0xffff, 1024), 0x8000, 12);
        rejectSilk(audio, clip, "结束标记后", garbage, second, zeroThenAudio,
                afterRepeat, wrongWord, misaligned, mixedEnd, padded(repeated, 0x8000, 2));
        rejectSilk(audio, clip, "分包长度不受支持", padded(one, 0x8001, 0), padded(one, 1025, 1025));
        rejectSilk(audio, clip, "没有可用音频包", padded(framedSilk(3, 0), 0x8000, 125));
        rejectSilk(audio, clip, "分包长度不完整", java.util.Arrays.copyOf(one, one.length + 1));
        rejectSilk(audio, clip, "分包内容不完整", padded(one, 12, 2));
        rejectSilk(audio, clip, "分包数量", padded(framedSilk(2, 65537), 0x8000, 42));
        check(calls.get() == 10, "Refusals before conversion");
        Files.write(clip, padded(one, 0x8000, 20102));
        var polls = new AtomicInteger();
        try {
            audio.prepare(clip.toFile(), () -> polls.incrementAndGet() < 6, f -> Unit.INSTANCE);
            throw new AssertionError("Cancellation ignored during padding validation");
        } catch (IllegalStateException expectedStop) { check(calls.get() == 10, "Canceled before conversion"); }
        finally { audio.cleanup(); }
        // The terminator itself is not packet 65,537. Keep the no-tail cap tests in longSilk too.
        var atLimit = framedSilk(2, 65536);
        expected.set(atLimit);
        Files.write(clip, padded(atLimit, 0x8000, 0));
        try (var fd = audio.prepare(clip.toFile(), () -> true, extra -> Unit.INSTANCE, f -> Unit.INSTANCE)) {
            check(fd != null && calls.get() == 11, "Padded stream at the exact packet limit");
        } finally { audio.cleanup(); }
        check(audio.clean() && !Files.exists(dir), "No tail or decoder residue");
        System.out.println("PASS received SILK: 3 headers x 3 padded terminators, 112157 B repeated end, 14 classified refusals, packet cap, cancellation and cleanup");
    }
    static void compatibleInput(Path input, Path original, byte[] bytes) throws Exception {
        check(!input.equals(original), "The codec never rewrites or substitutes the original path");
        byte[] adapted = Files.readAllBytes(input);
        check(adapted.length == bytes.length && adapted[0] == 2 &&
                java.util.Arrays.equals(java.util.Arrays.copyOfRange(adapted, 1, adapted.length),
                        java.util.Arrays.copyOfRange(bytes, 1, bytes.length)), "Only the private container marker changes");
    }
    static void twoFiles(Path directory) throws Exception {
        try (var files = Files.list(directory)) {
            check(files.count() <= 2, "Compatibility input never overlaps PCM plus WAV or export staging");
        }
    }
    static void silk03(Path root) throws Exception {
        var clip = root.resolve("03-original.data");
        byte[] original = framedSilk(3, 20);
        Files.write(clip, original);
        var timestamp = Files.getLastModifiedTime(clip);
        var directory = root.resolve("03-prepared");
        var calls = new AtomicInteger();
        var decoder = new VoicePlaybackAudio(directory.toFile(), () -> new SilkCodec() {
            public long getDuration(String path) {
                try { compatibleInput(Path.of(path), clip, original); return 2000; }
                catch (Exception error) { throw new AssertionError(error); }
            }
            public int silkToMp3(String input, String output, int rate) {
                try {
                    compatibleInput(Path.of(input), clip, original); calls.incrementAndGet();
                    Files.writeString(Path.of(output), "ID3 codec fixture"); twoFiles(directory); return 0;
                } catch (Exception error) { throw new AssertionError(error); }
            }
        });
        var facts = new AtomicReference<VoicePlaybackAudio.Facts>();
        try (var fd = decoder.prepare(clip.toFile(), () -> true, value -> { facts.set(value); return Unit.INSTANCE; })) {
            check(facts.get().getFormat().equals("SILK") && facts.get().getSampleRate() == 16000 &&
                    facts.get().getDuration() == 46900 && facts.get().getSilkBps() == 80 * 8000 / 46900 && calls.get() == 1,
                    "03 follows SILK and uses the decoded track duration, keeping the source rate");
            check(!Files.exists(directory.resolve("compatible.silk")), "Successful MP3 drops the private input before returning");
        } finally { decoder.cleanup(); }
        for (int nativeDuration : new int[]{0, 2000}) {
            var pcm = new VoicePlaybackAudio(directory.toFile(), () -> new SilkCodec() {
                public long getDuration(String path) { return nativeDuration; }
                public int silkToMp3(String input, String output, int rate) {
                    try { Files.writeString(Path.of(output), "partial"); return -1; }
                    catch (Exception error) { throw new AssertionError(error); }
                }
                public int silkToPcm(String input, String output, int rate) {
                    try {
                        compatibleInput(Path.of(input), clip, original);
                        check(!Files.exists(directory.resolve("audio.mp3")), "Failed MP3 retired before PCM");
                        Files.write(Path.of(output), new byte[96000]); twoFiles(directory); return 0;
                    } catch (Exception error) { throw new AssertionError(error); }
                }
            });
            try (var fd = pcm.prepare(clip.toFile(), () -> true, value -> { facts.set(value); return Unit.INSTANCE; })) {
                check(facts.get().getDuration() == 2000 && Files.size(directory.resolve("audio.wav")) == 96044,
                        "Unknown native duration still permits bounded PCM with sample-count duration");
                check(!Files.exists(directory.resolve("compatible.silk")), "Compatibility input retired before WAV");
                twoFiles(directory);
            } finally { pcm.cleanup(); }
        }
        var broken = new VoicePlaybackAudio(directory.toFile(), () -> new SilkCodec() {
            public int silkToMp3(String input, String output, int rate) { return -1; }
            public int silkToPcm(String input, String output, int rate) { return -1; }
        });
        try {
            broken.prepare(clip.toFile(), () -> true, value -> Unit.INSTANCE);
            throw new AssertionError("Failed decoders published audio");
        } catch (Exception expected) {
            check(expected instanceof VoicePlaybackAudio.Unavailable, "Expected a controlled preparation refusal");
            check(!broken.clean(), "Failed preparation retains its cleanup responsibility");
        } finally { broken.cleanup(); }
        check(broken.clean() && !Files.exists(directory) && java.util.Arrays.equals(Files.readAllBytes(clip), original) &&
                Files.getLastModifiedTime(clip).equals(timestamp), "Success and failure preserve source bytes and timestamp");
        System.out.println("PASS 03 adapter: unchanged payload/source, decoded duration, MP3/PCM, native-duration zero, two-file peak, failure cleanup");
    }
    static void longSilk(Path root) throws Exception {
        long limit = com.nice.mm.core.feature.VoicePreviewSettings.MAX_AUDIO_BYTES;
        int regular = (int)((limit - 65536) / 800), longest = (int)(limit / 160);
        var directory = root.resolve("long-work");
        var source = root.resolve("long.silk");
        for (int count : new int[]{8198, regular, regular + 1, longest, longest + 1}) {
            byte[] original = framedSilk(2, count); Files.write(source, original);
            var calls = new AtomicInteger();
            var audio = new VoicePlaybackAudio(directory.toFile(), () -> new SilkCodec() {
                public long getDuration(String path) { return 1000; } // A short label cannot bound the output.
                public int silkToMp3(String input, String output, int rate) {
                    calls.incrementAndGet();
                    return super.silkToMp3(input, output, rate);
                }
                public int silkToPcm(String input, String output, int rate) { throw new AssertionError("Unexpected PCM"); }
            });
            for (boolean panel : new boolean[]{false, true}) {
                calls.set(0);
                var scratch = new java.util.concurrent.atomic.AtomicLong();
                boolean accepted = count <= (panel ? longest : regular);
                try (var fd = audio.prepare(source.toFile(), () -> true, panel ? extra -> {
                    check(scratch.compareAndSet(0, extra), "Single MP3 scratch lease"); return Unit.INSTANCE;
                } : null, value -> Unit.INSTANCE)) {
                    check(accepted && calls.get() == 1, "MP3 capacity or decoder count " + count);
                    check(scratch.get() == Math.max(0, count * 800L + 65536 - limit), "Exact CBR peak minus existing slot");
                } catch (Exception expected) {
                    check(!accepted && expected instanceof VoicePlaybackAudio.Unavailable && calls.get() == 0 &&
                            scratch.get() == 0, "Reject before JNI when output cannot fit " + count);
                } finally { audio.cleanup(); }
                check(audio.clean() && !Files.exists(directory) && java.util.Arrays.equals(original,Files.readAllBytes(source)),
                        "Long audio cleanup and unchanged source");
            }
        }
        for (int count : new int[]{8198, (int)((limit - 44) / 960) + 1, regular + 1}) {
            Files.write(source, framedSilk(3, count));
            var pcmCalls = new AtomicInteger();
            var scratch = new java.util.concurrent.atomic.AtomicLong();
            var audio = new VoicePlaybackAudio(directory.toFile(), () -> new SilkCodec() {
                public int silkToMp3(String input, String output, int rate) {
                    try (var file = new java.io.RandomAccessFile(output, "rw")) {
                        file.writeBytes("ID3");
                        if (count > regular) { file.setLength(limit + 1); return 0; }
                        return -1;
                    } catch (Exception e) { throw new AssertionError(e); }
                }
                public int silkToPcm(String input, String output, int rate) {
                    check(scratch.get() == count * 4800L - limit && !Files.exists(directory.resolve("audio.mp3")),
                            "Remove failed MP3 and charge the PCM peak before JNI");
                    pcmCalls.incrementAndGet();
                    try (var file = new java.io.RandomAccessFile(output, "rw")) {
                        file.setLength(count * 960L); return 0;
                    } catch (Exception e) { throw new AssertionError(e); }
                }
            });
            try (var fd = audio.prepare(source.toFile(), () -> true, extra -> {
                check(scratch.compareAndSet(0, extra), "No overlapping scratch leases"); return Unit.INSTANCE;
            }, value -> Unit.INSTANCE)) {
                check(count == 8198 && pcmCalls.get() == 1 && Files.size(directory.resolve("audio.wav")) == 7870080 + 44,
                        "163.96 s PCM fallback fits with the header");
                twoFiles(directory);
            } catch (Exception expected) {
                check(count != 8198 && expected instanceof VoicePlaybackAudio.Unavailable && pcmCalls.get() == 0,
                        "Oversized result or impossible WAV refused before PCM");
            } finally { audio.cleanup(); }
            check(audio.clean() && !Files.exists(directory), "Retire partial outputs");
        }
        System.out.println("PASS long SILK 8198 packets, 64 kb/s MP3 bounds, temporary peak, PCM fallback and oversized result");
    }
    static void chatScratch(Path root) throws Exception {
        long limit = com.nice.mm.core.feature.VoicePreviewSettings.MAX_AUDIO_BYTES;
        long maxExtra = (limit / 160) * 800 + 65536 - limit;
        var budget = (ResourceBudget) field(null, VoicePlaybackAudio.class, "LONG_MP3");
        var source = root.resolve("chat-long.silk");
        class Work extends java.io.File {
            boolean failDelete;
            Work() { super(root.resolve("chat-long-work").toString()); }
            @Override public boolean delete() { return !failDelete && super.delete(); }
        }
        var work = new Work();
        for (String mode : new String[]{"exact", "short", "cancel", "oversize", "failed"}) {
            byte[] original = framedSilk(3, 30_000);
            Files.write(source, original);
            long extra = 30_000L * 800 + 65536 + original.length - 2 * limit;
            long held = maxExtra - extra + (mode.equals("short") ? 1 : 0);
            var calls = new AtomicInteger();
            var audio = new VoicePlaybackAudio(work, () -> new SilkCodec() {
                public int silkToMp3(String input, String output, int rate) {
                    check(budget.used(PREVIEW) == maxExtra, "Charge the 03 copy and pending write exactly once");
                    calls.incrementAndGet();
                    if (mode.equals("failed")) return -1;
                    try (var file = new java.io.RandomAccessFile(output, "rw")) {
                        file.writeBytes("ID3");
                        file.setLength(mode.equals("oversize") ? limit + 1 : limit);
                        return 0;
                    } catch (Exception e) { throw new AssertionError(e); }
                }
                public int silkToPcm(String input, String output, int rate) { throw new AssertionError("Impossible WAV"); }
            });
            try (var sibling = budget.reserve(TAP, maxExtra); var prior = budget.reserve(PREVIEW, held)) {
                try (var fd = audio.prepare(source.toFile(), () -> !mode.equals("cancel") || calls.get() == 0,
                        null, PREVIEW, value -> Unit.INSTANCE)) {
                    check(mode.equals("exact") && calls.get() == 1, "Only exact-cap success can publish");
                } catch (Exception expected) {
                    check(!mode.equals("exact") && (mode.equals("cancel") ? expected instanceof IllegalStateException :
                            expected instanceof VoicePlaybackAudio.Unavailable), "Expected bounded failure: " + mode);
                    check(calls.get() == (mode.equals("short") ? 0 : 1), "One-byte shortage stops before MP3 write");
                }
                if (mode.equals("failed")) {
                    work.failDelete = true;
                    try { audio.cleanup(); throw new AssertionError("Deletion failure lost"); }
                    catch (Exception expected) {
                        check(expected instanceof java.io.IOException && !audio.clean() && budget.used(PREVIEW) == maxExtra,
                                "Retain failed work and charge until successful retry");
                    } finally { work.failDelete = false; }
                }
                audio.cleanup(); audio.cleanup();
                check(audio.clean() && !work.exists() && budget.used(PREVIEW) == held && budget.used(TAP) == maxExtra &&
                        java.util.Arrays.equals(original, Files.readAllBytes(source)), "Only release owned work: " + mode);
            }
        }
        check(budget.used() == 0, "No long-stream charges leaked");
        Files.delete(source);
        System.out.println("PASS chat SILK 03 exact/short disk, 10 MiB/one-byte excess, cancel, codec failure, delete retry, owner isolation");
    }

    static void pcmCapacity(Path root) throws Exception {
        long limit = com.nice.mm.core.feature.VoicePreviewSettings.MAX_AUDIO_BYTES;
        int atLimit = (int)((limit - 44) / 4800);
        var directory = root.resolve("03-capacity");
        var clip = root.resolve("03-capacity.data");
        var calls = new AtomicInteger();
        for (int count : new int[]{atLimit, atLimit + 1}) {
            byte[] original = framedSilk(3, count); Files.write(clip, original);
            var decoder = new VoicePlaybackAudio(directory.toFile(), () -> new SilkCodec() {
                public long getDuration(String path) { return 0; }
                public int silkToMp3(String input, String output, int rate) { return -1; }
                public int silkToPcm(String input, String output, int rate) {
                    calls.incrementAndGet();
                    try {
                        Files.write(Path.of(output), new byte[count * 4800]); twoFiles(directory); return 0;
                    } catch (Exception error) { throw new AssertionError(error); }
                }
            });
            try {
                try (var fd = decoder.prepare(clip.toFile(), () -> true, value -> Unit.INSTANCE)) {
                    check(count == atLimit && Files.size(directory.resolve("audio.wav")) <= limit,
                            "Whole-packet limit admits PCM and WAV within the unchanged limit");
                    twoFiles(directory);
                }
            } catch (Exception expected) {
                check(expected instanceof VoicePlaybackAudio.Unavailable, "Expected a controlled preparation refusal");
                check(count == atLimit + 1 && calls.get() == 1, "One extra packet is refused before native PCM writes");
            } finally { decoder.cleanup(); }
            check(decoder.clean() && !Files.exists(directory) && java.util.Arrays.equals(Files.readAllBytes(clip), original),
                    "PCM limit and refusal both release only private resources");
        }
        var large = new byte[80000];
        System.arraycopy(framedSilk(3, 1), 0, large, 0, 16);
        Files.write(clip, large);
        var decoder = new VoicePlaybackAudio(directory.toFile(), SilkCodec::open);
        var active = new java.util.concurrent.atomic.AtomicBoolean(true);
        try {
            decoder.prepare(clip.toFile(), () -> {
                if (Files.exists(directory.resolve("compatible.silk"))) active.set(false);
                return active.get();
            }, value -> Unit.INSTANCE);
            throw new AssertionError("Canceled copy published audio");
        } catch (IllegalStateException expected) {
            check(!decoder.clean(), "Canceled partial copy remains owned until cleanup");
        } finally { decoder.cleanup(); }
        check(!Files.exists(directory) && java.util.Arrays.equals(Files.readAllBytes(clip), large), "Canceled copy never modifies source");
        System.out.println("PASS PCM capacity: full-packet boundary, one-packet overflow and canceled private copy cleanup");
    }

    static void pcmFallback(Path root) throws Exception {
        var clip = root.resolve("original-silk.data");
        byte[] original = framedSilk(2, 20);
        Files.write(clip, original);
        var directory = root.resolve("prepared-wav");
        var pcm = new VoicePlaybackAudio(directory.toFile(), () -> new SilkCodec() {
            public long getDuration(String path) { return 2200; }
            public int silkToMp3(String source, String out, int rate) { return -1; }
            public int silkToPcm(String source, String out, int rate) {
                check(rate == 24000, "PCM contract");
                try { Files.write(Path.of(out), new byte[96000]); return 0; }
                catch (Exception error) { throw new AssertionError(error); }
            }
        });
        var facts = new AtomicReference<VoicePlaybackAudio.Facts>();
        try (var fd = pcm.prepare(clip.toFile(), () -> true, value -> { facts.set(value); return Unit.INSTANCE; })) {
            var bytes = Files.readAllBytes(directory.resolve("audio.wav"));
            var wav = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
            check(bytes.length == 96044 && wav.getInt(24) == 24000 && wav.getInt(40) == 96000,
                    "Production WAV header matches decoded PCM payload");
            check(facts.get().getFormat().equals("SILK") && facts.get().getDuration() == 2000,
                    "Sample-count duration, original format kept");
        } finally { pcm.cleanup(); }
        check(pcm.clean() && !Files.exists(directory) && java.util.Arrays.equals(Files.readAllBytes(clip), original), "Private work retired while source stays untouched");
    }
    static void sourceRate(Path root) throws Exception {
        // Full first packets from the SILK v3 reference encoder (100 ms of synthetic 440 Hz PCM).
        // Each payload is checked in standard, 02 and observed 03 framing, not derived from CDF tests.
        String[] packets = {
                "21000fcf4fb6f56141e0ff2b19b2d332e6900cc878a64c39e019ff3833f7e62f2844df",
                "26004a89ef09511942d9859dc9a035e09d759c6e7292569eda4f5dc2830fe33f9aaacc211b07148f",
                "290087db9bc5c1054cc3777c43d1230e8df47f460b92550541a25571e988aeaaeb9b7aec78bb876ff150e7",
                "2d00c7542e410ff6b37228b3f7319c155bf696755dc637fb7bbc98707f2e6df554774f7b337147944d0d83631e915f",
        };
        int[] rates = {8000, 12000, 16000, 24000};
        var clip = root.resolve("sample-rate.silk");
        var decoder = new VoicePlaybackAudio(root.resolve("sample-rate-work").toFile(), SilkCodec::open);
        var facts = new AtomicReference<VoicePlaybackAudio.Facts>();
        for (int i = 0; i < rates.length; i++) for (int marker : new int[]{0, 2, 3}) {
            var frame = new java.io.ByteArrayOutputStream();
            if (marker != 0) frame.write(marker);
            frame.writeBytes("#!SILK_V3".getBytes(java.nio.charset.StandardCharsets.US_ASCII));
            frame.writeBytes(java.util.HexFormat.of().parseHex(packets[i]));
            if (marker == 0) frame.writeBytes(new byte[]{-1, -1});
            var good = frame.toByteArray();
            Files.write(clip, good);
            try (var fd = decoder.prepare(clip.toFile(), () -> true, value -> { facts.set(value); return Unit.INSTANCE; })) {
                check(facts.get().getSampleRate() == rates[i], "Original SILK rate must not equal MP3 output rate by default");
            } finally { decoder.cleanup(); }
        }
        Files.write(clip, new byte[]{3, '#', '!', 'S', 'I', 'L', 'K', '_', 'V', '3', 120, 0, 1, 0, 0, 0});
        try {
            decoder.prepare(clip.toFile(), () -> true, value -> { facts.set(value); return Unit.INSTANCE; });
            throw new AssertionError("Truncated SILK reached a descriptor");
        } catch (Exception expected) {
            check(expected instanceof VoicePlaybackAudio.Unavailable, "Expected a controlled preparation refusal");
            check(facts.get().getSampleRate() == 0, "Truncated first packet never invents a sample rate");
        } finally { decoder.cleanup(); }
        System.out.println("PASS source rate: four actual SILK reference samples in three container variants, truncated first packet remains unknown");
    }
    public static void main(String[] args) throws Throwable {
        var root = Files.createDirectories(Path.of(System.getProperty("nice.install.files")));
        runtime(root); admissionAndRetirement(root); hotTiming(root); firstFrame(root); codecFailureRecovery(root); pcmFallback(root); receivedSilk(root); sourceRate(root); silk03(root); pcmCapacity(root); longSilk(root); chatScratch(root);
        System.out.println("PASS real takeover/playback byte preparation: 20 dual-owner cycles, rollback/capacity/Activity/account/late-result boundaries, native fallback, AMR and SILK/WAV, codec-failure recovery");
    }
}
