package com.nice.mm.runtime.plugin;

import android.graphics.Bitmap;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import bsh.BshMethod;
import com.nice.mm.core.feature.ScriptPluginSettings;
import com.nice.mm.core.host.HostReflection;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.RejectedExecutionException;

/** PL contribution to the existing PluginMenus hooks. Holds only the latest menu's value identity. */
final class PlMessageMenus {
    private static final int FIRST_ID = 0x4f000000, END_ID = 0x50000000, MAX_TITLE = 128;
    private static final long DEDUP_MILLIS = 1500;
    private static volatile int nextId = FIRST_ID;

    private final PluginMenus parent;
    private final PlMenuMessageReader reader;
    private final Field rows;
    // Registration updates are serialized by PluginMenus. The shared UI hook never takes its lock.
    private volatile List<Entry> live = List.of();
    private volatile Frame frame;
    private long sequence, lastSequence, lastAt;

    PlMessageMenus(PluginMenus parent, ClassLoader loader, com.nice.mm.core.host.HostProfile profile) throws Exception {
        this.parent = parent;
        reader = new PlMenuMessageReader(loader, profile);
        Class<?> owner = Class.forName(profile == com.nice.mm.core.host.HostProfile.V8080_3220 ? "ak5.h4" : "kj5.i4", false, loader);
        rows = HostReflection.findField(owner, "d");
        if (Modifier.isStatic(rows.getModifiers()) || rows.getType() != List.class)
            throw new NoSuchFieldException("Message menu row list");
    }

    static String title(String input) {
        if (input == null) return null;
        String normalized = PlScriptCompatibility.trimSpaces(input);
        if (normalized.length() > MAX_TITLE) throw new RejectedExecutionException("PL message menu title capacity");
        return normalized.isEmpty() ? null : normalized;
    }

    boolean idle() { return live.isEmpty(); }

    void requireSlot(PluginOwner owner) {
        if (!owner.plCompatible() || !owner.active() || live.size() >= ScriptPluginSettings.MESSAGE_MENU_SLOTS
                || live.stream().filter(entry -> entry.owner == owner).count() >= ScriptPluginSettings.MESSAGE_MENUS_PER_OWNER)
            throw new RejectedExecutionException("PL message menu capacity or generation");
    }

    Handle add(PluginOwner owner, String title, boolean front, BshMethod callback, Bitmap icon) {
        requireSlot(owner);
        var entry = new Entry(++sequence, owner, title, front, callback, icon);
        var next = new ArrayList<>(live);
        next.add(entry);
        live = List.copyOf(next);
        if (!owner.active()) { entry.disable(); sweep(); }
        return new Handle(parent, entry);
    }

    void sweep() {
        var next = new ArrayList<>(live);
        if (next.removeIf(entry -> !entry.active())) live = List.copyOf(next);
        if (live.isEmpty()) frame = null;
    }

    void removeOwner(PluginOwner owner) {
        for (Entry entry : live) if (entry.owner == owner) entry.disable();
    }

    void clear() {
        for (Entry entry : live) entry.disable();
        live = List.of();
        frame = null;
    }

    @SuppressWarnings("unchecked")
    void create(Menu menu, View row) throws Exception {
        if (Looper.myLooper() != Looper.getMainLooper()) return;
        frame = null;
        List<Entry> entries = live;
        if (entries.isEmpty()) return;
        var stamp = reader.capture(row);
        var epoch = stamp == null ? null : reader.epoch();
        if (epoch == null || !rows.getDeclaringClass().isInstance(menu)) return;
        Object nativeRows = rows.get(menu);
        if (!(nativeRows instanceof ArrayList<?> array)) return;
        List<MenuItem> list = (List<MenuItem>) array;
        int group = list.isEmpty() ? 0 : list.get(0).getGroupId();
        var byId = new HashMap<Integer, WeakReference<Entry>>();
        int frontPosition = 0;
        for (Entry entry : entries) {
            if (!entry.active()) continue;
            int id = nextMenuId();
            if (menu.findItem(id) != null) continue;
            MenuItem item = menu.add(group, id, 0, entry.title);
            if (item == null || item.getItemId() != id) continue;
            Bitmap icon = entry.icon;
            if (icon != null) try { item.setIcon(new PlPlusIcon(icon)); }
            catch (UnsupportedOperationException unsupported) { /* Native text action stays valid. */ }
            if (entry.front) {
                // Reposition only the added native object and preserve all existing row identities.
                for (int index = list.size() - 1; index >= frontPosition; index--) if (list.get(index) == item) {
                    list.remove(index);
                    list.add(frontPosition++, item);
                    break;
                }
            }
            byId.put(id, new WeakReference<>(entry));
        }
        if (!byId.isEmpty() && !live.isEmpty()) frame = new Frame(stamp, epoch, byId);
    }

    private static synchronized int nextMenuId() {
        if (nextId == END_ID) throw new RejectedExecutionException("PL message menu ID space exhausted");
        return nextId++;
    }

    static boolean ownsId(int id) { return id >= FIRST_ID && id < nextId; }

    void click(int id) throws Exception {
        if (Looper.myLooper() != Looper.getMainLooper()) return;
        Frame current = frame;
        if (current == null) return;
        WeakReference<Entry> reference = current.byId().get(id);
        Entry entry = reference == null ? null : reference.get();
        // A late click from an older popup cannot consume the current popup's binding.
        if (entry == null) return;
        frame = null;
        if (!entry.active() || !reader.matches(current.epoch())) return;
        long now = SystemClock.elapsedRealtime();
        if (lastSequence == entry.sequence && now - lastAt < DEDUP_MILLIS) return;
        lastSequence = entry.sequence;
        lastAt = now;
        entry.owner.plMessageMenu(new Selection(reader, current.stamp(), current.epoch(), entry));
    }

    private record Frame(PlMenuMessageReader.Stamp stamp, PlMenuMessageReader.Epoch epoch,
                         Map<Integer, WeakReference<Entry>> byId) { }
    record Selection(PlMenuMessageReader reader, PlMenuMessageReader.Stamp stamp,
                     PlMenuMessageReader.Epoch epoch, Entry entry) { }

    static final class Entry {
        final long sequence;
        final PluginOwner owner;
        final String title;
        final boolean front;
        volatile BshMethod callback;
        volatile Bitmap icon;
        Entry(long sequence, PluginOwner owner, String title, boolean front, BshMethod callback, Bitmap icon) {
            this.sequence = sequence;
            this.owner = owner;
            this.title = title;
            this.front = front;
            this.callback = callback;
            this.icon = icon;
        }
        boolean active() { return callback != null && owner.active(); }
        void disable() { callback = null; icon = null; }
    }

    public static final class Handle {
        private final WeakReference<PluginMenus> manager;
        private final WeakReference<Entry> entry;
        private Handle(PluginMenus manager, Entry entry) {
            this.manager = new WeakReference<>(manager);
            this.entry = new WeakReference<>(entry);
        }
        public boolean isRegistered() {
            Entry value = entry.get();
            return value != null && value.active();
        }
        public void remove() {
            Entry value = entry.get();
            PluginMenus menus = manager.get();
            if (value == null || menus == null || !value.active()) return;
            value.owner.plMainCaller();
            menus.removePl(value);
        }
        public void unregister() { remove(); }
        void remove(PluginOwner caller) {
            Entry value = entry.get();
            if (value != null && value.owner == caller) remove();
        }
    }
}
