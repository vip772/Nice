package com.nice.mm.runtime.entry;

import android.app.Application;
import android.content.Context;
import android.content.Intent;
import android.view.View;
import com.android.dx.stock.ProxyBuilder;
import com.nice.mm.core.lifecycle.ResourceScope;
import io.github.libxposed.api.XposedInterface;
import java.io.File;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.HashMap;
import java.util.HashSet;
import java.util.function.Consumer;

/** Version 3180 native settings item; no list reparenting or global resource interception. */
public final class SettingsEntry implements AutoCloseable {
    private static final String PREFIX = "com.tencent.mm.plugin.setting.ui.setting_new.";
    private static final String KEY = "com.nice.mm.settings";
    private static volatile SettingsEntry active;
    private final android.os.IBinder hostSession = new android.os.Binder();
    private final Application application;
    private android.os.ResultReceiver settingsTransport;
    private volatile boolean closed;
    private volatile Location location;
    private record Location(Class<?> parent, Class<?> front) { }
    private final com.nice.mm.runtime.host.HostTransferAccounts transferAccounts;
    private final com.nice.mm.runtime.host.HostGroupMembersPage customNotificationMembers;
    private final com.nice.mm.runtime.host.HostGroupLeaveFavoritesPage groupLeaveFavorites;
    private final com.nice.mm.runtime.plugin.PluginManagement plugins;
    private SettingsEntry(Application application, ClassLoader loader, Consumer<Throwable> errors) {
        this.application = application;
        plugins = new com.nice.mm.runtime.plugin.PluginManagement(application, errors);
        transferAccounts = new com.nice.mm.runtime.host.HostTransferAccounts(application, loader);
        customNotificationMembers = new com.nice.mm.runtime.host.HostGroupMembersPage(loader);
        groupLeaveFavorites = new com.nice.mm.runtime.host.HostGroupLeaveFavoritesPage(loader);
    }

    public static void install(Application application, XposedInterface api, ClassLoader loader,
                               ResourceScope scope, Consumer<Throwable> errors,
                               Consumer<android.os.ResultReceiver> reconnect) throws Exception {
        SettingsEntry owner = new SettingsEntry(application, loader, errors);
        if (!scope.own(owner)) throw new IllegalStateException("Entry owner rejected");
        var contacts = new com.nice.mm.runtime.host.HostContactPage(loader);
        if (!scope.own(contacts)) throw new IllegalStateException("Directory transport rejected");
        var pinnedGroups = new com.nice.mm.runtime.host.groupbar.GroupBarPicker(loader);
        if (!scope.own(pinnedGroups)) throw new IllegalStateException("Pinned group picker transport rejected");
        owner.settingsTransport = new android.os.ResultReceiver(null) {
            @Override protected void onReceiveResult(int code, android.os.Bundle data) {
                if (owner.closed) return;
                if (code == 20) { contacts.request(data); return; }
                if (code == 23 && data != null) { pinnedGroups.request(data); return; }
                if (code == 24 && data != null) { owner.customNotificationMembers.request(data); return; }
                if (code == com.nice.mm.runtime.config.GroupLeaveFavoritesProtocol.REQUEST && data != null) {
                    owner.groupLeaveFavorites.request(data); return;
                }
                if (code == 21) { owner.transferAccounts.request(data); return; }
                if (code == 22) {
                    if (data != null && data.getInt("action") != com.nice.mm.runtime.plugin.PluginProtocol.DELETE) {
                        owner.plugins.request(data);
                        return;
                    }
                    reconnect.accept(new android.os.ResultReceiver(null) {
                        @Override protected void onReceiveResult(int result,android.os.Bundle ignored) {
                            if(owner.closed)return;
                            if(result==0)owner.plugins.request(data);
                            else {
                                android.os.ResultReceiver target=data==null?null:data.getParcelable("reply");
                                if(target!=null)target.send(1,null);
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
        Class<?> page = Class.forName(PREFIX + "MainSettingsUI", false, loader);
        Class<?> group = Class.forName(PREFIX + "settings.SettingGroupMain", false, loader);
        Class<?> personal = Class.forName(PREFIX + "settings.SettingGroupPersonalInfo", false, loader);
        Class<?> header = Class.forName(PREFIX + "settings.SettingAdditionHeaderSearch", false, loader);
        Class<?> item = Class.forName("r94.i", false, loader);
        Class<?> jumpItem = Class.forName("ja4.f", false, loader);
        Class<?> placement = Class.forName("r94.u", false, loader);
        Class<?> activity = Class.forName("androidx.appcompat.app.AppCompatActivity", false, loader);
        Constructor<?> newLocation = placement.getConstructor(Class.class, Class.class);
        Method personalLocation = personal.getDeclaredMethod("N7");
        Field parentField = placement.getDeclaredField("a");
        Field frontField = placement.getDeclaredField("b");
        parentField.setAccessible(true);
        frontField.setAccessible(true);
        owner.location = new Location(group, header);
        item.getDeclaredMethod("c8", Context.class, View.class, int.class);
        item.getDeclaredMethod("O7");
        File cache = new File(application.getCodeCacheDir(), "nice-setting-item-3180");
        if (!cache.isDirectory() && !cache.mkdirs()) throw new IllegalStateException("Proxy cache unavailable");
        Class<?> proxy = ProxyBuilder.forClass(jumpItem).parentClassLoader(loader).dexCache(cache)
                .constructorArgTypes(activity).buildProxyClass();
        java.lang.reflect.InvocationHandler handler = (instance, method, args) -> {
            switch (method.getName()) {
                case "M7": return KEY;
                case "O7": return "Nice";
                case "L7": case "X7": return 1;
                case "P7": return 0; // O7 supplies the title directly, without a fake resource ID.
                case "Q7": return group;
                case "N7":
                    Location current = owner.location;
                    return newLocation.newInstance(current.parent(), current.front());
                case "c8":
                    if (!owner.closed) {
                        try {
                            Context context = (Context) args[0];
                            android.os.Bundle session = new android.os.Bundle();
                            session.putBinder("com.nice.mm.HOST_SESSION", owner.hostSession);
                            context.startActivity(new Intent().setClassName("com.nice.mm", "com.nice.mm.MainActivity")
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK)
                                    .putExtras(session)
                                    .putExtra("com.nice.mm.CONNECT", com.nice.mm.runtime.config.ReceiverTransport.remote(owner.settingsTransport)));
                        } catch (RuntimeException failure) { errors.accept(failure); }
                    }
                    return null;
                default:
                    if (Modifier.isAbstract(method.getModifiers()))
                        throw new IllegalStateException("Unmapped native setting contract");
                    return ProxyBuilder.callSuper(instance, method, args == null ? new Object[0] : args);
            }
        };
        Constructor<?> constructor = proxy.getConstructor(activity);
        own(scope, api.hook(constructor).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(chain -> {
                    Object result = chain.proceed();
                    ProxyBuilder.setInvocationHandler(chain.getThisObject(), handler);
                    return result;
                }));
        own(scope, api.hook(personalLocation).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(chain -> {
                    Object original = chain.proceed();
                    if (owner.closed || original == null) return original;
                    try {
                        Class<?> previous = (Class<?>) frontField.get(original);
                        if (previous == proxy) return original;
                        Class<?> parent = (Class<?>) parentField.get(original);
                        Object patched = newLocation.newInstance(parent, proxy);
                        owner.location = new Location(parent, previous);
                        return patched;
                    } catch (ReflectiveOperationException failure) { errors.accept(failure); return original; }
                }));
        own(scope, api.hook(page.getDeclaredMethod("superImportUIComponents", HashSet.class))
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(chain -> {
                    Object result = chain.proceed();
                    if (!owner.closed) {
                        @SuppressWarnings("unchecked")
                        HashSet<Class<?>> classes = (HashSet<Class<?>>) chain.getArg(0);
                        classes.add(proxy);
                    }
                    return result;
                }));
        // The native factory also builds items for keyed navigation, independently of page imports.
        Class<?> factory = Class.forName("la4.g", false, loader);
        own(scope, api.hook(factory.getDeclaredMethod("b", activity))
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(chain -> {
                    Object result = chain.proceed();
                    if (owner.closed) return result;
                    try {
                        @SuppressWarnings("unchecked")
                        HashMap<String, Object> original = (HashMap<String, Object>) result;
                        HashMap<String, Object> patched = new HashMap<>(original);
                        Object instance = constructor.newInstance(chain.getArg(0));
                        ProxyBuilder.setInvocationHandler(instance, handler);
                        patched.put(KEY, instance);
                        return patched;
                    } catch (ReflectiveOperationException | RuntimeException failure) {
                        errors.accept(failure); return result;
                    }
                }));
        active = owner;
    }
    public static boolean openSettings() {
        SettingsEntry owner = active;
        if (owner == null || owner.closed || owner.settingsTransport == null) return false;
        try {
            android.os.Bundle session = new android.os.Bundle();
            session.putBinder("com.nice.mm.HOST_SESSION", owner.hostSession);
            owner.application.startActivity(new Intent().setClassName("com.nice.mm", "com.nice.mm.MainActivity")
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK)
                    .putExtras(session)
                    .putExtra("com.nice.mm.CONNECT", com.nice.mm.runtime.config.ReceiverTransport.remote(owner.settingsTransport)));
            return true;
        } catch (RuntimeException failure) { return false; }
    }

    public static boolean openRoute(String route) {
        SettingsEntry owner = active;
        if (owner == null || owner.closed || owner.settingsTransport == null || !allowedRoute(route)) return false;
        try {
            android.os.Bundle session = new android.os.Bundle();
            session.putBinder("com.nice.mm.HOST_SESSION", owner.hostSession);
            owner.application.startActivity(new Intent().setClassName("com.nice.mm", "com.nice.mm.MainActivity")
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK)
                    .putExtras(session).putExtra("com.nice.mm.ROUTE", route)
                    .putExtra("com.nice.mm.CONNECT", com.nice.mm.runtime.config.ReceiverTransport.remote(owner.settingsTransport)));
            return true;
        } catch (RuntimeException failure) { return false; }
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
    private static void own(ResourceScope scope, XposedInterface.HookHandle handle) {
        if (!scope.own(handle::unhook)) throw new IllegalStateException("Entry hook rejected");
    }
    @Override public void close() {
        closed = true;
        settingsTransport = null;
        if (active == this) active = null;
        try { plugins.close(); }
        finally {
            try { transferAccounts.close(); }
            finally {
                try { customNotificationMembers.close(); }
                finally { groupLeaveFavorites.close(); }
            }
        }
    }
}
