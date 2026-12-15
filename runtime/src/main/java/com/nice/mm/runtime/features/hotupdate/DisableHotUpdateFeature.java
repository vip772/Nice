package com.nice.mm.runtime.features.hotupdate;

import android.app.Application;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.runtime.host.HostEnvironment;
import com.nice.mm.runtime.host.hotupdate.DisableHotUpdateAdapter;
import java.lang.reflect.Method;

/** Hot-update response/application rules; ownership and installation use Nice's API102 lifecycle. */
public final class DisableHotUpdateFeature {
    private DisableHotUpdateFeature() { }

    public static void install(FeatureContext context, Application application) throws Exception {
        HostEnvironment.requireWorker();
        var targets = DisableHotUpdateAdapter.targets(context, application.getClassLoader());
        // The source intentionally leaves Tinker startup flags/loader untouched. Do not hook a
        // general onGYNetEnd callback: its network traffic includes unrelated startup requests.
        for (Method method : targets) {
            Object blocked = blockedReturnValue(method);
            context.modify(method, call -> blocked);
        }
    }

    private static Object blockedReturnValue(Method method) {
        Class<?> type = method.getReturnType();
        if (type == int.class || type == Integer.class) return 0;
        if (type == boolean.class || type == Boolean.class) return false;
        if (type == long.class || type == Long.class) return 0L;
        return null;
    }
}
