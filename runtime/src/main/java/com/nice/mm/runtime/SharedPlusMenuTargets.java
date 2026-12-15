package com.nice.mm.runtime;

import com.nice.mm.core.feature.QuickSettingsSettings;
import com.nice.mm.core.feature.QuickTerminateSettings;
import com.nice.mm.core.feature.ScriptPluginSettings;
import java.lang.reflect.Executable;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;

/** Only reviewed plus-menu contributors and exact host target generations may share these hooks. */
final class SharedPlusMenuTargets {
    private SharedPlusMenuTargets() { }

    static boolean accepts(Executable executable, String owner) {
        boolean quick = QuickTerminateSettings.ID.equals(owner) || QuickSettingsSettings.ID.equals(owner);
        if (!quick && !ScriptPluginSettings.ID.equals(owner)) return false;
        if (!(executable instanceof Method method) || Modifier.isStatic(method.getModifiers())
                || Modifier.isAbstract(method.getModifiers())) return false;
        String declaring = method.getDeclaringClass().getName();
        // The PL contributor is reviewed only for the 3180 hd/wg schema.
        if (declaring.equals("com.tencent.mm.ui.tools.hd") || (quick && declaring.equals("com.tencent.mm.ui.tools.kd")))
            return method.getName().equals("d") && method.getReturnType() == boolean.class
                    && Arrays.equals(method.getParameterTypes(), new Class<?>[]{int.class});
        if (declaring.equals("com.tencent.mm.ui.wg") || (quick && declaring.equals("com.tencent.mm.ui.zg")))
            return method.getName().equals("onItemClick") && method.getReturnType() == void.class
                    && Arrays.equals(Arrays.stream(method.getParameterTypes()).map(Class::getName).toArray(String[]::new),
                            new String[]{"android.widget.AdapterView", "android.view.View", "int", "long"});
        return false;
    }

    static int order(Executable target, String owner) {
        if (!accepts(target, owner)) throw new IllegalArgumentException("Unsupported plus-menu owner");
        return QuickTerminateSettings.ID.equals(owner) ? 0 : QuickSettingsSettings.ID.equals(owner) ? 1 : 2;
    }
}
