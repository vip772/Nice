package com.nice.mm.runtime.host;

import android.os.Bundle;
import android.os.ResultReceiver;
import com.nice.mm.core.lifecycle.SharedTasks;
import com.nice.mm.core.lifecycle.TaskOwner;
import java.util.ArrayList;
import java.util.concurrent.atomic.AtomicBoolean;

/** Settings-session directory transport. One bounded worker, paged Binder payloads, no retained contacts. */
public final class HostContactPage implements AutoCloseable {
    private final SharedTasks tasks = new SharedTasks(1, 2, 1);
    private final TaskOwner owner = tasks.open("settings.directory", 1, ignored -> { });
    private final AtomicBoolean closed = new AtomicBoolean();
    private final ClassLoader loader;
    public HostContactPage(ClassLoader loader) { this.loader = loader; }

    @SuppressWarnings("deprecation")
    public void request(Bundle data) {
        ResultReceiver reply = data == null ? null : data.getParcelable("reply");
        if (reply == null || closed.get()) return;
        int offset = data.getInt("offset", 0);
        String expected = data.getString("account", "");
        if (offset < 0 || offset > 20000) { reply.send(1, null); return; }
        try {
            owner.submit(() -> {
                try (HostDirectory directory = new HostDirectory(loader)) {
                    String account = directory.account();
                    Object database = directory.databaseIdentity();
                    if (account.isBlank() || (!expected.isEmpty() && !expected.equals(account))) throw new IllegalStateException();
                    ArrayList<String> ids = new ArrayList<>();
                    ArrayList<String> names = new ArrayList<>();
                    ArrayList<String> avatars = new ArrayList<>();
                    if (!data.getBoolean("identityOnly")) directory.contacts(offset, ids, names, avatars);
                    if (closed.get() || !account.equals(directory.account()) || database != directory.databaseIdentity()) throw new IllegalStateException();
                    Bundle result = new Bundle();
                    result.putStringArrayList("ids", ids);
                    result.putStringArrayList("names", names);
                    result.putStringArrayList("avatars", avatars);
                    result.putString("account", account);
                    result.putBoolean("more", ids.size() == 20);
                    reply.send(0, result);
                } catch (Exception failure) { if (!closed.get()) reply.send(1, null); }
            });
        } catch (RuntimeException rejected) { reply.send(1, null); }
    }
    @Override public void close() { closed.set(true); owner.close(); tasks.close(); }
}