package com.nice.mm.runtime;

import java.lang.reflect.Executable;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;

/** Command capture encloses specified mentions on the two verified native quote senders. */
final class SharedQuoteSendTargets {
    private SharedQuoteSendTargets() { }

    static boolean accepts(Executable executable, String owner) {
        if (!owner.equals("quote_xiaowei") && !owner.equals("mention_extension")) return false;
        if (!(executable instanceof Method method) || Modifier.isStatic(method.getModifiers())
                || method.getReturnType() != boolean.class
                || !method.getDeclaringClass().getName().equals("com.tencent.mm.pluginsdk.ui.chat.ChatFooter")
                || !method.getName().equals("V0") && !method.getName().equals("Q0")) return false;
        if (owner.equals("quote_xiaowei") && !method.getName().equals("Q0")) return false;
        return Arrays.equals(method.getParameterTypes(),
                new Class<?>[]{String.class, Integer.class, java.util.HashMap.class});
    }

    static int order(Executable method, String owner) { return owner.equals("quote_xiaowei") ? 0 : 1; }
}
