package com.nice.mm.runtime;

import java.lang.reflect.Executable;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;

/** Three declared 3180 lifecycle methods; entry filtering encloses existing success observers. */
final class SharedEntryLifecycleTargets {
    static final int CAPACITY = 3;
    static final String OWNER = "me_entry_visibility";

    private SharedEntryLifecycleTargets() { }

    private static boolean target(Executable executable) {
        if (!(executable instanceof Method method) || Modifier.isStatic(method.getModifiers())
                || Modifier.isAbstract(method.getModifiers()) || method.getReturnType() != void.class)
            return false;
        String declaring = method.getDeclaringClass().getName();
        boolean resume = method.getName().equals("onResume") && method.getParameterCount() == 0;
        return declaring.equals("com.tencent.mm.ui.MoreTabUI")
                        && (resume || method.getName().equals("onActivityCreated")
                            && Arrays.equals(method.getParameterTypes(), new Class<?>[] {android.os.Bundle.class}))
                || declaring.equals("com.tencent.mm.ui.conversation.MainUI") && resume;
    }

    static boolean accepts(Executable executable, String owner) {
        return OWNER.equals(owner) && target(executable);
    }

    static boolean acceptsAfter(Executable executable, String owner) {
        return target(executable) && (OWNER.equals(owner) || owner.equals("four_page_immersive")
                || owner.equals("pinned_groups") && executable.getDeclaringClass().getName()
                        .equals("com.tencent.mm.ui.conversation.MainUI"));
    }

    static int order(Executable executable, String owner) {
        // Entry restoration runs before native work; its final filter runs after all consumers.
        return OWNER.equals(owner) ? -1 : SharedChatBindings.order(owner);
    }
}
