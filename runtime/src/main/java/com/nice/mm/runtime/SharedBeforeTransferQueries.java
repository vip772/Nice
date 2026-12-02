package com.nice.mm.runtime;

import com.nice.mm.core.feature.FeatureInterceptor;
import com.nice.mm.core.lifecycle.ResourceBudget;
import java.lang.reflect.Executable;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

/** Exact shared beforetransfer completion target; callback lifecycle uses the reviewed chain. */
final class SharedBeforeTransferQueries {
    @FunctionalInterface
    interface Installer {
        AutoCloseable install(Executable method, FeatureInterceptor callback) throws Exception;
    }

    private static final List<String> OWNERS = List.of("profile_extension", "real_name_tail");
    private final SharedChatBindings chain;

    SharedBeforeTransferQueries(Installer installer, ResourceBudget handles, Consumer<Throwable> errors) {
        Objects.requireNonNull(installer);
        chain = new SharedChatBindings(installer::install, handles, errors,
                SharedBeforeTransferQueries::accepts, 1,
                (method, feature) -> feature.equals("real_name_tail") ? 0 : 1);
    }

    static boolean accepts(Executable executable, String feature) {
        if (!OWNERS.contains(feature) || !(executable instanceof Method method)
                || Modifier.isStatic(method.getModifiers()) || method.getReturnType() != void.class
                || !method.getDeclaringClass().getName().equals("com.tencent.mm.plugin.remittance.model.i")
                || !method.getName().equals("H")) return false;
        Class<?>[] parameters = method.getParameterTypes();
        return parameters.length == 6
                && parameters[0] == int.class
                && parameters[1] == int.class
                && parameters[2] == int.class
                && parameters[3] == String.class
                && parameters[4].getName().equals("com.tencent.mm.network.y0")
                && parameters[5] == byte[].class;
    }

    AutoCloseable subscribe(Executable method, String feature, FeatureInterceptor callback)
            throws Exception {
        if (!accepts(method, feature))
            throw new IllegalArgumentException("Unsupported beforetransfer target or owner");
        return chain.subscribe(method, feature, callback);
    }
}
