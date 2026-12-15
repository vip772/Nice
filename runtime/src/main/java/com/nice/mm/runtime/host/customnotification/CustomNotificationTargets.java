package com.nice.mm.runtime.host.customnotification;

import android.app.Notification;
import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.host.CapabilityLease;
import com.nice.mm.core.host.DexLocator;
import com.nice.mm.core.host.DexQuery;
import com.nice.mm.core.host.HostCapability;
import com.nice.mm.core.host.HostProfile;
import com.nice.mm.runtime.host.HostDomains;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.List;

/** Resolve only the admitted build's declarations, including when a DEX query is needed. */
final class CustomNotificationTargets {
    private final FeatureContext feature;
    final ClassLoader loader;
    final HostProfile profile;
    final boolean modern;
    private CapabilityLease<DexLocator> dex;
    CustomNotificationTargets(FeatureContext feature, ClassLoader loader) {
        this.feature = feature; this.loader = loader;
        profile = feature.requireHostCapability(HostCapability.CUSTOM_NOTIFICATION);
        modern = switch (profile) {
            case V8078_3180 -> false;
            case V8080_3220 -> true;
            default -> throw new UnsupportedOperationException("Notification profile unsupported");
        };
    }
    Class<?> message() throws ClassNotFoundException { return type(modern ? "com.tencent.mm.storage.f9" : "com.tencent.mm.storage.e9"); }
    String kernel() { return modern ? "zp0.j1" : "gp0.j1"; }
    Class<?> type(String name) throws ClassNotFoundException { return Class.forName(name, false, loader); }
    Method exact(String owner, String name, Class<?> result, boolean isStatic, Class<?>... parameters) throws Exception {
        Method method = type(owner).getDeclaredMethod(name, parameters);
        validate(method, result, isStatic, parameters);
        return method;
    }
    private static void validate(Method method, Class<?> result, boolean isStatic, Class<?>[] parameters) throws Exception {
        if (method.getReturnType() != result || Modifier.isStatic(method.getModifiers()) != isStatic
                || Modifier.isAbstract(method.getModifiers()) || !java.util.Arrays.equals(method.getParameterTypes(), parameters))
            throw new NoSuchMethodException("Notification method signature");
        method.setAccessible(true);
    }
    Method locate(String id, String owner, String name, String anchor, Class<?> result,
                  boolean isStatic, Class<?>... parameters) throws Exception {
        try { return exact(owner, name, result, isStatic, parameters); }
        catch (ClassNotFoundException | NoSuchMethodException absent) {
            if (dex == null) dex = feature.capability(HostDomains.DEX);
            Method method = dex.get().locate(new DexQuery("custom_notification." + id, 2, List.of(anchor), owner,
                    result.getName(), java.util.Arrays.stream(parameters).map(Class::getName).toList(),
                    isStatic ? Modifier.STATIC : 0), null);
            validate(method, result, isStatic, parameters);
            if (!method.getName().equals(name) || method.getDeclaringClass() != type(owner))
                throw new NoSuchMethodException("Notification declaration mismatch");
            return method;
        }
    }
    Method builder() throws Exception {
        return locate("builder", "com.tencent.mm.booter.notification.e0", "b", "MicroMsg.Notification.AppMsg.Handle",
                Notification.class, false, type(modern ? "wm.a" : "tm.a"));
    }
    Method item() throws Exception {
        return exact("com.tencent.mm.booter.notification.NotificationItem", "a", void.class, false, Context.class);
    }
    Method processor() throws Exception {
        return locate("processor", "com.tencent.mm.booter.notification.m0", "a",
                "in sample Notify: needSound: %B, needShake: %B, msgContent: ==, msgType: %d, talker: %s, customNotify: %s, isRevokeMessage:%b",
                void.class, false, message(), long.class, boolean.class, boolean.class,
                String.class, int.class, String.class, String.class, Intent.class, boolean.class);
    }
    Method cleanup() throws Exception {
        return locate("cleanup", "com.tencent.mm.booter.notification.i0", "b", "needRemoveNotificationId:%s", void.class, false);
    }
    Method foreground() throws Exception {
        Class<?> x = type("com.tencent.mm.booter.notification.x");
        return locate("foreground", x.getName(), "d", "notification.playSound: is mainUItalker: %s", void.class,
                true, x, String.class, String.class, int.class, int.class, boolean.class);
    }
    List<Method> sounds() throws Exception {
        return List.of(locate("sound_o", modern ? "ym.o" : "vm.o", "a", "playSound playHandler == null", void.class, false,
                        String.class, boolean.class, boolean.class),
                locate("sound_x", modern ? "ym.x" : "vm.x", "a", "playSound playHandler == null", void.class, false,
                        String.class, boolean.class, boolean.class));
    }
    List<Method> posts() throws Exception {
        return List.of(NotificationManager.class.getDeclaredMethod("notify", int.class, Notification.class),
                NotificationManager.class.getDeclaredMethod("notify", String.class, int.class, Notification.class));
    }
}
