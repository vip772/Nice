package com.nice.mm.runtime.host.monet;

import android.content.res.ColorStateList;
import android.graphics.ColorFilter;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.DrawableContainer.DrawableContainerState;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.NinePatchDrawable;
import android.graphics.drawable.StateListDrawable;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.util.function.Consumer;

/** Exact framework background colours; no decoding, global drawable hooks or per-frame allocation. */
final class MonetBackgroundColors {
    private static final int MAX_CHILDREN = 4;
    private static final int FILTER = 1, TINT = 2, MODE = 4;
    private final Access patches, bitmaps, colors, gradients, selectors;
    private final Field patchDensity, bitmapDensity;

    /** Resolve private colour declarations once on the installation worker. Unknown APIs fail closed. */
    MonetBackgroundColors(Consumer<Throwable> errors) {
        patches = resolve("android.graphics.drawable.NinePatchDrawable$NinePatchState", false, errors);
        bitmaps = resolve("android.graphics.drawable.BitmapDrawable$BitmapState", false, errors);
        colors = resolve("android.graphics.drawable.ColorDrawable$ColorState", false, errors);
        gradients = resolve("android.graphics.drawable.GradientDrawable$GradientState", false, errors);
        selectors = resolve("android.graphics.drawable.DrawableContainer$DrawableContainerState", true, errors);
        patchDensity = density(NinePatchDrawable.class, errors);
        bitmapDensity = density(BitmapDrawable.class, errors);
    }

    private static Field field(Class<?> type, String name) throws ReflectiveOperationException {
        Field value = type.getDeclaredField(name);
        value.setAccessible(true);
        return value;
    }

    private static Access resolve(String name, boolean container, Consumer<Throwable> errors) {
        try {
            Class<?> type = Class.forName(name, false, Drawable.class.getClassLoader());
            Field tint = field(type, container ? "mTintList" : "mTint");
            Field mode;
            try { mode = field(type, "mBlendMode"); }
            catch (NoSuchFieldException olderAndroid) { mode = field(type, "mTintMode"); }
            if (tint.getType() != ColorStateList.class || mode.getType().isPrimitive())
                throw new NoSuchFieldException("Framework background tint declaration");
            return new Access(type, tint, mode, container ? field(type, "mColorFilter") : null,
                    container ? field(type, "mHasColorFilter") : null,
                    container ? field(type, "mHasTintList") : null,
                    container ? field(type, "mHasTintMode") : null,
                    name.endsWith("$ColorState") ? field(type, "mBaseColor") : null,
                    name.endsWith("$ColorState") ? field(type, "mUseColor") : null);
        } catch (ReflectiveOperationException | RuntimeException unavailable) {
            errors.accept(unavailable);
            return null;
        }
    }

    private static Field density(Class<?> type, Consumer<Throwable> errors) {
        try {
            Field value = field(type, "mTargetDensity");
            if (value.getType() != int.class) throw new NoSuchFieldException("Framework target density declaration");
            return value;
        } catch (ReflectiveOperationException | RuntimeException unavailable) {
            errors.accept(unavailable);
            return null;
        }
    }

    private Access access(Drawable drawable) {
        Class<?> type = drawable.getClass();
        if (type == NinePatchDrawable.class) return patches;
        if (type == BitmapDrawable.class) return bitmaps;
        if (type == ColorDrawable.class) return colors;
        if (type == GradientDrawable.class) return gradients;
        if (type == StateListDrawable.class) return selectors;
        return null;
    }

    /** NinePatch/DrawableContainer inherit Drawable.getColorFilter(), which always returns null. */
    ColorFilter filter(Drawable drawable) {
        if (drawable == null) return null;
        if (drawable.getClass() == NinePatchDrawable.class) return ((NinePatchDrawable) drawable).getPaint().getColorFilter();
        if (drawable.getClass() == BitmapDrawable.class) return ((BitmapDrawable) drawable).getPaint().getColorFilter();
        Access access = drawable.getClass() == StateListDrawable.class ? selectors : null;
        if (access != null) return (ColorFilter) access.get(access.filter, drawable);
        return drawable.getColorFilter();
    }

    /** Native non-null tint/filter is authoritative, including a non-current selector leaf. */
    boolean nativeColors(Drawable drawable) {
        if (drawable == null) return false;
        Access access = access(drawable);
        if (access == null) return supported(drawable) || drawable.getColorFilter() != null;
        if (filter(drawable) != null || access.get(access.tint, drawable) != null) return true;
        if (drawable.getClass() != StateListDrawable.class) return false;
        DrawableContainerState state = selector(drawable);
        if (state == null || state.getChildCount() < 1 || state.getChildCount() > MAX_CHILDREN) return true;
        for (int i = 0; i < state.getChildCount(); i++) {
            Drawable child = state.getChild(i);
            if (child == null || child.getClass() != NinePatchDrawable.class && child.getClass() != BitmapDrawable.class
                    || nativeColors(child)) return true;
        }
        return false;
    }

    private static boolean supported(Drawable drawable) {
        Class<?> type = drawable.getClass();
        return type == NinePatchDrawable.class || type == BitmapDrawable.class || type == ColorDrawable.class
                || type == GradientDrawable.class || type == StateListDrawable.class;
    }

    private static DrawableContainerState selector(Drawable drawable) {
        return drawable.getConstantState() instanceof DrawableContainerState state ? state : null;
    }

    /** Capture the isolated copy BEFORE recolouring. At most root + four exact framework leaves. */
    Journal capture(Drawable root) {
        Access access = access(root);
        if (access == null) return null;
        int count = 0;
        DrawableContainerState state = null;
        if (root.getClass() == StateListDrawable.class) {
            state = selector(root);
            if (state == null || (count = state.getChildCount()) < 1 || count > MAX_CHILDREN) return null;
        }
        Node[] nodes = new Node[count + 1];
        nodes[0] = new Node(root, access, filter(root));
        for (int i = 0; i < count; i++) {
            Drawable child = state.getChild(i);
            Access leaf = child == null ? null : access(child);
            if (leaf == null || child.getClass() != NinePatchDrawable.class && child.getClass() != BitmapDrawable.class) return null;
            nodes[i + 1] = new Node(child, leaf, filter(child));
        }
        return new Journal(nodes);
    }

    /** Write every proved leaf: a container's previous clearColorFilter can suppress tint at state entry. */
    static void tint(Drawable drawable, ColorStateList colors) {
        drawable.setTintList(colors);
        if (drawable.getClass() == StateListDrawable.class) {
            DrawableContainerState state = selector(drawable);
            for (int i = 0; i < state.getChildCount(); i++) state.getChild(i).setTintList(colors);
        }
    }

    void copyDensity(Drawable copy, Drawable current) {
        try {
            if (copy.getClass() == NinePatchDrawable.class && patchDensity != null)
                ((NinePatchDrawable) copy).setTargetDensity(patchDensity.getInt(current));
            else if (copy.getClass() == BitmapDrawable.class && bitmapDensity != null)
                ((BitmapDrawable) copy).setTargetDensity(bitmapDensity.getInt(current));
        } catch (IllegalAccessException inaccessible) { throw new IllegalStateException("Framework background density", inaccessible); }
    }

    /** ColorDrawable.setColor would turn the effective use alpha into a new base alpha. */
    void fill(ColorDrawable drawable, int color) {
        if (colors == null) throw new IllegalStateException("Framework ColorDrawable declarations unavailable");
        colors.rgb(drawable, color);
        drawable.invalidateSelf();
    }

    private static final class Access {
        final Class<?> type;
        final Field tint, mode, filter, hasFilter, hasTint, hasMode, baseColor, useColor;
        Access(Class<?> type, Field tint, Field mode, Field filter, Field hasFilter, Field hasTint, Field hasMode,
               Field baseColor, Field useColor) {
            this.type = type; this.tint = tint; this.mode = mode; this.filter = filter;
            this.hasFilter = hasFilter; this.hasTint = hasTint; this.hasMode = hasMode;
            this.baseColor = baseColor; this.useColor = useColor;
            if (baseColor != null && (baseColor.getType() != int.class || useColor.getType() != int.class))
                throw new IllegalArgumentException("Framework ColorDrawable colour declarations");
            if (filter != null && (filter.getType() != ColorFilter.class || hasFilter.getType() != boolean.class
                    || hasTint.getType() != boolean.class || hasMode.getType() != boolean.class))
                throw new IllegalArgumentException("Framework container colour declarations");
        }
        private Object state(Drawable drawable) {
            Object state = drawable.getConstantState();
            if (!type.isInstance(state)) throw new IllegalStateException("Framework background state identity");
            return state;
        }
        Object get(Field field, Drawable drawable) {
            if (field == null) return null;
            try { return field.get(state(drawable)); }
            catch (IllegalAccessException inaccessible) { throw new IllegalStateException("Framework background colour", inaccessible); }
        }
        int flags(Drawable drawable) {
            if (hasFilter == null) return 0;
            Object state = state(drawable);
            try { return (hasFilter.getBoolean(state) ? FILTER : 0) | (hasTint.getBoolean(state) ? TINT : 0)
                    | (hasMode.getBoolean(state) ? MODE : 0); }
            catch (IllegalAccessException inaccessible) { throw new IllegalStateException("Framework background flags", inaccessible); }
        }
        boolean baseMatches(Drawable drawable, Object expected) {
            if (baseColor == null) return true;
            try { return expected instanceof Integer color && (baseColor.getInt(state(drawable)) & 0xffffff) == (color & 0xffffff); }
            catch (IllegalAccessException inaccessible) { throw new IllegalStateException("Framework background base colour", inaccessible); }
        }
        void rgb(Drawable drawable, int color) {
            Object state = state(drawable);
            try {
                baseColor.setInt(state, (baseColor.getInt(state) & 0xff000000) | (color & 0xffffff));
                useColor.setInt(state, (useColor.getInt(state) & 0xff000000) | (color & 0xffffff));
            } catch (IllegalAccessException inaccessible) { throw new IllegalStateException("Framework background fill", inaccessible); }
        }
        void set(Field field, Drawable drawable, Object value, Field flag, boolean enabled) {
            Object state = state(drawable);
            try {
                field.set(state, value);
                if (flag != null) flag.setBoolean(state, enabled);
            } catch (IllegalAccessException inaccessible) { throw new IllegalStateException("Framework background restore", inaccessible); }
        }
    }

    /** No copied state/spec arrays. Five nodes, weak leaves and one shared <=4-state target fit 1024 bytes. */
    private static final class Node {
        final WeakReference<Drawable> leaf;
        final Access access;
        final Object originalTint, originalMode, originalFill;
        final ColorFilter originalFilter;
        final int originalFlags;
        Object appliedTint, appliedMode, appliedFill;
        ColorFilter appliedFilter;
        int appliedFlags;
        Node(Drawable drawable, Access access, ColorFilter filter) {
            leaf = new WeakReference<>(drawable); this.access = access;
            originalTint = access.get(access.tint, drawable); originalMode = access.get(access.mode, drawable);
            originalFilter = filter; originalFlags = access.flags(drawable); originalFill = fill(drawable);
        }
        private static Object fill(Drawable drawable) {
            if (drawable.getClass() == ColorDrawable.class) return ((ColorDrawable) drawable).getColor();
            if (drawable.getClass() == GradientDrawable.class) return ((GradientDrawable) drawable).getColor();
            return null;
        }
        private static boolean sameFill(Object first, Object second) {
            return first instanceof Integer a && second instanceof Integer b ? (a & 0xffffff) == (b & 0xffffff) : first == second;
        }
        private static boolean matchesFill(Drawable drawable, Object expected) {
            if (drawable.getClass() == ColorDrawable.class)
                return expected instanceof Integer color && (((ColorDrawable) drawable).getColor() & 0xffffff) == (color & 0xffffff);
            return fill(drawable) == expected;
        }
        void seal(MonetBackgroundColors owner, Drawable drawable) {
            appliedTint = access.get(access.tint, drawable); appliedMode = access.get(access.mode, drawable);
            appliedFilter = owner.filter(drawable); appliedFlags = access.flags(drawable); appliedFill = fill(drawable);
        }
        boolean matches(MonetBackgroundColors owner, Drawable drawable) {
            return leaf.get() == drawable && access.get(access.tint, drawable) == appliedTint
                    && access.get(access.mode, drawable) == appliedMode && owner.filter(drawable) == appliedFilter
                    && access.flags(drawable) == appliedFlags && matchesFill(drawable, appliedFill)
                    && access.baseMatches(drawable, appliedFill);
        }
        void restore(MonetBackgroundColors owner, Drawable drawable) {
            if (leaf.get() != drawable) return;
            // Parent field writes must not overwrite a current child's independent native colour.
            if (originalTint != appliedTint && access.get(access.tint, drawable) == appliedTint
                    && (access.flags(drawable) & TINT) == (appliedFlags & TINT)) {
                if (access.hasTint == null) drawable.setTintList((ColorStateList) originalTint);
                else access.set(access.tint, drawable, originalTint, access.hasTint, (originalFlags & TINT) != 0);
            }
            if (originalMode != appliedMode && access.get(access.mode, drawable) == appliedMode)
                access.set(access.mode, drawable, originalMode, access.hasMode, (originalFlags & MODE) != 0);
            if (originalFilter != appliedFilter && owner.filter(drawable) == appliedFilter) {
                if (access.hasFilter == null) drawable.setColorFilter(originalFilter);
                else access.set(access.filter, drawable, originalFilter, access.hasFilter, (originalFlags & FILTER) != 0);
            }
            if (!sameFill(originalFill, appliedFill) && matchesFill(drawable, appliedFill)
                    && access.baseMatches(drawable, appliedFill)) {
                if (drawable.getClass() == ColorDrawable.class) access.rgb(drawable, (Integer) originalFill);
                else if (drawable.getClass() == GradientDrawable.class) ((GradientDrawable) drawable).setColor((ColorStateList) originalFill);
            }
        }
    }

    final class Journal {
        private final Node[] nodes;
        private boolean sealed;
        Journal(Node[] nodes) { this.nodes = nodes; }
        private Drawable resolve(Drawable root, int index) {
            if (index == 0) return root;
            DrawableContainerState state = selector(root);
            return state != null && state.getChildCount() == nodes.length - 1 ? state.getChild(index - 1) : null;
        }
        void seal(Drawable root) {
            for (int i = 0; i < nodes.length; i++) {
                Drawable leaf = resolve(root, i);
                if (leaf == null || nodes[i].leaf.get() != leaf) throw new IllegalStateException("Framework background changed during tint");
                nodes[i].seal(MonetBackgroundColors.this, leaf);
            }
            sealed = true;
        }
        boolean matches(Drawable root) {
            if (!sealed) return false;
            for (int i = 0; i < nodes.length; i++) {
                Drawable leaf = resolve(root, i);
                if (leaf == null || !nodes[i].matches(MonetBackgroundColors.this, leaf)) return false;
            }
            return true;
        }
        void restore(Drawable root) {
            if (!sealed || nodes[0].leaf.get() != root) return;
            RuntimeException failure = null;
            // Exact weak leaves are restored even when moved/detached, never a replacement node.
            for (int i = nodes.length - 1; i >= 0; i--) {
                Drawable leaf = nodes[i].leaf.get();
                if (leaf == null) continue;
                try { nodes[i].restore(MonetBackgroundColors.this, leaf); leaf.invalidateSelf(); }
                catch (RuntimeException error) {
                    if (failure == null) failure = error;
                    else if (failure != error) failure.addSuppressed(error);
                }
            }
            if (failure != null) throw failure;
        }
    }
}
