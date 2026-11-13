package com.nice.mm.runtime.host.media;

import android.app.Activity;
import android.app.Application;
import android.content.Intent;
import com.nice.mm.core.host.HostReflection;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

/** Exact 3180 declarations are resolved once on the installation worker. */
final class MediaBindings {
    private MediaBindings() { }
    static Class<?> type(ClassLoader loader, String name) throws ClassNotFoundException {
        return Class.forName(name, false, loader);
    }
    static Method method(Class<?> owner, String name, Class<?> result, Class<?>... arguments) throws Exception {
        Method method = owner.getDeclaredMethod(name, arguments);
        if (method.getReturnType() != result || Modifier.isAbstract(method.getModifiers()) ||
                Modifier.isStatic(method.getModifiers())) throw new NoSuchMethodException("Media method declaration");
        method.setAccessible(true);
        return method;
    }
    static Field field(Class<?> owner, String name, Class<?> expected) throws Exception {
        Field field = owner.getDeclaredField(name);
        if (Modifier.isStatic(field.getModifiers()) || !expected.isAssignableFrom(field.getType()))
            throw new NoSuchFieldException("Media field declaration");
        field.setAccessible(true);
        return field;
    }
    static void requireHost(Application application) throws Exception {
        if (!"com.tencent.mm".equals(application.getPackageName()) ||
                !"8.0.78".equals(application.getPackageManager().getPackageInfo("com.tencent.mm", 0).versionName))
            throw new IllegalStateException("Unsupported media host");
    }
    static boolean chatSend(Activity activity, int sourceDefault) {
        Intent intent = activity.getIntent();
        if (intent == null || intent.getIntExtra("query_source_type", sourceDefault) != 3) return false;
        String talker = intent.getStringExtra("GalleryUI_ToUser");
        return talker != null && !talker.isBlank();
    }
    static Object invoke(Method method, Object receiver, Object... arguments) throws Exception {
        return HostReflection.invoke(method, receiver, arguments);
    }
}
