package com.nice.mm.runtime.host.hotupdate;

import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.host.DexLocator;
import com.nice.mm.core.host.DexQuery;
import com.nice.mm.runtime.host.HostDomains;
import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.List;

/** Resolve only the two download/apply pairs. A result service cannot prevent an update. */
public final class DisableHotUpdateAdapter {
    private static final String RESPONSE = "com.tencent.mm.plugin.hp.util.TinkerSyncResponse";
    public static final DexQuery AUTO_DOWNLOAD = DexQuery.exactMethods("disable_hot_update.auto_download", 1,
            List.of("Tinker.SyncResponseProcessor", "Download task id is :%d", "start download patch."), "void");
    private static final List<String> APPLY_ANCHORS = List.of(
            "onReceiveUpgradePatch. try to start apply", "verify patch signature failed, tinker.");
    public static final DexQuery UPGRADE_8078 = DexQuery.stringMethods("disable_hot_update.upgrade", 2, APPLY_ANCHORS);
    public static final DexQuery UPGRADE_8080 = DexQuery.stringMethods("disable_hot_update.upgrade.v8080", 1, APPLY_ANCHORS);
    public static final DexQuery MANUAL_DOWNLOAD = DexQuery.exactMethods("disable_hot_update.manual_download", 1,
            List.of("MicroMsg.Updater.ManualUpdaterProcessor", "download start", "downloadCallbackListener"), "void");
    public static final DexQuery MANUAL = DexQuery.stringMethods("disable_hot_update.manual", 1, List.of(
            "start to run patch", "hot patch verfiy signature error",
            "patch applying is blocked by TinkerEnsuranceOnFault"));

    private DisableHotUpdateAdapter() { }

    public record Targets(Method autoDownload, Method autoApply, Method manualDownload, Method manualApply,
                          Field response, Field updateType) {
        // Both downloaders also handle normal APK updates. Only type 2 is a Tinker hot patch.
        public boolean autoPatch(Object processor) throws IllegalAccessException {
            return processor != null && hotPatch(response.get(processor));
        }
        public boolean hotPatch(Object value) throws IllegalAccessException {
            return value != null && Integer.valueOf(2).equals(updateType.get(value));
        }
    }

    public static Targets targets(FeatureContext context, ClassLoader loader) throws Exception {
        DexLocator dex = context.capability(HostDomains.DEX).get();
        boolean modern = switch (context.hostProfile()) {
            case V8078_3180 -> false;
            case V8080_3220 -> true;
            default -> throw new UnsupportedOperationException("Hot-update adapter unavailable");
        };
        Class<?> response = Class.forName(RESPONSE, false, loader);
        Class<?> auto = Class.forName(modern ? "xf3.d0" : "ge3.d0", false, loader);
        Class<?> manual = Class.forName(modern ? "hw4.x" : "ov4.x", false, loader);
        return new Targets(
                target(dex, AUTO_DOWNLOAD, auto, "j"),
                target(dex, modern ? UPGRADE_8080 : UPGRADE_8078, auto, modern ? "f" : "e", File.class),
                target(dex, MANUAL_DOWNLOAD, manual, "f", response),
                target(dex, MANUAL, manual, "a", String.class, response),
                field(auto, "d", response), field(response, "f", Integer.class));
    }

    private static Method target(DexLocator dex, DexQuery query, Class<?> owner, String name,
                                 Class<?>... parameters) throws Exception {
        Method method = dex.locate(query, null);
        int flags = method.getModifiers();
        if (method.getDeclaringClass() != owner || !method.getName().equals(name)
                || !Modifier.isPublic(flags) || !Modifier.isFinal(flags) || Modifier.isStatic(flags)
                || method.getReturnType() != void.class || !Arrays.equals(method.getParameterTypes(), parameters))
            throw new NoSuchMethodException(query.id());
        return method;
    }

    private static Field field(Class<?> owner, String name, Class<?> type) throws NoSuchFieldException {
        Field field = owner.getDeclaredField(name);
        if (Modifier.isStatic(field.getModifiers()) || field.getType() != type) throw new NoSuchFieldException(name);
        field.setAccessible(true);
        return field;
    }
}
