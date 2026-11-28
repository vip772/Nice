package com.nice.mm.runtime;
import java.lang.reflect.*;
import java.util.Arrays;
/** Exact 3180 menu/retransmit contracts. Per-owner IDs/tokens are checked by each consumer. */
final class SharedForwardTargets {
    static boolean accepts(Executable executable, String owner) {
        if (!(executable instanceof Method method) || Modifier.isStatic(method.getModifiers()) || method.getReturnType()!=void.class) return false;
        String type=method.getDeclaringClass().getName();
        String[] args=Arrays.stream(method.getParameterTypes()).map(Class::getName).toArray(String[]::new);
        boolean menu= type.equals("com.tencent.mm.ui.chatting.viewitems.o0") && method.getName().equals("a") && Arrays.equals(args,new String[]{"kj5.i4","android.view.View","android.view.ContextMenu$ContextMenuInfo"})
            || type.equals("com.tencent.mm.ui.chatting.viewitems.r0") && method.getName().equals("onMMMenuItemSelected") && Arrays.equals(args,new String[]{"android.view.MenuItem","int"});
        boolean done=type.equals("com.tencent.mm.ui.transmit.MsgRetransmitUI") && method.getName().equals("i7") && Arrays.equals(args,new String[]{"java.lang.String"});
        boolean snsCreate = type.equals("com.tencent.mm.plugin.sns.ui.listener.h1") && method.getName().equals("onCreateContextMenu")
                && Arrays.equals(args, new String[]{"android.view.ContextMenu", "android.view.View", "android.view.ContextMenu$ContextMenuInfo"});
        boolean snsClick = java.util.Set.of("com.tencent.mm.plugin.sns.ui.listener.c", "gk4.c", "gk4.d", "gk4.n0").contains(type)
                && method.getName().equals("onMMMenuItemSelected") && Arrays.equals(args, new String[]{"android.view.MenuItem", "int"});
        return (snsCreate || snsClick) && (owner.equals("message_forward") || com.nice.mm.core.feature.SnsFakeSettings.owns(owner))
            || menu && (owner.equals("message_forward") || owner.equals("script_plugins") || owner.equals("conversation_analysis") || owner.equals("edit_message"))
            || done && (owner.equals("message_forward") || owner.equals("swipe_quote"));
    }
}
