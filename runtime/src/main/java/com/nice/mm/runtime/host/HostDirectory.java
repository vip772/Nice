package com.nice.mm.runtime.host;
import android.database.Cursor;
import com.nice.mm.core.host.HostReflection;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Arrays;
/** Verified 3180 read-only account/contact/group adapter. No retained database or account data. */
public final class HostDirectory implements AutoCloseable {
    private final Method storage;
    private final Field database;
    private final Method query;
    private volatile boolean closed;
    HostDirectory(ClassLoader loader) throws Exception {
        HostEnvironment.requireWorker();
        Class<?> kernel = Class.forName("gp0.j1", false, loader);
        storage = HostReflection.findMethod(kernel, "x");
        database = HostReflection.findField(storage.getReturnType(), "f");
        query = HostReflection.findMethod(database.getType(), "B", String.class, String[].class);
        if (query.getReturnType() != Cursor.class) throw new NoSuchMethodException("Directory query signature");
    }
    private String scalar(String sql, String argument, int maxChars) throws Exception {
        HostEnvironment.requireWorker();
        if (closed) throw new java.util.concurrent.RejectedExecutionException("Directory closed");
        if (argument == null || argument.length() > 512) throw new IllegalArgumentException("Directory argument budget");
        Object db = database.get(HostReflection.invoke(storage, null));
        if (db == null) throw new IllegalStateException("Host database unavailable");
        try (Cursor cursor = (Cursor) HostReflection.invoke(query, db, sql, new String[]{argument})) {
            if (cursor == null || !cursor.moveToFirst() || cursor.isNull(0)) return "";
            String value = cursor.getString(0);
            if (value != null && value.length() > maxChars) throw new IllegalStateException("Directory result budget");
            if (closed) throw new java.util.concurrent.RejectedExecutionException("Directory closed");
            return value == null ? "" : value;
        }
    }
    public String account() throws Exception {
        return scalar("SELECT substr(value,1,513) FROM userinfo WHERE id=?", "2", 512);
    }
    public String displayName(String id) throws Exception {
        String value = scalar("SELECT substr(CASE WHEN conRemark<>'' THEN conRemark ELSE nickname END,1,4097) FROM rcontact WHERE username=? LIMIT 1", id, 4096);
        return value.isBlank() || value.equals("null") ? id : value;
    }
    public List<String> members(String talker) throws Exception {
        String value = scalar("SELECT substr(memberlist,1,262145) FROM chatroom WHERE chatroomname=?", talker, 256 * 1024);
        return List.copyOf(Arrays.asList(value.split(";", 1001)));
    }
    @Override public void close() { closed = true; }
}
