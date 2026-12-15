package com.nice.mm.runtime.host.versions.v8080;

import com.nice.mm.core.host.HostReflection;
import com.nice.mm.core.host.MethodDescriptor;
import com.nice.mm.runtime.host.gameemoji.GameEmojiReplay;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

/** Common pre-routing boundary and the native continuation for deferred game sends. */
public final class GameEmojiDispatch {
    public static final String DESCRIPTOR = "Li82/h;->Y(Ljava/lang/String;Lcom/tencent/mm/storage/emotion/EmojiInfo;Lcom/tencent/mm/storage/f9;Lcom/tencent/mm/plugin/msg/MsgIdTalker;Lga5/d;I)Z";
    private final Method sender, special, services, legacy, recipient;

    public GameEmojiDispatch(ClassLoader loader) throws Exception {
        sender = sender(loader);
        special = MethodDescriptor.resolve("Lj60/e;->Fj(Ljava/lang/String;Lcom/tencent/mm/storage/emotion/EmojiInfo;Lcom/tencent/mm/storage/f9;Lcom/tencent/mm/plugin/msg/MsgIdTalker;)V", loader);
        legacy = MethodDescriptor.resolve("Lcom/tencent/mm/feature/emoji/b0;->Vj(Ljava/lang/String;Lcom/tencent/mm/storage/emotion/EmojiInfo;Lcom/tencent/mm/storage/f9;Lcom/tencent/mm/plugin/msg/MsgIdTalker;Lga5/d;I)V", loader);
        services = MethodDescriptor.resolve("Lfi5/n0;->c(Ljava/lang/Class;)Lfi5/m;", loader);
        recipient = MethodDescriptor.resolve("Lcom/tencent/mm/storage/z3;->H3(Ljava/lang/String;)Z", loader);
        if (Modifier.isStatic(special.getModifiers()) || Modifier.isStatic(legacy.getModifiers())
                || !Modifier.isStatic(services.getModifiers()) || !Modifier.isStatic(recipient.getModifiers()))
            throw new NoSuchMethodException("Game native continuation contract");
    }

    public static Method sender(ClassLoader loader) throws Exception {
        Method method = MethodDescriptor.resolve(DESCRIPTOR, loader);
        if (!matchesSender(method)) throw new NoSuchMethodException("Game pre-routing contract");
        return method;
    }

    public static boolean matchesSender(Method method) {
        return method.getDeclaringClass().getName().equals("i82.h") && method.getName().equals("Y")
                && method.getReturnType() == boolean.class && Modifier.isPublic(method.getModifiers())
                && !Modifier.isStatic(method.getModifiers())
                && java.util.Arrays.stream(method.getParameterTypes()).map(Class::getName).toList().equals(
                        java.util.List.of("java.lang.String", "com.tencent.mm.storage.emotion.EmojiInfo",
                                "com.tencent.mm.storage.f9", "com.tencent.mm.plugin.msg.MsgIdTalker", "ga5.d", "int"));
    }

    public Method sender() { return sender; }

    /** The original W/Z caller has already returned; finish its exact post-Y native branch once. */
    public void replay(GameEmojiReplay.Token token, Object receiver, Object[] args) throws Exception {
        if (Boolean.TRUE.equals(GameEmojiReplay.invoke(token, sender, receiver, args))) return;
        boolean useSpecial = Boolean.TRUE.equals(HostReflection.invoke(recipient, null, new Object[]{args[0]}));
        Method target = useSpecial ? special : legacy;
        Object service = HostReflection.invoke(services, null, new Object[]{target.getDeclaringClass()});
        if (!target.getDeclaringClass().isInstance(service)) throw new IllegalStateException("Game sender service unavailable");
        Object[] values = useSpecial ? new Object[]{args[0], args[1], args[2], args[3]} : args;
        GameEmojiReplay.invoke(token, target, service, values);
    }
}
