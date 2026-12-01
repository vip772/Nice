package com.nice.mm.runtime;

import java.lang.reflect.Executable;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;

/** Only the three audited 3180 chat layout contracts share floating mutations and success observers. */
final class SharedFloatingTargets {
    private SharedFloatingTargets() { }

    static int order(Executable executable, String feature) {
        // Only the exact attached contract admits this owner; existing consumers keep their order.
        return feature.equals(SharedEntryLifecycleTargets.OWNER) ? -1 : SharedChatBindings.order(feature);
    }

    static boolean accepts(Executable executable, String feature) {
        if (!(executable instanceof Method method) || Modifier.isStatic(method.getModifiers())
                || Modifier.isAbstract(method.getModifiers())) return false;
        String owner = method.getDeclaringClass().getName();
        boolean header = feature.equals("floating_chat_header");
        boolean footer = feature.equals("floating_chat_footer");
        boolean statistics = feature.equals("floating_group_statistics");
        boolean attached = owner.equals("com.tencent.mm.pluginsdk.ui.chat.ChatFooter")
                && method.getName().equals("onAttachedToWindow")
                && method.getReturnType() == void.class && method.getParameterCount() == 0;
        if (attached) return header || footer || statistics || feature.equals("four_page_immersive")
                || feature.equals("swipe_quote") || feature.equals("input_hint")
                || feature.equals(SharedEntryLifecycleTargets.OWNER);
        if (!owner.equals("com.tencent.mm.pluginsdk.ui.chat.ChattingUILayout")) {
            boolean floatingLayout = owner.equals("com.tencent.mm.ui.KeyboardLinearLayout")
                    && method.getName().equals("onLayout") && method.getReturnType() == void.class
                    && Arrays.equals(method.getParameterTypes(), new Class<?>[]{boolean.class, int.class, int.class, int.class, int.class});
            return floatingLayout && (header || statistics || feature.equals("four_page_immersive"));
        }
        if (method.getName().equals("fitSystemWindows") && method.getReturnType() == boolean.class
                && Arrays.equals(method.getParameterTypes(), new Class<?>[]{android.graphics.Rect.class}))
            return header || footer;
        return false;
    }
}
