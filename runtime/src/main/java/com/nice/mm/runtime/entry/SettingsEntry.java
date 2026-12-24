package com.nice.mm.runtime.entry;

import android.app.Application;
import android.content.Context;
import android.content.Intent;
import android.view.View;
import com.android.dx.stock.ProxyBuilder;
import com.nice.mm.core.feature.FeatureEnvironment;
import com.nice.mm.core.host.HostCapability;
import com.nice.mm.core.host.HostProfile;
import com.nice.mm.core.lifecycle.ResourceScope;
import com.nice.mm.runtime.config.ContactDirectoryProtocol;
import io.github.libxposed.api.XposedInterface;
import java.io.File;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.function.Consumer;

/** One settings bridge per verified host, independently of the optional plus-menu shortcut. */
public final class SettingsEntry implements AutoCloseable {
    private static final String PREFIX = "com.tencent.mm.plugin.setting.ui.setting_new.";
    private static final String KEY = "com.nice.mm.settings";
    private static volatile SettingsEntry active;
    private final android.os.IBinder hostSession = new android.os.Binder();
    private final Application application;
    private final HostProfile profile;
    private volatile android.os.ResultReceiver settingsTransport;
    private volatile boolean closed;
    private volatile boolean nativeReady;
    private volatile boolean nativeInstallRetryable = true;
    private volatile Location location;
    private record Location(Class<?> parent, Class<?> front) { }
    private final com.nice.mm.runtime.host.HostTransferAccounts transferAccounts;
    private final com.nice.mm.runtime.host.HostGroupMembersPage customNotificationMembers;
    private final com.nice.mm.runtime.plugin.PluginManagement plugins;
    private SettingsEntry(Application application, ClassLoader loader, FeatureEnvironment environment,
                          Consumer<Throwable> errors) {
        this.application = application;
        this.profile = environment.profile();
        plugins = environment.canAttempt(HostCapability.SCRIPT_PLUGINS)
                ? new com.nice.mm.runtime.plugin.PluginManagement(application, errors) : null;
        transferAccounts = environment.canAttempt(HostCapability.DIRECTORY) && environment.canAttempt(HostCapability.PAYMENT_AUTO_TRANSFER)
                ? new com.nice.mm.runtime.host.HostTransferAccounts(application, loader, profile) : null;
        customNotificationMembers = environment.canAttempt(HostCapability.DIRECTORY) && environment.canAttempt(HostCapability.CUSTOM_NOTIFICATION)
                && environment.canAttempt(HostCapability.DEX)
                ? new com.nice.mm.runtime.host.HostGroupMembersPage(loader, profile) : null;
    }

    /** Available to direct settings launches before the optional native item is installed. */
    public static SettingsEntry prepare(Application application, ClassLoader loader,
                                        FeatureEnvironment environment, ResourceScope scope,
                                        Consumer<Throwable> errors,
                                        Consumer<android.os.ResultReceiver> reconnect) {
        if (!environment.canAttempt(HostCapability.SETTINGS_ENTRY))
            throw new UnsupportedOperationException("Settings entry unavailable");
        boolean directory = environment.canAttempt(HostCapability.DIRECTORY);
        SettingsEntry owner = new SettingsEntry(application, loader, environment, errors);
        if (!scope.own(owner)) throw new IllegalStateException("Entry owner rejected");
        var contacts = directory ? new com.nice.mm.runtime.host.HostContactPage(loader, owner.profile) : null;
        if (contacts != null && !scope.own(contacts)) throw new IllegalStateException("Directory transport rejected");
        var pinnedGroups = directory && environment.canAttempt(HostCapability.PINNED_GROUPS)
                ? new com.nice.mm.runtime.host.groupbar.GroupBarPicker(loader, owner.profile) : null;
        if (pinnedGroups != null && !scope.own(pinnedGroups)) throw new IllegalStateException("Pinned group picker transport rejected");
        owner.settingsTransport = new android.os.ResultReceiver(null) {
            @Override protected void onReceiveResult(int code, android.os.Bundle data) {
                if (owner.closed) return;
                // Root settings and refresh do not depend on any version-specific picker.
                if (code == ContactDirectoryProtocol.REQUEST) {
                    if (contacts == null || (owner.customNotificationMembers == null && data != null && ContactDirectoryProtocol.NOTIFICATION_SCOPE
                            .equals(data.getString("scope", "")))) refuse(data);
                    else contacts.request(data);
                    return;
                }
                if (code == 21) {
                    if (owner.transferAccounts == null) refuse(data);
                    else owner.transferAccounts.request(data);
                    return;
                }
                if (code == 23) {
                    if (pinnedGroups == null || data == null) refuse(data);
                    else pinnedGroups.request(data);
                    return;
                }
                if (code == 24) {
                    if (owner.customNotificationMembers == null || data == null) refuse(data);
                    else owner.customNotificationMembers.request(data);
                    return;
                }
                if (code == 22) {
                    if (owner.plugins == null || data == null) { refuse(data); return; }
                    if (data.getInt("action") != com.nice.mm.runtime.plugin.PluginProtocol.DELETE) {
                        owner.plugins.request(data);
                        return;
                    }
                    reconnect.accept(new android.os.ResultReceiver(null) {
                        @Override protected void onReceiveResult(int result,android.os.Bundle ignored) {
                            if(owner.closed)return;
                            if(result==0)owner.plugins.request(data);
                            else {
                                refuse(data);
                            }
                        }
                    });
                    return;
                }
                if (code != 0) return;
                @SuppressWarnings("deprecation")
                android.os.ResultReceiver reply = data == null ? null : data.getParcelable("reply");
                reconnect.accept(reply);
            }
        };
        active = owner;
        return owner;
    }
    @SuppressWarnings("deprecation")
    private static void refuse(android.os.Bundle data) {
        android.os.ResultReceiver reply = data == null ? null : data.getParcelable("reply");
        if (reply != null) reply.send(1, null);
    }

    // A failed native installation must leave the direct launch bridge usable. A failed
    // release stays charged in the same retryable scope until retirement.
    public synchronized void installNativeItem(XposedInterface api, ClassLoader loader, ResourceScope scope,
                                               Consumer<Throwable> errors) throws Exception {
        if (closed) throw new IllegalStateException("Settings entry owner is closed");
        if (nativeReady) return; // Recovery never installs a successful generation twice.
        var leases = new ArrayDeque<AutoCloseable>(4);
        try {
            bind(api, loader, scope, errors, leases);
            nativeReady = true;
        } catch (Exception | Error failure) {
            boolean rollbackComplete = true;
            for (var lease : leases) {
                try { lease.close(); }
                catch (Throwable cleanup) {
                    rollbackComplete = false;
                    try { errors.accept(cleanup); } catch (RuntimeException ignored) { }
                }
            }
            nativeInstallRetryable = rollbackComplete;
            throw failure;
        }
    }
    private void bind(XposedInterface api, ClassLoader loader, ResourceScope scope, Consumer<Throwable> errors,
                      ArrayDeque<AutoCloseable> leases) throws Exception {
        SettingsEntry owner = this;
        boolean modern = switch (profile) {
            case V8078_3180 -> false;
            case V8080_3220 -> true;
            default -> throw new UnsupportedOperationException("Unknown settings item");
        };
        Class<?> page = Class.forName(PREFIX + "MainSettingsUI", false, loader);
        Class<?> group = Class.forName(PREFIX + "settings.SettingGroupMain", false, loader);
        Class<?> personal = Class.forName(PREFIX + "settings.SettingGroupPersonalInfo", false, loader);
        Class<?> header = Class.forName(PREFIX + "settings.SettingAdditionHeaderSearch", false, loader);
        Class<?> item = Class.forName(modern ? "na4.i" : "r94.i", false, loader);
        Class<?> jumpItem = Class.forName(modern ? "fb4.f" : "ja4.f", false, loader);
        Class<?> placement = Class.forName(modern ? "na4.u" : "r94.u", false, loader);
        Class<?> factory = Class.forName(modern ? "hb4.g" : "la4.g", false, loader);
        Class<?> activity = Class.forName("androidx.appcompat.app.AppCompatActivity", false, loader);
        if (jumpItem.getSuperclass() != item) throw new NoSuchMethodException("Settings item hierarchy");
        jumpItem.getConstructor(activity);
        Constructor<?> newLocation = placement.getConstructor(Class.class, Class.class);
        Method personalLocation = target(personal, modern ? "R7" : "N7", placement);
        Method imports = target(page, "superImportUIComponents", void.class, HashSet.class);
        Method index = target(factory, "b", HashMap.class, activity);
        Field parentField = slot(placement, "a");
        Field frontField = slot(placement, "b");
        Method key = virtual(jumpItem, modern ? "Q7" : "M7", String.class);
        Method location = virtual(jumpItem, personalLocation.getName(), placement);
        Method title = virtual(jumpItem, modern ? "S7" : "O7", String.class);
        Method titleResource = virtual(jumpItem, modern ? "T7" : "P7", int.class);
        Method parent = virtual(jumpItem, modern ? "U7" : "Q7", Class.class);
        Method kind = virtual(jumpItem, modern ? "P7" : "L7", int.class);
        Method level = virtual(jumpItem, modern ? "b8" : "X7", int.class);
        Method click = virtual(jumpItem, modern ? "g8" : "c8", void.class, Context.class, View.class, int.class);
        owner.location = new Location(group, header);
        File cache = new File(application.getCodeCacheDir(), "nice-setting-item-" + profile.versionCode());
        if (!cache.isDirectory() && !cache.mkdirs()) throw new IllegalStateException("Proxy cache unavailable");
        Class<?> proxy = ProxyBuilder.forClass(jumpItem).parentClassLoader(loader).dexCache(cache)
                .constructorArgTypes(activity).buildProxyClass();
        java.lang.reflect.InvocationHandler handler = (instance, method, args) -> {
            if (owner.closed) {
                if (!Modifier.isAbstract(method.getModifiers()))
                    return ProxyBuilder.callSuper(instance, method, args == null ? new Object[0] : args);
                return inactiveValue(method.getReturnType());
            }
            if (method.equals(key)) return KEY;
            if (method.equals(title)) return "Nice";
            if (method.equals(kind) || method.equals(level)) return 1;
            if (method.equals(titleResource)) return 0;
            if (method.equals(parent)) return group;
            if (method.equals(location)) {
                Location current = owner.location;
                return newLocation.newInstance(current.parent(), current.front());
            }
            if (method.equals(click)) {
                try { owner.launch((Context) args[0], null); }
                catch (RuntimeException failure) { errors.accept(failure); }
                return null;
            }
            if (Modifier.isAbstract(method.getModifiers()))
                throw new IllegalStateException("Unmapped native setting contract");
            return ProxyBuilder.callSuper(instance, method, args == null ? new Object[0] : args);
        };
        Constructor<?> constructor = proxy.getConstructor(activity);
        leases.push(scope.lease(() -> api.hook(constructor).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(chain -> {
                    Object result = chain.proceed();
                    if (owner.nativeReady && !owner.closed) ProxyBuilder.setInvocationHandler(chain.getThisObject(), handler);
                    return result;
                })::unhook));
        leases.push(scope.lease(() -> api.hook(personalLocation).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(chain -> {
                    Object original = chain.proceed();
                    if (!owner.nativeReady || owner.closed || original == null) return original;
                    try {
                        Class<?> previous = (Class<?>) frontField.get(original);
                        if (previous == proxy) return original;
                        Class<?> parentGroup = (Class<?>) parentField.get(original);
                        Object patched = newLocation.newInstance(parentGroup, proxy);
                        owner.location = new Location(parentGroup, previous);
                        return patched;
                    } catch (ReflectiveOperationException failure) { errors.accept(failure); return original; }
                })::unhook));
        leases.push(scope.lease(() -> api.hook(imports)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(chain -> {
                    Object result = chain.proceed();
                    if (owner.nativeReady && !owner.closed) {
                        @SuppressWarnings("unchecked")
                        HashSet<Class<?>> classes = (HashSet<Class<?>>) chain.getArg(0);
                        classes.add(proxy);
                    }
                    return result;
                })::unhook));
        // The native factory also builds items for keyed navigation, independently of page imports.
        leases.push(scope.lease(() -> api.hook(index)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(chain -> {
                    Object result = chain.proceed();
                    if (!owner.nativeReady || owner.closed) return result;
                    try {
                        @SuppressWarnings("unchecked")
                        HashMap<String, Object> original = (HashMap<String, Object>) result;
                        HashMap<String, Object> patched = new HashMap<>(original);
                        Object instance = constructor.newInstance(chain.getArg(0));
                        if (owner.closed) return result;
                        ProxyBuilder.setInvocationHandler(instance, handler);
                        patched.put(KEY, instance);
                        return patched;
                    } catch (ReflectiveOperationException | RuntimeException failure) {
                        errors.accept(failure); return result;
                    }
                })::unhook));
    }
    private static Field slot(Class<?> type, String name) throws ReflectiveOperationException {
        Field field = type.getDeclaredField(name);
        if (field.getType() != Class.class || Modifier.isStatic(field.getModifiers())) throw new NoSuchFieldException(name);
        field.setAccessible(true);
        return field;
    }
    private static Method target(Class<?> type, String name, Class<?> result, Class<?>... parameters)
            throws NoSuchMethodException {
        Method method = type.getDeclaredMethod(name, parameters);
        if (method.getReturnType() != result || Modifier.isStatic(method.getModifiers())
                || Modifier.isAbstract(method.getModifiers())) throw new NoSuchMethodException(name);
        return method;
    }
    private static Method virtual(Class<?> type, String name, Class<?> result, Class<?>... parameters)
            throws NoSuchMethodException {
        Method method = type.getMethod(name, parameters);
        if (method.getReturnType() != result || Modifier.isStatic(method.getModifiers())
                || Modifier.isFinal(method.getModifiers())) throw new NoSuchMethodException(name);
        return method;
    }
    public boolean isNativeReady() { return nativeReady && !closed; }
    public boolean isBridgeReady() { return !closed && settingsTransport != null; }
    public boolean canRetryNativeInstall() { return nativeInstallRetryable && !closed; }
    public static boolean isReady() {
        SettingsEntry owner = active;
        return owner != null && !owner.closed && owner.settingsTransport != null;
    }
    public static boolean openSettings() {
        SettingsEntry owner = active;
        return owner != null && owner.launch(owner.application, null);
    }
    public static boolean openRoute(String route) {
        SettingsEntry owner = active;
        if (owner == null || !allowedRoute(route)) return false;
        try { return owner.launch(owner.application, route); }
        catch (RuntimeException failure) { return false; }
    }
    private boolean launch(Context context, String route) {
        android.os.ResultReceiver transport = settingsTransport;
        if (closed || transport == null) return false;
        android.os.Bundle session = new android.os.Bundle();
        session.putBinder("com.nice.mm.HOST_SESSION", hostSession);
        Intent intent = new Intent().setClassName("com.nice.mm", "com.nice.mm.MainActivity")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK)
                .putExtras(session)
                .putExtra("com.nice.mm.CONNECT", com.nice.mm.runtime.config.ReceiverTransport.remote(transport));
        if (route != null) intent.putExtra("com.nice.mm.ROUTE", route);
        context.startActivity(intent);
        return true;
    }
    private static boolean allowedRoute(String route) {
        if ("conversation-analysis/ai".equals(route)) return true;
        String prefix = com.nice.mm.core.feature.CustomFriendAvatarSettings.ROUTE + "/edit/";
        if (route == null || !route.startsWith(prefix) || route.length() > prefix.length() + 6144) return false;
        String suffix = route.substring(prefix.length());
        String id = android.net.Uri.decode(suffix);
        return com.nice.mm.core.feature.CustomFriendAvatarSettings.validId(id)
                && android.net.Uri.encode(id).equals(suffix);
    }
    /** An abstract host contract has no native implementation to resume after this owner closes. */
    private static Object inactiveValue(Class<?> type) {
        if (type == boolean.class) return false;
        if (type == byte.class) return (byte) 0;
        if (type == short.class) return (short) 0;
        if (type == char.class) return '\0';
        if (type == int.class) return 0;
        if (type == long.class) return 0L;
        if (type == float.class) return 0F;
        if (type == double.class) return 0D;
        return null; // references and void
    }
    @Override public void close() {
        closed = true;
        settingsTransport = null;
        if (active == this) active = null;
        try { if (plugins != null) plugins.close(); }
        finally {
            try { if (transferAccounts != null) transferAccounts.close(); }
            finally { if (customNotificationMembers != null) customNotificationMembers.close(); }
        }
    }
}
