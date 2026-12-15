package com.nice.mm.runtime.host.dpi;

import android.content.res.Resources;
import android.graphics.drawable.Drawable;
import com.nice.mm.core.feature.FeatureInvocation;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

/** Both verified builds retain first-density SVG Pictures across Resources configuration changes. */
final class DpiNativeSizing {
    final Method dimension;
    final Method drawable;
    private final Method modernUnits;
    private final Method nativeRenderer;
    private final Field legacyFactor;
    private final Field modernFactor;

    DpiNativeSizing(ClassLoader loader, DpiContract contract) throws ReflectiveOperationException {
        dimension = exact(Class.forName(contract.dimension(), false, loader), "f", int.class,
                android.content.Context.class, int.class);
        Class<?> svg = Class.forName(contract.svg(), false, loader);
        drawable = exact(svg, "e", Drawable.class, Resources.class, int.class, float.class);
        modernUnits = exact(svg, "f", boolean.class, Resources.class, int.class);
        nativeRenderer = exact(Class.forName(contract.svgRenderer(), false, loader), "b", boolean.class);
        legacyFactor = factor(svg, "g");
        modernFactor = factor(svg, "h");
    }

    void scale(FeatureInvocation call) throws Throwable {
        // Preserve invalid-resource/null/non-finite input semantics in the native factory.
        if (!(call.argument(0) instanceof Resources resources) || (Integer) call.argument(1) == 0) return;
        float requested = (Float) call.argument(2);
        if (!Float.isFinite(requested) || (Boolean) invoke(nativeRenderer)) return;
        boolean modern = (Boolean) invoke(modernUnits, resources, call.argument(1));
        Float cached = (Float) (modern ? modernFactor : legacyFactor).get(null);
        if (cached == null || !Float.isFinite(cached) || cached <= 0) return;
        float density = resources.getDisplayMetrics().density;
        float factor = density / (modern ? 1f : 3f);
        if (factor == cached) return;
        // An explicit scale also selects the native scale-keyed Picture cache, avoiding a stale
        // default Picture. Do not clear host caches, mutate g/h, wrap Drawables or add a bitmap cache.
        float scale = (requested > 0 ? requested : 1f) * (factor / cached);
        if (Float.isFinite(scale) && scale > 0) call.argument(2, scale);
    }

    private static Object invoke(Method method, Object... arguments) throws Throwable {
        try { return method.invoke(null, arguments); }
        catch (InvocationTargetException failure) { throw failure.getCause(); }
    }
    private static Field factor(Class<?> type, String name) throws ReflectiveOperationException {
        Field field = type.getDeclaredField(name);
        if (field.getType() != Float.class || !Modifier.isStatic(field.getModifiers())
                || !Modifier.isPublic(field.getModifiers())) throw new NoSuchFieldException("SVG density field changed");
        return field;
    }
    private static Method exact(Class<?> type, String name, Class<?> result, Class<?>... parameters)
            throws NoSuchMethodException {
        Method method = type.getDeclaredMethod(name, parameters);
        if (method.getReturnType() != result || !Modifier.isStatic(method.getModifiers())
                || !Modifier.isPublic(method.getModifiers())) throw new NoSuchMethodException("Native sizing signature changed");
        return method;
    }
}
