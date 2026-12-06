package com.nice.mm.runtime.features.hotupdate;

import android.app.Application;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.host.DexLocator;
import com.nice.mm.core.host.DexQuery;
import com.nice.mm.runtime.host.HostDomains;
import com.nice.mm.runtime.host.HostEnvironment;
import java.io.File;
import java.lang.reflect.Method;
import java.util.LinkedHashSet;
import java.util.List;

/** Hot-update response/application rules; ownership and installation use Nice's API102 lifecycle. */
public final class DisableHotUpdateFeature {
    private static final String RESPONSE = "com.tencent.mm.plugin.hp.util.TinkerSyncResponse";
    private static final String PATCH_RESULT = "com.tencent.tinker.lib.service.PatchResult";
    private static final String LEGACY_SERVICE = "com.tencent.mm.hotpatch.LegacyTinkerCore$PatchService";
    private static final DexQuery CONSUMER = DexQuery.stringMethods("disable_hot_update.consumer", 1, List.of(
            "before commandNewApkMd5HardCode, response.newApkMd5 = ", ", response.fileMd5 = "));
    private static final DexQuery UPGRADE = DexQuery.stringMethods("disable_hot_update.upgrade", 1, List.of(
            "null cannot be cast to non-null type com.tencent.mm.plugin.hp.util.TinkerSyncResponse",
            "onReceiveUpgradePatch. try to start apply", "verify patch signature failed, tinker."));
    private static final DexQuery MANUAL = DexQuery.stringMethods("disable_hot_update.manual", 1, List.of(
            "start to run patch", "hot patch verfiy signature error",
            "patch applying is blocked by TinkerEnsuranceOnFault"));
    private DisableHotUpdateFeature() { }

    public static void install(FeatureContext context, Application application) throws Exception {
        HostEnvironment.requireWorker();
        ClassLoader loader = application.getClassLoader();
        DexLocator dex = context.capability(HostDomains.DEX).get();
        var targets = new LinkedHashSet<Method>();
        Class<?> response = optionalClass(RESPONSE, loader);
        if (response != null) for (Method method : dex.findAll(CONSUMER))
            if (isConsumer(method, response)) targets.add(method);
        for (Method method : dex.findAll(UPGRADE))
            if (isUpgrade(method)) targets.add(method);
        dex.findAll(MANUAL).stream().filter(DisableHotUpdateFeature::isManual).findFirst().ifPresent(targets::add);
        Class<?> legacy = optionalClass(LEGACY_SERVICE, loader);
        if (legacy != null) for (Method method : legacy.getDeclaredMethods())
            if (isLegacy(method)) targets.add(method);
        if (targets.isEmpty()) throw new NoSuchMethodException("Hot update entry unmatched");
        // The source intentionally leaves Tinker startup flags/loader untouched. Do not hook a
        // general onGYNetEnd callback: its network traffic includes unrelated startup requests.
        for (Method method : targets) {
            Object blocked = blockedReturnValue(method);
            context.modify(method, call -> blocked);
        }
    }

    private static Class<?> optionalClass(String name, ClassLoader loader) throws ClassNotFoundException {
        try { return Class.forName(name, false, loader); }
        catch (ClassNotFoundException absent) { return null; }
    }
    private static boolean isConsumer(Method method, Class<?> response) {
        for (Class<?> type : method.getParameterTypes())
            if (type == response || type.getName().equals(RESPONSE)) return true;
        return false;
    }
    private static boolean isUpgrade(Method method) {
        return method.getParameterCount() == 1 && method.getParameterTypes()[0] == File.class;
    }
    private static boolean isManual(Method method) {
        Class<?>[] types = method.getParameterTypes();
        return types.length == 2 && types[0] == String.class && types[1].getName().equals(RESPONSE)
                && method.getReturnType() == void.class;
    }
    private static boolean isLegacy(Method method) {
        return method.getParameterCount() == 1 && method.getParameterTypes()[0].getName().equals(PATCH_RESULT)
                && method.getReturnType() == void.class;
    }
    private static Object blockedReturnValue(Method method) {
        Class<?> type = method.getReturnType();
        if (type == int.class || type == Integer.class) return 0;
        if (type == boolean.class || type == Boolean.class) return false;
        if (type == long.class || type == Long.class) return 0L;
        return null;
    }
}
