package com.nice.mm.runtime;

import com.nice.mm.core.feature.FeatureInterceptor;
import java.lang.reflect.*;
import java.util.Arrays;

/** Reviewed home visibility and exact native conversation binding contracts. */
final class SharedHomeSurfaceTargets {
    /** Monet joins only the success-observation path, never either modifying entry point. */
    static boolean acceptsAfter(Executable executable, String owner) {
        return accepts(executable, owner)
                || executable instanceof Method method && !Modifier.isStatic(method.getModifiers())
                        && (owner.equals("monet_color") && visibility(method)
                            || owner.equals("four_page_immersive") && (colourBinding(method) || conversation8080(method)));
    }

    /** Only the Monet success subscriber consumes visibility transitions. Other owners
     * and the original setter still run on every call, including repeated VISIBLE. */
    static FeatureInterceptor visibilityChanges(FeatureInterceptor observer) {
        return call -> {
            if (call.receiver() instanceof android.view.View view && call.argument(0) instanceof Integer value
                    && value == android.view.View.VISIBLE && view.getVisibility() == android.view.View.VISIBLE)
                return call.proceed();
            return observer.invoke(call);
        };
    }
    private static boolean visibility(Method method) {
        return method.getDeclaringClass().getName().equals("android.view.View")
                && method.getName().equals("setVisibility")
                && method.getReturnType() == void.class
                && Arrays.equals(method.getParameterTypes(), new Class<?>[] {int.class});
    }

    // The renderer discovers these exact adapters after layout, including when colour installed first.
    // Only the colour modifier and immersive success observer join; no generic adapter wildcard.
    private static boolean colourBinding(Method method) {
        return java.util.Set.of("com.tencent.mm.ui.contact.e", "com.tencent.mm.ui.base.preference.g0")
                        .contains(method.getDeclaringClass().getName())
                && method.getName().equals("getView")
                && method.getReturnType() == android.view.View.class
                && !Modifier.isAbstract(method.getModifiers())
                && Arrays.equals(method.getParameterTypes(),
                        new Class<?>[]{int.class, android.view.View.class, android.view.ViewGroup.class});
    }

    private static boolean conversation8080(Method method) {
        String declaring = method.getDeclaringClass().getName();
        String[] parameters = Arrays.stream(method.getParameterTypes()).map(Class::getName).toArray(String[]::new);
        return declaring.equals("cp5.a1") && method.getName().equals("getView")
                        && method.getReturnType() == android.view.View.class
                        && Arrays.equals(parameters, new String[]{"int", "android.view.View", "android.view.ViewGroup"})
                || declaring.equals("ip5.o") && method.getName().equals("h")
                        && method.getReturnType() == void.class
                        && Arrays.equals(parameters, new String[]{"qw5.s0", "qw5.c", "int", "int", "boolean", "java.util.List"});
    }
    static boolean accepts(Executable executable, String owner) {
        if (!(executable instanceof Method method) || Modifier.isStatic(method.getModifiers()))
            return false;
        String declaring = method.getDeclaringClass().getName();
        if (conversation8080(method)) {
            // The header only guards recycled ListView rows. It never wraps a RecyclerView bind.
            return owner.equals("home_capsule_list") || declaring.equals("cp5.a1")
                    && (owner.equals("home_extension") || owner.equals("home_text_color"));
        }
        boolean visibility = visibility(method);
        boolean binding =
                (declaring.equals("jo5.y0")
                                || declaring.equals("com.tencent.mm.ui.conversation.o2"))
                        && method.getName().equals("getView")
                        && method.getReturnType() == android.view.View.class
                        && Arrays.equals(
                                method.getParameterTypes(),
                                new Class<?>[] {
                                    int.class, android.view.View.class, android.view.ViewGroup.class
                                });
        return colourBinding(method) && owner.equals("home_text_color")
                || visibility
                        && (owner.equals("home_side_panel") || owner.equals("four_page_immersive"))
                || binding
                        && (owner.equals("home_capsule_list") || owner.equals("home_extension") || owner.equals("four_page_immersive")
                            || owner.equals("home_text_color") && declaring.equals("com.tencent.mm.ui.conversation.o2"));
    }
}
