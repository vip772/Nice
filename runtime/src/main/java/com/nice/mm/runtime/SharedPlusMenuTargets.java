package com.nice.mm.runtime;

import com.nice.mm.core.feature.ScriptPluginSettings;
import java.lang.reflect.Executable;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;

/** Only reviewed 3180 plus-menu contributors share these two physical targets. */
final class SharedPlusMenuTargets {
    private SharedPlusMenuTargets() { }

    static boolean accepts(Executable executable, String owner) {
        if (!owner.equals("quick_terminate") && !owner.equals("quick_settings")
                && !ScriptPluginSettings.ID.equals(owner)) return false;
        if (!(executable instanceof Method method) || Modifier.isStatic(method.getModifiers())
                || Modifier.isAbstract(method.getModifiers())) return false;
        String declaring = method.getDeclaringClass().getName();
        if (declaring.equals("com.tencent.mm.ui.tools.hd") && method.getName().equals("d"))
            return method.getReturnType() == boolean.class
                    && Arrays.equals(method.getParameterTypes(), new Class<?>[]{int.class});
        return declaring.equals("com.tencent.mm.ui.wg") && method.getName().equals("onItemClick")
                && method.getReturnType() == void.class
                && Arrays.equals(Arrays.stream(method.getParameterTypes()).map(Class::getName).toArray(String[]::new),
                        new String[]{"android.widget.AdapterView", "android.view.View", "int", "long"});
    }

    static int order(Executable target, String owner) {
        if (!accepts(target, owner)) throw new IllegalArgumentException("Unsupported plus-menu owner");
        return owner.equals("quick_terminate") ? 0 : owner.equals("quick_settings") ? 1 : 2;
    }
}
