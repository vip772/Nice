package com.nice.mm.runtime;

import java.lang.reflect.Executable;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;

/** The two disjoint Nice group-notice URI namespaces share one verified 3180 dispatcher. */
final class SharedGroupNoticeTargets {
    private SharedGroupNoticeTargets() { }

    static boolean accepts(Executable executable, String owner) {
        if (!owner.equals("group_leave_monitor") && !owner.equals("group_rename_monitor")) return false;
        if (!(executable instanceof Method method) || Modifier.isStatic(method.getModifiers())
                || Modifier.isAbstract(method.getModifiers()) || method.getReturnType() != boolean.class
                || !method.getDeclaringClass().getName().equals(
                        "com.tencent.mm.app.plugin.URISpanHandlerSet$LuckyMoneyUriSpanHandler")
                || !method.getName().equals("d")) return false;
        return Arrays.equals(Arrays.stream(method.getParameterTypes()).map(Class::getName).toArray(String[]::new),
                new String[]{"android.view.View", "pb5.n3", "com.tencent.mm.pluginsdk.ui.span.z"});
    }

    static int order(Executable method, String owner) {
        if (!accepts(method, owner)) throw new IllegalArgumentException("Unsupported group notice owner");
        return owner.equals("group_leave_monitor") ? 0 : 1;
    }
}
