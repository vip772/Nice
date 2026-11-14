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
        System.out.println("PASS production picker: before/after-handshake transition, one window, revision isolation, early close, 20 reopen cycles, avatar byte pages and 256 selection boundary");
    }
}