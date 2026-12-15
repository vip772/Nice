package com.nice.mm.runtime;
import java.lang.reflect.*;
import java.util.Arrays;
/** Exact profile menu/retransmit contracts. Per-owner IDs/tokens are checked by each consumer. */
final class SharedForwardTargets {
    static boolean accepts(Executable executable, String owner) {
        if (executable instanceof Constructor<?> constructor) {
            return constructor.getDeclaringClass().getName().equals("com.tencent.mm.ui.chatting.component.n5")
                    && (owner.equals("multi_voice_forward") || owner.equals("multi_voice_merge"))
                    && Arrays.equals(Arrays.stream(constructor.getParameterTypes()).map(Class::getName).toArray(String[]::new),
                        new String[]{"com.tencent.mm.ui.chatting.component.l5", "java.util.List", "ck5.j", "android.view.View"});
        }
        if (!(executable instanceof Method method) || Modifier.isStatic(method.getModifiers()) || method.getReturnType()!=void.class) return false;
        String type=method.getDeclaringClass().getName();
        String[] args=Arrays.stream(method.getParameterTypes()).map(Class::getName).toArray(String[]::new);
        if (owner.equals("edit_message") && type.equals("com.tencent.mm.ui.chatting.viewitems.o0")
                && method.getName().equals("a") && Arrays.equals(args, new String[]{
                    "ak5.h4", "android.view.View", "android.view.ContextMenu$ContextMenuInfo"})) return true;
        if (owner.equals("message_forward")) {
            boolean single8080 = type.equals("com.tencent.mm.ui.chatting.viewitems.o0") && method.getName().equals("a")
                    && Arrays.equals(args, new String[]{"ak5.h4", "android.view.View", "android.view.ContextMenu$ContextMenuInfo"});
            boolean multiCreate8080 = type.equals("com.tencent.mm.ui.chatting.component.u5") && method.getName().equals("onCreateMMMenu")
                    && Arrays.equals(args, new String[]{"ak5.h4"});
            boolean multiClick8080 = type.equals("com.tencent.mm.ui.chatting.component.v5") && method.getName().equals("onMMMenuItemSelected")
                    && Arrays.equals(args, new String[]{"android.view.MenuItem", "int"});
            if (single8080 || multiCreate8080 || multiClick8080) return true;
        }
        boolean menuCreate = isMenuCreate(type, method.getName(), args);
        boolean menuClick = type.equals("com.tencent.mm.ui.chatting.viewitems.r0") && method.getName().equals("onMMMenuItemSelected") && Arrays.equals(args,new String[]{"android.view.MenuItem","int"});
        boolean done=type.equals("com.tencent.mm.ui.transmit.MsgRetransmitUI") && method.getName().equals("i7") && Arrays.equals(args,new String[]{"java.lang.String"});
        boolean snsCreate = type.equals("com.tencent.mm.plugin.sns.ui.listener.h1") && method.getName().equals("onCreateContextMenu")
                && Arrays.equals(args, new String[]{"android.view.ContextMenu", "android.view.View", "android.view.ContextMenu$ContextMenuInfo"});
        boolean snsClick = java.util.Set.of("com.tencent.mm.plugin.sns.ui.listener.c", "gk4.c", "gk4.d", "gk4.n0",
                "zk4.c", "zk4.d", "zk4.n0").contains(type)
                && method.getName().equals("onMMMenuItemSelected") && Arrays.equals(args, new String[]{"android.view.MenuItem", "int"});
        boolean multiCreate = type.equals("com.tencent.mm.ui.chatting.component.m5") && method.getName().equals("onCreateMMMenu")
                && Arrays.equals(args, new String[]{"kj5.i4"});
        boolean multiClick = type.equals("com.tencent.mm.ui.chatting.component.n5") && method.getName().equals("onMMMenuItemSelected")
                && Arrays.equals(args, new String[]{"android.view.MenuItem", "int"});
        boolean voiceMulti = owner.equals("multi_voice_forward") || owner.equals("multi_voice_merge");
        return (multiCreate || multiClick) && (voiceMulti || owner.equals("message_forward"))
            || (snsCreate || snsClick) && (owner.equals("message_forward") || com.nice.mm.core.feature.SnsFakeSettings.owns(owner))
            || (menuCreate || menuClick) && (owner.equals("message_forward") || owner.equals("script_plugins") || owner.equals("conversation_analysis") || owner.equals("edit_message") || owner.equals("voice_preview") || owner.equals("mention_extension"))
            || menuCreate && owner.equals("message_menu_grid")
            || done && (owner.equals("message_forward") || owner.equals("swipe_quote"));
    }

    static int order(Executable executable, String owner) {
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
                && Arrays.equals(args, new String[]{"kj5.i4", "android.view.View", "android.view.ContextMenu$ContextMenuInfo"});
    }
}
