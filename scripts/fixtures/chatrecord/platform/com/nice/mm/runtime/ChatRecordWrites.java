package com.nice.mm.runtime;

import android.content.ContentValues;
import java.lang.reflect.Method;
import java.util.concurrent.Callable;

/** Explicit native/WCDB notification bridge for the JVM regression, not a SQLite engine. */
public final class ChatRecordWrites {
    public interface Invocation {
        Object invoke(Method method, Object receiver, Object[] args, Callable<Object> body) throws Throwable;
    }
    public static Invocation invocation = (method, receiver, args, body) -> body.call();
    public static int update(Object receiver, String table, ContentValues values, String where, String[] args, int conflict) {
        try {
            Method method = receiver.getClass().getDeclaredMethod("updateWithOnConflict", String.class,
                    ContentValues.class, String.class, String[].class, int.class);
            return (Integer) invocation.invoke(method, receiver, new Object[]{table, values, where, args, conflict},
                    () -> com.nice.mm.runtime.host.HostDirectory.db.updateWithOnConflict(table, values, where, args, conflict));
        } catch (RuntimeException | Error failure) {
            throw failure;
        } catch (Throwable failure) {
            throw new IllegalStateException(failure);
        }
    }
    public static int save(long id, com.tencent.mm.storage.e9 message) {
        ContentValues values = new ContentValues();
        values.put("content", message.field_content);
        return com.nice.mm.runtime.host.HostDirectory.writer.updateWithOnConflict("message", values,
                "msgId=?", new String[]{Long.toString(id)}, 0);
    }
}
