package com.nice.mm.runtime.host.homebar;

import android.app.Activity;
import android.graphics.Bitmap;
import android.view.View;
import com.nice.mm.core.lifecycle.DeferredCleanup;
import java.util.List;
import java.util.Map;

/** Android-only port between the owned host session and the app's Compose renderer. */
public interface HomeBarUi extends DeferredCleanup {
    int CREATED = 1;
    int STARTED = 2;
    int RESUMED = 3;

    record Configuration(boolean floating, boolean autoHide, boolean backdrop,
                         boolean finderBadge, boolean hideLabels, boolean nativeIcons,
                         int blurRadius, int scalePercent,
                         List<String> labels, List<String> iconReferences) {
        public Configuration {
            labels = normalize(labels, "labels");
            iconReferences = normalize(iconReferences, "iconReferences");
        }
        /** Compatibility constructor for existing fixtures and callers. */
        public Configuration(boolean floating, boolean autoHide, boolean backdrop,
                             boolean finderBadge, boolean hideLabels, boolean nativeIcons,
                             int blurRadius, int scalePercent) {
            this(floating, autoHide, backdrop, finderBadge, hideLabels, nativeIcons,
                    blurRadius, scalePercent, List.of(), List.of());
        }
        private static List<String> normalize(List<String> values, String name) {
            if (values == null || values.isEmpty()) return List.of();
            if (values.size() != 4) throw new IllegalArgumentException(name + " must have four slots");
            return List.copyOf(values);
        }
        public String label(int logicalIndex, String fallback) {
            return labels.isEmpty() ? fallback : labels.get(logicalIndex);
        }
        public String iconReference(int logicalIndex) {
            return iconReferences.isEmpty() ? "" : iconReferences.get(logicalIndex);
        }
    }

    /** A decoded custom icon plus its central graphics reservation, transferred to the UI owner. */
    final class IconBitmap implements AutoCloseable {
        private final Bitmap bitmap;
        private final AutoCloseable reservation;
        private boolean complete;
        public IconBitmap(Bitmap bitmap, AutoCloseable reservation) {
            this.bitmap = java.util.Objects.requireNonNull(bitmap);
            this.reservation = java.util.Objects.requireNonNull(reservation);
        }
        public Bitmap bitmap() { return bitmap; }
        public AutoCloseable reservation() { return reservation; }
        @Override public synchronized void close() throws Exception {
            if (complete) return;
            // Keep the central reservation charged until both bitmap disposal and lease close succeed.
            if (!bitmap.isRecycled()) bitmap.recycle();
            reservation.close();
            complete = true;
        }
    }

    static void releaseIcons(Map<String, IconBitmap> icons) {
        Throwable failure = null;
        for (IconBitmap icon : icons.values()) {
            try { icon.close(); }
            catch (Throwable problem) { if (failure == null) failure = problem; else failure.addSuppressed(problem); }
        }
        if (failure instanceof RuntimeException runtime) throw runtime;
        if (failure instanceof Error error) throw error;
        if (failure != null) throw new IllegalStateException(failure);
    }

    record Tab(int logicalIndex, String label, View nativeIcon) { }

    record State(int selectedIndex, int targetIndex, float scrollOffset,
                 int unread, int contactUnread, int finderUnread, boolean finderDot,
                 boolean recentHidden, boolean scrollHidden) { }

    /** All callbacks belong to one generation; resource reservations precede allocation. */
    interface Callbacks {
        boolean active();
        void select(int pagerIndex);
        void tapSelected(int pagerIndex);
        boolean longPress(int pagerIndex);
        AutoCloseable reserve(long bytes) throws Exception;
        void failure(Throwable failure);
        /** Engine jobs have actually terminated. May arrive on any thread or during close;
         * coalesce a main-thread cleanup retry rather than reentering renderer.close(). */
        default void cleanupReady() { }
    }

    /** The source outgrew its admitted viewport; re-admit only after the old renderer is released. */
    final class SourceViewportChanged extends java.util.concurrent.RejectedExecutionException {
        private static final long serialVersionUID = 1L;
        public SourceViewportChanged() { super("Home bar source viewport changed"); }
    }

    /** Retire this window after its current draw, without an automatic reinstall loop. */
    final class RenderingFailure extends RuntimeException {
        private static final long serialVersionUID = 1L;
        public RenderingFailure(RuntimeException cause) {
            super("Home bar rendering failed", cause);
        }
    }

    /** A partially created renderer remains reachable until its actual disposal succeeds. */
    final class CreationFailure extends Exception {
        private static final long serialVersionUID = 1L;
        private final HomeBarUi pendingRenderer;
        public CreationFailure(Throwable cause, HomeBarUi pendingRenderer) {
            super("Home bar renderer initialization failed", cause);
            this.pendingRenderer = java.util.Objects.requireNonNull(pendingRenderer);
        }
        public HomeBarUi pendingRenderer() { return pendingRenderer; }
    }

    View view();
    /** Called on main after parent attachment; implementations may establish and validate composition. */
    default void mounted() { }
    void configure(Configuration configuration);
    default void updateIcons(Map<String, IconBitmap> icons) { releaseIcons(icons); }
    void update(State state);
    void lifecycle(int state);

    /** Resolves only the app's host renderer, without linking runtime to Compose or settings UI. */
    static HomeBarUi create(Activity activity, View pager, List<Tab> tabs,
                            Configuration configuration, State state, Callbacks callbacks) throws Exception {
        try {
            Class<?> factory = Class.forName("com.nice.mm.host.homebar.ComposeHomeBar", true,
                    HomeBarUi.class.getClassLoader());
            return (HomeBarUi) factory.getMethod("create", Activity.class, View.class, List.class,
                    Configuration.class, State.class, Callbacks.class)
                    .invoke(null, activity, pager, tabs, configuration, state, callbacks);
        } catch (java.lang.reflect.InvocationTargetException failure) {
            Throwable cause = failure.getCause();
            if (cause instanceof Error error) throw error;
            if (cause instanceof Exception exception) throw exception;
            throw failure;
        }
    }
}
