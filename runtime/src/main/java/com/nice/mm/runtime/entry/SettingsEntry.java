package com.nice.mm.runtime.entry;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import com.nice.mm.core.lifecycle.ResourceScope;
import io.github.libxposed.api.XposedInterface;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.function.Consumer;

/** Version-3180 adapter: a separate entry above the native list, without altering its adapter. */
public final class SettingsEntry implements AutoCloseable {
    private static final String PAGE = "com.tencent.mm.plugin.setting.ui.setting_new.MainSettingsUI";
    private static final String BASE = "com.tencent.mm.plugin.setting.ui.setting_new.base.BaseSettingPrefUI";
    private static final int LIST_ID = 2131384495;
    private static final String TAG = "com.nice.mm.settings.entry";
    private final ArrayList<WeakReference<LinearLayout>> wrappers = new ArrayList<>();
    private final Consumer<Throwable> errors;
    private volatile boolean closed;

    private SettingsEntry(Consumer<Throwable> errors) { this.errors = errors; }

    public static void install(XposedInterface api, ClassLoader loader, ResourceScope scope,
                               Consumer<Throwable> errors) throws Exception {
        SettingsEntry owner = new SettingsEntry(errors);
        if (!scope.own(owner)) throw new IllegalStateException("Entry owner rejected");
        Class<?> base = Class.forName(BASE, false, loader);
        XposedInterface.HookHandle create = api.hook(base.getDeclaredMethod("onCreate", Bundle.class))
            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(chain -> {
                Object result = chain.proceed();
                Activity activity = (Activity) chain.getThisObject();
                if (!owner.closed && activity.getClass().getName().equals(PAGE)) owner.attach(activity);
                return result;
            });
        if (!scope.own(create::unhook)) throw new IllegalStateException("Entry hook rejected");
        XposedInterface.HookHandle destroy = api.hook(Activity.class.getDeclaredMethod("onDestroy"))
            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(chain -> {
                Activity activity = (Activity) chain.getThisObject();
                if (activity.getClass().getName().equals(PAGE)) {
                    try { owner.detach(activity); } catch (RuntimeException failure) { errors.accept(failure); }
                }
                return chain.proceed();
            });
        if (!scope.own(destroy::unhook)) throw new IllegalStateException("Destroy hook rejected");
    }

    private void attach(Activity activity) {
        try {
            if (closed || activity.isFinishing()) return;
            View list = activity.findViewById(LIST_ID);
            if (list == null || !(list.getParent() instanceof ViewGroup))
                throw new IllegalStateException("Expected settings list missing");
            ViewGroup parent = (ViewGroup) list.getParent();
            if (TAG.equals(parent.getTag())) return;
            wrappers.removeIf(reference -> reference.get() == null);
            if (wrappers.size() >= 4) throw new IllegalStateException("Settings entry capacity reached");
            int index = parent.indexOfChild(list);
            ViewGroup.LayoutParams original = list.getLayoutParams();
            LinearLayout wrapper = new LinearLayout(activity);
            wrapper.setTag(TAG);
            wrapper.setOrientation(LinearLayout.VERTICAL);
            TextView entry = new TextView(activity);
            entry.setText("nice vip");
            entry.setTextSize(17);
            int inset = Math.round(20 * activity.getResources().getDisplayMetrics().density);
            entry.setPadding(inset, inset, inset, inset);
            android.util.TypedValue color = new android.util.TypedValue();
            if (activity.getTheme().resolveAttribute(android.R.attr.textColorPrimary, color, true)) {
                if (color.resourceId != 0) entry.setTextColor(activity.getColorStateList(color.resourceId));
                else entry.setTextColor(color.data);
            }
            entry.setOnClickListener(view -> {
                try {
                    view.getContext().startActivity(new Intent().setClassName("com.nice.mm", "com.nice.mm.MainActivity"));
                } catch (RuntimeException failure) { errors.accept(failure); }
            });
            wrappers.add(new WeakReference<>(wrapper));
            parent.removeViewAt(index);
            try {
                wrapper.addView(entry, new LinearLayout.LayoutParams(-1, -2));
                wrapper.addView(list, new LinearLayout.LayoutParams(-1, 0, 1));
                parent.addView(wrapper, index, original);
            } catch (RuntimeException failure) {
                wrapper.removeView(list);
                if (wrapper.getParent() == parent) parent.removeView(wrapper);
                parent.addView(list, Math.min(index, parent.getChildCount()), original);
                throw failure;
            }
        } catch (RuntimeException failure) { errors.accept(failure); }
    }

    private void detach(Activity activity) {
        for (java.util.Iterator<WeakReference<LinearLayout>> it = wrappers.iterator(); it.hasNext();) {
            LinearLayout wrapper = it.next().get();
            if (wrapper == null) { it.remove(); continue; }
            if (wrapper.getContext() == activity) { restore(wrapper); it.remove(); }
        }
    }

    private static void restore(LinearLayout wrapper) {
        if (wrapper.getChildCount() < 2 || !(wrapper.getParent() instanceof ViewGroup)) return;
        ViewGroup parent = (ViewGroup) wrapper.getParent();
        int index = parent.indexOfChild(wrapper);
        View list = wrapper.getChildAt(1);
        ViewGroup.LayoutParams params = wrapper.getLayoutParams();
        wrapper.getChildAt(0).setOnClickListener(null);
        wrapper.removeView(list);
        parent.removeView(wrapper);
        parent.addView(list, index, params);
    }

    @Override public void close() {
        closed = true;
        Runnable cleanup = () -> {
            for (WeakReference<LinearLayout> reference : wrappers) {
                LinearLayout wrapper = reference.get();
                if (wrapper != null) try { restore(wrapper); } catch (RuntimeException failure) { errors.accept(failure); }
            }
            wrappers.clear();
        };
        if (Looper.myLooper() == Looper.getMainLooper()) cleanup.run();
        else new Handler(Looper.getMainLooper()).post(cleanup);
    }
}