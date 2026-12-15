package com.nice.mm.runtime.plugin;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.graphics.Bitmap;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.SparseArray;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.ImageView;
import bsh.BshMethod;
import bsh.Primitive;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.feature.FeatureInvocation;
import com.nice.mm.core.feature.ScriptPluginSettings;
import com.nice.mm.core.lifecycle.DeferredCleanup;
import com.nice.mm.runtime.PlusMenuRowStamp;
import java.lang.ref.WeakReference;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/** PL plus-menu participant. Native UI state is confined to the main looper. */
final class PlPlusMenus implements DeferredCleanup {
    private static final int MAX_MENUS = 4, MAX_ITEMS = 32, MAX_TITLE = 128;
    private static final long DEDUP_MILLIS = 1500;
    private static int nextId = -0x51000000;
    private static synchronized int newId() {
        if (nextId == -0x52000000) throw new RejectedExecutionException("PL plus ID range exhausted");
        return --nextId;
    }
    private final FeatureContext feature;
    private final ClassLoader loader;
    private final Handler main;
    private final Runnable changed;
    private final Object installLock = new Object();
    private final ArrayList<Entry> entries = new ArrayList<>();
    private final ArrayList<Menu> menus = new ArrayList<>(MAX_MENUS);
    private final ArrayList<AutoCloseable> leases = new ArrayList<>(3);
    private final AtomicBoolean reported = new AtomicBoolean(), iconReported = new AtomicBoolean();
    private volatile Binding binding;
    private volatile List<Entry> live = List.of();
    private volatile boolean closed;
    private boolean posted, refreshing;
    private int trackingOwners;
    private int lastClickId;
    private long lastClickAt;

    PlPlusMenus(FeatureContext feature, ClassLoader loader, Handler main, Runnable changed) {
        this.feature = feature; this.loader = loader; this.main = main; this.changed = changed;
    }

    final class Owner implements DeferredCleanup {
        final PluginOwner plugin;
        boolean closed, tracking;
        Owner(PluginOwner plugin) { this.plugin = plugin; }
        void track() throws Exception {
            try {
                synchronized (installLock) {
                    synchronized (PlPlusMenus.this) {
                        if (closed || PlPlusMenus.this.closed || !plugin.active()) return;
                        if (!tracking) { tracking = true; trackingOwners++; }
                    }
                    install();
                }
            } finally { changed.run(); }
        }
        Handle register(String title, String iconPath, boolean front, Consumer<?> consumer, PluginFiles files) throws Exception {
            if (consumer == null || title == null || title.trim().isEmpty()) return null;
            String label = title.trim();
            if (label.length() > MAX_TITLE) throw new RejectedExecutionException("PL plus title capacity");
            plugin.requireEnteredWorker();
            BshMethod callback = plugin.capturePlDialog(consumer, Activity.class);
            synchronized (PlPlusMenus.this) { requireSlot(this); }
            Bitmap icon = null;
            if (iconPath != null && !iconPath.isBlank()) {
                try { icon = PlPlusIcon.read(plugin, files, iconPath.trim()); }
                catch (java.io.IOException | IllegalArgumentException invalidIcon) {
                    // Source omits the icon for unreadable resources; retain the text action.
                    if (iconReported.compareAndSet(false, true))
                        reportIcon();
                }
            }
            try {
                synchronized (installLock) {
                    synchronized (PlPlusMenus.this) { requireSlot(this); }
                    install();
                    synchronized (PlPlusMenus.this) {
                        requireSlot(this);
                        Entry entry = new Entry(this, label, front, callback, icon);
                        // post is asynchronous. Publish only after the queue has accepted the refresh.
                        requestRefresh();
                        entries.add(entry);
                        publish();
                        return new Handle(PlPlusMenus.this, entry);
                    }
                }
            } catch (Exception | Error failure) { changed.run(); throw failure; }
        }
        void remove(Object handle) {
            if (handle instanceof Handle own && own.manager.get() == PlPlusMenus.this) {
                Entry entry = own.entry.get();
                if (entry != null && entry.owner == this) retire(entry);
            }
        }
        @Override public void close() {
            synchronized (PlPlusMenus.this) {
                closed = true;
                if (tracking) { tracking = false; trackingOwners--; }
                boolean work = false;
                for (Entry entry : entries) if (entry.owner == this) { entry.disable(); work = true; }
                if (work) { publish(); requestRefresh(); }
            }
            changed.run();
        }
        @Override public boolean cleanupComplete() {
            synchronized (PlPlusMenus.this) {
                return entries.stream().noneMatch(entry -> entry.owner == this);
            }
        }
    }

    public static final class Handle {
        private final WeakReference<PlPlusMenus> manager;
        private final WeakReference<Entry> entry;
        private Handle(PlPlusMenus manager, Entry entry) {
            this.manager = new WeakReference<>(manager); this.entry = new WeakReference<>(entry);
        }
        public boolean isRegistered() {
            Entry value = entry.get();
            return value != null && value.enabled.get() && value.owner.plugin.active();
        }
        public void remove() {
            PlPlusMenus menu = manager.get(); Entry value = entry.get();
            if (menu != null && value != null && value.owner.plugin.active()) {
                value.owner.plugin.plMainCaller(); // a handed-off handle never grants cross-plugin authority
                menu.retire(value);
            }
        }
        public void unregister() { remove(); }
    }

    private static final class Entry {
        final Owner owner;
        final int id = newId();
        final String title;
        final boolean front;
        final AtomicBoolean enabled = new AtomicBoolean(true);
        volatile BshMethod callback;
        final Bitmap icon;
        Entry(Owner owner, String title, boolean front, BshMethod callback, Bitmap icon) {
            this.owner = owner; this.title = title; this.front = front; this.callback = callback; this.icon = icon;
        }
        void disable() { enabled.set(false); callback = null; }
    }

    private static final class Menu {
        final WeakReference<Object> helper;
        final IdentityHashMap<Object, Entry> rows = new IdentityHashMap<>();
        WeakReference<SparseArray<Object>> installed = new WeakReference<>(null);
        boolean dirty;
        Menu(Object helper) { this.helper = new WeakReference<>(helper); }
    }

    private void requireSlot(Owner owner) {
        if (closed || owner.closed || !feature.isActive() || !owner.plugin.active() || !owner.plugin.plCompatible())
            throw new RejectedExecutionException("PL plus generation closed");
        if (entries.size() == ScriptPluginSettings.PLUS_MENU_SLOTS
                || entries.stream().filter(entry -> entry.owner == owner).count() >= ScriptPluginSettings.PLUS_MENUS_PER_OWNER)
            throw new RejectedExecutionException("PL plus menu capacity");
    }
    private void publish() {
        ArrayList<Entry> snapshot = new ArrayList<>(entries.size());
        for (Entry entry : entries) if (entry.enabled.get()) snapshot.add(entry);
        live = List.copyOf(snapshot);
    }
    private synchronized void retire(Entry entry) {
        if (!entries.contains(entry)) return;
        entry.disable();
        publish();
        requestRefresh();
    }
    private void requestRefresh() {
        if (posted) return;
        posted = true;
        try {
            if (!main.post(this::refresh)) throw new RejectedExecutionException("PL plus main refresh unavailable");
        } catch (RuntimeException failure) { posted = false; throw failure; }
    }
    private void install() throws Exception {
        if (binding != null) return;
        releaseLeases(); // Retry failed partial installation, never double-subscribe.
        Binding candidate = new Binding(loader, feature.hostProfile() == com.nice.mm.core.host.HostProfile.V8080_3220);
        try {
            leases.add(feature.plPlusMenuModification(candidate.show, this::show, () -> true));
            leases.add(feature.plPlusMenuModification(candidate.click, this::click, this::rowsDetached));
            leases.add(feature.successfulObservation(candidate.render, this::render));
            binding = candidate;
        } catch (Exception | Error failure) {
            try { releaseLeases(); } catch (Exception cleanup) { failure.addSuppressed(cleanup); }
            throw failure;
        }
    }
    private void releaseLeases() throws Exception {
        binding = null;
        Exception failure = null;
        for (int index = leases.size() - 1; index >= 0; index--) {
            try {
                AutoCloseable lease = leases.get(index);
                lease.close();
                if (lease instanceof DeferredCleanup pending && !pending.cleanupComplete())
                    throw new IllegalStateException("PL plus hook release pending");
                leases.remove(index);
            } catch (Exception error) {
                if (failure == null) failure = error; else failure.addSuppressed(error);
            }
        }
        if (failure != null) throw failure;
    }
    private synchronized boolean rowsDetached() { return entries.isEmpty() && !refreshing && !posted; }
    synchronized boolean idle() { return (closed || trackingOwners == 0) && rowsDetached(); }
    void releaseIdle() {
        if (!idle()) return;
        synchronized (installLock) {
            if (!idle()) return;
            try { releaseLeases(); }
            catch (Exception failure) { report(failure); }
        }
    }
    @Override public void close() {
        synchronized (this) {
            closed = true;
            entries.forEach(Entry::disable);
            publish();
            if (!entries.isEmpty()) requestRefresh();
        }
        releaseIdle();
    }
    @Override public boolean cleanupComplete() {
        synchronized (installLock) {
            synchronized (this) { return closed && entries.isEmpty() && !posted && !refreshing && leases.isEmpty(); }
        }
    }
    private boolean onMain() { return Looper.myLooper() == Looper.getMainLooper(); }
    private void report(Throwable failure) {
        if (reported.compareAndSet(false, true)) feature.reportCleanup(failure);
    }
    private void reportIcon() { feature.report(new IllegalArgumentException("PL plus icon not admitted")); }
    private void refresh() {
        var retired = new ArrayList<Entry>();
        List<Entry> selected;
        synchronized (this) {
            posted = false;
            refreshing = true;
            selected = live;
            for (Entry entry : entries) if (!entry.enabled.get()) retired.add(entry);
        }
        boolean cleaned = true;
        try {
            Binding target = binding;
            if (target == null) return;
            for (int i = menus.size() - 1; i >= 0; i--) {
                Menu menu = menus.get(i);
                Object helper = menu.helper.get();
                try {
                    detach(target, menu, helper);
                    if (helper == null || closed) menus.remove(i);
                } catch (Exception failure) { cleaned = false; report(failure); continue; }
                if (helper != null && !selected.isEmpty() && !closed && feature.isActive()) {
                    try { attach(target, menu, helper, selected); }
                    catch (Exception failure) { report(failure); }
                }
            }
            if (cleaned) synchronized (this) { entries.removeAll(retired); }
        } finally {
            synchronized (this) { refreshing = false; }
            for (Entry entry : retired) entry.owner.plugin.cleanupChanged();
            changed.run();
        }
    }
    private Object show(FeatureInvocation call) throws Throwable {
        Binding target = binding;
        List<Entry> selected = live;
        if (target != null && !closed && onMain() && target.helper.isInstance(call.receiver())) {
            Object helper = call.receiver();
            try {
                Menu menu = menu(helper);
                if (menu == null) {
                    for (int i = menus.size() - 1; i >= 0; i--) {
                        Menu stale = menus.get(i);
                        if (stale.helper.get() == null) {
                            detach(target, stale, null); menus.remove(i);
                        }
                    }
                    if (menus.size() == MAX_MENUS) throw new RejectedExecutionException("PL plus helper capacity");
                    menu = new Menu(helper);
                    menus.add(menu);
                }
                detach(target, menu, helper);
                if (!selected.isEmpty()) attach(target, menu, helper, selected);
            } catch (Exception failure) { report(failure); }
        }
        return call.proceed();
    }
    private Menu menu(Object helper) {
        for (Menu menu : menus) if (menu.helper.get() == helper) return menu;
        return null;
    }
    private static void notifyRows(Binding target, Menu menu, Object helper) throws Exception {
        if (!menu.dirty) return;
        if (helper != null && target.adapter.get(helper) instanceof BaseAdapter adapter) adapter.notifyDataSetChanged();
        menu.dirty = false;
    }
    private static void detach(Binding target, Menu menu, Object helper) throws Exception {
        SparseArray<Object> previous = menu.installed.get();
        SparseArray<Object> current = helper == null ? null : target.rows(helper);
        for (var it = menu.rows.entrySet().iterator(); it.hasNext();) {
            var row = it.next();
            if (helper == null || !row.getValue().enabled.get()) {
                if (removeIdentity(previous, row.getKey())) menu.dirty = true;
                if (current != previous && removeIdentity(current, row.getKey())) menu.dirty = true;
                it.remove();
            }
        }
        notifyRows(target, menu, helper);
    }
    private static boolean removeIdentity(SparseArray<Object> array, Object owned) {
        if (array == null) return false;
        if (array.size() > MAX_ITEMS) throw new IllegalStateException("PL plus cleanup item capacity");
        int index = array.indexOfValue(owned);
        if (index < 0) return false;
        int key = array.keyAt(index);
        array.removeAt(index);
        for (; index < array.size() && array.keyAt(index) == key + 1; index++, key++) {
            Object row = array.valueAt(index);
            array.removeAt(index); array.put(key, row);
        }
        return true;
    }
    private static void attach(Binding target, Menu menu, Object helper, List<Entry> selected) throws Exception {
        SparseArray<Object> current = target.rows(helper);
        if (current == null) return;
        int count = current.size();
        if (count > MAX_ITEMS) throw new RejectedExecutionException("PL plus item capacity");
        var nativeRows = new ArrayList<Object>(count);
        var available = new IdentityHashMap<Entry, Object>();
        for (int position = 0; position < count; position++) {
            // The native getView and click both use the position key, not valueAt(position).
            Object row = current.get(position);
            if (current.keyAt(position) != position || !target.wrapper.isInstance(row))
                throw new IllegalStateException("Unsupported PL plus position layout");
            Entry entry = menu.rows.get(row);
            if (entry == null) nativeRows.add(row); else available.put(entry, row);
        }
        if (nativeRows.size() + selected.size() > MAX_ITEMS) throw new RejectedExecutionException("PL plus item capacity");
        var next = new IdentityHashMap<Object, Entry>();
        var front = new ArrayList<Object>();
        var tail = new ArrayList<Object>();
        for (Entry entry : selected) {
            if (!entry.enabled.get()) continue;
            Object row = available.get(entry);
            if (row == null) {
                for (Object item : nativeRows) if (target.id(item) == entry.id)
                    throw new IllegalStateException("PL plus item ID collision");
                row = target.make(entry);
            }
            next.put(row, entry);
            (entry.front ? front : tail).add(row);
        }
        var desired = new ArrayList<Object>(front);
        desired.addAll(nativeRows); desired.addAll(tail);
        SparseArray<Object> previous = menu.installed.get();
        if (previous != null && previous != current)
            for (Object row : menu.rows.keySet()) removeIdentity(previous, row);
        boolean same = desired.size() == count;
        for (int i = 0; same && i < count; i++) same = current.get(i) == desired.get(i);
        if (!same) {
            // Native configuration may alias an unmodified SparseArray. Edit in place only after proving ownership.
            SparseArray<Object> nextArray = available.isEmpty() ? new SparseArray<>(desired.size()) : current;
            nextArray.clear();
            for (int i = 0; i < desired.size(); i++) nextArray.put(i, desired.get(i));
            if (nextArray != current) target.positions.set(helper, nextArray);
            current = nextArray;
            menu.dirty = true;
        }
        menu.installed = new WeakReference<>(current);
        menu.rows.clear(); menu.rows.putAll(next);
        notifyRows(target, menu, helper);
    }
    private Object click(FeatureInvocation call) throws Throwable {
        Binding target = binding;
        if (target == null || !onMain()) return call.proceed();
        Object helper = call.receiver();
        Menu menu = menu(helper);
        if (menu == null) return call.proceed();
        Entry entry = null;
        try {
            SparseArray<Object> rows = target.rows(helper);
            Object row = rows == null ? null : rows.get((Integer) call.argument(2));
            Entry owned = menu.rows.get(row);
            if (owned != null && target.id(row) == owned.id) entry = owned;
        } catch (Exception failure) { report(failure); }
        if (entry == null) return call.proceed();
        try {
            BshMethod callback = entry.callback;
            if (callback == null || !entry.enabled.get() || closed || !entry.owner.plugin.active()) return null;
            long now = SystemClock.elapsedRealtime();
            if (lastClickId == entry.id && now - lastClickAt < DEDUP_MILLIS) return null;
            lastClickId = entry.id; lastClickAt = now;
            target.dismiss.invoke(helper);
            Activity activity = target.activity(helper);
            if (entry.enabled.get()) entry.owner.plugin.plDialogCallback(callback, activity == null ? Primitive.NULL : activity);
        } catch (Exception failure) { report(failure); }
        return null;
    }
    private void render(FeatureInvocation call) {
        Binding target = binding;
        if (target == null || !onMain() || !(call.result() instanceof View view)) return;
        try {
            Object helper = target.adapterHelper.get(call.receiver());
            Menu menu = menu(helper);
            if (menu == null || target.adapter.get(helper) != call.receiver()) return;
            SparseArray<Object> rows = target.rows(helper);
            Object row = rows == null ? null : rows.get((Integer) call.argument(0));
            if (row == null) return;
            Entry entry = menu.rows.get(row);
            PlusMenuRowStamp.bind(view, helper, row, target.positions, entry == null ? null : entry.enabled);
            if (entry != null && entry.enabled.get() && entry.icon != null && view.findViewById(target.iconId) instanceof ImageView image) {
                image.setVisibility(View.VISIBLE);
                image.setImageDrawable(new PlPlusIcon(entry.icon));
            }
        } catch (Exception failure) { report(failure); }
    }

    private static final class Binding {
        final Class<?> helper, wrapper;
        final Field positions, adapter, adapterHelper, context, wrapped, itemId;
        final Method show, click, render, dismiss;
        final Constructor<?> itemMaker, wrapperMaker;
        final int iconId;
        Binding(ClassLoader loader, boolean modern) throws Exception {
            iconId = modern ? 0x7f0a3896 : 0x7f0a38f8;
            helper = Class.forName(modern ? "com.tencent.mm.ui.zg" : "com.tencent.mm.ui.wg", false, loader);
            wrapper = Class.forName(modern ? "com.tencent.mm.ui.wg" : "com.tencent.mm.ui.tg", false, loader);
            Class<?> base = Class.forName(modern ? "com.tencent.mm.ui.tools.kd" : "com.tencent.mm.ui.tools.hd", false, loader);
            Class<?> item = Class.forName(modern ? "com.tencent.mm.ui.xg" : "com.tencent.mm.ui.ug", false, loader);
            Class<?> list = Class.forName(modern ? "com.tencent.mm.ui.ug" : "com.tencent.mm.ui.rg", false, loader);
            if (helper.getSuperclass() != base || !BaseAdapter.class.isAssignableFrom(list))
                throw new NoSuchMethodException("Unsupported PL plus hierarchy");
            positions = field(helper, "s", SparseArray.class);
            adapter = field(helper, "r", list);
            adapterHelper = field(list, "d", helper);
            context = field(helper, "t", Context.class);
            wrapped = field(wrapper, "b", item);
            itemId = field(item, "c", int.class);
            show = method(base, "d", boolean.class, int.class);
            click = method(helper, "onItemClick", void.class, AdapterView.class, View.class, int.class, long.class);
            render = method(list, "getView", View.class, int.class, View.class, ViewGroup.class);
            dismiss = method(base, "a", void.class);
            itemMaker = item.getDeclaredConstructor(int.class, String.class, String.class, int.class, int.class);
            wrapperMaker = wrapper.getDeclaredConstructor(item);
            itemMaker.setAccessible(true); wrapperMaker.setAccessible(true);
        }
        @SuppressWarnings("unchecked") SparseArray<Object> rows(Object receiver) throws Exception {
            return (SparseArray<Object>) positions.get(receiver);
        }
        int id(Object row) throws Exception { return itemId.getInt(wrapped.get(row)); }
        Object make(Entry entry) throws Exception {
            return wrapperMaker.newInstance(itemMaker.newInstance(entry.id, entry.title, "", 0, 0));
        }
        Activity activity(Object receiver) throws Exception {
            Context value = (Context) context.get(receiver);
            for (int depth = 0; depth < 8; depth++) {
                if (value instanceof Activity activity) {
                    return activity == HostPluginRuntime.activity() && !activity.isFinishing() && !activity.isDestroyed()
                            ? activity : null;
                }
                if (!(value instanceof ContextWrapper wrapper)) break;
                value = wrapper.getBaseContext();
            }
            return null;
        }
        private static Field field(Class<?> owner, String name, Class<?> type) throws Exception {
            Field result = owner.getDeclaredField(name);
            if (result.getType() != type || Modifier.isStatic(result.getModifiers())) throw new NoSuchFieldException(name);
            result.setAccessible(true); return result;
        }
        private static Method method(Class<?> owner, String name, Class<?> type, Class<?>... args) throws Exception {
            Method result = owner.getDeclaredMethod(name, args);
            if (result.getReturnType() != type || Modifier.isStatic(result.getModifiers()) || Modifier.isAbstract(result.getModifiers()))
                throw new NoSuchMethodException(name);
            result.setAccessible(true); return result;
        }
    }
}
