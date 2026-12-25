package com.nice.mm.runtime.host.dpi;

import android.content.Context;
import android.content.res.Resources;
import android.view.View;
import android.view.ViewGroup;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

/** Standard WeChat preference XML, before the native create-or-reuse branch. */
final class DpiPreferenceRows {
    // Both byv.xml roots use dimen/b1. Compare the actual XML minimum, not measured
    // row height (which also depends on content, font scale and separators).
    private static final int MIN_HEIGHT = 0x7f0700b3;
    final Method bind;
    private final Field layout;
    private final Field source;
    private final Field contentHeight;
    private final Field iconHeight;
    private final Field iconOverride;
    private final DpiContract contract;

    DpiPreferenceRows(ClassLoader loader, DpiContract contract) throws ReflectiveOperationException {
        this.contract = contract;
        Class<?> type = Class.forName("com.tencent.mm.ui.base.preference.Preference", false, loader);
        bind = type.getDeclaredMethod(contract.preferenceBind(), View.class, ViewGroup.class);
        if (bind.getReturnType() != View.class || !Modifier.isPublic(bind.getModifiers())
                || Modifier.isStatic(bind.getModifiers())) throw new NoSuchMethodException("Preference binding changed");
        Class<?> icon = Class.forName("com.tencent.mm.ui.base.preference.IconPreference", false, loader);
        if (!type.isAssignableFrom(icon)) throw new NoSuchFieldException("Icon preference hierarchy changed");
        layout = field(type, "F", int.class);
        source = field(type, "d", Context.class);
        contentHeight = field(type, "I", int.class);
        iconHeight = field(icon, contract.iconHeight(), int.class);
        iconOverride = field(icon, contract.iconOverride(), int.class);
    }

    private static Field field(Class<?> type, String name, Class<?> expected) throws NoSuchFieldException {
        Field field = type.getDeclaredField(name);
        if (field.getType() != expected || !Modifier.isPublic(field.getModifiers())
                || Modifier.isStatic(field.getModifiers())) throw new NoSuchFieldException("Preference field changed");
        return field;
    }

    int targetHeight(Object preference, int dpi) throws IllegalAccessException {
        if (layout.getInt(preference) != contract.preferenceLayout()) return 0;
        Context owner = (Context) source.get(preference);
        if (owner == null) return 0;
        // MMResources can return a scaled metrics copy while its XML still uses old pixels.
        // Enter the existing repair on the inflater's actual context, even on a first bind.
        Resources resources = owner.getResources();
        return resources.getConfiguration().densityDpi == dpi ? resources.getDimensionPixelSize(MIN_HEIGHT) : 0;
    }

    boolean stale(Object recycled, int height) {
        return recycled instanceof View row && row.getId() == contract.preferenceRoot()
                && row.getMinimumHeight() != height;
    }

    void afterBind(Object preference, Object result, int height) throws IllegalAccessException {
        if (!(result instanceof View row) || row.getId() != contract.preferenceRoot()
                || row.getMinimumHeight() != height) return;
        // The constructors snapshot dimen/ho (same dimen/dj as b1). Rebinding can
        // write old pixels even on a newly inflated root. Never mutate final host fields.
        int saved = contentHeight.getInt(preference);
        if (saved > 0 && saved != height) {
            View content = row.findViewById(contract.contentId());
            if (content != null) {
                int applied = content.getMinimumHeight();
                // Both native A(Context) implementations return exactly 1f or 1.1f,
                // then truncate to int. Preserve that choice and any unrelated override.
                if (applied == saved) content.setMinimumHeight(height);
                else if (applied == (int) (saved * 1.1f)) content.setMinimumHeight((int) (height * 1.1f));
            }
        }
        if (!iconHeight.getDeclaringClass().isInstance(preference)) return;
        int icon = iconHeight.getInt(preference);
        if (icon <= 0 || icon == height || iconOverride.getInt(preference) != -1) return;
        View inner = row.findViewById(contract.iconContentId());
        if (inner != null && inner.getMinimumHeight() == icon) inner.setMinimumHeight(height);
    }
}
