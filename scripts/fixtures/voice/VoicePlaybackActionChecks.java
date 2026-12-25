package com.nice.mm.runtime;

import android.content.Context;
import android.os.Handler;
import android.view.View;
import com.nice.mm.core.lifecycle.ResourceBudget;
import com.nice.mm.runtime.config.ForwardPickerProtocol;
import com.nice.mm.runtime.config.VoicePlaybackInfo;
import com.nice.mm.runtime.host.voice.VoicePlaybackAudio;
import com.nice.mm.runtime.platform.HostRecoverySignals;
import com.tencent.mm.ui.chatting.viewitems.ps;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import static com.nice.mm.runtime.ForwardChecks.*;
import static com.nice.mm.runtime.PaymentInstallationBudgetChecks.field;
import static com.nice.mm.runtime.VoiceExtensionRuntimeChecks.*;
import static com.nice.mm.runtime.VoicePlaybackChecks.*;
import static com.nice.mm.runtime.VoiceTransferRuntimeChecks.settle;
import static com.nice.mm.runtime.VoiceTransferRuntimeChecks.SOURCE;

/** Actual player installation, Binder protocol, file/export lifecycle and native submission wiring. */
public final class VoicePlaybackActionChecks {
    static final int SAVE = ForwardPickerProtocol.SAVE_PLAYBACK, FORWARD = ForwardPickerProtocol.FORWARD_PLAYBACK;
    static final int DISMISS = ForwardPickerProtocol.DISMISS;
    static final byte[] SILK = {2, '#', '!', 'S', 'I', 'L', 'K', '_', 'V', '3', 4, 0, (byte) 0x88, 0, 0, 0};

    static ForwardPickerChecks.Client prepared(Session s, String owner, long id, Path file) throws Throwable {
        wb0.b.voicePath = file.toString();
        final ForwardPickerChecks.Client client;
        if (owner.equals(PREVIEW)) client = preview(s, id, SOURCE);
        else {
            var view = new View(SOURCE); view.setTag(new ps());
            client = open(view, message(id, "friend"));
            client.action(ForwardPickerProtocol.VOICE_PREVIEW, 0);
        }
        awaitVoice(s, client, 0);
        check(client.pages.get(0).getBoolean("playbackActions") && client.pages.get(0).getBoolean("previewOnly"),
                "Only the prepared player advertises its actions");
        check((Context.launched.flags & android.content.Intent.FLAG_ACTIVITY_NO_ANIMATION) != 0 &&
                Context.launched.getBooleanExtra(ForwardPickerProtocol.EXTRA_PLAYBACK_WINDOW, false),
                "Playback launch does not request the shared activity transition");
        check(client.voiceStates.stream().anyMatch(b -> b.getParcelable("audio") != null), "Player published read-only audio");
        return client;
    }

    // TaskOwner removes a task before the after-exit UI reply. Await the actual reply,
    // including the failure case, instead of sampling empty queues between those steps.
    static void save(Session s, ForwardPickerChecks.Client client) throws Exception {
        int first = client.voiceStates.size();
        client.action(SAVE, 0);
        awaitVoice(s, client, first);
        settle(s);
    }
    static void openPicker(Session s, ForwardPickerChecks.Client client) throws Exception {
        int first = client.voiceStates.size();
        client.action(FORWARD, 0);
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(4);
        while (client.revision == 0 && client.dismissed == 0 &&
                client.voiceStates.stream().skip(first).noneMatch(b -> !b.getBoolean("busy"))) {
            s.pump();
            check(System.nanoTime() < end, "Missing picker reply " + s.errors);
            Thread.sleep(1);
        }
        settle(s);
        if (client.revision != 1) s.errors.forEach(Throwable::printStackTrace);
        check(client.revision == 1 && client.replaced == 1, "Exactly one picker reply, " + s.errors);
    }

    static void actions(Path root, String owner) throws Throwable {
        try (var s = new Session(false)) {
            setup(s); switchTo(s, PREVIEW, true); if (owner.equals(TAP)) switchTo(s, TAP, true);
            var input = Files.writeString(root.resolve("actions-copy.bin"), "ID3 audio fixture");
            var client = prepared(s, owner, 9200, input);
            var alias = Context.launched;
            int before = com.tencent.mm.modelbase.r1.sent.size();
            int states = client.voiceStates.size();
            client.action(SAVE, 1); client.action(FORWARD, 1); client.action(ForwardPickerProtocol.VOICE_SEND, 0);
            settle(s);
            check(client.voiceStates.size() == states && Context.launched == alias && client.replaced == 0,
                    "Wrong revision and favorite send cannot execute player actions");
            var disk = (ResourceBudget) field(null, Class.forName("com.nice.mm.runtime.host.forward.VoiceTransferFiles"), "DISK");
            try (var held = disk.reserve(owner, 1)) {
                save(s, client);
                check(disk.used(owner) == 1 && !client.voiceStates.get(client.voiceStates.size()-1).getBoolean("busy") &&
                        client.voiceStates.get(client.voiceStates.size()-1).getString("savedVoicePath") == null,
                        "One-byte disk shortage returns a failure without borrowing another owner's reservation");
            }
            s.errors.clear();
            save(s, client);
            var path = Path.of(client.voiceStates.get(client.voiceStates.size()-1).getString("savedVoicePath"));
            check(path.getFileName().toString().endsWith(".mp3") && path.getParent().endsWith("Nice/Voice") &&
                    Files.mismatch(input, path) == -1 && disk.used(owner) == 0,
                    "Confirmed MP3 copied without changing the input and path is returned after cleanup");
            check(client.dismissed == 0 && com.tencent.mm.modelbase.r1.sent.size() == before, "Saving never closes or sends");
            var pendingPath = wb0.b.voicePath;
            wb0.b.entered = new CountDownLatch(1); wb0.b.release = new CountDownLatch(1);
            client.action(SAVE, 0);
            check(wb0.b.entered.await(3, TimeUnit.SECONDS), "Save entered real source lookup");
            client.action(DISMISS, 0); wb0.b.release.countDown(); settle(s);
            wb0.b.entered = null; wb0.b.release = null;
            try (var files = Files.list(path.getParent())) {
                check(files.noneMatch(p -> p.toString().endsWith(".part")), "No hidden uncommitted exports remain");
            }
            check(client.dismissed == 1 && disk.used(owner) == 0 && wb0.b.voicePath.equals(pendingPath), "Cancel leaves original alone and frees work");
            Files.delete(path);
            var silk = Files.write(root.resolve("actions-original.bin"), SILK);
            client = prepared(s, owner, 9201, silk);
            save(s, client);
            var encoded = Path.of(client.voiceStates.get(client.voiceStates.size()-1).getString("savedVoicePath"));
            check(Files.readString(encoded).startsWith("ID3") && Arrays.equals(Files.readAllBytes(silk), SILK),
                    "SILK takes the codec boundary, never a mislabeled source copy");
            Files.delete(encoded);
            byte[] silk03 = SILK.clone(); silk03[0] = 3;
            var unusual = Files.write(root.resolve("actions-03-original.bin"), silk03);
            client = prepared(s, owner, 9205, unusual);
            save(s, client);
            var exported03 = Path.of(client.voiceStates.get(client.voiceStates.size()-1).getString("savedVoicePath"));
            check(Files.readString(exported03).startsWith("ID3") && Arrays.equals(Files.readAllBytes(unusual), silk03) &&
                    disk.used(owner) == 0 &&
                    !Files.exists(s.app.getCacheDir().toPath().resolve("Nice_voice_tools").resolve(owner)),
                    "03 preview and MP3 export share compatibility input and retire it before export staging");
            Files.delete(exported03);
            var scratch = (ResourceBudget) field(null, VoicePlaybackAudio.class, "LONG_MP3");
            long limit = com.nice.mm.core.feature.VoicePreviewSettings.MAX_AUDIO_BYTES;
            long maxExtra = (limit / 160) * 800 + 65536 - limit;
            // The extractor double reports 46.9 s, deliberately unrelated to the packet count.
            for (int count : new int[]{13_025, 13_026, 16_242, 30_000, 65_536}) {
                byte[] bytes = framedSilk(count == 30_000 ? 3 : 2, count);
                var song = Files.write(root.resolve("actions-long.silk"), bytes);
                // For the QQ Music packet count even the five-frame peak fits the original 20 MiB.
                try (var held = count == 16_242 ? scratch.reserve(owner, maxExtra) : null) {
                    client = prepared(s, owner, 9400 + count, song);
                    var state = client.voiceStates.stream().filter(b -> b.getParcelable("audio") != null).findFirst().orElseThrow();
                    var info = VoicePlaybackInfo.read(state.getBundle("voiceInfo"));
                    check(info.getFormat().equals("SILK") && info.getActualMs() == 46_900 &&
                            info.getSilkBps() == 4L * count * 8000 / 46_900 && info.getBytes() == bytes.length,
                            "Long SILK reports measured track and payload: " + owner + "/" + count);
                    if (count == 30_000) try (var block = scratch.reserve(owner, maxExtra)) {
                        save(s, client);
                        check(client.voiceStates.get(client.voiceStates.size()-1).getString("savedVoicePath") == null &&
                                disk.used(owner) == 0 && scratch.used(owner) == maxExtra, "No export on scratch shortage");
                        check(s.errors.size() == 1 && s.errors.iterator().next() instanceof VoicePlaybackAudio.Unavailable,
                                "Only the expected capacity failure is reported: " + s.errors);
                        s.errors.clear();
                    }
                    save(s, client);
                    var output = Path.of(client.voiceStates.get(client.voiceStates.size()-1).getString("savedVoicePath"));
                    check(Files.readString(output).startsWith("ID3") && Arrays.equals(bytes, Files.readAllBytes(song)) &&
                            disk.used(owner) == 0, "Preview and MP3 save share long-stream admission");
                    Files.delete(output);
                }
                check(scratch.used(owner) == 0, "No long-stream charge after export");
                Files.delete(song);
            }
            var amr = Files.writeString(root.resolve("actions-amr.bin"), "#!AMR\nplatform voice fixture");
            client = prepared(s, owner, 9204, amr);
            save(s, client);
            var normalized = Path.of(client.voiceStates.get(client.voiceStates.size()-1).getString("savedVoicePath"));
            check(Files.readString(normalized).startsWith("ID3") && disk.used(owner) == 0 &&
                    !Files.exists(s.app.getCacheDir().toPath().resolve("Nice_voice_tools").resolve(owner)),
                    "Non-SILK decoding and normalization reach MP3 and release all temporary files");
            Files.delete(normalized);
            client = prepared(s, owner, 9201, silk);
            alias = Context.launched;
            openPicker(s, client); client.request(0);
            var picker = client.pages.get(client.pages.size()-1);
            check(client.revision == 1 && Context.launched == alias && picker.getString("title").equals("N转发") &&
                    picker.getStringArrayList("subtitles").equals(List.of("friend-b", "friend-a")),
                    "Existing N-picker with recent contacts occupies the same window, revision=" + client.revision + ", errors=" + s.errors);
            check(com.tencent.mm.modelbase.r1.sent.size() == before, "Opening N picker sends nothing");
            client.select(1, 0);
            check(com.tencent.mm.modelbase.r1.sent.size() == before, "Stale selection sends nothing");
            client.select(1, 1); client.select(1, 1); settle(s);
            check(com.tencent.mm.modelbase.r1.sent.size() == before + 1 && client.dismissed == 1 &&
                    v61.d1.lastName.startsWith("silk_") && v61.d1.recipient.equals("friend-b") &&
                    Arrays.equals(Files.readAllBytes(root.resolve(v61.d1.lastName)), SILK),
                    "Only the confirmed recipient gets one native SILK message, not the MP3 export");
            // Cancel during the queued native constructor; the existing rollback adapter owns removal.
            client = prepared(s, owner, 9202, silk); openPicker(s, client); client.request(0);
            var active = client;
            int removed = v61.d1.removed;
            v61.o.created = () -> active.action(DISMISS, active.revision);
            client.select(1, 1); settle(s); v61.o.created = null;
            check(client.dismissed == 1 && v61.d1.removed == removed + 1 &&
                    com.tencent.mm.modelbase.r1.sent.size() == before + 1,
                    "Canceled native upload is rolled back and does not reach the network queue");
            var longVoice = Files.write(root.resolve("forward-song.silk"), framedSilk(2, 16_242));
            client = prepared(s, owner, 9206, longVoice); openPicker(s, client); client.request(0);
            client.select(1, 1); settle(s);
            check(com.tencent.mm.modelbase.r1.sent.size() == before + 2 &&
                    Files.mismatch(root.resolve(v61.d1.lastName), longVoice) == -1,
                    "Forward the entire original long SILK, not its MP3 preview");
            Files.delete(longVoice);
            byte[] received = padded(receivedPackets(), 0x8000, 20102);
            var incoming = Files.write(root.resolve("received.amr"),received);
            client = prepared(s, owner, 9207, incoming);
            save(s,client);
            var mp3 = Path.of(client.voiceStates.get(client.voiceStates.size()-1).getString("savedVoicePath"));
            check(Files.readString(mp3).startsWith("ID3") && disk.used(owner)==0 &&
                    Arrays.equals(received, Files.readAllBytes(incoming)), "Received preview and save retire private SILK");
            Files.delete(mp3);
            openPicker(s, client); client.request(0); client.select(1,1); settle(s);
            check(com.tencent.mm.modelbase.r1.sent.size()==before+3 &&
                    Arrays.equals(received, Files.readAllBytes(root.resolve(v61.d1.lastName))),
                    "Explicit N-forward uses the unmodified received original");
            Files.delete(incoming);
            check(s.app.callbacks() == (owner.equals(TAP) ? 2 : 1) && charged(s, "capabilityLeases", owner) == 0,
                    "Directory lease leaves with the query; no additional Activity callbacks for the player");
            switchTo(s, owner, false); settle(s); s.apply();
            check(s.app.callbacks() == (owner.equals(TAP) ? 1 : 0) && charged(s, "ownedHandles", owner) == 0 &&
                    charged(s, "capabilityLeases", owner) == 0 && charged(s, "cacheBytes", owner) == 0 && disk.used(owner) == 0,
                    "Disabling releases only this owner's directory, rollback, budget and listener");
            check(s.errors.isEmpty(), "Unexplained player error: " + s.errors);
        } finally {
            if (wb0.b.release != null) wb0.b.release.countDown();
            wb0.b.release = null; wb0.b.entered = null; wb0.b.voicePath = ""; v61.o.created = null;
        }
    }

    static void scopedDirectory(Path root) throws Throwable {
        var retries = new AtomicInteger();
        var finished = new CountDownLatch(1);
        try (var s = new Session(false);
             var recovery = HostRecoverySignals.open(s.app, s.registry::needsRecovery,
                     () -> { retries.incrementAndGet(); finished.countDown(); })) {
            setup(s); switchTo(s, PREVIEW, true);
            var bytes = (ResourceBudget) field(s.services, RuntimeServices.class, "cacheBytes");
            try (var held = bytes.reserve(TAP, 1)) {
                s.values.put(TAP + ".enabled", true); s.apply(); Handler.drain();
                check(!s.errors.isEmpty() && retries.get() == 0 && s.registry.needsRecovery(),
                        "Cache admission refusal is reported without scheduling a recovery loop");
                switchTo(s, TAP, false);
                check(bytes.used(TAP) == 1 && charged(s, "ownedHandles", TAP) == 0,
                        "Rejected installation releases its handles without touching another reservation");
            }
            s.errors.clear(); switchTo(s, TAP, true);
            var clip = Files.write(root.resolve("directory-action.silk"), SILK);
            for (int i = 0; i < 24; i++) {
                var client = prepared(s, TAP, 9300 + i, clip);
                openPicker(s, client);
                check(client.revision == 1 && charged(s, "capabilityLeases", TAP) == 0,
                        "Each picker can acquire again without accumulating ownership slots, round=" + i +
                        ", revision=" + client.revision + ", leases=" + charged(s, "capabilityLeases", TAP));
                client.action(DISMISS, 1);
            }
            var client = prepared(s, TAP, 9390, clip);
            var entered = new CountDownLatch(1); var release = new CountDownLatch(1);
            var directory = kh5.z.reader;
            kh5.z.reader = (sql, args) -> {
                if (sql.contains("FROM rconversation")) {
                    entered.countDown();
                    boolean interrupted = false;
                    while (true) try { release.await(); break; }
                    catch (InterruptedException error) { interrupted = true; }
                    if (interrupted) Thread.currentThread().interrupt();
                }
                return directory.apply(sql, args);
            };
            try {
                client.action(FORWARD, 0);
                check(entered.await(3, TimeUnit.SECONDS), "Entered bounded directory operation");
                switchTo(s, TAP, false);
                check(charged(s, "capabilityLeases", TAP) == 1 &&
                        charged(s, "cacheBytes", TAP) > 0 && client.dismissed == 1,
                        "Disable invalidates the window but does not close an entered directory reader");
                check(retries.get() == 0 && s.registry.needsRecovery(), "No retry before the entered query exits");
            } finally { release.countDown(); kh5.z.reader = directory; }
            settle(s);
            // The first control pass after completion must finish the whole cleanup, not leave cache debt.
            boolean signaled = finished.await(2, TimeUnit.SECONDS);
            s.apply();
            long leases = charged(s, "capabilityLeases", TAP), cache = charged(s, "cacheBytes", TAP);
            check(signaled && retries.get() == 1 && leases == 0 && cache == 0 && client.revision == 0 &&
                            client.replaced == 0 && client.pages.size() == 1 && !s.registry.needsRecovery() && s.errors.isEmpty(),
                    "One signaled control pass releases the directory and cache without a late picker: signaled=" + signaled +
                    ", retries=" + retries + ", leases=" + leases + ", cache=" + cache + ", revision=" + client.revision +
                    ", replacements=" + client.replaced + ", errors=" + s.errors);
            switchTo(s, TAP, true);
            var reopened = prepared(s, TAP, 9391, clip);
            openPicker(s, reopened);
            check(reopened.revision == 1 && retries.get() == 1, "A new generation can load and repeated actions do not signal refresh");
            s.values.put(TAP + ".enabled", false); s.apply();
            check(retries.get() == 1 && charged(s, "cacheBytes", TAP) > 0,
                    "An idle picker stays charged until its main cleanup exits");
            Handler.drain();
            check(retries.get() == 2 && reopened.dismissed == 1, "Main cleanup exit alone also signals exactly once");
            s.apply();
            check(charged(s, "cacheBytes", TAP) == 0 && charged(s, "ownedHandles", TAP) == 0 &&
                    !s.registry.needsRecovery() && s.errors.isEmpty(), "Reopened generation fully released");
        } finally { wb0.b.voicePath = ""; }
        System.out.println("PASS scoped directory: 24 actions, lease retained while worker entered, no late picker, one recovery after worker or main cleanup exit and successful reopen");
    }

    public static void main(String[] args) throws Throwable {
        var root = Files.createDirectories(Path.of(System.getProperty("nice.install.files")));
        VoiceTransferRuntimeChecks.directory();
        try { actions(root, PREVIEW); actions(root, TAP); scopedDirectory(root); }
        finally { kh5.z.reader = null; }
        System.out.println("PASS preview and subordinate tap entries: MP3 copy/convert/cancel/capacity, N picker/explicit native source send, revision/duplicate rejection, rollback and independent owner release");
    }
}
