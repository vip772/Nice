package com.nice.mm.runtime;

import android.database.Cursor;
import java.lang.reflect.Executable;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;

/** Verified 3180 WCDB and platform query signatures; only disjoint table transformers share. */
public final class SharedDatabaseQueries {
    private SharedDatabaseQueries() { }
    public static boolean accepts(Executable executable, String feature) {
        if (!feature.equals("pinned_groups") && !feature.equals("sns_anti_recall")) return false;
        if (!(executable instanceof Method method) || Modifier.isStatic(method.getModifiers()) ||
                Modifier.isAbstract(method.getModifiers()) || !Cursor.class.isAssignableFrom(method.getReturnType())) return false;
        String owner = method.getDeclaringClass().getName();
        boolean platform = owner.equals("android.database.sqlite.SQLiteDatabase");
        boolean compat = owner.equals("com.tencent.wcdb.compat.SQLiteDatabase");
        boolean wcdb = owner.equals("com.tencent.wcdb.database.SQLiteDatabase");
        if (!platform && !compat && !wcdb) return false;
        String array = platform ? "[Ljava.lang.String;" : "[Ljava.lang.Object;";
        String cancel = wcdb ? "com.tencent.wcdb.support.CancellationSignal" : "android.os.CancellationSignal";
        String[] args = Arrays.stream(method.getParameterTypes()).map(Class::getName).toArray(String[]::new);
        if (method.getName().equals("rawQuery")) {
            return Arrays.equals(args, new String[]{"java.lang.String", array}) ||
                    Arrays.equals(args, new String[]{"java.lang.String", array, cancel});
        }
        if (!compat && method.getName().equals("rawQueryWithFactory")) {
            String factory = owner + "$CursorFactory";
            return Arrays.equals(args, new String[]{factory, "java.lang.String", array, "java.lang.String"}) ||
                    Arrays.equals(args, new String[]{factory, "java.lang.String", array, "java.lang.String", cancel});
        }
        return false;
    }
}
