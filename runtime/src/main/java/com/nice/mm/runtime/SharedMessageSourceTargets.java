package com.nice.mm.runtime;

import java.lang.reflect.Executable;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;

/** Reviewed MsgSource chains: independent at-user metadata and secure-policy metadata. */
final class SharedMessageSourceTargets {
    // One admitted profile per RuntimeServices: one source builder and one emoji encoder.
    static final int CAPACITY = 2;

    private SharedMessageSourceTargets() { }

    static boolean accepts(Executable executable, String feature) {
        if (!(feature.equals("mention_extension") || feature.equals("secure_message"))
                || !(executable instanceof Method method)
                || Modifier.isStatic(method.getModifiers())) return false;
        String owner = method.getDeclaringClass().getName();
        Class<?>[] args = method.getParameterTypes();
        boolean modern = owner.equals("aw1.d1") || owner.equals("gd5.el0");
        // No secure-message contract has been verified for 3220.
        if (modern && feature.equals("secure_message")) return false;
        boolean builder = method.getReturnType() == String.class && method.getName().equals("a")
                && (owner.equals("vu1.d1") || owner.equals("aw1.d1")) && args.length == 1
                && args[0].getName().equals(modern ? "com.tencent.mm.storage.f9" : "com.tencent.mm.storage.e9");
        boolean encoder = method.getReturnType() == int.class && method.getName().equals("op")
                && (owner.equals("pc5.kk0") || owner.equals("gd5.el0"))
                && Arrays.equals(args, new Class<?>[]{int.class, Object[].class});
        return builder || encoder;
    }

    static int order(Executable executable, String feature) {
        // Builder: secure outer AFTER mention's merge. Encoder: secure inner BEFORE encoding,
        // so a pending mention source cannot overwrite the policy before size/write operations.
        boolean builder = executable.getName().equals("a");
        return feature.equals("secure_message") == builder ? 0 : 1;
    }
}
