package com.nice.mm.runtime;

import java.lang.reflect.Executable;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;

/** Exact WeChat 8.0.78 contracts shared by the home bar and its reviewed direct consumers. */
final class SharedHomeBarTargets {
    static final int CAPACITY = 5;
    private static final String HOME_BAR = "floating_home_bar";

    private SharedHomeBarTargets() { }

    static boolean accepts(Executable executable, String owner) {
        if (!(executable instanceof Method method)
                || Modifier.isStatic(method.getModifiers())
                || Modifier.isAbstract(method.getModifiers())) return false;
        String declaring = method.getDeclaringClass().getName();
        String[] parameters = Arrays.stream(method.getParameterTypes())
                .map(Class::getName).toArray(String[]::new);
        boolean change = declaring.equals("com.tencent.mm.ui.MainTabUI")
                && method.getName().equals("a")
                && Arrays.equals(parameters, new String[] {"int"});
        boolean selected = declaring.equals("com.tencent.mm.ui.MainTabUI$TabsAdapter")
                && method.getName().equals("onPageSelected")
                && Arrays.equals(parameters, new String[] {"int"});
        boolean scroll = declaring.equals("com.tencent.mm.ui.conversation.ConversationListView")
                && method.getName().equals("onScroll")
                && Arrays.equals(parameters,
                        new String[] {"android.widget.AbsListView", "int", "int", "int"});
        boolean frost = declaring.equals("com.tencent.mm.ui.FrostedContentView")
                && (method.getName().equals("getFrostedEnabled") && parameters.length == 0
                        && method.getReturnType() == boolean.class
                    || method.getName().equals("setFrostedEnabled")
                        && Arrays.equals(parameters, new String[] {"boolean"})
                        && method.getReturnType() == void.class);
        return ((change || selected) && method.getReturnType() == void.class || frost)
                        && (HOME_BAR.equals(owner) || "four_page_immersive".equals(owner))
                || scroll && method.getReturnType() == void.class
                        && (HOME_BAR.equals(owner) || "pinned_groups".equals(owner));
    }
}
