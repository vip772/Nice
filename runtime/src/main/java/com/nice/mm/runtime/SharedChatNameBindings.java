package com.nice.mm.runtime;

import com.nice.mm.core.feature.FeatureInterceptor;
import com.nice.mm.core.lifecycle.ResourceBudget;
import java.lang.reflect.Executable;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.Objects;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.Consumer;

/** Exact shared chat-name targets; callback lifecycle is delegated to the reviewed chain. */
final class SharedChatNameBindings {
    @FunctionalInterface
    interface Installer {
        AutoCloseable install(Executable method, FeatureInterceptor callback) throws Exception;
    }

    private final SharedChatBindings chain;

    SharedChatNameBindings(Installer installer, ResourceBudget handles, Consumer<Throwable> errors) {
        Objects.requireNonNull(installer);
        chain = new SharedChatBindings(installer::install, handles, errors,
                SharedChatNameBindings::accepts, 2, SharedChatNameBindings::order);
    }

    static boolean accepts(Executable executable, String feature) {
        boolean nicknameWidth = feature.equals("group_nickname_width");
        boolean title = feature.equals("member_title");
        if (!(title || feature.equals("real_name_tail") || nicknameWidth)
                || !(executable instanceof Method method)
                || Modifier.isStatic(method.getModifiers())
                || method.getReturnType() != void.class) return false;
        String owner = method.getDeclaringClass().getName();
        Class<?>[] parameters = method.getParameterTypes();
        boolean binder = owner.equals("com.tencent.mm.ui.chatting.viewitems.b0")
                && method.getName().equals("p")
                && Arrays.stream(parameters).map(Class::getName).toList().equals(Arrays.asList(
                        "com.tencent.mm.ui.chatting.viewitems.h0", "gk5.d",
                        "com.tencent.mm.storage.e9", "java.lang.String"));
        boolean currentNicknameBinder = owner.equals("com.tencent.mm.ui.chatting.viewitems.b0")
                && method.getName().equals("p")
                && Arrays.stream(parameters).map(Class::getName).toList().equals(Arrays.asList(
                        "com.tencent.mm.ui.chatting.viewitems.h0", "wk5.d",
                        "com.tencent.mm.storage.f9", "java.lang.String"));
        boolean refresh = (owner.equals("com.tencent.mm.ui.chatting.component.q2")
                || owner.equals("com.tencent.mm.ui.chatting.component.v2"))
                && method.getName().equals("w0") && parameters.length == 0;
        return binder || currentNicknameBinder || !nicknameWidth && refresh;
    }

    private static int order(Executable method, String feature) {
        // Post-bind order is native -> title -> tail -> width, independent of install order.
        return switch (feature) {
            case "group_nickname_width" -> -1;
            case "real_name_tail" -> 0;
            default -> 1;
        };
    }

    AutoCloseable subscribe(Executable method, String feature, FeatureInterceptor callback)
            throws Exception {
        if (!accepts(method, feature)) throw new IllegalArgumentException("Unsupported chat-name target");
        return chain.subscribe(method, feature, callback);
    }
}
