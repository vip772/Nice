package com.nice.mm.runtime.host.customnotification;

import android.database.Cursor;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.host.HostNotReadyException;
import com.nice.mm.core.host.HostReflection;
import com.nice.mm.runtime.host.HostDirectory;
import com.nice.mm.runtime.host.HostDomains;
import com.nice.mm.runtime.host.HostEnvironment;
import com.nice.mm.runtime.platform.MessageStorage;
import java.lang.ref.WeakReference;
import java.lang.reflect.Method;

/** Account/DB identities are revalidated around every worker read and before external publication. */
final class CustomNotificationAccount {
    final HostDirectory directory;
    final String account;
    private final FeatureContext feature;
    private final WeakReference<Object> database;
    private final Method query, self, ready;
    private final MessageStorage messages;
    private final Method partition, lookup;
    private volatile boolean invalidated;
    CustomNotificationAccount(FeatureContext feature, CustomNotificationTargets targets, CustomNotificationRuntime owner) throws Exception {
        this.feature = feature;
        ready = targets.exact(targets.kernel(), "a", boolean.class, true);
        if (!Boolean.TRUE.equals(HostReflection.invoke(ready, null))) throw new HostNotReadyException();
        directory = feature.capability(HostDomains.DIRECTORY, owner).get();
        Object identity = directory.databaseIdentity();
        account = directory.account();
        if (account.isBlank()) throw new HostNotReadyException();
        database = new WeakReference<>(identity);
        query = HostReflection.findMethod(identity.getClass(), "B", String.class, String[].class);
        self = targets.exact(targets.modern ? "w41.z1" : "b41.y1", "u", String.class, true);
        messages = new MessageStorage(targets.loader, targets.profile);
        String store = targets.modern ? "com.tencent.mm.storage.g9" : "com.tencent.mm.storage.f9";
        partition = targets.exact(store, targets.modern ? "mb" : "Za", String.class, false, String.class);
        // g9.O3 is getByMsgSeq, not the server-id lookup used for notification actions.
        lookup = targets.exact(store, targets.modern ? "U3" : "O3", targets.message(), false, String.class, long.class);
        verify();
    }
    boolean currentIdentity() {
        if (invalidated || !feature.isActive()) return false;
        try {
            if (Boolean.TRUE.equals(HostReflection.invoke(ready, null)) && account.equals(HostReflection.invoke(self, null))) return !invalidated;
        } catch (Exception unavailable) { /* Identity loss retires this generation, even if A later returns. */ }
        invalidated = true;
        return false;
    }
    void verify() throws Exception {
        HostEnvironment.requireWorker();
        if (!feature.isActive()) throw new java.util.concurrent.RejectedExecutionException("Notification generation closed");
        try {
            if (currentIdentity() && database.get() == directory.databaseIdentity() && account.equals(directory.account())) return;
        } catch (Exception failure) { invalidated = true; feature.requestReinstallation(); throw failure; }
        invalidated = true;
        feature.requestReinstallation();
        throw new HostNotReadyException();
    }
    <T> T read(String sql, String[] arguments, Reader<T> reader) throws Exception {
        verify();
        T result;
        try (Cursor cursor = (Cursor) HostReflection.invoke(query, database.get(), sql, arguments)) {
            if (cursor == null) throw new HostNotReadyException();
            result = reader.read(cursor);
        }
        verify();
        return result;
    }
    @FunctionalInterface interface Reader<T> { T read(Cursor cursor) throws Exception; }
    String displayName(String talker) throws Exception {
        verify(); String result = directory.displayName(talker); verify();
        return CustomNotificationMessageObserver.bounded(result, 4096);
    }
    String memberName(String talker, String sender) throws Exception {
        verify(); String result = directory.memberDisplayName(talker, sender); verify();
        return CustomNotificationMessageObserver.bounded(result, 4096);
    }
    CustomNotificationMessageObserver.Message message(String chat, long local, long server,
                                                     CustomNotificationMessageObserver observer) throws Exception {
        verify();
        Object storage = messages.get();
        if (local > 0) {
            String table = (String) HostReflection.invoke(partition, storage, chat);
            if (table == null || !table.matches("[A-Za-z_][A-Za-z_0-9]{0,127}"))
                throw new IllegalStateException("Notification message partition signature");
            long resolved = read("SELECT msgSvrId FROM \"" + table + "\" WHERE msgId=? AND talker=? LIMIT 1",
                    new String[]{Long.toString(local), chat}, row -> row.moveToFirst() ? row.getLong(0) : 0L);
            if (resolved > 0) server = resolved;
        }
        if (server <= 0) return null;
        Object nativeMessage = HostReflection.invoke(lookup, storage, chat, server);
        CustomNotificationMessageObserver.Message result = observer.snapshot(nativeMessage, chat);
        verify();
        return result != null && result.talker().equals(chat) && result.serverId() == server
                && (local <= 0 || result.localId() == local) ? result : null;
    }
    String avatarRoot() throws Exception {
        return read("PRAGMA database_list", new String[0], cursor -> {
            int column = cursor.getColumnIndexOrThrow("file");
            for (int rows = 0; cursor.moveToNext() && rows < 16; rows++) {
                String file = cursor.isNull(column) ? "" : cursor.getString(column);
                if (file.length() > 4096) continue;
                java.io.File parent = new java.io.File(file).getParentFile();
                if (parent != null && parent.isDirectory()) return new java.io.File(parent, "avatar").getAbsolutePath();
            }
            return "";
        });
    }
}
