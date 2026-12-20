package com.nice.mm.runtime;

import android.app.Activity;
import android.net.ConnectivityManager;
import android.os.Handler;
import android.os.ParcelFileDescriptor;
import android.view.View;
import com.nice.mm.core.feature.*;
import com.nice.mm.core.lifecycle.ResourceBudget;
import com.nice.mm.runtime.features.voice.*;
import com.nice.mm.runtime.host.voice.VoiceToTextGate;
import com.nice.mm.runtime.config.ForwardPickerProtocol;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import static com.nice.mm.runtime.ForwardChecks.*;
import static com.nice.mm.runtime.ForwardSharedChecks.dispatch;
import static com.nice.mm.runtime.PaymentInstallationBudgetChecks.*;

/** Real installers, scopes, shared manager and deferred cleanup; Android/3180 bodies are doubles. */
public final class VoiceExtensionRuntimeChecks {
    static final String TEXT = VoiceToTextSettings.ID, PREVIEW = VoicePreviewSettings.ID;
    static final Method BIND, CREATE, CLICK;
    static {
        try {
            BIND = com.tencent.mm.ui.chatting.viewitems.bq.class.getMethod("n",
                    com.tencent.mm.ui.chatting.viewitems.h0.class, gk5.d.class, am5.d.class, String.class);
            CREATE = ForwardSharedChecks.create(); CLICK = ForwardSharedChecks.click();
        } catch (Exception error) { throw new ExceptionInInitializerError(error); }
    }
    static void register(Session s) {
        for (var d : FeatureDefinitions.all()) {
            if (d.id().equals(TEXT)) s.registry.register(d, c -> VoiceToTextFeature.install(c, s.app));
            if (d.id().equals(PREVIEW)) s.registry.register(d, c -> VoicePreviewFeature.install(c, s.app));
        }
    }
    static void enabled(Session s, String id) {
        check("ENABLED".equals(s.registry.states().get(id)), id + " installed: " + s.registry.states()+s.errors);
    }
    static long charged(Session s, String field, String id) throws Exception {
        return ((ResourceBudget)field(s.services, RuntimeServices.class, field)).used(id);
    }
    static com.tencent.mm.storage.e9 message(long id, String chat) {
        var m = new com.tencent.mm.storage.e9();
        m.field_msgId = id; m.field_type = 34; m.field_talker = chat; m.field_content = "voice:1000:0";
        return m;
    }
    static void bind(Session s, View root, gk5.d chat, com.tencent.mm.storage.e9 message) throws Throwable {
        var holder = new com.tencent.mm.ui.chatting.viewitems.h0(); holder.convertView = root;
        var wrapper = new am5.d(); wrapper.d.b = message;
        onUi(() -> dispatch(BIND, new com.tencent.mm.ui.chatting.viewitems.bq(),
                new Object[]{holder, chat, wrapper, ""}, args -> null));
    }
    static void text() throws Throwable {
        try (var s = new Session(false)) {
            register(s); s.apply(); check(nativeHooks.isEmpty(), "Both default-off installers stay absent");
            s.values.put(VoiceToTextSettings.ENABLED.id(), true); s.apply(); enabled(s, TEXT);
            var chat = new gk5.d(); var root = new View(s.app);
            bind(s, root, chat, message(1, "friend")); Handler.expire();
            check(chat.c.component.calls.isEmpty(), "Empty scope converts no chats");
            s.values.put(VoiceToTextSettings.CHATS.id(), "friend|room@chatroom"); s.apply(); Handler.drain(); s.apply(); enabled(s, TEXT);
            var incoming = message(2, "friend");
            bind(s, root, chat, incoming); bind(s, root, chat, incoming); Handler.expire();
            check(chat.c.component.calls.equals(List.of(2L)), "Incoming native conversion once with original arguments");
            bind(s, root, chat, incoming); Handler.expire();
            var outgoing = message(3, "friend"); outgoing.field_isSend = 1;
            var converted = message(4, "room@chatroom"); converted.converted = true;
            bind(s, root, chat, outgoing); bind(s, root, chat, converted); bind(s, root, chat, message(5, "other"));
            Handler.expire(); check(chat.c.component.calls.size() == 1, "Outgoing/converted/unselected/deduplicated untouched");
            var downloading = message(6, "room@chatroom"); downloading.downloaded = false;
            bind(s, root, chat, downloading); Handler.expire(); downloading.downloaded = true;
            bind(s, root, chat, downloading); Handler.expire();
            check(chat.c.component.calls.contains(6L), "Group scope and not-downloaded retry preserved");
            ConnectivityManager.online = false; var offline = message(7, "friend");
            bind(s, root, chat, offline); Handler.expire(); ConnectivityManager.online = true;
            bind(s, root, chat, offline); Handler.expire();
            check(chat.c.component.calls.contains(7L), "Offline candidates retry when rebound online");
            bind(s, root, chat, message(8, "friend")); bind(s, root, chat, message(9, "other")); Handler.expire();
            check(!chat.c.component.calls.contains(8L), "Recycled row rejects stale candidate");
            bind(s, root, chat, message(10, "friend")); root.focused = false; Handler.expire(); root.focused = true;
            check(!chat.c.component.calls.contains(10L), "Invisible/background row is not converted");
            for (int cycle = 0; cycle < 20; cycle++) {
                bind(s, root, chat, message(100+cycle, "friend"));
                s.values.put(VoiceToTextSettings.ENABLED.id(), false); s.apply(); Handler.drain(); Handler.expire(); s.apply();
                check(charged(s, "cacheBytes", TEXT) == 0, "Text close releases callbacks and state");
                s.values.put(VoiceToTextSettings.ENABLED.id(), true); s.apply(); enabled(s, TEXT);
            }
            check(chat.c.component.calls.size() == 3, "No late conversion after 20 closed generations");
            check(s.errors.isEmpty(), "Text runtime errors: " + s.errors);
        } finally { ConnectivityManager.online = true; }
        var gate = new VoiceToTextGate();
        for (long i = 1; i <= 16; i++) check(gate.offer(i), "Exact pending boundary");
        check(!gate.offer(17), "Pending overflow rejects");
        for (long i = 1; i <= 16; i++) gate.finish(i);
        check(!gate.offer(1), "Finished deduplicated");
        for (long i = 17; i <= 530; i++) { check(gate.offer(i), "Attempt ring admission"); gate.finish(i); }
        check(gate.offer(1), "512-entry attempt history evicts old IDs"); gate.clear();
        System.out.println("PASS text real installer/scope/native arguments/row recycling/download-network gates/16-512 boundaries/20 generations");
    }
    static ForwardPickerChecks.Client preview(Session s, long id) throws Throwable {
        return preview(s, id, new Activity());
    }
    static ForwardPickerChecks.Client preview(Session s, long id, Activity source) throws Throwable {
        var menu = new kj5.i4(source); var row = new View(source);
        row.setTag(new com.tencent.mm.ui.chatting.viewitems.ps(message(id, "friend")));
        onUi(() -> dispatch(CREATE, new com.tencent.mm.ui.chatting.viewitems.o0(), new Object[]{menu,row,null}, args -> null));
        var item = menu.d.stream().filter(i -> i.getItemId() == 0x4E435650).findFirst().orElseThrow();
        check(item.getTitle().equals("预览语音"), "Menu has no old project marker");
        onUi(() -> dispatch(CLICK, new com.tencent.mm.ui.chatting.viewitems.r0(), new Object[]{item,0}, args -> null));
        Handler.drain(); var client = new ForwardPickerChecks.Client(android.content.Context.launched); client.request(0);
        client.action(ForwardPickerProtocol.VOICE_PREVIEW, 0); // The real UI initiates after the PAGE handshake.
        return client;
    }
    static void awaitVoice(Session s, ForwardPickerChecks.Client client, int first) throws Exception {
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(4);
        while (true) {
            s.pump();
            if (client.voiceStates.stream().skip(first).anyMatch(b -> !b.getBoolean("busy"))) return;
            check(System.nanoTime() < end, "Missing terminal voice state: " + client.voiceStates.size() + "; errors=" + s.errors);
            Thread.sleep(1); // The owner removes its task before delivering the after-exit callback.
        }
    }
    static void previewAndCleanup() throws Throwable {
        try (var s = new Session(false)) {
            register(s); s.values.put(VoicePreviewSettings.ENABLED.id(), true); s.apply(); enabled(s, PREVIEW);
            Path file = Path.of(System.getProperty("nice.install.files"), "source.mp3"); Files.write(file, new byte[]{73,68,51});
            wb0.b.voicePath = file.toString();
            var client = preview(s, 50); awaitVoice(s, client, 0);
            check(client.pages.get(0).getBoolean("previewOnly"), "Nice preview-only page");
            check(client.voiceStates.stream().anyMatch(b -> b.getParcelable("audio") != null), "Worker prepares local MP3; statuses=" + client.voiceStates.stream().map(b -> b.getString("status")).toList() + " errors=" + s.errors);
            check(ParcelFileDescriptor.opened.get() == 0, "Host descriptor closed after handoff");
            int previous = client.voiceStates.size(); client.action(ForwardPickerProtocol.VOICE_SEND, 0); s.pump();
            check(client.voiceStates.size() == previous, "Preview never exposes forwarding action");
            ParcelFileDescriptor.failClose = true; client.action(ForwardPickerProtocol.VOICE_PREVIEW, 0); awaitVoice(s, client, previous);
            check(ParcelFileDescriptor.opened.get() == 1, "Failed close retains descriptor");
            s.values.put(VoicePreviewSettings.ENABLED.id(), false); s.apply(); Handler.drain(); s.apply();
            check(charged(s, "cacheBytes", PREVIEW) == VoicePreviewSettings.STATE_BYTES, "Cleanup debt remains charged");
            ParcelFileDescriptor.failClose = false; s.apply(); Handler.drain(); s.apply();
            check(charged(s, "cacheBytes", PREVIEW) == 0 && ParcelFileDescriptor.opened.get() == 0, "Retry releases descriptor and state");
            s.errors.clear();
            for (int cycle = 0; cycle < 20; cycle++) {
                s.values.put(VoicePreviewSettings.ENABLED.id(), true); s.apply(); enabled(s, PREVIEW);
                client = preview(s, 1000+cycle); awaitVoice(s, client, 0);
                s.values.put(VoicePreviewSettings.ENABLED.id(), false); s.apply(); Handler.drain(); s.apply();
                previous = client.voiceStates.size(); client.action(ForwardPickerProtocol.VOICE_PREVIEW, 0); client.request(0); s.pump();
                check(client.voiceStates.size() == previous && charged(s, "cacheBytes", PREVIEW) == 0, "Retired window cannot revive preview");
            }
            check(s.errors.isEmpty(), "Preview runtime errors: " + s.errors);
        } finally { ParcelFileDescriptor.failClose = false; wb0.b.voicePath = ""; }
        System.out.println("PASS preview real menu/installers/MP3 preparation/preview-only action/20 generations/late window/failed FD close retains budget then retry");
    }
    static void sharingAndRollback() throws Throwable {
        var owners = List.of("message_forward", "script_plugins", "conversation_analysis", "edit_message", "message_menu_grid", PREVIEW, "voice_panel");
        for (Method target : List.of(CREATE, CLICK)) for (boolean reversed : new boolean[]{false,true}) {
            var order = new ArrayList<>(owners);
            if (SharedForwardTargets.accepts(target, "mention_extension")) order.add("mention_extension");
            if (target == CLICK) order.remove("message_menu_grid");
            if (target == CREATE && Boolean.getBoolean("nice.voice.modern")) {
                check(target.getParameterTypes()[0].getSimpleName().equals("h4"), "3220 menu binding");
                check(!SharedForwardTargets.accepts(target, "auto_transfer") &&
                        !SharedForwardTargets.accepts(target, "multi_voice_merge"), "Unrelated owners cannot join the single-row menu");
                for (String peer : List.of("script_plugins", "conversation_analysis"))
                    if (!SharedForwardTargets.accepts(target, peer)) order.remove(peer);
            }
            if (reversed) Collections.reverse(order);
            for (int cycle = 0; cycle < 20; cycle++) {
                var errors = new ArrayList<Throwable>();
                try (var services = new RuntimeServices(api(), errors::add)) {
                    var active = new LinkedHashMap<String,AutoCloseable>(); var observed = new HashSet<String>();
                    for (String owner : order) active.put(owner, services.modify(target, owner, call -> {
                        var result = call.proceed(); observed.add(owner); return result; }));
                    check(nativeHooks.size() == 1, "All contributors share one physical target");
                    var nativeCalls = new AtomicInteger();
                    dispatch(target, new Object(), new Object[]{null,null,null}, args -> {nativeCalls.incrementAndGet();return null;});
                    check(nativeCalls.get() == 1 && observed.equals(active.keySet()), "All contributors execute with host once");
                    for (String owner : order) {
                        active.remove(owner).close(); observed.clear();
                        if (!active.isEmpty()) dispatch(target, new Object(), new Object[]{null,null,null}, args -> null);
                        check(observed.equals(active.keySet()), "Closing owner preserves every survivor");
                    }
                    released(services); check(errors.isEmpty(), "Shared consumer errors");
                }
            }
        }
        for (String id : List.of(TEXT, PREVIEW)) {
            int targets = id.equals(TEXT) ? 1 : 2;
            for (int position = 1; position <= targets; position++) try (var s = new Session(false)) {
                register(s); attempts = 0; failAt = position;
                s.values.put(id+".enabled", true); s.apply(); failAt = -1; Handler.drain();
                check(!"ENABLED".equals(s.registry.states().get(id)) && !s.errors.isEmpty(), "Partial install reports failure");
                s.values.put(id+".enabled", false); s.apply(); Handler.drain(); s.apply();
                check(charged(s, "cacheBytes", id) == 0 && nativeHooks.isEmpty(), "Failed install rolls back all owned resources");
                s.errors.clear();
            } finally { failAt = -1; }
        }
        System.out.println("PASS profile-specific menu consumers/both install-close orders/80 shared generations/native once and every installer failure point rolls back");
    }
    static void admissionAndInFlight() throws Throwable {
        for (String id : List.of(TEXT, PREVIEW)) try (var s = new Session(false)) {
            register(s);
            var bytes = (ResourceBudget)field(s.services, RuntimeServices.class, "cacheBytes");
            try (var held = bytes.reserve(id, 1)) {
                s.values.put(id+".enabled", true); s.apply(); Handler.drain();
                check(!"ENABLED".equals(s.registry.states().get(id)) && !s.errors.isEmpty(), "One-byte capacity refusal is visible");
                s.values.put(id+".enabled", false); s.apply(); Handler.drain(); s.apply();
                check(bytes.used(id) == 1, "Unaccepted state and partial hooks roll back without releasing peer reservation");
            }
            s.errors.clear(); s.values.put(id+".enabled", true); s.apply(); enabled(s, id);
        }
        try (var s = new Session(false)) {
            register(s); s.values.put(VoicePreviewSettings.ENABLED.id(), true); s.apply(); enabled(s, PREVIEW);
            Path file = Path.of(System.getProperty("nice.install.files"), "blocked.mp3"); Files.write(file, new byte[]{73,68,51});
            wb0.b.voicePath = file.toString();
            wb0.b.entered = new CountDownLatch(1); wb0.b.release = new CountDownLatch(1);
            var client = preview(s, 2000);
            try {
                check(wb0.b.entered.await(3, TimeUnit.SECONDS), "Preparation entered worker");
                s.values.put(VoicePreviewSettings.ENABLED.id(), false); s.apply(); Handler.drain();
                check(charged(s, "cacheBytes", PREVIEW) == VoicePreviewSettings.STATE_BYTES, "Canceled running preparation retains its charge");
                s.values.put(VoicePreviewSettings.ENABLED.id(), true); s.apply(); Handler.drain();
                check(!"ENABLED".equals(s.registry.states().get(PREVIEW)), "Old generation prevents premature reopen");
                check(charged(s, "cacheBytes", PREVIEW) == VoicePreviewSettings.STATE_BYTES, "Reopen does not double the budget");
            } finally { wb0.b.release.countDown(); }
            s.await(); Handler.drain(); s.apply(); Handler.drain(); s.apply(); enabled(s, PREVIEW);
            check(client.voiceStates.stream().noneMatch(b -> b.getParcelable("audio") != null), "Retired preparation never publishes to the old window");
            wb0.b.entered = null; wb0.b.release = null;
            try (var sparse = new java.io.RandomAccessFile(file.toFile(), "rw")) { sparse.setLength(VoicePreviewSettings.MAX_AUDIO_BYTES+1); }
            var oversized = preview(s, 2001); awaitVoice(s, oversized, 0);
            check(oversized.voiceStates.stream().noneMatch(b -> b.getParcelable("audio") != null), "Oversize original is rejected before decode");
            check(oversized.voiceStates.stream().anyMatch(b -> !b.getString("status","").isEmpty()), "Capacity failure is shown in the preview window");
            check(s.errors.isEmpty(), "In-flight errors: " + s.errors);
            Files.delete(file);
        } finally {
            if (wb0.b.release != null) wb0.b.release.countDown();
            wb0.b.entered = null; wb0.b.release = null; wb0.b.voicePath = "";
        }
        System.out.println("PASS actual cache-admission refusal, unaccepted state rollback, blocked worker cancel/reopen charge, late result isolation and oversize original rejection");
    }
    static void accounts() throws Throwable {
        try (var s = new Session(false)) {
            register(s); s.services.setRecovery(() -> {});
            s.values.put(VoiceToTextSettings.ENABLED.id(), true);
            s.values.put(VoicePreviewSettings.ENABLED.id(), true);
            s.values.put(VoiceToTextSettings.CHATS.id(), "friend");
            for (String absent : new String[]{"", "  ", null}) {
                b41.y1.current = absent; s.apply();
                check(s.registry.waitingForHost() && s.registry.states().get(TEXT).equals("WAITING") &&
                        s.registry.states().get(PREVIEW).equals("WAITING"), "Unready account waits without permanent failure");
                check(nativeHooks.isEmpty() && charged(s, "cacheBytes", TEXT) == 0 &&
                        charged(s, "cacheBytes", PREVIEW) == 0 && s.errors.isEmpty(), "Waiting owns no business resources or error history");
            }
            b41.y1.current = "account-a"; s.apply(); enabled(s, TEXT); enabled(s, PREVIEW);
            var chat = new gk5.d(); var root = new View(s.app);
            bind(s, root, chat, message(3000, "friend"));
            Path file = Path.of(System.getProperty("nice.install.files"), "account.mp3");
            Files.write(file, new byte[]{73,68,51}); wb0.b.voicePath = file.toString();
            wb0.b.entered = new CountDownLatch(1); wb0.b.release = new CountDownLatch(1);
            var client = preview(s, 3001);
            try {
                check(wb0.b.entered.await(3, TimeUnit.SECONDS), "Old account preparation entered");
                b41.y1.current = "account-b";
                Handler.expire();
                var menu = new kj5.i4(new Activity()); var row = new View(new Activity());
                row.setTag(new com.tencent.mm.ui.chatting.viewitems.ps(message(3002, "friend")));
                onUi(() -> dispatch(CREATE, new com.tencent.mm.ui.chatting.viewitems.o0(), new Object[]{menu,row,null}, args -> null));
                check(menu.findItem(0x4E435650) == null && chat.c.component.calls.isEmpty(), "Account change retires old menu and pending conversion");
                check(s.registry.needsRecovery(), "Account invalidation requests recovery");
                check(charged(s, "cacheBytes", PREVIEW) == VoicePreviewSettings.STATE_BYTES, "Old account worker stays charged until exit");
            } finally { wb0.b.release.countDown(); }
            s.await(); Handler.drain(); s.apply(); Handler.drain(); s.apply(); enabled(s, TEXT); enabled(s, PREVIEW);
            check(client.voiceStates.stream().noneMatch(b -> b.getParcelable("audio") != null), "Old account never publishes late audio");
            wb0.b.entered = null; wb0.b.release = null;
            bind(s, root, chat, message(3000, "friend")); Handler.expire();
            check(chat.c.component.calls.equals(List.of(3000L)), "New account resets old dedup state");
            var current = preview(s, 3003); awaitVoice(s, current, 0);
            check(current.voiceStates.stream().anyMatch(b -> b.getParcelable("audio") != null), "New account preview recovers independently");
            check(s.errors.isEmpty(), "Account lifecycle errors: " + s.errors);
            Files.delete(file);
        } finally {
            b41.y1.current = "fixture-account";
            if (wb0.b.release != null) wb0.b.release.countDown();
            wb0.b.entered = null; wb0.b.release = null; wb0.b.voicePath = "";
        }
        System.out.println("PASS empty/null account WAITING/resource-free recovery/account replacement cancels both generations and late audio/new account dedup and preview");
    }

    public static void main(String[] args) throws Throwable {
        text(); previewAndCleanup(); sharingAndRollback(); admissionAndInFlight(); accounts();
    }
}
