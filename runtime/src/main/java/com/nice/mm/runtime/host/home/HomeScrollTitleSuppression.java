package com.nice.mm.runtime.host.home;

import android.os.Looper;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.RelativeLayout;
import com.nice.mm.core.feature.FeatureInvocation;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.WeakHashMap;
import java.util.concurrent.RejectedExecutionException;

/** Shared, main-thread ownership of the verified TaskBar duplicate title row. */
public final class HomeScrollTitleSuppression {
    private static final int TITLE_ID = 0x7f0a1620;
    private static final int BOTTOM_HOST_ID = 0x7f0a047a;
    private static final int TITLE_ID_8080 = 0x7f0a163a;
    private static final int BOTTOM_HOST_ID_8080 = 0x7f0a046e;
    private static final int MAX_ROWS = 4;
    private static final int MAX_LEASES_PER_OWNER = 4;
    private static final WeakHashMap<View, Entry> ENTRIES = new WeakHashMap<>();
    private static final int[] LEASE_COUNTS = new int[Owner.values().length];

    public enum Owner { SIDE_PANEL, PINNED_GROUPS }

    /** Resolve the selected build's exact field and layout contract on the install worker. */
    public static final class Contract {
        private final Class<?> taskBar;
        private final Field wrapper;
        private final Field title;
        private final int titleId, bottomHostId;

        public Contract(ClassLoader loader) throws ReflectiveOperationException {
            this(loader, false);
        }

        public Contract(ClassLoader loader, boolean modern) throws ReflectiveOperationException {
            titleId = modern ? TITLE_ID_8080 : TITLE_ID;
            bottomHostId = modern ? BOTTOM_HOST_ID_8080 : BOTTOM_HOST_ID;
            taskBar = Class.forName("com.tencent.mm.plugin.taskbar.ui.TaskBarContainer", false, loader);
            wrapper = exactField(taskBar, "o", View.class);
            title = exactField(taskBar, "p", View.class);
        }

        public Field listTaskBarField(Class<?> list, String name) throws ReflectiveOperationException {
            Class<?> taskBarInterface = Class.forName(
                    "com.tencent.mm.plugin.taskbar.ui.s", false, taskBar.getClassLoader());
            if (!taskBarInterface.isAssignableFrom(taskBar)) {
                throw new NoSuchFieldException("Unsupported TaskBar interface");
            }
            return exactField(list, name, taskBarInterface);
        }

        public boolean isTaskBar(Object view) {
            return view != null && view.getClass() == taskBar;
        }

        public View row(Object view) throws IllegalAccessException {
            if (!isTaskBar(view)) return null;
            View copy = (View) title.get(view);
            View outer = (View) wrapper.get(view);
            if (!isTitle(copy, titleId) || outer == null || outer.getClass() != FrameLayout.class
                    || copy.getParent() != outer
                    || !(outer.getParent() instanceof FrameLayout bottomHost)
                    || bottomHost.getId() != bottomHostId
                    || !(bottomHost.getParent() instanceof RelativeLayout layout)
                    || layout.getParent() != view) return null;
            return copy;
        }

        public Lease acquire(View row, Owner owner) {
            return HomeScrollTitleSuppression.acquire(row, owner, titleId);
        }

        private static Field exactField(Class<?> owner, String name, Class<?> type)
                throws NoSuchFieldException {
            Field field = owner.getDeclaredField(name);
            if (Modifier.isStatic(field.getModifiers()) || field.getType() != type) {
                throw new NoSuchFieldException("Unsupported TaskBar field");
            }
            field.setAccessible(true);
            return field;
        }
    }

    private static final class Entry {
        final WeakReference<View> view;
        int claims, requested, writingDepth, nativeCallDepth;
        boolean applied;
        Entry(View view) { this.view = new WeakReference<>(view); requested = view.getVisibility(); }
    }

    private HomeScrollTitleSuppression() { }

    private static boolean isTitle(View row, int titleId) {
        return row != null && row.getClass() == RelativeLayout.class && row.getId() == titleId;
    }

    /** Register before the first fallible write. The caller retains the lease until close succeeds. */
    public static Lease acquire(View row, Owner owner) {
        return acquire(row, owner, TITLE_ID);
    }

    private static Lease acquire(View row, Owner owner, int titleId) {
        requireMain();
        if (!isTitle(row, titleId) || owner == null)
            throw new IllegalArgumentException("Unsupported home scroll title");
        if (LEASE_COUNTS[owner.ordinal()] >= MAX_LEASES_PER_OWNER)
            throw new RejectedExecutionException("Home scroll title owner capacity");
        Entry entry = ENTRIES.get(row);
        if (entry == null) {
            if (ENTRIES.size() >= MAX_ROWS) throw new RejectedExecutionException("Home scroll title row capacity");
            entry = new Entry(row);
            ENTRIES.put(row, entry);
        }
        Lease lease = new Lease(entry, owner);
        entry.claims++;
        LEASE_COUNTS[owner.ordinal()]++;
        return lease;
    }

    public static final class Lease implements AutoCloseable {
        private final Entry entry;
        private final Owner owner;
        private boolean closed;
        private Lease(Entry entry, Owner owner) { this.entry = entry; this.owner = owner; }

        public void ensure() {
            requireMain();
            if (!closed) hide(entry);
        }

        public View row() {
            return entry.view.get();
        }

        @Override public void close() {
            requireMain();
            if (closed) return;
            View view = entry.view.get();
            if (entry.claims == 1) {
                // Keep the claim on failure, including a setter that writes then throws. A retry
                // may then finish bookkeeping without overwriting a later host/owner write.
                if (view != null && entry.applied && view.getVisibility() == View.GONE) {
                    entry.writingDepth++;
                    try { view.setVisibility(entry.requested); }
                    finally { entry.writingDepth--; }
                }
            } else hide(entry); // Another owner still requires the row hidden.
            entry.claims--;
            LEASE_COUNTS[owner.ordinal()]--;
            closed = true;
            if (entry.claims == 0 && view != null) ENTRIES.remove(view, entry);
        }
    }

    private static void hide(Entry entry) {
        View view = entry.view.get();
        if (view == null) return;
        if (view.getVisibility() != View.GONE) {
            entry.writingDepth++;
            try { view.setVisibility(View.GONE); }
            finally {
                entry.writingDepth--;
                entry.applied = view.getVisibility() == View.GONE;
            }
        } else entry.applied = true;
    }

    /** Both reviewed feature wrappers use this same entry, so mapped GONE is never a new baseline. */
    public static Object intercept(FeatureInvocation call) throws Throwable {
        if (Looper.myLooper() != Looper.getMainLooper() || !(call.receiver() instanceof View view))
            return call.proceed();
        int id = view.getId();
        if (id != TITLE_ID && id != TITLE_ID_8080) return call.proceed();
        Entry entry = ENTRIES.get(view);
        if (entry == null || entry.claims == 0 || entry.writingDepth != 0) return call.proceed();
        boolean outer = entry.nativeCallDepth++ == 0;
        int requested = (Integer) call.argument(0);
        try {
            call.argument(0, View.GONE);
            Object result = call.proceed();
            if (outer) entry.requested = requested;
            return result;
        } finally {
            entry.nativeCallDepth--;
            entry.applied = view.getVisibility() == View.GONE;
        }
    }

    private static void requireMain() {
        if (Looper.myLooper() != Looper.getMainLooper())
            throw new IllegalStateException("Home scroll title requires main thread");
    }
}
