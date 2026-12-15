package com.nice.mm.runtime.host;

import android.os.Bundle;
import android.os.ResultReceiver;
import com.nice.mm.core.host.HostProfile;
import com.nice.mm.core.lifecycle.SharedTasks;
import com.nice.mm.core.lifecycle.TaskOwner;
import com.nice.mm.runtime.config.ContactDirectoryProtocol;
import java.util.concurrent.atomic.AtomicBoolean;

/** Settings directory: one bounded worker, keyset pages, no retained contacts or database. */
public final class HostContactPage implements AutoCloseable {
    // A reply can request the next page before its sending task returns: one running + one queued.
    private final SharedTasks tasks = new SharedTasks(1, 1, 1);
    private final TaskOwner owner = tasks.open("settings.directory", 2, ignored -> { });
    private final AtomicBoolean closed = new AtomicBoolean();
    private final ClassLoader loader;
    private final HostProfile profile;
    // Worker-only reflection metadata; each query resolves the current database again.
    private volatile HostDirectory directory;

    public HostContactPage(ClassLoader loader, HostProfile profile) {
        this.loader = loader;
        this.profile = profile;
    }

    @SuppressWarnings("deprecation")
    public void request(Bundle data) {
        ResultReceiver reply = data == null ? null : data.getParcelable("reply");
        if (reply == null || closed.get()) return;
        String after = data.getString("after", "");
        String expected = data.getString("account", "");
        boolean identityOnly = data.getBoolean("identityOnly");
        String scope = data.getString("scope", "");
        boolean notification = ContactDirectoryProtocol.NOTIFICATION_SCOPE.equals(scope);
        int version = ContactDirectoryProtocol.version(scope);
        if (scope == null || (!scope.isEmpty() && !notification) || data.getInt("version") != version || after == null ||
                after.length() > ContactDirectoryProtocol.MAX_ID_CHARS ||
                (!identityOnly && !ContactDirectoryProtocol.validAccount(expected))) {
            reply.send(ContactDirectoryProtocol.FAILED, null);
            return;
        }
        try {
            owner.submit(() -> {
                if (closed.get()) return;
                int stage = ContactDirectoryProtocol.STAGE_ACCOUNT;
                try {
                    if (directory == null) directory = new HostDirectory(loader, profile);
                    if (closed.get()) { directory.close(); return; }
                    String account = directory.account();
                    Object database = directory.databaseIdentity();
                    if (!ContactDirectoryProtocol.validAccount(account))
                        throw new IllegalStateException("Directory identity unavailable");
                    if (!identityOnly && !expected.equals(account)) {
                        reply.send(ContactDirectoryProtocol.ACCOUNT_CHANGED, null);
                        return;
                    }
                    stage = ContactDirectoryProtocol.STAGE_QUERY;
                    HostDirectory.ContactPage page = identityOnly ? null : directory.contactsAfter(after, notification);
                    stage = ContactDirectoryProtocol.STAGE_ACCOUNT;
                    if (closed.get()) return;
                    if (!account.equals(directory.account()) || database != directory.databaseIdentity()) {
                        reply.send(ContactDirectoryProtocol.ACCOUNT_CHANGED, null);
                        return;
                    }
                    Bundle result = new Bundle();
                    result.putInt("version", version);
                    result.putString("account", account);
                    if (page != null) {
                        result.putStringArrayList("ids", page.ids());
                        result.putStringArrayList("names", page.names());
                        result.putStringArrayList("avatars", page.avatars());
                        if (notification) {
                            result.putStringArrayList(ContactDirectoryProtocol.SEARCH_ALIASES, page.searchAliases());
                            result.putStringArrayList(ContactDirectoryProtocol.OFFICIALS, page.officials());
                            result.putStringArrayList(ContactDirectoryProtocol.LABELS, page.labels());
                            result.putStringArrayList(ContactDirectoryProtocol.LABEL_COUNTS, page.labelCounts());
                        }
                        result.putBoolean("more", page.more());
                        result.putString("next", page.next());
                    }
                    reply.send(ContactDirectoryProtocol.OK, result);
                } catch (Exception failure) {
                    if (!closed.get()) fail(reply, notification, version, stage);
                }
            });
        } catch (RuntimeException rejected) {
            fail(reply, notification, version, ContactDirectoryProtocol.STAGE_BUSY);
        }
    }

    private static void fail(ResultReceiver reply, boolean notification, int version, int stage) {
        Bundle result = null;
        if (notification) {
            result = new Bundle();
            result.putInt("version", version);
            result.putInt(ContactDirectoryProtocol.FAILURE_STAGE, stage);
        }
        reply.send(ContactDirectoryProtocol.FAILED, result);
    }

    @Override public void close() {
        if (!closed.compareAndSet(false, true)) return;
        HostDirectory current = directory;
        if (current != null) current.close();
        try { owner.close(); } finally { tasks.close(); }
    }
}
