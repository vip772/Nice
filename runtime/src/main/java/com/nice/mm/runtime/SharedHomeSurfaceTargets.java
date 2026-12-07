package com.nice.mm.runtime;

import java.lang.reflect.*;
import java.util.Arrays;

/** Reviewed home visibility and exact native conversation binding contracts. */
final class SharedHomeSurfaceTargets {
    /** Monet joins only the success-observation path, never either modifying entry point. */
    static boolean acceptsAfter(Executable executable, String owner) {
        return accepts(executable, owner)
                || executable instanceof Method method && !Modifier.isStatic(method.getModifiers())
                        && (owner.equals("monet_color") && visibility(method)
                            || owner.equals("four_page_immersive") && colourBinding(method));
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
        return colourBinding(method) && owner.equals("home_text_color")
                || visibility
                        && (owner.equals("home_side_panel") || owner.equals("four_page_immersive"))
                || binding
                        && (owner.equals("home_capsule_list") || owner.equals("home_extension") || owner.equals("four_page_immersive")
                            || owner.equals("home_text_color") && declaring.equals("com.tencent.mm.ui.conversation.o2"));
    }
}
