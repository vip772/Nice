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
        if (!(feature.equals("member_title") || feature.equals("real_name_tail"))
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
        boolean refresh = owner.equals("com.tencent.mm.ui.chatting.component.q2")
                && method.getName().equals("w0") && parameters.length == 0;
        return binder || refresh;
    }

    private static int order(Executable method, String feature) {
        // Tail reads the native binding first; title then composes its independent contribution.
        return feature.equals("real_name_tail") ? 0 : 1;
    }

    AutoCloseable subscribe(Executable method, String feature, FeatureInterceptor callback)
            throws Exception {
        if (!accepts(method, feature)) throw new IllegalArgumentException("Unsupported chat-name target");
        return chain.subscribe(method, feature, callback);
    }
}
