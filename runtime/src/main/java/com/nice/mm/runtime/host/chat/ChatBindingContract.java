package com.nice.mm.runtime.host.chat;

import android.view.View;
import android.widget.TextView;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.List;

/** Reviewed 3220 chat binding and row model; resolved once on the installation worker. */
public final class ChatBindingContract {
    public final Method item;
    public final Method full;
    public final Method payload;
    public final Method adapterItem;
    public final Field itemView;
    public final Field model;
    public final Field wrappedMessage;
    public final Field time;
    public final Class<?> nativeHolder;
    public final Class<?> message;
    public final Field messageId;
    public final Field createTime;

    public ChatBindingContract(ClassLoader loader) throws ReflectiveOperationException {
        Class<?> recycler = Class.forName("qw5.s0", false, loader);
        Class<?> entry = Class.forName("qw5.c", false, loader);
        Class<?> wrapper = Class.forName("qm5.d", false, loader);
        Class<?> nested = Class.forName("xn5.a", false, loader);
        message = Class.forName("com.tencent.mm.storage.f9", false, loader);
        nativeHolder = Class.forName("com.tencent.mm.ui.chatting.viewitems.h0", false, loader);
        item = method(Class.forName("nm5.g", false, loader), "h", recycler, entry,
                int.class, int.class, boolean.class, List.class);
        full = method(Class.forName("com.tencent.mm.ui.chatting.adapter.k", false, loader), "C0", recycler, int.class);
        payload = method(Class.forName("com.tencent.mm.view.recyclerview.WxRecyclerAdapter", false, loader),
                "D0", recycler, int.class, List.class);
        adapterItem = Class.forName("com.tencent.mm.ui.chatting.adapter.k", false, loader)
                .getDeclaredMethod("getItem", int.class);
        if (Modifier.isStatic(adapterItem.getModifiers()) ||
                !(adapterItem.getReturnType() == Object.class || message.isAssignableFrom(adapterItem.getReturnType())))
            throw new NoSuchMethodException("getItem");
        adapterItem.setAccessible(true);
        itemView = field(recycler, "itemView", View.class);
        model = field(wrapper, "d", nested);
        wrappedMessage = field(nested, "b", message);
        time = field(nativeHolder, "timeTV", TextView.class);
        messageId = field(message, "field_msgId", long.class);
        createTime = field(message, "field_createTime", long.class);
        field(message, "field_msgSvrId", long.class);
        field(message, "field_type", int.class);
        field(message, "field_isSend", int.class);
        field(message, "field_content", String.class);
        field(message, "field_talker", String.class);
    }

    public Object message(Object value) throws IllegalAccessException {
        if (message.isInstance(value)) return value;
        if (!model.getDeclaringClass().isInstance(value)) return null;
        Object wrapped = model.get(value);
        return wrapped == null ? null : wrappedMessage.get(wrapped);
    }

    private static Method method(Class<?> owner, String name, Class<?>... args) throws ReflectiveOperationException {
        Method result = owner.getDeclaredMethod(name, args);
        if (result.getReturnType() != void.class || Modifier.isStatic(result.getModifiers())
                || Modifier.isAbstract(result.getModifiers())) throw new NoSuchMethodException(name);
        result.setAccessible(true);
        return result;
    }

    private static Field field(Class<?> owner, String name, Class<?> type) throws ReflectiveOperationException {
        for (Class<?> current = owner; current != null; current = current.getSuperclass()) {
            try {
                Field result = current.getDeclaredField(name);
                if (result.getType() != type || Modifier.isStatic(result.getModifiers())) throw new NoSuchFieldException(name);
                result.setAccessible(true);
                return result;
            } catch (NoSuchFieldException missing) {
                if (current == Object.class) throw missing;
            }
        }
        throw new NoSuchFieldException(name);
    }
}
