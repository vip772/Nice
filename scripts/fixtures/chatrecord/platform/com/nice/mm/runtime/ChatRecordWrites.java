package com.nice.mm.runtime;

import android.content.ContentValues;
import android.os.Handler;
import java.lang.reflect.Method;
import java.util.*;
import java.util.concurrent.Callable;
import com.tencent.mm.storage.e9;
import com.tencent.mm.storage.f9;
import com.nice.mm.runtime.host.HostDirectory;

/** Explicit dirty-field/native-notification boundary, not a WeChat adapter or ART implementation.
 * SQL persistence never aliases a visible e9. A simulated host observer reloads on the main queue. */
public final class ChatRecordWrites {
    public interface Invocation {
        Object invoke(Method method, Object receiver, Object[] args, Callable<Object> body) throws Throwable;
    }
    public static Invocation invocation = (method, receiver, args, body) -> body.call();
    public static volatile Runnable storageLookup;
    public static boolean notifyFails, dataNotifyFails;
    public static int nativeSaveCalls, dataNotifications, messageNotifications, reloads, decodes, setters;
    public static final List<vn3.l0> events = new ArrayList<>();
    private static final Map<String, f9> storage = new HashMap<>();
    private static final List<VisibleRow> visible = new ArrayList<>();

    public static final class VisibleRow {
        public final String account, table;
        public e9 message;
        public boolean attached = true;
        VisibleRow(String table, e9 source) {
            account = HostDirectory.currentAccount; this.table = table; message = ChatRecordDb.copy(source);
        }
        public void recycle(e9 replacement) { message = ChatRecordDb.copy(replacement); }
    }
    public static VisibleRow bindVisible(String table, e9 source) {
        VisibleRow row = new VisibleRow(table, source); visible.add(row); return row;
    }
    public static synchronized f9 storage() {
        String account = HostDirectory.currentAccount;
        f9 captured = storage.computeIfAbsent(account, f9::new);
        Runnable action = storageLookup; storageLookup = null;
        if (action != null) action.run();
        return captured;
    }
    public static void reset() {
        storage.clear(); visible.clear(); events.clear(); storageLookup = null;
        notifyFails = dataNotifyFails = false;
        nativeSaveCalls = dataNotifications = messageNotifications = reloads = decodes = setters = 0;
    }
    public static int update(Object receiver, String table, ContentValues values, String where, String[] args, int conflict) {
        try {
            Method method = receiver.getClass().getDeclaredMethod("updateWithOnConflict", String.class,
                    ContentValues.class, String.class, String[].class, int.class);
            String account = (String) receiver.getClass().getField("fixtureAccount").get(receiver);
            return (Integer) invocation.invoke(method, receiver, new Object[]{table, values, where, args, conflict},
                    () -> ChatRecordDb.forAccount(account).updateWithOnConflict(table, values, where, args, conflict));
        } catch (RuntimeException | Error failure) {
            throw failure;
        } catch (Throwable failure) {
            throw new IllegalStateException(failure);
        }
    }
    /** Legacy native save only serializes dirty values. Assigning field_content alone writes nothing. */
    public static int legacySave(f9 receiver, long id, e9 message) {
        nativeSaveCalls++;
        ContentValues values = message.convertTo();
        if (!values.containsKey("content")) return 0;
        return ChatRecordDb.forAccount(receiver.fixtureAccount).updateWithOnConflict(
                receiver.Za(message.field_talker), values, "msgId=?", new String[]{Long.toString(id)}, 0);
    }
    public static void dataNotify(Object receiver) {
        dataNotifications++; ChatRecordDb.trace.add("doNotify");
        if (dataNotifyFails) throw new IllegalStateException("native data notification fixture");
    }
    public static void messageNotify(f9 receiver, vn3.l0 event) {
        messageNotifications++; ChatRecordDb.trace.add("Z0"); events.add(event);
        if (!event.kind.equals("update") || event.flags != 0 || !event.talker.equals(event.message.field_talker))
            throw new AssertionError("Invalid native update event");
        if (!event.message.o || !event.message.convertTo().containsKey("content"))
            throw new AssertionError("Notification message is missing b1 content dirty state");
        if (notifyFails) throw new IllegalStateException("native message notification fixture");
        String account = receiver.fixtureAccount;
        long id = event.message.field_msgId;
        String talker = event.talker;
        int type = event.message.field_type;
        // This is deliberately a HOST/Android observer double, not production UI refresh code.
        if (!new Handler(android.os.Looper.getMainLooper()).post(() -> {
            if (!HostDirectory.currentAccount.equals(account)) return;
            for (VisibleRow row : visible) {
                if (!row.attached || !row.account.equals(account) || row.message.field_msgId != id ||
                        !row.message.field_talker.equals(talker) || row.message.field_type != type) continue;
                e9 latest = ChatRecordDb.forAccount(account).persisted(row.table, id);
                if (latest != null && latest.field_talker.equals(talker) && latest.field_type == type) {
                    row.message = ChatRecordDb.copy(latest); reloads++;
                    ChatRecordDb.trace.add("mainReload:" + id);
                }
            }
        })) throw new IllegalStateException("native observer main queue rejected");
    }
}
