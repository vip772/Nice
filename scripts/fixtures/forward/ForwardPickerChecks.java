package com.nice.mm.runtime;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.ResultReceiver;
import com.nice.mm.runtime.host.forward.*;
import com.nice.mm.runtime.config.ForwardPickerProtocol;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import kotlin.Unit;
import static com.nice.mm.runtime.ForwardChecks.*;

/** Production connection and Binder paging; Android receiver/Activity bodies are fixtures. */
public final class ForwardPickerChecks {
    static final class Client {
        final ResultReceiver remote;
        final List<Bundle> pages = new ArrayList<>();
        int revision, replaced, dismissed;
        final List<Bundle> voiceStates = new ArrayList<>();
        final ResultReceiver reply = new ResultReceiver(null) {
            protected void onReceiveResult(int code, Bundle data) { pages.add(data); }
        };
        final ResultReceiver control = new ResultReceiver(null) {
            protected void onReceiveResult(int code, Bundle data) {
                if (code == ForwardPickerProtocol.REPLACE) { revision = data.getInt("revision"); replaced++; }
                else if (code == ForwardPickerProtocol.DISMISS) dismissed++;
                else if (code == ForwardPickerProtocol.VOICE_STATE) voiceStates.add(data);
            }
        };
        Client(Intent intent) { remote = intent.getParcelableExtra("forward"); }
        void request(int offset) {
            var data = new Bundle(); data.putInt("revision", revision); data.putInt("offset", offset);
            data.putParcelable("reply", reply); data.putParcelable("dismiss", control);
            remote.send(ForwardPickerProtocol.PAGE, data); Handler.drain();
        }
        void action(int code, int version) {
            var data = new Bundle(); data.putInt("revision",version); remote.send(code,data); Handler.drain();
        }
        void select(int count, int version) {
            var data = new Bundle(); data.putInt("revision", version);
            var chosen = new ArrayList<Integer>(); for (int i = 0; i < count; i++) chosen.add(i);
            data.putIntegerArrayList("selected", chosen); remote.send(ForwardPickerProtocol.SELECT, data); Handler.drain();
        }
    }

    /** Exercise the actual host bridge; the Android window compositor remains a device boundary. */
    static void menuTransitions() throws Throwable {
        for (int cycle = 0; cycle < 20; cycle++) try (var s = new Session(false)) {
            s.enable(); s.healthy(); var ui = s.host.getUi();
            var canceled = new AtomicInteger(); var completed = new AtomicInteger();
            ForwardUi.DialogHandle[] channel = new ForwardUi.DialogHandle[1];
            ForwardUi.DialogHandle[] loading = new ForwardUi.DialogHandle[1];
            var contacts = List.of(new ForwardContact("friend", "Friend", false, false, List.of(), ""));
            var root = ui.showChoices(new Activity(), "N转发", "", List.of(new kotlin.Pair<>("群发助手", "")), index -> {
                channel[0] = ui.showChoices(new Activity(), "选择群发通道", "", List.of(new kotlin.Pair<>("模块通道", "")), selected -> {
                    loading[0] = ui.showLoading(new Activity(), () -> { canceled.incrementAndGet(); return Unit.INSTANCE; }, "选择对象", "loading");
                    return Unit.INSTANCE;
                }, () -> { canceled.incrementAndGet(); return Unit.INSTANCE; });
                return Unit.INSTANCE;
            }, () -> { canceled.incrementAndGet(); return Unit.INSTANCE; });
            var original = android.content.Context.launched; var client = new Client(original); client.request(0);
            client.select(1, 0); root.close(); client.request(0);
            check(android.content.Context.launched == original && client.replaced == 1 && client.dismissed == 0,
                    "Root to channel keeps the same Intent without launching another Activity or closing replacement");
            check(client.pages.get(client.pages.size() - 1).getString("title").equals("选择群发通道"), "Channel is the only current page");
            client.select(1, 0);
            check(client.dismissed == 0 && client.replaced == 1 && canceled.get() == 0, "Duplicate old choice cannot retire child");
            client.select(1, 1); channel[0].close(); client.request(0);
            check(client.replaced == 2 && client.pages.get(client.pages.size() - 1).getInt("kind") == 3,
                    "Channel to asynchronous loading stays in the same window");
            onUi(() -> loading[0].transition(() -> {
                ui.showContacts(new Activity(), contacts, selected -> {
                    ui.showMultiChoices(new Activity(), "选择好友标签", "", List.of(new kotlin.Pair<>("标签", "")), indices -> {
                        completed.incrementAndGet(); return Unit.INSTANCE;
                    }, () -> { canceled.incrementAndGet(); return Unit.INSTANCE; });
                    return Unit.INSTANCE;
                }, () -> { canceled.incrementAndGet(); return Unit.INSTANCE; }, "选择转发对象", "转发", true);
                return Unit.INSTANCE;
            }));
            loading[0].close(); client.request(0); check(client.replaced == 3, "Loading replaces after actual result");
            client.select(1, 3); client.request(0);
            check(client.replaced == 4 && android.content.Context.launched == original && client.dismissed == 0,
                    "Contacts to multichoice replaces the same connection");
            client.select(1, 4); client.select(1, 4);
            check(completed.get() == 1 && client.dismissed == 1 && canceled.get() == 0,
                    "Terminal selection retires once without canceling successful ancestors");
        }
        try (var s = new Session(false)) {
            s.enable(); s.healthy(); var ui = s.host.getUi(); var canceled = new AtomicInteger();
            ui.showChoices(new Activity(), "N转发", "", List.of(new kotlin.Pair<>("好友", "")), selected -> {
                ui.showLoading(new Activity(), () -> { canceled.incrementAndGet(); return Unit.INSTANCE; }, "loading", "");
                return Unit.INSTANCE;
            }, () -> { throw new AssertionError("Selected parent must not cancel"); });
            var original = android.content.Context.launched; var client = new Client(original); client.request(0); client.select(1, 0);
            s.registry.close(); Handler.drain(); client.select(1, 1); client.request(0);
            check(client.dismissed >= 1 && canceled.get() == 1 && android.content.Context.launched == original,
                    "Disable cancels only current child, rejects late choices and never opens a replacement window");
        }
        try (var s = new Session(false)) {
            s.enable(); s.healthy(); var ui = s.host.getUi(); var canceled = new AtomicInteger();
            ui.showChoices(new Activity(), "N转发", "", List.of(new kotlin.Pair<>("好友", "")), selected -> {
                ui.showLoading(new Activity(), () -> { canceled.incrementAndGet(); return Unit.INSTANCE; }, "loading", "");
                return Unit.INSTANCE;
            }, () -> { throw new AssertionError("Selected parent must not cancel"); });
            var client = new Client(android.content.Context.launched); client.request(0); client.select(1, 0);
            client.action(ForwardPickerProtocol.DISMISS, 0);
            check(canceled.get() == 1 && client.dismissed == 1,
                    "Closing the window while REPLACE is in flight cancels its current child even with old revision");
        }
        System.out.println("PASS menu transitions: root/channel/loading/contacts/labels share one window across 20 cycles, stale choices/old handles isolated, terminal completion once, disable and in-flight close cancel only current page");
    }

    public static void main(String[] args) throws Throwable {
        for (boolean early : new boolean[] {true, false}) try (var s = new Session(false)) {
            s.enable(); s.healthy(); var ui = s.host.getUi();
            var selected = new AtomicInteger(); var canceled = new AtomicInteger();
            var loading = ui.showLoading(new Activity(), () -> { canceled.incrementAndGet(); return Unit.INSTANCE; }, "friends", "loading");
            var original = android.content.Context.launched; var client = new Client(original);
            if (!early) client.request(0);
            var contacts = new ArrayList<ForwardContact>();
            for (int i = 0; i < 300; i++) contacts.add(new ForwardContact("id" + i, "name" + i, false, false, List.of(), "https://example.invalid/" + "x".repeat(4000)));
            onUi(() -> loading.transition(() -> {
                ui.showContacts(new Activity(), contacts, result -> { check(result.size() == 256, "256 selections delivered"); selected.incrementAndGet(); return Unit.INSTANCE; },
                        () -> { canceled.incrementAndGet(); return Unit.INSTANCE; }, "friends", "send", true);
                return Unit.INSTANCE;
            }));
            check(android.content.Context.launched == original, "Loading replacement uses same Activity");
            loading.close();
            client.request(0); if (early) { check(client.replaced == 1, "Early completion resynchronizes revision"); client.request(0); }
            else { check(client.replaced == 1, "Connected loading receives replacement"); }
            Bundle page = client.pages.get(client.pages.size() - 1);
            check(page.getInt("kind") == 2 && page.getBoolean("contacts"), "Contact model after transition");
            int count = page.getStringArrayList("titles").size();
            check(count > 0 && count < 64, "Long avatar URLs reduce page row count");
            int bytes = ForwardPickerProtocol.PAGE_OVERHEAD_BYTES;
            for (int i = 0; i < count; i++) bytes += ForwardPickerProtocol.rowBytes(page.getStringArrayList("titles").get(i), page.getStringArrayList("subtitles").get(i), page.getStringArrayList("avatars").get(i));
            check(bytes <= ForwardPickerProtocol.MAX_PAGE_BYTES, "Binder byte envelope");
            client.request(count); check(client.pages.get(client.pages.size() - 1).getInt("offset") == count, "Variable page offsets");
            client.select(1, 0); check(selected.get() == 0, "Stale page cannot select new content");
            client.select(257, client.revision); check(selected.get() == 0, "Selection limit enforced at host");
            client.select(256, client.revision); client.select(256, client.revision);
            check(selected.get() == 1 && canceled.get() == 0, "Select once, transition never cancels");
        }
        try (var s = new Session(false)) {
            s.enable(); s.healthy(); var ui = s.host.getUi();
            var handle = ui.showLoading(new Activity(), () -> Unit.INSTANCE, "old", "");
            var client = new Client(android.content.Context.launched); handle.close(); client.request(0);
            check(client.dismissed == 1 && client.pages.isEmpty(), "Late first handshake closes retired Activity");
            for (int cycle = 0; cycle < 20; cycle++) {
                var old = ui.showLoading(new Activity(), () -> Unit.INSTANCE, "old", "");
                var oldClient = new Client(android.content.Context.launched);
                var next = ui.showLoading(new Activity(), () -> Unit.INSTANCE, "new", "");
                var nextClient = new Client(android.content.Context.launched);
                old.close(); oldClient.request(0); nextClient.request(0);
                check(oldClient.dismissed == 1 && nextClient.pages.size() == 1, "Old callback cannot close replacement");
                next.close();
            }
        }
        menuTransitions();
        System.out.println("PASS production picker: before/after-handshake transition, one window, revision isolation, early close, 20 reopen cycles, avatar byte pages and 256 selection boundary");
    }
}
