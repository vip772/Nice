package com.nice.mm.runtime;
import java.lang.reflect.*;
import java.util.Arrays;
/** Exact profile menu/retransmit contracts. Per-owner IDs/tokens are checked by each consumer. */
final class SharedForwardTargets {
    static boolean accepts(Executable executable, String owner) {
        boolean voiceMulti = owner.equals("multi_voice_forward") || owner.equals("multi_voice_merge");
        if (executable instanceof Constructor<?> constructor) {
            if (!voiceMulti) return false;
            String[] parameters = Arrays.stream(constructor.getParameterTypes()).map(Class::getName).toArray(String[]::new);
            return switch (constructor.getDeclaringClass().getName()) {
                case "com.tencent.mm.ui.chatting.component.n5" -> Arrays.equals(parameters,
                        new String[]{"com.tencent.mm.ui.chatting.component.l5", "java.util.List", "ck5.j", "android.view.View"});
                case "com.tencent.mm.ui.chatting.component.v5" -> Arrays.equals(parameters,
                        new String[]{"com.tencent.mm.ui.chatting.component.t5", "java.util.List", "sk5.j", "android.view.View"});
                default -> false;
            };
        }
        if (!(executable instanceof Method method) || Modifier.isStatic(method.getModifiers()) || method.getReturnType()!=void.class) return false;
        String type=method.getDeclaringClass().getName();
        String[] args=Arrays.stream(method.getParameterTypes()).map(Class::getName).toArray(String[]::new);
        boolean menuCreate = isMenuCreate(type, method.getName(), args);
        // Both exact single-row declarations now share the same reviewed contributor set below.
        if (voiceMulti || owner.equals("message_forward")) {
            boolean multiCreate8080 = type.equals("com.tencent.mm.ui.chatting.component.u5") && method.getName().equals("onCreateMMMenu")
                    && Arrays.equals(args, new String[]{"ak5.h4"});
            boolean multiClick8080 = type.equals("com.tencent.mm.ui.chatting.component.v5") && method.getName().equals("onMMMenuItemSelected")
                    && Arrays.equals(args, new String[]{"android.view.MenuItem", "int"});
            if (multiCreate8080 || multiClick8080) return true;
        }
        boolean menuClick = type.equals("com.tencent.mm.ui.chatting.viewitems.r0") && method.getName().equals("onMMMenuItemSelected") && Arrays.equals(args,new String[]{"android.view.MenuItem","int"});
        boolean done=type.equals("com.tencent.mm.ui.transmit.MsgRetransmitUI")
                && (method.getName().equals("i7") || method.getName().equals("D7"))
                && Arrays.equals(args,new String[]{"java.lang.String"});
        boolean snsCreate = type.equals("com.tencent.mm.plugin.sns.ui.listener.h1") && method.getName().equals("onCreateContextMenu")
                && Arrays.equals(args, new String[]{"android.view.ContextMenu", "android.view.View", "android.view.ContextMenu$ContextMenuInfo"});
        boolean snsClick = java.util.Set.of("com.tencent.mm.plugin.sns.ui.listener.c", "gk4.c", "gk4.d", "gk4.n0",
                "zk4.c", "zk4.d", "zk4.n0").contains(type)
                && method.getName().equals("onMMMenuItemSelected") && Arrays.equals(args, new String[]{"android.view.MenuItem", "int"});
        boolean multiCreate = type.equals("com.tencent.mm.ui.chatting.component.m5") && method.getName().equals("onCreateMMMenu")
                && Arrays.equals(args, new String[]{"kj5.i4"});
        boolean multiClick = type.equals("com.tencent.mm.ui.chatting.component.n5") && method.getName().equals("onMMMenuItemSelected")
                && Arrays.equals(args, new String[]{"android.view.MenuItem", "int"});
        return (multiCreate || multiClick) && (voiceMulti || owner.equals("message_forward"))
            || (snsCreate || snsClick) && (owner.equals("message_forward") || com.nice.mm.core.feature.SnsFakeSettings.owns(owner))
            || (menuCreate || menuClick) && (owner.equals("message_forward") || owner.equals("script_plugins") || owner.equals("conversation_analysis") || owner.equals("edit_message") || owner.equals("voice_preview")
                    || owner.equals("voice_panel") || owner.equals("mention_extension"))
            || menuCreate && owner.equals("message_menu_grid")
            || menuCreate && owner.equals("secure_message") && args[0].equals("kj5.i4")
            || done && (owner.equals("message_forward") || owner.equals("swipe_quote"));
    }

    static int order(Executable executable, String owner) {
        // Only native construction sees the temporary source; contributors observe the restored message.
        if (owner.equals("secure_message")) return Integer.MAX_VALUE;
        if (owner.equals("message_menu_grid") && executable instanceof Method method
                && isMenuCreate(method.getDeclaringClass().getName(), method.getName(),
                    Arrays.stream(method.getParameterTypes()).map(Class::getName).toArray(String[]::new))) {
            // Outermost: wrap binding only after every menu contributor has returned.
            return -1;
        }
        return SharedChatBindings.order(owner);
    }

    private static boolean isMenuCreate(String type, String name, String[] args) {
        return type.equals("com.tencent.mm.ui.chatting.viewitems.o0") && name.equals("a")
                && args.length == 3 && (args[0].equals("kj5.i4") || args[0].equals("ak5.h4"))
                && args[1].equals("android.view.View") && args[2].equals("android.view.ContextMenu$ContextMenuInfo");
    }
}
