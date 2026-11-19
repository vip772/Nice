package com.nice.mm.runtime;

import java.lang.reflect.Executable;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

/** Only the self-recall interceptor and the VoIP success observer share this declaration. */
final class SharedEventDispatch {
    private SharedEventDispatch() { }

    static boolean acceptsModify(Executable target, String owner) {
        return owner.equals("anti_recall") && matches(target);
    }

    static boolean acceptsAfter(Executable target, String owner) {
        return owner.equals("remove_restrictions") && matches(target);
    }

    private static boolean matches(Executable target) {
        return target instanceof Method method
                && method.getDeclaringClass().getName().equals("com.tencent.mm.sdk.event.IEvent")
                && method.getName().equals("e") && method.getParameterCount() == 0
                && method.getReturnType() == boolean.class && Modifier.isFinal(method.getModifiers())
                && !Modifier.isStatic(method.getModifiers());
    }
}
