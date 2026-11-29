package com.nice.mm.runtime;

import java.lang.reflect.*;
import java.util.Arrays;

/** Reviewed home visibility and exact native conversation binding contracts. */
final class SharedHomeSurfaceTargets {
    /** Monet joins only the success-observation path, never either modifying entry point. */
    static boolean acceptsAfter(Executable executable, String owner) {
        return accepts(executable, owner)
                || owner.equals("monet_color") && executable instanceof Method method
                        && !Modifier.isStatic(method.getModifiers()) && visibility(method);
    }

    private static boolean visibility(Method method) {
        return method.getDeclaringClass().getName().equals("android.view.View")
                && method.getName().equals("setVisibility")
                && method.getReturnType() == void.class
                && Arrays.equals(method.getParameterTypes(), new Class<?>[] {int.class});
    }

    static boolean accepts(Executable executable, String owner) {
        if (!(executable instanceof Method method) || Modifier.isStatic(method.getModifiers()))
            return false;
        String declaring = method.getDeclaringClass().getName();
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
        return visibility
                        && (owner.equals("home_side_panel") || owner.equals("four_page_immersive"))
                || binding
                        && (owner.equals("home_extension") || owner.equals("four_page_immersive")
                            || owner.equals("home_text_color") && declaring.equals("com.tencent.mm.ui.conversation.o2"));
    }
}
