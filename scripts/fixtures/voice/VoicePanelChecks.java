package com.nice.mm.runtime;

import android.content.Context;
import android.media.MediaPlayer;
import fixture.PanelMusicFixture;
import fixture.PanelMusicFixture.Mode;
import android.os.Bundle;
import android.os.Handler;
import android.os.ResultReceiver;
import android.view.View;
import com.nice.mm.core.feature.FakeVoiceDurationSettings;
import com.nice.mm.core.feature.FeatureDefinitions;
import com.nice.mm.core.feature.VoicePanelSettings;
import com.nice.mm.core.lifecycle.ResourceBudget;
import com.nice.mm.runtime.features.voice.VoicePanelFeature;
import com.nice.mm.runtime.host.forward.VoiceTransferFiles;
import com.nice.mm.runtime.host.voice.VoiceLibrary;
import com.nice.mm.runtime.host.voice.VoicePanelRuntime;
import com.tencent.mm.pluginsdk.ui.chat.ChatFooter;
import com.tencent.mm.ui.LauncherUI;
import com.tencent.mm.ui.chatting.viewitems.ps;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import me.yun.silk.SilkCodec;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import static com.nice.mm.runtime.ForwardChecks.*;
import static com.nice.mm.runtime.ForwardSharedChecks.dispatch;
import static com.nice.mm.runtime.PaymentInstallationBudgetChecks.*;
import static com.nice.mm.runtime.VoiceExtensionRuntimeChecks.*;
import static com.nice.mm.runtime.VoicePlaybackActionChecks.SILK;
import static com.nice.mm.runtime.VoicePlaybackChecks.switchTo;
import static com.nice.mm.runtime.VoiceTransferRuntimeChecks.settle;
import static com.nice.mm.runtime.config.VoicePanelProtocol.*;

/** Production panel controller against separate 3180/3220 Android, codec and network doubles. */
public final class VoicePanelChecks {
    private static final String PANEL = VoicePanelSettings.ID;
    private static final int BOOKMARK = 0x4E565043;
    private static void setup(Session s) {
        register(s);
        FeatureDefinitions.all().stream().filter(d -> d.id().equals(PANEL)).forEach(d ->
                s.registry.register(d, c -> VoicePanelFeature.install(c, s.app)));
    }
    private static final class Client extends ResultReceiver {
        final ResultReceiver host;
        Bundle page;
        int closed;
        int state = IDLE, index = -1;
        String rates;
        final boolean controls;
        Client(Session s) throws Exception { this(s, true); }
        Client(Session s, boolean controls) throws Exception {
            super(null);
            this.controls = controls;
            var intent = Context.launched;
            check(intent != null && "com.nice.mm.VoicePanelActivity".equals(intent.className), "Explicit panel");
            Context.launched = null;
            host = intent.getParcelableExtra(RECEIVER);
            var data = new Bundle(); data.putParcelable(RECEIVER, this);
            if (controls) data.putBoolean(CONTROLS, true);
            host.send(READY, data); settle(s);
            check(page != null, "First response closed=" + closed + " errors=" + s.errors);
        }
        @Override protected void onReceiveResult(int code, Bundle data) {
            if (code == CLOSE) closed++;
            else if (code == PLAYBACK) {
                check(controls && page != null && data.getStringArrayList(ROWS) == null, "State-only playback reply");
                int revision = data.getInt(REVISION);
                check(revision >= page.getInt(REVISION) && revision <= page.getInt(REVISION) + 1, "Playback revision");
                page.putInt(REVISION, revision);
                index = data.getInt(INDEX);
                state = data.getInt(STATE);
                rates = data.getString(RATES);
            } else {
                check(code == CONTENT && data != null, "Bounded content response");
                page = data;
                state = IDLE;
                index = -1;
            }
        }
        void act(int code, int index, String name) {
            var data = new Bundle(); data.putInt(REVISION, page.getInt(REVISION)); data.putInt(INDEX, index);
            if (name != null) data.putString(code == SEARCH ? QUERY :
                    code == COMPARE || code == SEND || code == SEND_SONG ? TONE : NAME, name);
            host.send(code, data);
        }
        List<String> rows() { return page.getStringArrayList(ROWS); }
    }
    private static void attach(ChatFooter f) throws Throwable {
        var target = ChatFooter.class.getDeclaredMethod("onAttachedToWindow");
        onUi(() -> dispatch(target, f, new Object[0], args -> { f.onAttachedToWindow(); return null; }));
    }
    private static Client open(Session s, ChatFooter f) throws Throwable {
        onUi(() -> check(f.q.mListenerInfo.mOnLongClickListener.onLongClick(f.q), "Mode switch long press"));
        return new Client(s);
    }
    private static Client openLocal(Session s, ChatFooter f) throws Throwable {
        var panel = open(s, f);
        panel.act(SELECT_GROUP, 0, null); settle(s);
        return panel;
    }
    private static void fileFailures(Session s, ChatFooter footer, Path base, int sent) throws Throwable {
        var cache = s.app.getCacheDir().toPath().resolve("Nice_voice_tools/voice_panel");
        var empty = Files.createFile(base.resolve("empty.amr"));
        var oversized = base.resolve("large.amr");
        try (var file = new java.io.RandomAccessFile(oversized.toFile(), "rw")) {
            file.setLength(com.nice.mm.core.feature.VoicePreviewSettings.MAX_AUDIO_BYTES + 1);
        }
        var panel = openLocal(s, footer);
        int released = me.yun.silk.AacCodec.OwnedMonoDecoder.closed;
        for (var source : List.of(empty, oversized)) {
            int revision = panel.page.getInt(REVISION);
            panel.act(SEND, panel.rows().indexOf(source.getFileName().toString()), null);
            settle(s);
            check(panel.closed == 0 && panel.page.getInt(REVISION) > revision &&
                    !panel.page.getString(NOTE).isBlank() && Files.exists(source) && !Files.exists(cache) &&
                    me.yun.silk.AacCodec.OwnedMonoDecoder.closed == released &&
                    com.tencent.mm.modelbase.r1.sent.size() == sent, "Refuse bad size before codec, panel still usable");
        }
        Files.delete(empty);
        Files.delete(oversized);
        me.yun.silk.AacCodec.OwnedMonoDecoder.afterPcm = () -> panel.host.send(CANCEL, null);
        try {
            panel.act(SEND, panel.rows().indexOf("convert.amr"), null);
            settle(s);
        } finally {
            me.yun.silk.AacCodec.OwnedMonoDecoder.afterPcm = null;
        }
        check(panel.closed == 1 && me.yun.silk.AacCodec.OwnedMonoDecoder.closed == released + 1 &&
                !Files.exists(cache) && Files.exists(base.resolve("convert.amr")) &&
                com.tencent.mm.modelbase.r1.sent.size() == sent, "Cancel during decode releases PCM and decoder, no dispatch");
    }
    private static void actions(Path root) throws Throwable {
        try (var s = new Session(false)) {
            setup(s); s.apply(); check(nativeHooks.isEmpty(), "Off by default");
            switchTo(s, PREVIEW, true); switchTo(s, PANEL, true); enabled(s, PANEL);
            check(nativeHooks.size() == 4 && s.app.callbacks() == 2, "Only two additional footer targets");
            var activity = new LauncherUI(); var f = new ChatFooter(activity); f.setUserName("friend-b");
            var prior = new AtomicInteger();
            View.OnLongClickListener old = v -> { prior.incrementAndGet(); return false; };
            f.q.setOnLongClickListener(old); attach(f); attach(f);
            f.mode = 2;
            onUi(() -> check(!f.q.mListenerInfo.mOnLongClickListener.onLongClick(f.q), "Keyboard mode falls back"));
            check(prior.get() == 1 && f.q.attaches.size() == 1, "No duplicate listener"); f.mode = 1;
            var base = root.resolve("Android/media/com.tencent.mm/Nice/Voice");
            var group = Files.createDirectories(base.resolve("常用"));
            var original = Files.write(root.resolve("original.silk"), SILK); wb0.b.voicePath = original.toString();
            var row = new View(activity); var menu = new kj5.i4(activity);
            var msg = message(305, "friend-b"); msg.field_imgPath = "original.silk"; row.setTag(new ps(msg));
            var calls = new AtomicInteger();
            msg.field_type = 1;
            onUi(() -> dispatch(CREATE, new com.tencent.mm.ui.chatting.viewitems.o0(), new Object[]{menu,row,null}, args -> null));
            check(menu.findItem(BOOKMARK) == null, "Non-voice untouched"); msg.field_type = 34;
            onUi(() -> dispatch(CREATE, new com.tencent.mm.ui.chatting.viewitems.o0(), new Object[]{menu,row,null}, args -> { calls.incrementAndGet(); return null; }));
            onUi(() -> dispatch(CREATE, new com.tencent.mm.ui.chatting.viewitems.o0(), new Object[]{menu,row,null}, args -> null));
            var item = menu.findItem(BOOKMARK);
            check(item != null && item.getIcon() != null && "Nice收藏".contentEquals(item.getTitle()) && menu.size() == 2,
                    "Bookmark and preview coexist " + s.errors);
            onUi(() -> dispatch(CLICK, new com.tencent.mm.ui.chatting.viewitems.r0(), new Object[]{item,0}, args -> { calls.incrementAndGet(); return null; }));
            var picker = new Client(s);
            check(calls.get() == 2 && picker.page.getBoolean(PICK) && picker.page.getStringArrayList(GROUPS).equals(List.of("默认","常用")), "Native callbacks and chooser");
            // The download advances after decoding but before publication. The private copy
            // and the in-folder staging file must both disappear; the same picker can retry.
            Files.writeString(original, "#!AMR incomplete");
            me.yun.silk.AacCodec.OwnedMonoDecoder.afterPcm = () -> {
                try { Files.write(original, SILK, java.nio.file.StandardOpenOption.APPEND); }
                catch (java.io.IOException e) { throw new java.io.UncheckedIOException(e); }
            };
            int pickRevision = picker.page.getInt(REVISION);
            try {
                picker.act(COLLECT, 1, null);
                settle(s);
            } finally {
                me.yun.silk.AacCodec.OwnedMonoDecoder.afterPcm = null;
            }
            try (var files = Files.list(group)) {
                check(picker.closed == 0 && picker.page.getInt(REVISION) > pickRevision &&
                        picker.page.getString(NOTE).contains("收藏失败") && files.findAny().isEmpty() &&
                        Files.size(original) > SILK.length &&
                        !Files.exists(s.app.getCacheDir().toPath().resolve("Nice_voice_tools/voice_panel")),
                        "Source changed: no clip or staging left, no loss of original");
            }
            check(s.errors.size() == 1 && s.errors.get(0) instanceof IllegalStateException,
                    "Only the failed publish was reported: " + s.errors);
            s.errors.clear();
            Files.write(original, SILK);
            s.values.put(VoicePanelSettings.HIFI.id(), true); s.apply(); VoicePanelRuntime.configure(s.values);
            SilkCodec.observe = true;
            try {
                picker.act(COLLECT, 1, null); settle(s);
                check(SilkCodec.reads == 0 && SilkCodec.writes == 0, "Collection never applies HiFi");
            } finally { SilkCodec.observe = false; }
            s.values.put(VoicePanelSettings.HIFI.id(), false); s.apply(); VoicePanelRuntime.configure(s.values);
            try (var files = Files.list(group)) {
                var saved = files.toList();
                check(picker.closed == 1 && saved.size() == 1 && saved.get(0).toString().endsWith(".silk") &&
                        Arrays.equals(SILK, Files.readAllBytes(saved.get(0))), "One committed clip, no staging residue " + s.errors);
            }
            for (int i = 0; i < 6; i++) Files.write(base.resolve("row" + i + ".silk"), SILK);
            var panel = open(s, f);
            check(panel.page.getBoolean(PLAYLIST) && panel.page.getStringArrayList(GROUPS).equals(List.of("歌单", "默认", "常用")),
                    "Fixed playlist group is first");
            panel.act(SELECT_GROUP, 0, null); settle(s);
            check(!panel.page.getBoolean(PLAYLIST) && panel.rows().size() == 6, "Six rows available behind five-row viewport");
            var stale = new Bundle(); stale.putInt(REVISION, panel.page.getInt(REVISION)); stale.putInt(INDEX, 0);
            panel.act(SELECT_GROUP, 1, null); settle(s);
            check(panel.rows().size() == 1 && panel.page.getInt(GROUP) == 2, "Folder-specific listing");
            panel.act(RENAME, 0, "新名字"); settle(s);
            check(panel.rows().equals(List.of("新名字.silk")) && Files.exists(group.resolve("新名字.silk")), "Real rename");
            int before = com.tencent.mm.modelbase.r1.sent.size();
            panel.host.send(SEND, stale); settle(s);
            check(com.tencent.mm.modelbase.r1.sent.size() == before, "Stale revision rejected");
            panel.act(SEND, 0, null); Handler.drain(); panel.act(SEND, 0, null); settle(s);
            check(com.tencent.mm.modelbase.r1.sent.size() == before + 1 && "friend-b".equals(v61.d1.recipient) &&
                    Arrays.equals(Files.readAllBytes(root.resolve(v61.d1.lastName)), SILK) && panel.closed == 1,
                    "Single native submission, exact current chat " + s.errors);
            check(charged(s,"capabilityLeases",PANEL) == 0 && !Files.exists(s.app.getCacheDir().toPath().resolve("Nice_voice_tools/voice_panel")), "Borrow and work released");
            var moved = openLocal(s, f);
            var user = ChatFooter.class.getDeclaredMethod("setUserName", String.class);
            onUi(() -> dispatch(user, f, new Object[]{"different"}, args -> { f.setUserName("different"); return null; }));
            moved.act(SEND, 0, null); settle(s);
            check(moved.closed == 1 && com.tencent.mm.modelbase.r1.sent.size() == before + 1, "No send after chat switch");
            var cancelled = openLocal(s, f); int removed = v61.d1.removed;
            v61.o.created = () -> { for (var l : s.app.lifecycle) l.onActivityDestroyed(activity); };
            try { cancelled.act(SEND, 0, null); settle(s); } finally { v61.o.created = null; }
            check(cancelled.closed == 1 && v61.d1.removed == removed + 1 && com.tencent.mm.modelbase.r1.sent.size() == before + 1, "Source loss rolls back before network");
            var external = Files.writeString(base.resolve("convert.amr"), "#!AMR\nexample");
            switchTo(s, PREVIEW, false); settle(s); enabled(s, PANEL);
            check(s.app.callbacks() == 1, "Panel owns its window without preview");
            fileFailures(s, f, base, before + 1);
            var converted = openLocal(s, f);
            converted.act(SEND, converted.rows().indexOf("convert.amr"), null); settle(s);
            check(converted.closed==1 && Arrays.equals(SILK, Files.readAllBytes(root.resolve(v61.d1.lastName))) &&
                    Files.readString(external).startsWith("#!AMR") && com.tencent.mm.modelbase.r1.sent.size() == before + 2,
                    "Managed decoder boundary: original intact, normalized SILK submitted");
            switchTo(s, PREVIEW, true); enabled(s, PREVIEW);
            var invalid = openLocal(s, f);
            invalid.act(SEND, 0, null); invalid.host.send(CANCEL, null); settle(s);
            check(invalid.closed==1 && com.tencent.mm.modelbase.r1.sent.size()==before+2, "Cancel before dispatch");
            var account = openLocal(s, f); String previous = b41.y1.current;
            try {
                b41.y1.current="other-account"; account.act(SEND,0,null); settle(s);
                check(account.closed==1 && com.tencent.mm.modelbase.r1.sent.size()==before+2, "Changed account rejected");
            } finally { b41.y1.current=previous; }
            switchTo(s, PANEL, false); settle(s); s.apply(); enabled(s, PREVIEW);
            check(f.q.mListenerInfo.mOnLongClickListener == old && f.q.attaches.isEmpty(), "Restore original listener");
            check(nativeHooks.size() == 2 && s.errors.isEmpty(), "Preview survives " + s.errors);
        } finally { wb0.b.voicePath = ""; }
    }

    private static void previewBudget(Path root, ResourceBudget disk) throws Throwable {
        long mib = 1024L * 1024, base = 20 * mib;
        int count = 20000;
        long peak = base + (count * 800L + 65536 - 10 * mib);
        byte[] bytes = VoicePlaybackChecks.framedSilk(2, count);
        var source = Files.write(root.resolve("long-panel.silk"), bytes);
        try (var s = new Session(false)) {
            var owner = new java.util.concurrent.atomic.AtomicReference<com.nice.mm.core.feature.FeatureContext>();
            var definition = FeatureDefinitions.all().stream().filter(d -> d.id().equals(PANEL)).findFirst().orElseThrow();
            s.registry.register(definition, owner::set); switchTo(s, PANEL, true);
            var work = s.app.getCacheDir().toPath().resolve("Nice_voice_tools/voice_panel");
            try (var files = new VoiceTransferFiles(owner.get(), s.app, () -> true)) {
                try (var held = disk.reserve(PANEL, 74 * mib - peak + 1)) {
                    try { files.preparePanelPreview(source.toFile()); throw new AssertionError("Scratch overbooking"); }
                    catch (java.util.concurrent.RejectedExecutionException expected) {
                        check(!Files.exists(work.resolve("preview/audio.mp3")), "No encoder writes without capacity");
                    } finally { files.close(); }
                    check(files.clean() && disk.used(PANEL) == 74 * mib - peak + 1, "Reject without releasing another lease");
                }
                try (var held = disk.reserve(PANEL, 74 * mib - peak); var audio = files.preparePanelPreview(source.toFile())) {
                    check(!Files.exists(work) && audio.getDescriptor().getFileDescriptor().valid() &&
                            disk.used(PANEL) == 74 * mib - peak + base, "Exact peak accepted, only player charge remains");
                }
            }
            try (var files = new VoiceTransferFiles(owner.get(), s.app, () -> disk.used(PANEL) < peak)) {
                try { files.preparePanelPreview(source.toFile()); throw new AssertionError("Late cancellation"); }
                catch (IllegalStateException expected) {
                    check(disk.used(PANEL) == peak && Files.exists(work.resolve("preview/audio.mp3")), "Cancel after encoding");
                }
                var path = VoiceTransferFiles.class.getDeclaredField("work"); path.setAccessible(true);
                path.set(files, new java.io.File(work.toString()) { @Override public boolean delete() { return false; } });
                try { files.close(); throw new AssertionError("Expected directory cleanup failure"); }
                catch (IllegalStateException expected) {
                    files.releaseCleanPermit();
                    check(!files.clean() && disk.used(PANEL) == peak, "Failed cleanup retains both charges");
                } finally { path.set(files, work.toFile()); }
                files.close();
                check(files.clean() && disk.used(PANEL) == 0 && !Files.exists(work), "Retry releases all temporary storage");
            }
            check(Arrays.equals(bytes, Files.readAllBytes(source)), "Playback never changes the favorite");
        }
        System.out.println("PASS panel preview scratch exact capacity, one byte over, descriptor transfer, cancellation and cleanup retry");
    }

    private static void durationSettings(Session s, boolean enabled, int seconds) {
        s.values.put(FakeVoiceDurationSettings.ENABLED.id(), enabled);
        s.values.put(FakeVoiceDurationSettings.SECONDS.id(), seconds);
        s.apply();
        VoicePanelRuntime.configure(s.values);
    }

    private static void durationSends(Path root, PanelMusicFixture qq) throws Throwable {
        var profile = VoiceProfileChecks.environment().profile();
        boolean modern = profile == com.nice.mm.core.host.HostProfile.V8080_3220;
        var anchors = modern ? FakeVoiceDurationRuntimeChecks.v8080Anchors() : FakeVoiceDurationRuntimeChecks.anchors();
        var recorder = modern ? new bm.y0() : new FakeVoiceDurationRuntimeChecks.Recorder();
        var getter = recorder.getClass().getDeclaredMethod("c");
        var local = root.resolve("Android/media/com.tencent.mm/Nice/Voice/duration.silk");
        try (var s = new Session(false)) {
            setup(s);
            var caps = (com.nice.mm.core.host.HostCapabilities)field(s.services, RuntimeServices.class, "capabilities");
            caps.register(com.nice.mm.runtime.host.HostDomains.DEX, () ->
                    FakeVoiceDurationRuntimeChecks.locator(anchors, () -> { }, profile));
            s.registry.register(FakeVoiceDurationRuntimeChecks.definition(),
                    com.nice.mm.runtime.features.voice.FakeVoiceDurationFeature::install);
            var footer = new ChatFooter(new LauncherUI()); footer.setUserName("friend-b");
            for (int i = 0; i < 20; i++) {
                if ((i & 1) == 0) durationSettings(s, true, 5);
                switchTo(s, PANEL, true); durationSettings(s, true, 5);
                enabled(s, PANEL); enabled(s, FakeVoiceDurationSettings.ID);
                check(dispatch(getter, recorder, new Object[0], a -> 17L).equals(5000L), "Recorder coexists with panel");
                if ((i & 2) == 0) {
                    durationSettings(s, false, 5); enabled(s, PANEL);
                    switchTo(s, PANEL, false);
                } else {
                    switchTo(s, PANEL, false); enabled(s, FakeVoiceDurationSettings.ID);
                    check(dispatch(getter, recorder, new Object[0], a -> 17L).equals(5000L), "Recorder survives panel close");
                    durationSettings(s, false, 5);
                }
                check(nativeHooks.isEmpty() && charged(s, "cacheBytes", PANEL) == 0, "Independent teardown " + i);
            }
            switchTo(s, PANEL, true); attach(footer);
            // Actual milliseconds, configured seconds (zero means off), message milliseconds, file bytes.
            int[][] cases = {{2000,0,2000,16}, {2000,60,60000,16}, {60000,5,5000,16},
                    {60001,1,1000,16}, {163960,5,5000,16}, {163960,0,60000,16},
                    {2000,1,1000,459999}, {2000,1,1000,460000}};
            qq.mode = Mode.NORMAL;
            for (boolean song : new boolean[]{false,true}) for (var entry : cases) {
                int actual = entry[0], seconds = entry[1], bytes = entry[3];
                if (song && bytes != SILK.length) continue;
                byte[] original = SILK;
                if (bytes != SILK.length) {
                    original = java.util.Arrays.copyOf(VoicePlaybackChecks.framedSilk(2, (bytes - 10) / 6), bytes);
                    int tail = (bytes - 10) % 6;
                    original[bytes - tail - 6] += (byte)tail;
                }
                Files.write(local, original);
                var panel = song ? open(s, footer) : openLocal(s, footer);
                if (song) { panel.act(SEARCH, -1, "测试"); settle(s); }
                // Refresh an already open window. No panel restart or replacement of its listener.
                var listener = footer.q.mListenerInfo.mOnLongClickListener;
                durationSettings(s, seconds != 0, seconds == 0 ? 37 : seconds);
                check(listener == footer.q.mListenerInfo.mOnLongClickListener && panel.closed == 0, "Live panel survives refresh");
                me.yun.silk.SilkCodec.duration = actual;
                int sent = com.tencent.mm.modelbase.r1.sent.size();
                panel.act(song ? SEND_SONG : SEND, song ? 0 : panel.rows().indexOf("duration.silk"), null); settle(s);
                check(panel.closed == 1 && com.tencent.mm.modelbase.r1.sent.size() == sent + 1 &&
                        v61.d1.duration == entry[2] && v61.o.cdn == (actual > 60000 || bytes >= 460000),
                        "Panel display and upload song=" + song + Arrays.toString(entry) + s.errors);
                check(Arrays.equals(original, Files.readAllBytes(root.resolve(v61.d1.lastName))) &&
                        Arrays.equals(original, Files.readAllBytes(local)), "Message metadata leaves audio intact");
            }
            for (boolean repeated : new boolean[]{false, true}) {
                var clean = repeated ? VoicePlaybackChecks.receivedPackets(687, 38077) : VoicePlaybackChecks.receivedPackets();
                var received = repeated ? VoicePlaybackChecks.repeatedEnd(clean) : VoicePlaybackChecks.padded(clean, 0x8000, 20102);
                Files.write(local, received);
                var padded = openLocal(s, footer);
                int sentBefore = com.tencent.mm.modelbase.r1.sent.size();
                int row = padded.rows().indexOf("duration.silk");
                padded.act(PREVIEW_AUDIO, row, null); settle(s);
                var player = MediaPlayer.last;
                onUi(player::completePreparation);
                check(padded.state == PLAYING && player.starts == 1 && player.descriptor.valid(),
                        "Received SILK supplies a playable panel descriptor");
                onUi(player::completePlayback); settle(s);
                check(player.released && !player.descriptor.valid(), "Release after padded track");
                padded.act(SEND, row, null); settle(s);
                check(padded.closed == 1 && com.tencent.mm.modelbase.r1.sent.size() == sentBefore + 1 &&
                        Arrays.equals(clean, Files.readAllBytes(root.resolve(v61.d1.lastName))) &&
                        Arrays.equals(received, Files.readAllBytes(local)), "Panel sends verified packets, library original unchanged");
            }
            durationSettings(s, false, 37); switchTo(s, PANEL, false);
            check(nativeHooks.isEmpty() && s.errors.isEmpty(), "No duration/panel residue " + s.errors);
        } finally {
            me.yun.silk.SilkCodec.duration = 2000; Files.deleteIfExists(local);
        }
        System.out.println("PASS panel local/song labels, live settings, 1/5/60 s, CDN 60000/60001 ms and 459999/460000 B, 20 recorder cycles");
    }

    private static void playlistCleanup(Path root, PanelMusicFixture qq, ResourceBudget disk) throws Throwable {
        try (var s = new Session(false)) {
            setup(s); switchTo(s, PANEL, true); enabled(s, PANEL);
            var footer = new ChatFooter(new LauncherUI()); footer.setUserName("friend-b"); attach(footer);
            var panel = open(s, footer);
            int sent = com.tencent.mm.modelbase.r1.sent.size();
            int opened = qq.opened.get();
            qq.failDisconnect = true;
            try {
                panel.act(SEARCH, -1, "释放失败"); settle(s);
                check(qq.opened.get() == opened + 1 && qq.active.get() == 1 && !s.errors.isEmpty(),
                        "Failed disconnect retained, fallback must not replace it");
            } finally { qq.failDisconnect = false; }
            s.errors.clear();
            panel.act(SEARCH, -1, "恢复"); settle(s);
            check(qq.active.get() == 0 && !panel.page.getStringArrayList(SONGS).isEmpty() && s.errors.isEmpty(),
                    "Retry disconnect before the next search");

            int decoders = me.yun.silk.AacCodec.OwnedMonoDecoder.closed;
            qq.mode = Mode.EXACT;
            me.yun.silk.AacCodec.OwnedMonoDecoder.failClose = true;
            try {
                panel.act(SEND_SONG, 1, null); settle(s);
                check(qq.active.get() == 0 && disk.used(PANEL) == 74L * 1024 * 1024 && !s.errors.isEmpty() &&
                        com.tencent.mm.modelbase.r1.sent.size() == sent, "10 MiB accepted, failed decoder close stays charged");
            } finally {
                qq.mode = Mode.NORMAL;
                me.yun.silk.AacCodec.OwnedMonoDecoder.failClose = false;
            }
            s.errors.clear();
            panel.act(SEARCH, -1, "恢复"); settle(s);
            check(disk.used(PANEL) == 0 && me.yun.silk.AacCodec.OwnedMonoDecoder.closed == decoders + 1 &&
                    s.errors.isEmpty(), "Retry decoder cleanup without retaining the song lease");
            int removed = v61.d1.removed;
            v61.o.created = () -> panel.host.send(CANCEL, null);
            try { panel.act(SEND_SONG, 0, null); settle(s); }
            finally { v61.o.created = null; }
            check(panel.closed == 1 && v61.d1.removed == removed + 1 && disk.used(PANEL) == 0 &&
                    com.tencent.mm.modelbase.r1.sent.size() == sent, "Cancelled song rolls back before network handoff");

            Path clip = Files.write(root.resolve("Android/media/com.tencent.mm/Nice/Voice/cleanup.silk"), SILK);
            var local = openLocal(s, footer);
            local.act(PREVIEW_AUDIO, local.rows().indexOf("cleanup.silk"), null); settle(s);
            var player = MediaPlayer.last;
            onUi(player::completePreparation);
            player.failRelease = true;
            try {
                onUi(player::completePlayback);
                check(!player.released && player.descriptor.valid() && disk.used(PANEL) == 20L * 1024 * 1024 &&
                        !s.errors.isEmpty(), "Player must release before the descriptor lease");
            } finally { player.failRelease = false; }
            s.errors.clear();
            android.os.ParcelFileDescriptor.failClose = true;
            try {
                switchTo(s, PANEL, false); settle(s);
                check(player.released && player.descriptor.valid() && !s.errors.isEmpty() &&
                        charged(s, "cacheBytes", PANEL) == VoicePanelSettings.STATE_BYTES &&
                        disk.used(PANEL) == 20L * 1024 * 1024, "Descriptor close failure retains state and disk");
                switchTo(s, PANEL, true);
                check(!"ENABLED".equals(s.registry.states().get(PANEL)), "Old preview owner blocks reinstall");
            } finally { android.os.ParcelFileDescriptor.failClose = false; }
            switchTo(s, PANEL, false); settle(s); s.apply();
            check(!player.descriptor.valid() && disk.used(PANEL) == 0 && charged(s, "cacheBytes", PANEL) == 0 &&
                    Arrays.equals(SILK, Files.readAllBytes(clip)), "Cleanup retry leaves user audio intact");
        }
        System.out.println("PASS playlist disconnect/decoder/player/descriptor retry, exact 10 MiB and cancellation at upload");
    }

    private static void playlist(Path root) throws Throwable {
        var qq = new PanelMusicFixture();
        qq.install();
        var disk = (ResourceBudget) field(null, Class.forName("com.nice.mm.runtime.host.forward.VoiceTransferFiles"), "DISK");
        long songBytes = 74L * 1024 * 1024;
        try (var s = new Session(false)) {
            setup(s); switchTo(s, PANEL, true); enabled(s, PANEL);
            var f = new ChatFooter(new LauncherUI()); f.setUserName("friend-b"); attach(f);
            var folder = root.resolve("Android/media/com.tencent.mm/Nice/Voice");
            var work = s.app.getCacheDir().toPath().resolve("Nice_voice_tools/voice_panel");
            int sent = com.tencent.mm.modelbase.r1.sent.size();
            var panel = open(s, f);
            check(panel.page.getInt(GROUP) == 0 && !panel.page.getBoolean(RENAMEABLE) && !panel.page.getBoolean(DELETABLE), "Playlist protected");
            panel.act(ADD_GROUP, -1, "试音"); settle(s);
            check(panel.page.getBoolean(RENAMEABLE) && panel.page.getBoolean(DELETABLE) && !panel.page.getBoolean(PLAYLIST) &&
                    Files.isDirectory(folder.resolve("试音")), "New local group selected");
            Files.write(folder.resolve("试音/本地.silk"), SILK);
            panel.act(RENAME_GROUP, -1, "试听组"); settle(s);
            var local = folder.resolve("试听组/本地.silk");
            check(panel.rows().equals(List.of("本地.silk")) && Files.exists(local) &&
                    panel.page.getStringArrayList(GROUPS).get(panel.page.getInt(GROUP)).equals("试听组"), "Group index after rename");
            panel.act(PREVIEW_AUDIO, 0, null); settle(s);
            var first = MediaPlayer.last;
            check(first != null && first.descriptor != null && first.descriptor.valid() && first.prepareCalls == 1 &&
                    disk.used(PANEL) == 20L * 1024 * 1024 && !Files.exists(work), "SILK prepared under preview lease: " + s.errors);
            check(Arrays.equals(first.header, new byte[]{'I','D','3'}), "SILK reaches player through MP3 adapter");
            check(panel.state == PREPARING && panel.index == 0, "Wait for the real start");
            onUi(first::completePreparation);
            check(panel.state == PLAYING && first.starts == 1 && Arrays.equals(Files.readAllBytes(local), SILK),
                    "Preview leaves original intact");
            first.position = 847;
            int beforePause = panel.page.getInt(REVISION);
            panel.act(TOGGLE_AUDIO, 0, null); settle(s);
            check(panel.state == PAUSED && panel.index == 0 && first.pauses == 1 && !first.released &&
                    first.descriptor.valid() && disk.used(PANEL) == 20L * 1024 * 1024, "Pause keeps descriptor and lease");
            var duplicate = new Bundle(); duplicate.putInt(REVISION, beforePause); duplicate.putInt(INDEX, 0);
            panel.host.send(TOGGLE_AUDIO, duplicate); settle(s);
            check(panel.state == PAUSED && first.starts == 1, "Ignore stale duplicate pause");
            panel.act(TOGGLE_AUDIO, 0, null); settle(s);
            check(panel.state == PLAYING && MediaPlayer.last == first && first.starts == 2 &&
                    first.position == 847 && first.prepareCalls == 1, "Resume same player without seek or reprepare");
            panel.act(PREVIEW_AUDIO, 0, null); settle(s);
            var second = MediaPlayer.last;
            check(first.released && second != first && !first.descriptor.valid(), "Replaced preview released");
            onUi(first::completePreparation);
            onUi(first::completePlayback);
            check(first.starts == 2 && !second.released && panel.state == PREPARING, "Ignore old prepared and completion");
            onUi(second::completePreparation); onUi(second::completePlayback);
            check(second.released && disk.used(PANEL) == 0 && panel.state == IDLE && panel.index == -1,
                    "Preview completion releases charge and resets controls");
            panel.act(TOGGLE_AUDIO, 0, null); settle(s);
            check(panel.state == IDLE && MediaPlayer.last == second, "Completion racing pause cannot restart playback");
            panel.act(DELETE, 0, null); settle(s);
            check(panel.rows().isEmpty() && !Files.exists(local), "Delete and refresh");
            panel.act(SELECT_GROUP, 0, null); settle(s);
            check(panel.page.getBoolean(RENAMEABLE) && !panel.page.getBoolean(DELETABLE) &&
                    !panel.page.getBoolean(PLAYLIST), "Default group only permits rename");
            panel.act(RENAME_GROUP, -1, "我的收藏"); settle(s);
            check(panel.page.getInt(GROUP) == 1 && panel.page.getStringArrayList(GROUPS).get(1).equals("我的收藏") &&
                    panel.page.getBoolean(RENAMEABLE) && !panel.page.getBoolean(DELETABLE), "Renamed root still protected");
            Files.write(folder.resolve("切换.silk"), SILK);
            Files.write(local, SILK);
            panel.act(SELECT_GROUP, panel.page.getStringArrayList(GROUPS).indexOf("试听组") - 1, null); settle(s);
            check(panel.rows().equals(List.of("本地.silk")) && panel.page.getBoolean(DELETABLE), "Delete confirmed group only");
            panel.act(DELETE_GROUP, -1, null); settle(s);
            check(panel.page.getInt(GROUP) == 1 && panel.rows().contains("本地.silk") &&
                    panel.page.getStringArrayList(GROUPS).get(1).equals("我的收藏") && !Files.exists(local.getParent()) &&
                    Arrays.equals(Files.readAllBytes(folder.resolve("本地.silk")), SILK), "Move into renamed root and select it");
            int originalRow = panel.rows().indexOf("本地.silk"), otherRow = panel.rows().indexOf("切换.silk");
            panel.act(PREVIEW_AUDIO, originalRow, null); settle(s);
            var original = MediaPlayer.last; onUi(original::completePreparation);
            panel.act(TOGGLE_AUDIO, originalRow, null); settle(s);
            check(panel.state == PAUSED && panel.index == originalRow, "Pause before switching rows");
            panel.act(PREVIEW_AUDIO, otherRow, null); settle(s);
            var other = MediaPlayer.last; onUi(other::completePreparation);
            onUi(original::completePlayback);
            check(original.released && !original.descriptor.valid() && panel.index == otherRow &&
                    panel.state == PLAYING && other.starts == 1 && !other.released, "Only the new row is playing");
            panel.act(TOGGLE_AUDIO, otherRow, null); settle(s);
            check(panel.state == PAUSED && other.descriptor.valid(), "Second row paused");
            panel.act(SELECT_PLAYLIST, 0, null); settle(s);
            check(other.released && !other.descriptor.valid() && panel.state == IDLE && disk.used(PANEL) == 0,
                    "Switching groups releases paused player and disk lease");
            check(panel.page.getBoolean(PLAYLIST) && panel.rows().isEmpty(), "Local to playlist");
            qq.mode = Mode.MISSING; panel.act(SEARCH, -1, "断网"); settle(s);
            check(panel.page.getString(NOTE).contains("搜索失败"), "Failure distinct from empty search");
            qq.mode = Mode.EMPTY; panel.act(SEARCH, -1, "无结果"); settle(s);
            check(panel.page.getStringArrayList(SONGS).isEmpty() && panel.page.getString(NOTE).isEmpty(), "Empty response");
            qq.mode = Mode.SMART; panel.act(SEARCH, -1, "候选"); settle(s);
            check(panel.page.getStringArrayList(SONGS).equals(List.of("候选")), "Smartbox fallback");
            panel.act(PREVIEW_AUDIO, 0, null); settle(s);
            var fallback = MediaPlayer.last;
            check(PanelMusicFixture.AUDIO.equals(fallback.url) && "smart".equals(qq.requestedMid), "Resolve selected fallback");
            onUi(fallback::failPlayback);
            check(fallback.released && panel.state == IDLE && panel.index == -1, "Async error releases player and resets controls");
            qq.mode = Mode.NORMAL; panel.act(SEARCH, -1, "  歌曲 & +  "); settle(s);
            var names = panel.page.getStringArrayList(SONGS);
            check("歌曲 & +".equals(qq.keyword) && qq.keyword.equals(panel.page.getString(QUERY)) &&
                    names.size() == VoicePanelSettings.MAX_SONGS && names.get(1).equals("曲目1") &&
                    panel.page.getStringArrayList(ARTISTS).get(0).equals("甲 / 乙"), "Bounded search and deduplication");
            panel.act(PREVIEW_AUDIO, 1, null); settle(s);
            var stream = MediaPlayer.last; onUi(stream::completePreparation);
            check(stream.starts == 1 && qq.downloads.get() == 0 && "track1".equals(qq.requestedMid), "Preview uses selected stream");
            panel.act(TOGGLE_AUDIO, 1, null); settle(s);
            check(panel.state == PAUSED && stream.pauses == 1, "Stream pause");
            panel.act(TOGGLE_AUDIO, 1, null); settle(s);
            check(panel.state == PLAYING && stream.starts == 2 && stream.prepareCalls == 1 &&
                    stream == MediaPlayer.last && qq.downloads.get() == 0, "Resume original stream");
            try (var held = disk.reserve(PANEL, 1)) {
                panel.act(SEND_SONG, 1, null); settle(s);
                check(stream.released && panel.page.getString(NOTE).contains("空间") && disk.used(PANEL) == 1 &&
                        qq.downloads.get() == 0, "Reject before download without releasing another reservation");
            }
            for (var mode : List.of(Mode.UNAVAILABLE, Mode.TOO_LARGE, Mode.STREAM_OVERFLOW, Mode.SHORT, Mode.LOOP, Mode.DOWNGRADE)) {
                qq.mode = mode;
                int count = qq.downloads.get();
                panel.act(SEND_SONG, 1, null); settle(s);
                check(panel.closed == 0 && !panel.page.getString(NOTE).isBlank() && qq.active.get() == 0 &&
                        !Files.exists(work) && disk.used(PANEL) == 0 && com.tencent.mm.modelbase.r1.sent.size() == sent,
                        "Refuse and clean up " + mode);
                if (mode == Mode.LOOP) check(qq.downloads.get() - count == 4, "Three redirects maximum");
                if (mode == Mode.DOWNGRADE) check(qq.downloads.get() - count == 1, "No TLS downgrade");
            }
            qq.mode = Mode.NORMAL;
            qq.reading = () -> panel.host.send(CANCEL, null);
            panel.act(SEND_SONG, 2, null); settle(s);
            check(panel.closed == 1 && disk.used(PANEL) == 0 && !Files.exists(work) && qq.active.get() == 0 &&
                    com.tencent.mm.modelbase.r1.sent.size() == sent, "Cancel in download stops before decode");
            qq.reading = null;
            var moved = open(s, f);
            moved.act(SEARCH, -1, "测试"); settle(s);
            me.yun.silk.AacCodec.OwnedMonoDecoder.afterPcm = () -> f.setUserName("friend-a");
            try { moved.act(SEND_SONG, 0, null); settle(s); }
            finally { me.yun.silk.AacCodec.OwnedMonoDecoder.afterPcm = null; }
            check(moved.closed == 1 && disk.used(PANEL) == 0 && !Files.exists(work) &&
                    com.tencent.mm.modelbase.r1.sent.size() == sent, "Changed recipient at upload boundary rejected");
            f.setUserName("friend-b");
            var song = open(s, f);
            song.act(SEARCH, -1, "测试"); settle(s);
            int released = me.yun.silk.AacCodec.OwnedMonoDecoder.closed;
            var chargedDuringRead = new java.util.concurrent.atomic.AtomicLong();
            var chargedDuringPcm = new java.util.concurrent.atomic.AtomicLong();
            qq.reading = () -> chargedDuringRead.set(disk.used(PANEL));
            me.yun.silk.AacCodec.OwnedMonoDecoder.sampleRate = 44100;
            me.yun.silk.SilkCodec.duration = 240000;
            me.yun.silk.AacCodec.OwnedMonoDecoder.afterPcm = () -> {
                chargedDuringPcm.set(disk.used(PANEL));
                try (var pcm = new java.io.RandomAccessFile(work.resolve("voice.pcm").toFile(), "rw")) {
                    pcm.setLength(44100L * 2 * 240);
                } catch (java.io.IOException e) { throw new java.io.UncheckedIOException(e); }
            };
            try {
                song.act(SEND_SONG, 3, null); Handler.drain(); song.act(SEND_SONG, 3, null); settle(s);
            } finally {
                me.yun.silk.AacCodec.OwnedMonoDecoder.afterPcm = null;
                me.yun.silk.AacCodec.OwnedMonoDecoder.sampleRate = 8000;
                me.yun.silk.SilkCodec.duration = 2000;
                qq.reading = null;
            }
            check(song.closed == 1 && "track3".equals(qq.requestedMid) && "friend-b".equals(v61.d1.recipient) &&
                    com.tencent.mm.modelbase.r1.sent.size() == sent + 1 && me.yun.silk.AacCodec.OwnedMonoDecoder.closed == released + 1 &&
                    Arrays.equals(SILK, Files.readAllBytes(root.resolve(v61.d1.lastName))), "One normalized native song voice " + s.errors);
            check(chargedDuringRead.get() == songBytes && chargedDuringPcm.get() == songBytes && disk.used(PANEL) == 0 &&
                    !Files.exists(work) && qq.active.get() == 0, "Same charge through download and PCM, clean after handoff");
            var last = open(s, f);
            last.act(SEARCH, -1, "测试"); settle(s); last.act(PREVIEW_AUDIO, 0, null); settle(s);
            var pending = MediaPlayer.last;
            last.host.send(CANCEL, null); settle(s); onUi(pending::completePreparation);
            check(last.closed == 1 && pending.released && pending.starts == 0 && s.errors.isEmpty(), "Dismiss blocks late start " + s.errors);
            var protectedRoot = openLocal(s, f);
            check(protectedRoot.page.getStringArrayList(GROUPS).get(1).equals("我的收藏"), "Alias survives reopening");
            int saved = protectedRoot.rows().indexOf("本地.silk");
            protectedRoot.act(PREVIEW_AUDIO, saved, null); settle(s);
            var paused = MediaPlayer.last; onUi(paused::completePreparation);
            protectedRoot.act(TOGGLE_AUDIO, saved, null); settle(s);
            protectedRoot.host.send(CANCEL, null); settle(s);
            onUi(paused::completePlayback);
            check(protectedRoot.closed == 1 && paused.released && !paused.descriptor.valid() && disk.used(PANEL) == 0,
                    "Dismiss while paused releases player, descriptor and lease");
            protectedRoot = openLocal(s, f);
            protectedRoot.act(DELETE_GROUP, -1, null); settle(s);
            check(protectedRoot.closed == 1 && Files.exists(folder.resolve("本地.silk")), "Reject forged root deletion");
            var protectedList = open(s, f);
            protectedList.act(DELETE_GROUP, -1, null); settle(s);
            check(protectedList.closed == 1 && Files.isDirectory(folder), "Reject forged playlist deletion");
            onUi(() -> check(f.q.mListenerInfo.mOnLongClickListener.onLongClick(f.q), "Legacy window"));
            var legacy = new Client(s, false);
            legacy.act(SELECT_GROUP, 0, null); settle(s);
            legacy.act(PREVIEW_AUDIO, legacy.rows().indexOf("本地.silk"), null); settle(s);
            var oldClientPlayer = MediaPlayer.last;
            onUi(oldClientPlayer::completePreparation);
            check(oldClientPlayer.starts == 1 && legacy.closed == 0, "No state messages to prior UI");
            legacy.host.send(CANCEL, null); settle(s);
            switchTo(s, PANEL, false); settle(s);
            check(disk.used(PANEL) == 0 && charged(s,"cacheBytes",PANEL) == 0, "Panel clean after music");
        }
        System.out.println("PASS voice panel preview state, pause/resume, row switch, cancel, late events and legacy reply");
        playlistCleanup(root, qq, disk);
        durationSends(root, qq);
        check(qq.highRequests == 0, "Non-HiFi path must not ask for a higher tier");
        hifi(root, qq, disk);
        previewBudget(root, disk);
        var rates = com.nice.mm.runtime.config.VoiceBitrate.INSTANCE;
        check(rates.average(0, 12000) == 0 && rates.average(123, 0) == 0 && rates.text(0).equals("未知") &&
                rates.average(94283, 12000) == 62855 && rates.silk(63999).equals("SILK") &&
                rates.silk(64000).equals("SILK · 高码率"), "Measured rate, unknown and raw threshold");
        qq.checkHomeSearch();
        System.out.println("PASS panel measured payload, source and comparison, high-tier request and fallback, high encoder rejection");
        System.out.println("PASS playlist, group actions, SILK preview, QQ fallback/stream, download bounds, cancellation, stale chat, normalized voice and disk leases (JVM doubles)");
    }

    private static void hifi(Path root, PanelMusicFixture qq, ResourceBudget disk) throws Throwable {
        qq.mode = Mode.NORMAL;
        var base = root.resolve("Android/media/com.tencent.mm/Nice/Voice");
        var file = base.resolve("hi.silk");
        String manual = "5,90,40,7,19,44,1";
        SilkCodec.observe = true;
        try (var s = new Session(false)) {
            setup(s); switchTo(s, PANEL, true);
            var f = new ChatFooter(new LauncherUI()); f.setUserName("friend-b"); attach(f);
            int sent = com.tencent.mm.modelbase.r1.sent.size();
            var listener = f.q.mListenerInfo.mOnLongClickListener;
            for (int kind = 0; kind < 5; kind++) {
                boolean song = kind == 3, silk = kind < 2 || kind == 4;
                byte[] source = kind == 4 ? VoicePlaybackChecks.padded(SILK, 0x8000, 20102) :
                        silk ? VoicePlaybackChecks.framedSilk(kind+2, 1) : new byte[]{'I','D','3',1};
                Files.write(file, source);
                var client = song ? open(s, f) : openLocal(s, f);
                if (song) { client.act(SEARCH, -1, "测试"); settle(s); }
                int index = song ? 0 : client.rows().indexOf("hi.silk");
                s.values.put(VoicePanelSettings.HIFI.id(), true);
                s.values.put(VoicePanelSettings.LOCAL_TONE.id(), kind == 1 ? "1" : manual);
                s.values.put(VoicePanelSettings.MUSIC_TONE.id(), "2");
                s.apply(); VoicePanelRuntime.configure(s.values);
                check(client.page.getBoolean(HIFI) && client.closed == 0 && listener == f.q.mListenerInfo.mOnLongClickListener,
                        "Refresh without replacing active window");
                String recipe = song ? "2" : manual;
                int hz = silk ? 24000 : 8000;
                byte[] raw = SilkCodec.signal(silk ? 960 : 320);
                byte[] expected = VoiceHiFiChecks.processed(root, raw, hz, recipe);
                check(!Arrays.equals(raw, expected), "Distinct reference input");
                SilkCodec.reads = SilkCodec.writes = 0;
                SilkCodec.panelWrites = 0;
                if (song) qq.mode = Mode.HIGH;
                int before = qq.downloads.get();
                client.act(COMPARE, index, recipe); settle(s);
                check(SilkCodec.panelWrites == 1 && client.rates.contains("HiFi 64.0 kbps") &&
                        client.rates.contains(silk ? "音源均值 1.6 kbps" : "音源均值 128.0 kbps") &&
                        client.rates.contains(silk ? "原音直通" : "普通 1.6 kbps"), "A/B measurements: " + client.rates);
                if (song) {
                    check(qq.highDownloads == 1 && qq.downloads.get() == before + 1, "Prefer available high tier");
                    qq.mode = Mode.HIGH_INVALID;
                }
                var preview = MediaPlayer.last;
                check(client.state == PREPARING && preview.url == null && Arrays.equals(preview.header, new byte[]{'R','I','F'}) &&
                        SilkCodec.writes == (silk ? 1 : 2) && SilkCodec.reads == 2 && SilkCodec.inputHz == hz &&
                        Arrays.equals(SilkCodec.encodedPcm, expected) && com.tencent.mm.modelbase.r1.sent.size() == sent,
                        "A/B uses decoded final streams kind=" + kind + " " + s.errors);
                onUi(preview::completePreparation);
                client.act(STOP_COMPARE, -1, null); settle(s);
                onUi(preview::completePlayback);
                check(client.state == IDLE && client.rates == null && preview.released && !preview.descriptor.valid() && disk.used(PANEL) == 0,
                        "Stop comparison, late event, descriptor and charge");
                SilkCodec.reads = SilkCodec.writes = 0;
                // Explicit recipe covers the save-before-notification race, absent recipe uses live configuration.
                client.act(song ? SEND_SONG : SEND, index, kind == 1 ? manual : null); settle(s);
                check(SilkCodec.panelWrites == 2, "HiFi send and audition use same high encoder");
                if (song) {
                    check(qq.highDownloads == 2 && qq.downloads.get() == before + 4 && qq.active.get() == 0,
                            "Invalid higher tier discarded before standard redirect and download");
                    qq.mode = Mode.NORMAL;
                }
                check(client.closed == 1 && com.tencent.mm.modelbase.r1.sent.size() == ++sent &&
                        SilkCodec.writes == 1 && SilkCodec.reads == (silk ? 1 : 0) && SilkCodec.inputHz == hz &&
                        Arrays.equals(SilkCodec.encodedPcm, expected) && Arrays.equals(source, Files.readAllBytes(file)) &&
                        disk.used(PANEL) == 0, "Send matches audition kind=" + kind + " " + s.errors);
            }
            Files.write(file, SILK);
            var panel = openLocal(s, f);
            int i = panel.rows().indexOf("hi.silk");
            SilkCodec.failPanel = true;
            try { panel.act(SEND, i, null); settle(s); } finally { SilkCodec.failPanel = false; }
            check(panel.closed == 0 && disk.used(PANEL) == 0 && com.tencent.mm.modelbase.r1.sent.size() == sent,
                    "High encoder failure must not send the source or a low-rate replacement");
            SilkCodec.failDecode = true;
            panel.act(SEND, i, null); settle(s);
            SilkCodec.failDecode = false;
            check(panel.closed == 0 && !panel.page.getString(NOTE).isBlank() && disk.used(PANEL) == 0 &&
                    com.tencent.mm.modelbase.r1.sent.size() == sent, "Conversion failure never sends original");
            SilkCodec.reads = SilkCodec.writes = 0;
            try (var lease = disk.reserve(PANEL, 1)) {
                panel.act(SEND, i, manual); settle(s);
                check(panel.closed == 0 && disk.used(PANEL) == 1 && com.tencent.mm.modelbase.r1.sent.size() == sent,
                        "Refuse when full HiFi partition unavailable");
            }
            panel.act(SEND, i, "off"); settle(s);
            check(panel.closed == 1 && com.tencent.mm.modelbase.r1.sent.size() == ++sent && SilkCodec.reads == 0 &&
                    SilkCodec.writes == 0 && Arrays.equals(SILK, Files.readAllBytes(root.resolve(v61.d1.lastName))), "Off bypasses DSP");
            var invalid = openLocal(s, f);
            invalid.act(SEND, invalid.rows().indexOf("hi.silk"), "5,400"); settle(s);
            check(invalid.closed == 1 && com.tencent.mm.modelbase.r1.sent.size() == sent, "Reject invalid recipe");
            switchTo(s, PANEL, false); settle(s);
            check(disk.used(PANEL) == 0 && charged(s, "cacheBytes", PANEL) == 0, "HiFi teardown");
        } finally {
            SilkCodec.observe = SilkCodec.failDecode = false;
            Files.deleteIfExists(file);
        }
        System.out.println("PASS panel HiFi: 02/03 and padded SILK, platform and playlist, final SILK A/B, live update, failure, stop and bypass");
    }
    private static void isolation() throws Throwable {
        try (var s = new Session(false)) {
            setup(s); var f = new ChatFooter(new LauncherUI()); f.d = "friend";
            for (int cycle=0; cycle<20; cycle++) {
                boolean first = cycle % 2 == 0;
                switchTo(s, first ? PANEL : PREVIEW, true);
                switchTo(s, first ? PREVIEW : PANEL, true);
                enabled(s, PANEL); enabled(s, PREVIEW); attach(f);
                check(nativeHooks.size() == 4 && charged(s,"cacheBytes",PANEL) == VoicePanelSettings.STATE_BYTES, "Exact capacity");
                boolean removePanel = cycle % 4 < 2;
                switchTo(s, removePanel ? PANEL : PREVIEW, false);
                enabled(s, removePanel ? PREVIEW : PANEL);
                check(nativeHooks.size() == (removePanel ? 2 : 4), "Physical survivors");
                switchTo(s, removePanel ? PREVIEW : PANEL, false);
                check(nativeHooks.isEmpty() && !f.q.isLongClickable() && f.q.attaches.isEmpty() && s.app.callbacks() == 0 &&
                    charged(s,"cacheBytes",PANEL) == 0 && charged(s,"ownedHandles",PANEL) == 0, "Clean generation " + cycle);
            }
            check(s.errors.isEmpty(), "Unexpected isolation error " + s.errors);
            var bytes = (ResourceBudget)field(s.services, RuntimeServices.class, "cacheBytes");
            try (var held = bytes.reserve(PANEL, 1)) {
                s.values.put(PANEL + ".enabled", true); s.apply(); Handler.drain();
                check(!"ENABLED".equals(s.registry.states().get(PANEL)), "One-byte over rejected");
                switchTo(s, PANEL, false); check(bytes.used(PANEL) == 1 && nativeHooks.isEmpty(), "Foreign reservation preserved");
            }
        }
        for (int i=1; i<=4; i++) try (var s = new Session(false)) {
            setup(s); attempts=0; failAt=i;
            s.values.put(PANEL + ".enabled", true); s.apply(); failAt=-1; Handler.drain();
            check(!"ENABLED".equals(s.registry.states().get(PANEL)) && !s.errors.isEmpty(), "Partial install refusal " + i);
            switchTo(s, PANEL, false);
            check(nativeHooks.isEmpty() && s.app.callbacks()==0 && charged(s,"cacheBytes",PANEL)==0, "Partial rollback");
        } finally { failAt=-1; }
    }

    private static void sharedFooter() throws Throwable {
        var target = ChatFooter.class.getDeclaredMethod("onAttachedToWindow");
        var observers = java.util.Set.of(PANEL, "chat_toolbar", "input_hint", "swipe_quote", "four_page_immersive");
        var owners = new java.util.ArrayList<>(List.of(PANEL, "floating_chat_header", "floating_chat_footer",
                "floating_group_statistics", "me_entry_visibility", "four_page_immersive", "swipe_quote", "input_hint", "chat_toolbar"));
        for (int cycle=0; cycle<20; cycle++) {
            java.util.Collections.reverse(owners);
            var errors = new java.util.ArrayList<Throwable>();
            try (var services = new RuntimeServices(api(), errors::add)) {
                var live = new java.util.LinkedHashMap<String,AutoCloseable>();
                var observed = new java.util.HashSet<String>();
                for (var owner : owners) {
                    if (observers.contains(owner)) live.put(owner, services.after(target, owner, call -> observed.add(owner)));
                    else live.put(owner, services.modify(target, owner, call -> {
                        var result = call.proceed(); observed.add(owner); return result;
                    }));
                }
                check(nativeHooks.size()==1, "One physical attachment hook");
                var order = new java.util.ArrayList<>(owners);
                if (cycle % 4 < 2) java.util.Collections.reverse(order);
                for (var owner : order) {
                    observed.clear(); var called = new AtomicInteger();
                    dispatch(target, new ChatFooter(new LauncherUI()), new Object[0], args -> { called.incrementAndGet(); return null; });
                    check(called.get()==1 && observed.equals(live.keySet()), "Remaining attachment owners only");
                    live.remove(owner).close();
                }
                check(errors.isEmpty() && nativeHooks.isEmpty(), "No residual attachment callbacks");
                released(services);
            }
        }
    }

    private static void groupOperations(Path root) throws Exception {
        var active = new java.util.concurrent.atomic.AtomicBoolean(true);
        var library = new VoiceLibrary(root.resolve("group-operations").toFile(), active::get);
        var base = library.groups().get(0);
        Path directory = library.directory(base).toPath();
        Path oldFile = Files.write(directory.resolve("原文件.silk"), SILK);
        var alias = library.renameGroup(base, " 我的收藏 ");
        var reopened = new VoiceLibrary(root.resolve("group-operations").toFile(), active::get);
        check(alias.equals(reopened.groups().get(0)) && alias.isDefault() && alias.getTitle().equals("我的收藏") &&
                directory.equals(reopened.directory(alias).toPath()) && reopened.rows(alias).size() == 1 &&
                Arrays.equals(Files.readAllBytes(oldFile), SILK), "Persistent label with unchanged root and voice");
        try { library.deleteGroup(alias, library.rows(alias), alias); throw new AssertionError("Deleted root"); }
        catch (Exception e) { check(e instanceof VoiceLibrary.Problem && Files.exists(oldFile), "Protect root by identity"); }
        for (String fixed : List.of("默认", " 歌单 ", "我的收藏")) {
            try { library.addGroup(fixed); throw new AssertionError("Reserved group accepted"); }
            catch (Exception e) { check(e instanceof VoiceLibrary.Problem, "Reserved group protected"); }
        }
        var created = library.addGroup("收藏");
        for (String invalid : List.of("收藏", "歌单", ".hidden", "bad/name", "名".repeat(86))) {
            try { library.renameGroup(alias, invalid); throw new AssertionError("Invalid alias accepted"); }
            catch (Exception e) { check(e instanceof VoiceLibrary.Problem && alias.equals(library.groups().get(0)),
                    "Reject duplicate, reserved, invalid or oversized alias"); }
        }
        try { library.renameGroup(created, alias.getTitle()); throw new AssertionError("Alias collision"); }
        catch (Exception e) { check(e instanceof VoiceLibrary.Problem, "Alias reserved across rename"); }
        var restored = library.renameGroup(library.renameGroup(alias, "再次改名"), "默认");
        check(restored.equals(base) && reopened.groups().get(0).equals(base), "Rename root again and restore");
        try { library.renameGroup(created, "歌单"); throw new AssertionError("Reserved rename accepted"); }
        catch (Exception e) { check(e instanceof VoiceLibrary.Problem, "Rename to playlist rejected"); }
        check(library.groups().size() == 2 && library.directory(created).isDirectory(), "Group created");
        var renamed = library.renameGroup(created, "常用");
        check(renamed.getFolder().equals("常用") && library.groups().stream().anyMatch(g -> g.getFolder().equals("常用")), "Group renamed");
        try { library.addGroup("常用"); throw new AssertionError("Duplicate group accepted"); }
        catch (Exception e) { check(e instanceof VoiceLibrary.Problem, "Duplicate group refused"); }
        var file = Files.writeString(library.directory(renamed).toPath().resolve("delete.amr"), "#!AMR\n");
        var row = library.rows(renamed).get(0);
        library.delete(renamed, row);
        check(!Files.exists(file), "Group file deleted");
        library.deleteGroup(renamed, List.of(), restored);
        check(library.groups().size() == 1 && Files.exists(oldFile), "Delete empty group");
        var label = directory.resolve(".nice-default-name");
        Files.writeString(label, "x".repeat(256));
        check(reopened.groups().get(0).equals(base), "Ignore oversized label");
        try { library.renameGroup(base, "替换"); throw new AssertionError("Overwrote damaged metadata"); }
        catch (Exception e) { check(e instanceof VoiceLibrary.Problem && Files.size(label) == 256, "Keep damaged metadata"); }
    }

    private static void deleteGroups(Path root) throws Exception {
        var media = root.resolve("group-delete").toFile();
        var library = new VoiceLibrary(media, () -> true);
        var base = library.groups().get(0);
        var custom = library.addGroup("旅行");
        Path target = library.directory(base).toPath(), source = library.directory(custom).toPath();
        Path one = Files.writeString(source.resolve("a.amr"), "first");
        Path two = Files.writeString(source.resolve("b.amr"), "second");
        var before = library.rows(custom);
        Path duplicate = Files.writeString(target.resolve("a.amr"), "existing");
        try { library.deleteGroup(custom, before, base); throw new AssertionError("Duplicate overwritten"); }
        catch (Exception e) { check(e instanceof VoiceLibrary.Problem && Files.readString(duplicate).equals("existing") &&
                Files.exists(one) && Files.exists(two), "Preflight conflict before moving any file"); }
        Files.delete(duplicate);
        Path extra = Files.writeString(source.resolve(".part"), "leave alone");
        try { library.deleteGroup(custom, before, base); throw new AssertionError("Hidden file removed"); }
        catch (Exception e) { check(e instanceof VoiceLibrary.Problem && Files.exists(extra) && Files.exists(one) &&
                Files.exists(two), "Never recursively delete unknown files"); }
        Files.delete(extra);
        Files.writeString(two, "changed after confirmation");
        try { library.deleteGroup(custom, before, base); throw new AssertionError("Stale selection moved"); }
        catch (Exception e) { check(e instanceof VoiceLibrary.Problem && Files.exists(one) && Files.exists(two),
                "Reject changed group snapshot"); }
        var rows = library.rows(custom);
        Path firstTarget = target.resolve(rows.get(0).getName());
        var cancelled = new VoiceLibrary(media, () -> !Files.exists(firstTarget));
        try { cancelled.deleteGroup(custom, rows, base); throw new AssertionError("Cancellation ignored"); }
        catch (IllegalStateException expected) {
            check(!Files.exists(firstTarget) && Files.readString(one).equals("first") &&
                    Files.readString(two).equals("changed after confirmation"), "Cancel after first move rolls it back");
        }
        for (int n = 1; n < VoicePanelSettings.MAX_ROWS; n++) Files.createFile(target.resolve(n + ".amr"));
        try { library.deleteGroup(custom, rows, base); throw new AssertionError("Overflow merged"); }
        catch (Exception e) { check(e instanceof VoiceLibrary.Problem && Files.exists(one) && Files.exists(two),
                "Refuse overflow without moving files"); }
        Files.delete(target.resolve("1.amr"));
        library.deleteGroup(custom, rows, base);
        check(!Files.exists(source) && library.rows(base).size() == VoicePanelSettings.MAX_ROWS &&
                Files.readString(target.resolve("a.amr")).equals("first") &&
                Files.readString(target.resolve("b.amr")).equals("changed after confirmation"), "Exact fit migration");
        System.out.println("PASS voice group alias, deletion protection, stale rows, conflict, cancellation rollback and exact capacity");
    }

    private static void library(Path root) throws Exception {
        var media = root.resolve("media");
        var active = new java.util.concurrent.atomic.AtomicBoolean(true);
        var library = new VoiceLibrary(media.toFile(), active::get);
        var base = library.groups().get(0);
        var path = library.directory(base).toPath();
        var first = Files.writeString(path.resolve("first.amr"), "one");
        var row = library.rows(base).get(0);
        var second = Files.writeString(path.resolve("second.amr"), "two");
        for (String bad : List.of("", "../escape", ".private", "second", "x".repeat(252))) {
            try { library.rename(base, row, bad); throw new AssertionError("Bad rename accepted"); }
            catch (Exception e) { check(e instanceof VoiceLibrary.Problem, "Expected naming refusal"); }
        }
        check(Files.readString(first).equals("one") && Files.readString(second).equals("two"), "No overwrite");
        Files.writeString(first, "changed");
        try { library.selected(base,row); throw new AssertionError("Stale file accepted"); }
        catch (Exception e) { check(e instanceof VoiceLibrary.Problem, "Changed file refused"); }
        try { library.delete(base, row); throw new AssertionError("Stale delete accepted"); }
        catch (Exception e) { check(e instanceof VoiceLibrary.Problem && Files.exists(first), "Changed file kept"); }
        Files.createSymbolicLink(path.resolve("link.amr"), second);
        Files.createSymbolicLink(path.resolve("alias"), root);
        Files.writeString(path.resolve(".unfinished.silk"), "unfinished");
        check(library.rows(base).size()==2 && library.groups().size()==1, "Ignore links and private staging");
        for (int i=2; i<VoicePanelSettings.MAX_ROWS; i++) Files.createFile(path.resolve(i+".wav"));
        check(library.rows(base).size()==VoicePanelSettings.MAX_ROWS, "Exact row boundary");
        Files.createFile(path.resolve("overflow.wav"));
        try { library.rows(base); throw new AssertionError("Row limit"); }
        catch (Exception e) { check(e instanceof VoiceLibrary.Problem, "Refuse oversized folder"); }
        for (int i=1; i<VoicePanelSettings.MAX_GROUPS; i++) Files.createDirectory(path.resolve("dir"+i));
        check(library.groups().size()==VoicePanelSettings.MAX_GROUPS, "Exact group boundary");
        var chosen = library.groups().get(1);
        var chosenPath = library.directory(chosen).toPath();
        Files.move(chosenPath, path.resolve("moved")); Files.createDirectory(chosenPath);
        try { library.directory(chosen); throw new AssertionError("Swapped group"); }
        catch (Exception e) { check(e instanceof VoiceLibrary.Problem, "Folder identity"); }
        try { library.groups(); throw new AssertionError("Group limit"); }
        catch (Exception e) { check(e instanceof VoiceLibrary.Problem, "Group overflow"); }
    }

    private static void cleanupRetry() throws Throwable {
        try (var s = new Session(false)) {
            setup(s); switchTo(s, PANEL, true); enabled(s, PANEL);
            var f = new ChatFooter(new LauncherUI()); f.d="friend-b"; attach(f);
            f.q.failDetach = true;
            try {
                switchTo(s, PANEL, false);
                check(charged(s,"cacheBytes",PANEL)==VoicePanelSettings.STATE_BYTES && !s.errors.isEmpty(), "Failed restore remains charged");
                switchTo(s, PANEL, true);
                check(!"ENABLED".equals(s.registry.states().get(PANEL)), "Do not replace live failed owner");
            } finally { f.q.failDetach=false; }
            switchTo(s, PANEL, false); settle(s); s.apply();
            check(f.q.attaches.isEmpty() && charged(s,"cacheBytes",PANEL)==0, "Retry releases charge");
            s.errors.clear(); switchTo(s, PANEL, true); enabled(s, PANEL); attach(f);
            View.OnLongClickListener newer = v -> true; f.q.setOnLongClickListener(newer);
            switchTo(s, PANEL, false);
            check(f.q.mListenerInfo.mOnLongClickListener == newer, "Later listener remains installed");
        }
    }

    public static void main(String[] args) throws Throwable {
        VoiceTransferRuntimeChecks.directory();
        try {
            var root = Path.of(System.getProperty("nice.install.files"));
            actions(root); playlist(root); isolation(); sharedFooter(); groupOperations(root); deleteGroups(root); library(root); cleanupRetry();
        }
        finally { kh5.z.reader = null; }
        System.out.println("PASS voice panel menu, original listener, failed publish/retry, folders/rename, panel-only send, stale and duplicate actions, recipient, rollback, 20 generations, nine footer owners, file sizes, decoder cancellation, library bounds, cleanup retry, capacity and four install failures; JVM boundaries");
    }
}
