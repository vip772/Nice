package com.nice.mm.runtime.host.hotupdate;

import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.host.DexLocator;
import com.nice.mm.core.host.DexQuery;
import com.nice.mm.core.host.HostProfile;
import com.nice.mm.runtime.host.HostDomains;
import java.io.File;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

/** Version-scoped update entry discovery. Network callbacks are never Hook targets. */
public final class DisableHotUpdateAdapter {
    private static final String RESPONSE = "com.tencent.mm.plugin.hp.util.TinkerSyncResponse";
    private static final String PATCH_RESULT = "com.tencent.tinker.lib.service.PatchResult";
    private static final String LEGACY_SERVICE = "com.tencent.mm.hotpatch.LegacyTinkerCore$PatchService";
    public static final DexQuery CONSUMER = DexQuery.stringMethods("disable_hot_update.consumer", 1, List.of(
            "before commandNewApkMd5HardCode, response.newApkMd5 = ", ", response.fileMd5 = "));
    public static final DexQuery UPGRADE_8078 = DexQuery.stringMethods("disable_hot_update.upgrade", 1, List.of(
            "null cannot be cast to non-null type com.tencent.mm.plugin.hp.util.TinkerSyncResponse",
            "onReceiveUpgradePatch. try to start apply", "verify patch signature failed, tinker."));
    public static final DexQuery UPGRADE_8080 = DexQuery.stringMethods("disable_hot_update.upgrade.v8080", 1,
            List.of("onReceiveUpgradePatch. try to start apply", "verify patch signature failed, tinker."));
    public static final DexQuery MANUAL = DexQuery.stringMethods("disable_hot_update.manual", 1, List.of(
            "start to run patch", "hot patch verfiy signature error",
            "patch applying is blocked by TinkerEnsuranceOnFault"));

    private DisableHotUpdateAdapter() { }

    public static List<Method> targets(FeatureContext context, ClassLoader loader) throws Exception {
        DexLocator dex = context.capability(HostDomains.DEX).get();
        return switch (context.hostProfile()) {
            case V8078_3180 -> legacyTargets(dex, loader);
            case V8080_3220 -> version8080Targets(dex, loader);
            default -> throw new UnsupportedOperationException("Hot-update adapter unavailable");
        };
    }

    private static List<Method> legacyTargets(DexLocator dex, ClassLoader loader) throws Exception {
        var targets = new LinkedHashSet<Method>();
        Class<?> response = optionalClass(RESPONSE, loader);
        if (response != null) for (Method method : dex.findAll(CONSUMER))
            if (isConsumer(method, response)) targets.add(method);
        for (Method method : dex.findAll(UPGRADE_8078))
            if (isUpgrade(method)) targets.add(method);
        dex.findAll(MANUAL).stream().filter(DisableHotUpdateAdapter::isManual).findFirst().ifPresent(targets::add);
        Class<?> legacy = optionalClass(LEGACY_SERVICE, loader);
        if (legacy != null) for (Method method : legacy.getDeclaredMethods())
            if (isLegacy(method)) targets.add(method);
        if (targets.isEmpty()) throw new NoSuchMethodException("Hot update entry unmatched");
        return List.copyOf(targets);
    }

    /** Every 8.0.80 path is required; a partial target set must not enable this feature. */
    private static List<Method> version8080Targets(DexLocator dex, ClassLoader loader) throws Exception {
        Class<?> response = Class.forName(RESPONSE, false, loader);
        Method consumer = unique(dex.findAll(CONSUMER), DisableHotUpdateAdapter::is8080Consumer, "response consumer");
        if (consumer.getParameterTypes()[0] != response) throw new NoSuchMethodException("Response class changed");
        Method upgrade = unique(dex.findAll(UPGRADE_8080), DisableHotUpdateAdapter::is8080Upgrade, "upgrade apply");
        Method manual = unique(dex.findAll(MANUAL), DisableHotUpdateAdapter::is8080Manual, "manual apply");
        Class<?> legacyClass = Class.forName(LEGACY_SERVICE, false, loader);
        Method legacy = unique(List.of(legacyClass.getDeclaredMethods()), DisableHotUpdateAdapter::is8080Legacy,
                "legacy patch service");
        var targets = new LinkedHashSet<>(List.of(consumer, upgrade, manual, legacy));
        if (targets.size() != 4) throw new NoSuchMethodException("Hot update targets overlap");
        return List.copyOf(targets);
    }

    private static Method unique(List<Method> methods, java.util.function.Predicate<Method> contract, String name)
            throws NoSuchMethodException {
        var matches = new ArrayList<Method>();
        for (Method method : methods) if (contract.test(method)) matches.add(method);
        if (matches.size() != 1) throw new NoSuchMethodException("Hot update " + name + " missing or ambiguous");
        return matches.get(0);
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
    private static boolean is8080Consumer(Method method) {
        return method.getDeclaringClass().getName().equals("xf3.p") && method.getName().equals("c")
                && Modifier.isStatic(method.getModifiers()) && method.getReturnType() == void.class
                && method.getParameterCount() == 1 && method.getParameterTypes()[0].getName().equals(RESPONSE);
    }
    private static boolean is8080Upgrade(Method method) {
        return method.getDeclaringClass().getName().equals("xf3.d0") && method.getName().equals("f")
                && Modifier.isPublic(method.getModifiers()) && Modifier.isFinal(method.getModifiers())
                && !Modifier.isStatic(method.getModifiers()) && method.getReturnType() == void.class
                && method.getParameterCount() == 1 && method.getParameterTypes()[0] == File.class;
    }
    private static boolean is8080Manual(Method method) {
        return method.getDeclaringClass().getName().equals("hw4.x") && method.getName().equals("a")
                && Modifier.isPublic(method.getModifiers()) && Modifier.isFinal(method.getModifiers())
                && !Modifier.isStatic(method.getModifiers()) && isManual(method);
    }
    private static boolean is8080Legacy(Method method) {
        return method.getDeclaringClass().getName().equals(LEGACY_SERVICE) && method.getName().equals("a")
                && !Modifier.isStatic(method.getModifiers()) && isLegacy(method);
    }
}
