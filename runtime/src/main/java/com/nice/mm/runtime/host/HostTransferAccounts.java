package com.nice.mm.runtime.host;

import android.content.Context;
import android.os.Bundle;
import android.os.ResultReceiver;
import com.nice.mm.core.host.HostProfile;
import com.nice.mm.core.lifecycle.SharedTasks;
import com.nice.mm.core.lifecycle.TaskOwner;
import com.nice.mm.runtime.host.payment.TransferReceiveAccountStore;
import java.util.ArrayList;

/** On-demand account names only; no bank binding identifiers cross into the settings UI. */
public final class HostTransferAccounts implements AutoCloseable {
    private final SharedTasks tasks = new SharedTasks(1, 2, 1);
    private final TaskOwner owner = tasks.open("settings.transfer-accounts", 1, ignored -> {});
    private final Context application;
    private final ClassLoader loader;
    private final HostProfile profile;
    private volatile boolean closed;
    public HostTransferAccounts(Context application, ClassLoader loader, HostProfile profile) {
        this.application = application.getApplicationContext(); this.loader = loader;
        this.profile = profile;
    }
    @SuppressWarnings("deprecation") public void request(Bundle data) {
        ResultReceiver reply = data == null ? null : data.getParcelable("reply");
        if (reply == null || closed) return;
        try { owner.submit(() -> {
            try (HostDirectory directory = new HostDirectory(loader, profile)) {
                String account = directory.account();
                Object database = directory.databaseIdentity();
                ArrayList<String> keys = new ArrayList<>(), names = new ArrayList<>();
                for (var item : TransferReceiveAccountStore.list(application, account)) if (item.getAvailable()) {
                    keys.add(item.getKey()); names.add(item.getName());
                }
                if (closed) return;
                if (account.isBlank() || !account.equals(directory.account()) || database != directory.databaseIdentity()) {
                    if (!closed) reply.send(1, null);
                    return;
                }
                Bundle result = new Bundle(); result.putStringArrayList("keys", keys); result.putStringArrayList("names", names);
                if (!closed) reply.send(0, result);
            } catch (Exception failure) { if (!closed) reply.send(1, null); }
        }); } catch (RuntimeException rejected) { reply.send(1, null); }
    }
    @Override public void close() {
        closed = true;
        try { owner.close(); } finally { tasks.close(); }
    }
}
