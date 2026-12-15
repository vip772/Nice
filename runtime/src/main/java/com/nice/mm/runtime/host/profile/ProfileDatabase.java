package com.nice.mm.runtime.host.profile;

import android.database.Cursor;

import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.host.HostReflection;
import com.nice.mm.runtime.host.HostDirectory;
import com.nice.mm.runtime.host.HostDomains;
import com.nice.mm.runtime.host.HostEnvironment;

import java.lang.ref.WeakReference;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Read-only profile data boundary. A lease is shared; account and database snapshots are not. */
public final class ProfileDatabase {
    private final FeatureContext context;
    private final HostDirectory directory;
    private final String initialAccount;
    private final WeakReference<Object> identity;
    private final Method query;
    private List<String> createTimeColumns;

    public ProfileDatabase(FeatureContext context) throws Exception {
        this.context = context;
        directory = context.capability(HostDomains.DIRECTORY).get();
        initialAccount = directory.account();
        Object database = directory.databaseIdentity();
        identity = new WeakReference<>(database);
        query = HostReflection.findMethod(database.getClass(), "B", String.class, String[].class);
        if (initialAccount.isBlank() || query.getReturnType() != Cursor.class)
            throw new IllegalStateException("Profile database unavailable");
    }

    String account() {
        verify();
        return initialAccount;
    }

    public String accountSnapshot() {
        return initialAccount;
    }

    public boolean observes(Object receiver) {
        return context.isActive() && identity.get() == receiver;
    }

    public Class<?> wrapperType() {
        return query.getDeclaringClass();
    }

    boolean isAvailable() {
        return context.isActive() && identity.get() != null;
    }

    private Object verify() {
        HostEnvironment.requireWorker();
        if (!context.isActive())
            throw new java.util.concurrent.RejectedExecutionException("Profile generation closed");
        try {
            Object current = directory.databaseIdentity();
            if (identity.get() == current && initialAccount.equals(directory.account()))
                return current;
        } catch (Exception failure) {
            context.requestReinstallation();
            throw new IllegalStateException("Profile account unavailable", failure);
        }
        context.requestReinstallation();
        throw new IllegalStateException("Profile account replaced");
    }

    Cursor rawQuery(String sql, String[] arguments) {
        Object database = verify();
        try {
            return (Cursor) HostReflection.invoke(query, database, sql, arguments);
        } catch (Exception failure) {
            throw new IllegalStateException("Profile read failed", failure);
        }
    }

    List<Map<String, Object>> query(String sql, String[] arguments) {
        var rows = new ArrayList<Map<String, Object>>();
        try (Cursor cursor = rawQuery(sql, arguments)) {
            if (cursor == null) throw new IllegalStateException("Profile cursor unavailable");
            while (cursor.moveToNext()) {
                if (rows.size() >= 2048)
                    throw new IllegalStateException("Profile metadata row capacity");
                var row = new HashMap<String, Object>();
                for (int i = 0; i < cursor.getColumnCount(); i++) {
                    Object value =
                            switch (cursor.getType(i)) {
                                case Cursor.FIELD_TYPE_NULL -> "";
                                case Cursor.FIELD_TYPE_INTEGER -> cursor.getLong(i);
                                case Cursor.FIELD_TYPE_BLOB -> cursor.getBlob(i);
                                default -> cursor.getString(i);
                            };
                    row.put(cursor.getColumnName(i), value);
                }
                rows.add(row);
            }
        }
        return rows;
    }

    List<String> members(String group) {
        try {
            verify();
            return directory.members(group);
        } catch (Exception failure) {
            throw new IllegalStateException("Profile membership unavailable", failure);
        }
    }

    String memberDisplayName(String group, String member) {
        try {
            verify();
            return directory.memberDisplayName(group, member);
        } catch (Exception failure) {
            throw new IllegalStateException("Profile member name unavailable", failure);
        }
    }

    public long getContactCreateTime(String id) {
        if (id == null || id.isEmpty()) return 0;
        try {
            if (createTimeColumns == null) {
                List<Map<String, Object>> columns = query("PRAGMA table_info(rcontact)", null);
                boolean createTime = false;
                boolean addTime = false;
                for (var column : columns) {
                    if ("createTime".equalsIgnoreCase(String.valueOf(column.get("name"))))
                        createTime = true;
                    if ("talkerAddTime".equalsIgnoreCase(String.valueOf(column.get("name"))))
                        addTime = true;
                }
                var available = new ArrayList<String>(2);
                if (createTime) available.add("createTime");
                if (addTime) available.add("talkerAddTime");
                createTimeColumns = List.copyOf(available);
            }
            for (String column : createTimeColumns) {
                try (Cursor cursor =
                        rawQuery(
                                "SELECT " + column + " FROM rcontact WHERE username=? LIMIT 1",
                                new String[] {id})) {
                    if (cursor == null || !cursor.moveToFirst() || cursor.isNull(0)) continue;
                    long time = cursor.getLong(0);
                    if (time > 0 && time < 100_000_000_000L) time *= 1000;
                    if (time >= 1_230_768_000_000L
                            && time <= System.currentTimeMillis() + 86_400_000L) return time;
                }
            }
            return 0;
        } catch (Exception unavailable) {
            return 0;
        }
    }

    String messageTableForTalker(String group) {
        verify();
        if (context.hostProfile() == com.nice.mm.core.host.HostProfile.V8080_3220) {
            try {
                ClassLoader loader = query.getDeclaringClass().getClassLoader();
                Object storage = new com.nice.mm.runtime.platform.MessageStorage(loader, context.hostProfile()).get();
                Method partition = HostReflection.findMethod(storage.getClass(), "mb", String.class);
                if (partition.getReturnType() != String.class || java.lang.reflect.Modifier.isStatic(partition.getModifiers()))
                    throw new NoSuchMethodException("Profile partition signature");
                String name = (String) HostReflection.invoke(partition, storage, group);
                verify();
                return quoteTable(name).isEmpty() ? "" : name;
            } catch (Exception unavailable) {
                return "";
            }
        }
        try {
            Object storage =
                    HostReflection.invoke(
                            HostReflection.findMethod(
                                    Class.forName(
                                            "gp0.j1",
                                            false,
                                            query.getDeclaringClass().getClassLoader()),
                                    "x"),
                            null);
            for (Class<?> owner = storage.getClass();
                    owner != null && owner != Object.class;
                    owner = owner.getSuperclass()) {
                for (java.lang.reflect.Field field : owner.getDeclaredFields()) {
                    if (java.lang.reflect.Modifier.isStatic(field.getModifiers())
                            || field.getType().isPrimitive()) continue;
                    field.setAccessible(true);
                    Object candidate = field.get(storage);
                    if (candidate == null) continue;
                    for (Class<?> type = candidate.getClass();
                            type != null && type != Object.class;
                            type = type.getSuperclass()) {
                        for (Method method : type.getDeclaredMethods()) {
                            if (java.lang.reflect.Modifier.isStatic(method.getModifiers())
                                    || method.getReturnType() != String.class
                                    || !java.util.Arrays.equals(
                                            method.getParameterTypes(),
                                            new Class<?>[] {String.class})) continue;
                            try {
                                method.setAccessible(true);
                                String name =
                                        (String) HostReflection.invoke(method, candidate, group);
                                String quoted = quoteTable(name);
                                if (quoted.isEmpty()) continue;
                                try (Cursor cursor =
                                        rawQuery(
                                                "SELECT"
                                                    + " msgId,msgSvrId,type,status,isSend,createTime,talker,content"
                                                    + " FROM "
                                                        + quoted
                                                        + " LIMIT 0",
                                                null)) {
                                    if (cursor != null) return name;
                                }
                            } catch (Exception unavailable) {
                                /* Source validates every candidate and tries remaining partitions. */
                            }
                        }
                    }
                }
            }
        } catch (Exception unavailable) {
            /* All-partition history remains available. */
        }
        return "";
    }

    List<String> messageTables(boolean refresh) {
        var tables = new ArrayList<String>();
        for (var row :
                query(
                        "SELECT name FROM sqlite_master WHERE type='table' AND name NOT LIKE"
                                + " 'sqlite_%'",
                        null)) {
            String table = String.valueOf(row.get("name"));
            String quoted = quoteTable(table);
            if (quoted.isEmpty()) continue;
            var names = new java.util.HashSet<String>();
            try (Cursor cursor = rawQuery("PRAGMA table_info(" + quoted + ")", null)) {
                int column = cursor.getColumnIndexOrThrow("name");
                while (cursor.moveToNext()) names.add(cursor.getString(column));
            }
            if (names.containsAll(List.of("msgId", "msgSvrId", "createTime", "content"))) {
                if (tables.size() >= 128)
                    throw new IllegalStateException("Profile message partition capacity");
                tables.add(table);
            }
        }
        return tables;
    }

    String quoteTable(String name) {
        return name != null && name.matches("[A-Za-z0-9_]{1,256}") ? "\"" + name + "\"" : "";
    }
}
