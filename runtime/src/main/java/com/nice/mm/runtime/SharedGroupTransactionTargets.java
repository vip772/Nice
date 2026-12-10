package com.nice.mm.runtime;

import java.lang.reflect.Executable;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;

/** Reviewed 3180 commit boundaries; observers preserve the native call and have separate journals. */
final class SharedGroupTransactionTargets {
    static final int CAPACITY = 7;
    private SharedGroupTransactionTargets() { }

    static boolean accepts(Executable executable, String feature) {
        return (feature.equals("auto_redpacket") || feature.equals("group_leave_monitor")) && target(executable);
    }

    static boolean acceptsScriptRoster(Executable executable, String feature) {
        return com.nice.mm.core.feature.ScriptPluginSettings.ID.equals(feature) && target(executable);
    }

    static boolean acceptsManaged(Executable executable, String feature) {
        return accepts(executable, feature) || acceptsScriptRoster(executable, feature);
    }

    private static boolean target(Executable executable) {
        if (!(executable instanceof Method method) || Modifier.isStatic(method.getModifiers())) return false;
        String owner = method.getDeclaringClass().getName();
        String[] args = Arrays.stream(method.getParameterTypes()).map(Class::getName).toArray(String[]::new);
        String name = method.getName();
        if (owner.equals("com.tencent.wcdb.compat.SQLiteDatabase") && method.getReturnType() == void.class) {
            return name.equals("endTransaction") && args.length == 0
                    || name.equals("beginTransactionWithListener") && Arrays.equals(args,
                    new String[]{"android.database.sqlite.SQLiteTransactionListener"});
        }
        if (owner.equals("com.tencent.wcdb.compat.SQLiteStatement")) {
            return name.equals("execute") && method.getReturnType() == void.class && Arrays.equals(args,
                    new String[]{"com.tencent.wcdb.core.Handle", "android.os.CancellationSignal"});
        }
        if (owner.equals("com.tencent.wcdb.core.Handle")) {
            return name.equals("preparedWithMainStatement")
                    && method.getReturnType().getName().equals("com.tencent.wcdb.core.PreparedStatement")
                    && args.length == 1 && (args[0].equals("java.lang.String")
                    || args[0].equals("com.tencent.wcdb.winq.Statement"));
        }
        if (!name.equals("endTransactionUnchecked") || method.getReturnType() != void.class) return false;
        return owner.equals("com.tencent.wcdb.database.SQLiteSession") && Arrays.equals(args,
                new String[]{"com.tencent.wcdb.support.CancellationSignal", "boolean"})
                || owner.equals("android.database.sqlite.SQLiteSession") && Arrays.equals(args,
                new String[]{"android.os.CancellationSignal", "boolean"});
    }

    static int order(Executable ignored, String feature) {
        return feature.equals("auto_redpacket") ? 0 : feature.equals("group_leave_monitor") ? 1 : 2;
    }
}
