package com.nice.mm.runtime.host.terminate;

import android.app.Application;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.PorterDuff;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.util.SparseArray;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.ImageView;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.feature.QuickTerminateSettings;
import com.nice.mm.core.feature.QuickSettingsSettings;
import com.nice.mm.core.host.HostCapability;
import com.nice.mm.runtime.entry.SettingsEntry;
import com.nice.mm.runtime.PlusMenuRowStamp;
import com.nice.mm.core.lifecycle.DeferredCleanup;
import com.nice.mm.core.lifecycle.KeyedCallbacks;
import com.nice.mm.core.lifecycle.ResourceBudget;
import java.lang.ref.WeakReference;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Map;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;

/** Reviewed plus-menu adapter for independent actions. Only owned rows may change. */
public final class QuickTerminateMenu implements DeferredCleanup {
    private enum Action {
        TERMINATE(-0x4e494345, QuickTerminateSettings.TITLE, android.R.drawable.ic_lock_power_off),
        SETTINGS(-0x4e494346, "Nice", android.R.drawable.ic_menu_preferences);

        final int id, icon;
        final String title;
        Action(int id, String title, int icon) { this.id = id; this.title = title; this.icon = icon; }
    }
    private static final int MAX_MENUS = 4;
    private static final int MAX_ITEMS = 32;
    // Exact icon ID in each verified native plus-menu row layout.
    private final int iconViewId;
    private static final ColorStateList WHITE_ICON = ColorStateList.valueOf(Color.WHITE);
    // One queued or running main-thread detach across generations; no worker or polling.
    private static final ResourceBudget CLEANUP = new ResourceBudget(Map.of(
            QuickTerminateSettings.ID, 1L, QuickSettingsSettings.ID, 1L));
    private final FeatureContext context;
    private final Action action;
    private final Class<?> helperType, wrapperType;
    private final Field items, adapter, adapterHelper, wrappedItem, itemId;
    private final Constructor<?> itemConstructor, wrapperConstructor;
    private final Method dismiss;
    private final KeyedCallbacks cleanup;
    private final AtomicBoolean reported = new AtomicBoolean();
    private final AtomicBoolean ready = new AtomicBoolean();
    private final ArrayList<Menu> menus = new ArrayList<>(MAX_MENUS);
    private volatile boolean detached;

    private static final class Menu {
        final WeakReference<Object> helper;
        final WeakReference<SparseArray<Object>> items;
        final Object row;
        Menu(Object helper, SparseArray<Object> items, Object row) {
            this.helper = new WeakReference<>(helper); this.items = new WeakReference<>(items); this.row = row;
        }
    }

    private QuickTerminateMenu(FeatureContext context, ClassLoader loader, Action action) throws Exception {
        this.context = context;
        this.action = action;
        if (action == Action.SETTINGS) context.requireHostCapability(HostCapability.SETTINGS_ENTRY);
        boolean current = switch (context.requireHostCapability(HostCapability.QUICK_TERMINATE_MENU)) {
            case V8078_3180 -> false;
            case V8080_3220 -> true;
            default -> throw new UnsupportedOperationException("Plus-menu adapter unavailable");
        };
        helperType = Class.forName(current ? "com.tencent.mm.ui.zg" : "com.tencent.mm.ui.wg", false, loader);
        Class<?> base = Class.forName(current ? "com.tencent.mm.ui.tools.kd" : "com.tencent.mm.ui.tools.hd", false, loader);
        Class<?> item = Class.forName(current ? "com.tencent.mm.ui.xg" : "com.tencent.mm.ui.ug", false, loader);
        wrapperType = Class.forName(current ? "com.tencent.mm.ui.wg" : "com.tencent.mm.ui.tg", false, loader);
        Class<?> adapterType = Class.forName(current ? "com.tencent.mm.ui.ug" : "com.tencent.mm.ui.rg", false, loader);
        iconViewId = current ? 0x7f0a3896 : 0x7f0a38f8;
        if (helperType.getSuperclass() != base || !BaseAdapter.class.isAssignableFrom(adapterType))
            throw new NoSuchMethodException("Unsupported plus-menu hierarchy");
        items = field(helperType, "s", SparseArray.class);
        adapter = field(helperType, "r", adapterType);
        adapterHelper = field(adapterType, "d", helperType);
        wrappedItem = field(wrapperType, "b", item);
        itemId = field(item, "c", int.class);
        itemConstructor = item.getDeclaredConstructor(int.class, String.class, String.class, int.class, int.class);
        wrapperConstructor = wrapperType.getDeclaredConstructor(item);
        itemConstructor.setAccessible(true); wrapperConstructor.setAccessible(true);
        dismiss = method(base, "a", void.class);
        Handler main = new Handler(Looper.getMainLooper());
        cleanup = new KeyedCallbacks(new KeyedCallbacks.Dispatcher() {
            public boolean enqueue(Runnable action, long delay) { return main.postDelayed(action, delay); }
            public void remove(Runnable action) { main.removeCallbacks(action); }
        }, CLEANUP, context.id(), 1, () -> true, context::report);
    }

    public static void install(FeatureContext context, Application application) throws Exception {
        install(context, application, Action.TERMINATE);
    }

    public static void installSettings(FeatureContext context, Application application) throws Exception {
        install(context, application, Action.SETTINGS);
    }

    private static void install(FeatureContext context, Application application, Action action) throws Exception {
        QuickTerminateMenu menu = new QuickTerminateMenu(context, application.getClassLoader(), action);
        Method show = method(menu.helperType.getSuperclass(), "d", boolean.class, int.class);
        Method click = method(menu.helperType, "onItemClick", void.class,
                AdapterView.class, View.class, int.class, long.class);
        Method render = method(menu.adapter.getType(), "getView", View.class,
                int.class, View.class, ViewGroup.class);
        context.own(menu);
        context.modify(show, call -> {
            if (menu.helperType.isInstance(call.receiver()) && menu.activeOnMain()) {
                try { menu.attach(call.receiver()); }
                catch (Exception failure) { menu.report(failure); }
            }
            return call.proceed();
        });
        context.modify(click, call -> {
            boolean owned = false;
            if (menu.activeOnMain()) {
                try {
                    Object helper = call.receiver();
                    owned = menu.ownedRow(helper, menu.items(helper), (Integer) call.argument(2)) != null;
                } catch (Exception failure) { menu.report(failure); }
            }
            if (!owned) return call.proceed();
            // The row belongs to this generation. Never dispatch its private ID into host actions.
            try {
                menu.dismiss.invoke(call.receiver());
                if (menu.activeOnMain()) {
                    if (menu.action == Action.TERMINATE) {
                        Process.killProcess(Process.myPid());
                        System.exit(0);
                    } else {
                        SettingsEntry.openSettings();
                    }
                }
            } catch (Exception failure) { menu.report(failure); }
            return null;
        });
        context.after(render, call -> {
            if (!menu.activeOnMain() || !(call.result() instanceof View row)) return;
            try {
                Object helper = menu.adapterHelper.get(call.receiver());
                if (helper != null && menu.adapter.get(helper) == call.receiver()) {
                    int position = (Integer) call.argument(0);
                    SparseArray<Object> rows = menu.items(helper);
                    Object owned = menu.ownedRow(helper, rows, position);
                    if (owned == null) {
                        PlusMenuRowStamp.refresh(row, helper, rows, position, menu.items);
                    } else {
                        // A retired view must not select a sibling moved into its position on detach.
                        PlusMenuRowStamp.bind(row, helper, owned, menu.items, menu.ready);
                        menu.tintIcon(row);
                    }
                }
            } catch (Exception failure) { menu.report(failure); }
        });
        menu.ready.set(context.isActive());
    }

    private void tintIcon(View row) {
        if (!(row.findViewById(iconViewId) instanceof ImageView icon)) return;
        Drawable drawable = action == Action.SETTINGS
                ? new CircledNDrawable(icon.getResources().getDisplayMetrics().density) : icon.getDrawable();
        if (drawable == null) return;
        // Isolate the shared Android power resource before changing its color state.
        drawable = drawable.mutate();
        drawable.setTint(Color.WHITE);
        icon.setImageDrawable(drawable);
        icon.setImageTintMode(PorterDuff.Mode.SRC_IN);
        icon.setImageTintList(WHITE_ICON);
        icon.setColorFilter(Color.WHITE, PorterDuff.Mode.SRC_IN);
    }

    private static Field field(Class<?> owner, String name, Class<?> type) throws Exception {
        Field value = owner.getDeclaredField(name);
        if (value.getType() != type || Modifier.isStatic(value.getModifiers()))
            throw new NoSuchFieldException("Unsupported plus-menu field");
        value.setAccessible(true); return value;
    }
    private static Method method(Class<?> owner, String name, Class<?> returns, Class<?>... parameters) throws Exception {
        Method value = owner.getDeclaredMethod(name, parameters);
        if (value.getReturnType() != returns || Modifier.isStatic(value.getModifiers())
                || Modifier.isAbstract(value.getModifiers())) throw new NoSuchMethodException("Unsupported plus-menu method");
        value.setAccessible(true); return value;
    }
    private boolean activeOnMain() {
        return ready.get() && context.isActive() && Looper.myLooper() == Looper.getMainLooper();
    }
    private void report(Exception failure) { if (reported.compareAndSet(false, true)) context.report(failure); }

    @SuppressWarnings("unchecked")
    private SparseArray<Object> items(Object helper) throws IllegalAccessException {
        return (SparseArray<Object>) items.get(helper);
    }

    private void attach(Object helper) throws Exception {
        if (action == Action.SETTINGS && !SettingsEntry.isReady()) return;
        SparseArray<Object> current = items(helper);
        if (current == null) return;
        menus.removeIf(menu -> menu.helper.get() == null);
        // Another reviewed owner may copy the array, retaining our exact row object.
        for (Menu menu : menus) if (menu.helper.get() == helper
                && containsIdentity(current, menu.row)) return;
        if (menus.size() == MAX_MENUS) {
            // Reuse the slot for a rebuilt menu on the same helper, but first detach its old row.
            Menu prior = null;
            for (Menu menu : menus) if (menu.helper.get() == helper) { prior = menu; break; }
            if (prior == null) throw new RejectedExecutionException("Plus-menu ownership capacity");
            removeRow(prior); menus.remove(prior);
        }
        int count = current.size();
        if (count >= MAX_ITEMS) throw new RejectedExecutionException("Plus-menu item capacity");
        SparseArray<Object> copy = new SparseArray<>(count + 1);
        for (int index = 0; index < count; index++) {
            Object row = current.valueAt(index);
            if (current.keyAt(index) != index || !wrapperType.isInstance(row))
                throw new IllegalStateException("Unsupported plus-menu positions");
            if (itemId.getInt(wrappedItem.get(row)) == action.id)
                throw new IllegalStateException("Plus-menu identity collision");
            copy.put(index, row);
        }
        Object item = itemConstructor.newInstance(action.id, action.title, "", action.icon, 0);
        Object row = wrapperConstructor.newInstance(item);
        copy.put(count, row);
        if (!activeOnMain()) return;
        menus.add(new Menu(helper, copy, row));
        // HomeUI may alias its dynamic config array. Never append to that shared array.
        items.set(helper, copy);
    }

    private static boolean containsIdentity(SparseArray<Object> items, Object row) {
        int count = items.size();
        if (count > MAX_ITEMS) return false;
        for (int index = 0; index < count; index++) if (items.valueAt(index) == row) return true;
        return false;
    }
    private Object ownedRow(Object helper, SparseArray<Object> current, int position) throws Exception {
        if (current == null || position < 0 || position >= MAX_ITEMS) return null;
        Object row = current.get(position);
        for (Menu menu : menus) if (menu.helper.get() == helper && menu.row == row)
            return wrapperType.isInstance(row) && itemId.getInt(wrappedItem.get(row)) == action.id ? row : null;
        return null;
    }

    private void removeRow(Menu menu) throws Exception {
        SparseArray<Object> original = menu.items.get();
        Object helper = menu.helper.get();
        SparseArray<Object> current = helper == null ? null : items(helper);
        removeIdentity(original, menu.row);
        if (current != original) removeIdentity(current, menu.row);
    }

    private static void removeIdentity(SparseArray<Object> current, Object row) {
        if (current == null) return;
        if (current.size() > MAX_ITEMS) throw new IllegalStateException("Plus-menu cleanup size changed");
        int found = current.indexOfValue(row);
        if (found < 0) return;
        int key = current.keyAt(found);
        current.removeAt(found);
        // Our row is appended. If another reviewed owner appended later, preserve contiguous keys.
        for (int index = found; index < current.size(); index++) {
            int nextKey = current.keyAt(index);
            if (nextKey != key + 1) break;
            Object value = current.valueAt(index); current.removeAt(index); current.put(key, value); key = nextKey;
        }
    }
    private void detach() {
        boolean complete = true;
        for (int index = menus.size() - 1; index >= 0; index--) {
            Menu menu = menus.get(index);
            try {
                removeRow(menu);
                Object helper = menu.helper.get();
                if (helper != null) {
                    Object value = adapter.get(helper);
                    if (value instanceof BaseAdapter list) list.notifyDataSetChanged();
                }
                menus.remove(index);
            } catch (Exception failure) { complete = false; report(failure); }
        }
        detached = complete;
    }
    @Override public void close() {
        ready.set(false);
        if (detached || cleanup.outstandingCount() != 0) return;
        if (Looper.myLooper() == Looper.getMainLooper()) detach();
        else if (!cleanup.post("plus-menu-detach", 0, this::detach))
            throw new RejectedExecutionException("Plus-menu cleanup unavailable");
    }
    @Override public boolean cleanupComplete() { return detached && cleanup.outstandingCount() == 0; }
}
