package com.nice.mm.runtime.host.monet;

import android.content.res.ColorStateList;
import android.graphics.ColorFilter;
import android.graphics.Rect;
import android.graphics.drawable.AnimationDrawable;
import android.graphics.drawable.AnimatedStateListDrawable;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ClipDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.DrawableContainer;
import android.graphics.drawable.DrawableWrapper;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.RotateDrawable;
import android.graphics.drawable.ScaleDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Build;

import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.IdentityHashMap;

/** Main-thread-only, color-only adapter for explicitly supported framework drawables. */
final class MonetDrawableTheme {
    private static final int MAX_DEPTH = 8;
    private static final int MAX_NODES = 64;
    private static final int MAX_CHILDREN = 16;
    private static final int MAX_STATES = 16;
    private static final int MAX_STATE_TERMS = 64;
    private static final int MAX_ENTRIES = 2 * MAX_NODES;
    private static final int MAX_PLAN_BYTES = 192 * 1024;
    private static final int RGB = 0x00ffffff;
    private static final int ALPHA = 0xff000000;
    private static final Limit LIMIT = new Limit();

    private final Access access = new Access();

    interface Mapper {
        int map(int color);
        ColorStateList map(ColorStateList colors);
        default ColorStateList stroke(ColorStateList colors) { return map(colors); }
        default ColorStateList ripple(ColorStateList colors) { return map(colors); }
    }

    /** A null plan leaves previous ownership unchanged. Apply only after reserving weight. */
    Plan plan(Drawable root, Mapper mapper, Journal previous) {
        if (root == null || kind(root) == Kind.OPAQUE || previous != null && previous.closed) return null;
        try {
            if (previous == null && kind(root) == Kind.COLOR) return planColor((ColorDrawable) root, mapper);
            Scan scan = new Scan(mapper, previous != null && previous.isFor(root) ? previous : null);
            scan.visit(root, null, 0L, 0);
            if (scan.writes.isEmpty()) return null;
            // Each accepted rewrite isolates any ConstantState exported since the prior write,
            // including a host-inserted, already-mutated shared child.
            Snapshot.capture(access, root, 0, new IdentityHashMap<>());
            Journal journal = new Journal(access, root, scan.entries.toArray(new Entry[0]));
            Plan candidate = new Plan(journal, scan.writes.toArray(new Write[0]));
            return candidate.weight() <= MAX_PLAN_BYTES ? candidate : null;
        } catch (Limit limit) {
            return null;
        }
    }

    private Plan planColor(ColorDrawable drawable, Mapper mapper) {
        Value original = access.read(drawable, Property.COLOR);
        if (original == null || drawable.getColorFilter() != null) return null;
        Value target = original.map(access, mapper);
        if (target.same(original)) return null;
        if (drawable.getState().length > MAX_STATE_TERMS) return null;
        Entry entry = new Entry(new WeakReference<>(drawable), 0L, 0, Property.COLOR, original, null);
        entry.targetBytes = target.bytes();
        return new Plan(new Journal(access, drawable, new Entry[]{entry}),
                new Write[]{new Write(entry, original, target)});
    }

    /** Original color of an unambiguous flat fill, if one is present. */
    Integer sourceColor(Drawable root) {
        try {
            return representative(access, root, null, 0);
        } catch (Limit limit) {
            return null;
        }
    }

    static final class Plan {
        private final Journal journal;
        private final Write[] writes;
        private final int weight;
        private boolean started;

        private Plan(Journal journal, Write[] writes) {
            this.journal = journal;
            this.writes = writes;
            int bytes = journal.retainedBytes() + 128;
            for (Write write : writes) bytes += 64 + write.expected.bytes();
            weight = bytes;
        }

        int weight() { return weight; }
        Journal journal() { return journal; }

        /** Publish journal() before calling. A throwing setter may already have changed its leaf. */
        void apply() {
            if (started || journal.closed) return;
            started = true;
            Drawable root = journal.root.get();
            if (root == null) return;
            Access access = journal.access;
            Snapshot before = null;
            {
                for (Write write : writes) {
                    Entry entry = write.entry;
                    Drawable leaf = entry.leaf.get();
                    if (leaf == null || resolve(access, root, entry.path, entry.depth) != leaf
                            || !access.matches(leaf, entry.property, write.expected)) return;
                }
                try {
                    before = Snapshot.capture(access, root, 0, new IdentityHashMap<>());
                } catch (Limit incompatible) {
                    return;
                }
                // Root COW is required: an already exported Layer/Selector ConstantState
                // can manufacture future children by querying the old live child objects.
                before.prepare(access);
                if (root.mutate() != root) return;
                // COW can replace a leaf before any later geometry restoration throws. Move
                // every carried colour journal to its proven replacement first.
                for (Entry entry : journal.entries) {
                    Snapshot prior = before.at(entry.path, entry.depth);
                    Drawable leaf = resolve(access, root, entry.path, entry.depth);
                    if (prior != null && prior.drawable == entry.leaf.get() && leaf != null
                            && leaf.getClass() == prior.drawable.getClass()) entry.leaf = new WeakReference<>(leaf);
                }
                if (!before.transfer(access, root)) return;
            }
            for (Write write : writes) {
                if (journal.closed) return;
                Entry entry = write.entry;
                Drawable leaf = resolve(access, root, entry.path, entry.depth);
                if (leaf == null || (before == null && leaf != entry.leaf.get())
                        || !access.matches(leaf, entry.property, write.expected)) continue;
                if (before != null) {
                    Snapshot prior = before.at(entry.path, entry.depth);
                    if (prior == null || !prior.isolateLeaf(access, leaf)) continue;
                    entry.leaf = new WeakReference<>(leaf);
                } else if (entry.property != Property.RIPPLE && leaf.mutate() != leaf) continue;
                if (!access.matches(leaf, entry.property, write.expected)) continue;
                entry.priorApplied = entry.applied;
                entry.applied = write.target;
                access.write(leaf, entry.property, write.target);
                entry.priorApplied = null;
                if (entry.applied == write.target && write.target.same(entry.original)) entry.applied = null;
            }
        }
    }

    static final class Journal {
        private final Access access;
        private final WeakReference<Drawable> root;
        private final Entry[] entries;
        private final int retainedBytes;
        private boolean closed;

        private Journal(Access access, Drawable root, Entry[] entries) {
            this.access = access;
            this.root = new WeakReference<>(root);
            this.entries = entries;
            int bytes = 256;
            for (Entry entry : entries) bytes += entry.reservedBytes();
            retainedBytes = bytes;
        }

        boolean isFor(Drawable candidate) { return candidate != null && root.get() == candidate; }
        boolean restoring() { return closed; }
        int retainedBytes() { return retainedBytes; }

        boolean stillApplied() {
            Drawable drawable = root.get();
            if (drawable == null) return false;
            boolean any = false;
            for (Entry entry : entries) {
                if (!entry.active()) continue;
                Drawable leaf = entry.leaf.get();
                if (leaf == null || resolve(access, drawable, entry.path, entry.depth) != leaf
                        || !entry.owns(access, leaf)) return false;
                any = true;
            }
            return any;
        }

        Integer sourceColor() {
            try {
                return representative(access, root.get(), this, 0);
            } catch (Limit limit) {
                return null;
            }
        }

        /** Restore independently on the exact weak leaf, even if a layer moved or detached. */
        void restore() {
            closed = true;
            RuntimeException failure = null;
            for (Entry entry : entries) {
                if (!entry.active()) continue;
                try {
                    Drawable leaf = entry.leaf.get();
                    if (leaf != null) {
                        // A previous setter can restore the colour before its native invalidation
                        // throws. Retrying the redraw is still required before ownership can retire.
                        if (entry.pendingInvalidation) leaf.invalidateSelf();
                        if (entry.property == Property.STOPS) {
                            Stops live = access.readStops(leaf);
                            Stops restore = restoreStops((Stops) entry.original, (Stops) entry.applied,
                                    (Stops) entry.priorApplied, live);
                            if (restore != null) access.write(leaf, entry.property, restore);
                        } else if (entry.owns(access, leaf)) access.write(leaf, entry.property, entry.original);
                    }
                    entry.applied = null;
                    entry.priorApplied = null;
                    entry.pendingInvalidation = false;
                } catch (Limit oversizedNativeValue) {
                    entry.applied = null;
                    entry.priorApplied = null;
                    entry.pendingInvalidation = false;
                } catch (RuntimeException error) {
                    entry.pendingInvalidation = true;
                    if (failure == null) failure = error;
                    else if (failure != error) failure.addSuppressed(error);
                }
            }
            if (failure != null) throw failure;
        }
    }

    private enum Kind { COLOR, SHAPE, LAYERS, RIPPLE, SELECTOR, WRAPPER, ANIMATION, OPAQUE }
    private enum Property { COLOR, FILL, STOPS, STROKE, RIPPLE }

    private static Kind kind(Drawable drawable) {
        Class<?> type = drawable.getClass();
        if (type == ColorDrawable.class) return Kind.COLOR;
        if (type == GradientDrawable.class) return Kind.SHAPE;
        if (type == AnimationDrawable.class) return Kind.ANIMATION;
        if (type == LayerDrawable.class) return Kind.LAYERS;
        if (type == RippleDrawable.class) return Kind.RIPPLE;
        if (type == StateListDrawable.class || type == AnimatedStateListDrawable.class) return Kind.SELECTOR;
        if (type == InsetDrawable.class || type == ScaleDrawable.class
                || type == ClipDrawable.class || type == RotateDrawable.class) return Kind.WRAPPER;
        return Kind.OPAQUE;
    }

    private static int count(Access access, Drawable parent, Kind kind) {
        return switch (kind) {
            case LAYERS, RIPPLE -> ((LayerDrawable) parent).getNumberOfLayers();
            case WRAPPER -> 1;
            case ANIMATION -> ((AnimationDrawable) parent).getNumberOfFrames();
            case SELECTOR -> {
                if (Build.VERSION.SDK_INT >= 29) yield ((StateListDrawable) parent).getStateCount();
                DrawableContainer.DrawableContainerState state = access.selector(parent);
                yield state == null ? 0 : state.getChildCount();
            }
            default -> 0;
        };
    }

    private static Drawable child(Access access, Drawable parent, Kind kind, int index) {
        if (kind == Kind.RIPPLE && ((RippleDrawable) parent).getId(index) == android.R.id.mask) return null;
        Drawable result = rawChild(access, parent, kind, index);
        if (kind == Kind.RIPPLE && result == ((RippleDrawable) parent).findDrawableByLayerId(android.R.id.mask))
            return null;
        // A stock container installs itself as its children's callback. Avoid mutating a Drawable
        // whose actual owner is elsewhere, even if a reference to it is in this graph.
        return result != null && result.getCallback() == parent ? result : null;
    }

    private static Drawable rawChild(Access access, Drawable parent, Kind kind, int index) {
        return switch (kind) {
            case LAYERS, RIPPLE -> ((LayerDrawable) parent).getDrawable(index);
            case WRAPPER -> ((DrawableWrapper) parent).getDrawable();
            case ANIMATION -> ((AnimationDrawable) parent).getFrame(index);
            case SELECTOR -> {
                if (Build.VERSION.SDK_INT >= 29) yield ((StateListDrawable) parent).getStateDrawable(index);
                DrawableContainer.DrawableContainerState state = access.selector(parent);
                yield state == null ? null : state.getChild(index);
            }
            default -> null;
        };
    }

    private static Drawable resolve(Access access, Drawable root, long path, int depth) {
        Drawable drawable = root;
        for (int level = 0; level < depth && drawable != null; level++) {
            int index = (int) (path >>> (4 * level) & 15);
            Kind kind = kind(drawable);
            int total = count(access, drawable, kind);
            if (total > MAX_CHILDREN || index >= total) return null;
            drawable = child(access, drawable, kind, index);
        }
        return drawable;
    }

    private static Integer representative(Access access, Drawable drawable, Journal journal, int depth) {
        if (drawable == null || depth > MAX_DEPTH) return null;
        Kind kind = kind(drawable);
        if (kind == Kind.OPAQUE || kind == Kind.ANIMATION || drawable.getColorFilter() != null) return null;
        if (kind == Kind.COLOR || kind == Kind.SHAPE) {
            Property property = kind == Kind.COLOR ? Property.COLOR : Property.FILL;
            Value original = null;
            if (journal != null) {
                for (Entry entry : journal.entries) {
                    if (entry.property == property && entry.leaf.get() == drawable && entry.owns(access, drawable)) {
                        original = entry.original;
                        break;
                    }
                }
            }
            if (kind == Kind.COLOR) {
                return original == null ? ((ColorDrawable) drawable).getColor()
                        : (((ColorDrawable) drawable).getColor() & ALPHA) | (((Solid) original).color & RGB);
            }
            if (original instanceof Palette palette) return palette.colorForState(drawable.getState());
            ColorStateList fill = ((GradientDrawable) drawable).getColor();
            return fill == null ? null : fill.getColorForState(drawable.getState(), fill.getDefaultColor());
        }
        int total = count(access, drawable, kind);
        if (total == 0 || total > MAX_CHILDREN) return null;
        if (kind == Kind.SELECTOR) {
            Drawable current = drawable.getCurrent();
            if (current == drawable || current == null || current.getCallback() != drawable) return null;
            return representative(access, current, journal, depth + 1);
        }
        Drawable only = null;
        for (int index = 0; index < total; index++) {
            Drawable candidate = child(access, drawable, kind, index);
            if (candidate == null) continue;
            if (only != null) return null;
            only = candidate;
        }
        return representative(access, only, journal, depth + 1);
    }

    private final class Scan {
        final Mapper mapper;
        final ArrayList<Entry> entries = new ArrayList<>();
        final ArrayList<Write> writes = new ArrayList<>();
        final IdentityHashMap<Drawable, Boolean> seen = new IdentityHashMap<>();
        final IdentityHashMap<Drawable, ArrayList<Entry>> carried = new IdentityHashMap<>();
        int reservedBytes = 384;

        void reserve(int bytes) {
            if (bytes > MAX_PLAN_BYTES - reservedBytes) throw LIMIT;
            reservedBytes += bytes;
        }

        Scan(Mapper mapper, Journal previous) {
            this.mapper = mapper;
            if (previous == null) return;
            for (Entry old : previous.entries) {
                Drawable leaf = old.leaf.get();
                if (leaf == null || !old.active()) continue;
                Value current = access.read(leaf, old.property);
                Value original = old.original;
                if (old.property == Property.STOPS) {
                    original = restoreStops((Stops) old.original, (Stops) old.applied,
                            (Stops) old.priorApplied, (Stops) current);
                    if (original == null) continue;
                } else if (!old.owns(current)) continue;
                Entry copy = new Entry(old.leaf, old.path, old.depth, old.property, original, current);
                reserve(copy.reservedBytes());
                entries.add(copy);
                carried.computeIfAbsent(leaf, ignored -> new ArrayList<>(2)).add(copy);
            }
        }

        void visit(Drawable drawable, Drawable parent, long path, int depth) {
            if (drawable == null) return;
            if (depth > MAX_DEPTH || seen.size() >= MAX_NODES || seen.put(drawable, Boolean.TRUE) != null)
                throw LIMIT;
            Kind kind = kind(drawable);
            if (kind == Kind.OPAQUE || (parent != null && drawable.getCallback() != parent)
                    || drawable.getColorFilter() != null) return;
            if (kind == Kind.COLOR) {
                consider(drawable, path, depth, Property.COLOR);
            } else if (kind == Kind.SHAPE) {
                consider(drawable, path, depth, Property.FILL);
                consider(drawable, path, depth, Property.STOPS);
                consider(drawable, path, depth, Property.STROKE);
            } else if (kind != Kind.ANIMATION) {
                if (kind == Kind.RIPPLE) consider(drawable, path, depth, Property.RIPPLE);
                int total = count(access, drawable, kind);
                if (total > MAX_CHILDREN) throw LIMIT;
                for (int index = 0; index < total; index++) {
                    Drawable item = child(access, drawable, kind, index);
                    visit(item, drawable, path | ((long) index << (4 * depth)), depth + 1);
                }
            }
        }

        private void consider(Drawable leaf, long path, int depth, Property property) {
            Value current = access.read(leaf, property);
            if (current == null) return;
            Entry entry = null;
            ArrayList<Entry> existing = carried.get(leaf);
            if (existing != null) for (Entry candidate : existing) {
                if (candidate.property == property && candidate.owns(current)) {
                    entry = candidate;
                    entry.path = path;
                    entry.depth = depth;
                    break;
                }
            }
            Value original = entry == null ? current : entry.original;
            Value target = original instanceof Palette colors && (property == Property.STROKE || property == Property.RIPPLE)
                    ? colors.mapProperty(access, mapper, property) : original.map(access, mapper);
            if (target.same(current)) return;
            if (entry == null) {
                if (entries.size() == MAX_ENTRIES) throw LIMIT;
                entry = new Entry(new WeakReference<>(leaf), path, depth, property, original, null);
                reserve(entry.reservedBytes());
                entries.add(entry);
            }
            reserve(64 + current.bytes() + target.bytes());
            entry.targetBytes = target.bytes();
            writes.add(new Write(entry, current, target));
        }
    }

    /** Short-lived COW snapshot. Only Plan.apply holds these drawable references. */
    private static final class Snapshot {
        final Drawable drawable;
        final Kind kind;
        final boolean mask;
        final Drawable.ConstantState constant;
        final Snapshot[] children;
        final Rect bounds;
        final int[] state;
        final int level;
        final int layoutDirection;
        final int alpha;
        final boolean visible;
        final ColorFilter filter;
        final Integer effectiveColor;
        final int bitmapDensity;
        final Rect rippleHotspot;

        private Snapshot(Access access, Drawable drawable, Kind kind, boolean mask, Snapshot[] children) {
            this.drawable = drawable;
            this.kind = kind;
            this.mask = mask;
            this.children = children;
            // Capture after bounded enumeration: getConstantState may materialize lazy children.
            constant = drawable.getConstantState();
            bounds = new Rect(drawable.getBounds());
            int[] liveState = drawable.getState();
            if (liveState.length > MAX_STATE_TERMS) throw LIMIT;
            state = liveState.clone();
            level = drawable.getLevel();
            layoutDirection = drawable.getLayoutDirection();
            alpha = drawable.getAlpha();
            visible = drawable.isVisible();
            filter = drawable.getColorFilter();
            effectiveColor = kind == Kind.COLOR ? access.effectiveColor(drawable) : null;
            // BitmapDrawable's instance density is lost when a container clones its ConstantState.
            bitmapDensity = drawable.getClass() == BitmapDrawable.class ? access.bitmapDensity(drawable) : 0;
            rippleHotspot = kind == Kind.RIPPLE ? access.rippleHotspot(drawable) : null;
        }

        static Snapshot capture(Access access, Drawable drawable, int depth, IdentityHashMap<Drawable, Boolean> seen) {
            return capture(access, drawable, depth, seen, false);
        }

        private static Snapshot capture(Access access, Drawable drawable, int depth,
                IdentityHashMap<Drawable, Boolean> seen, boolean mask) {
            if (depth > MAX_DEPTH || seen.size() >= MAX_NODES || seen.put(drawable, Boolean.TRUE) != null)
                throw LIMIT;
            Kind kind = kind(drawable);
            if (kind == Kind.OPAQUE && drawable.getClass() != BitmapDrawable.class) throw LIMIT;
            if (kind == Kind.RIPPLE && depth > 0 && !access.stableNestedRipple(drawable)) throw LIMIT;
            if (kind == Kind.SELECTOR && !access.stableSelector(drawable)) throw LIMIT;
            if (kind == Kind.ANIMATION && ((AnimationDrawable) drawable).isRunning()) throw LIMIT;
            int size = count(access, drawable, kind);
            if (size > MAX_CHILDREN) throw LIMIT;
            Snapshot[] children = new Snapshot[size];
            for (int i = 0; i < size; i++) {
                boolean maskLayer = kind == Kind.RIPPLE && ((RippleDrawable) drawable).getId(i) == android.R.id.mask;
                Drawable child = rawChild(access, drawable, kind, i);
                if (child != null) {
                    if (child.getCallback() != drawable) throw LIMIT;
                    children[i] = capture(access, child, depth + 1, seen, mask || maskLayer);
                }
            }
            return new Snapshot(access, drawable, kind, mask, children);
        }

        void prepare(Access access) {
            if (mask) return;
            access.prepare(drawable, kind);
            // A DrawableWrapper preserves its immediate child instance across mutate().
            if (kind == Kind.WRAPPER && children[0] != null) children[0].prepare(access);
        }

        boolean transfer(Access access, Drawable target) {
            if (drawable.getClass() != target.getClass() || children.length != count(access, target, kind)) return false;
            if (kind == Kind.LAYERS || kind == Kind.RIPPLE || kind == Kind.SELECTOR) {
                if (constant == null || target.getConstantState() == constant) return false;
            }
            if (target != drawable || kind == Kind.SELECTOR) {
                if (bitmapDensity != 0) ((BitmapDrawable) target).setTargetDensity(bitmapDensity);
                if (target.getLayoutDirection() != layoutDirection) target.setLayoutDirection(layoutDirection);
                if (!target.getBounds().equals(bounds)) target.setBounds(bounds);
                if (target.getLevel() != level) target.setLevel(level);
                if (!Arrays.equals(target.getState(), state)) target.setState(state);
                if (target.isVisible() != visible) target.setVisible(visible, false);
                if (rippleHotspot != null && target != drawable)
                    target.setHotspotBounds(rippleHotspot.left, rippleHotspot.top, rippleHotspot.right, rippleHotspot.bottom);
                if (kind == Kind.COLOR || kind == Kind.SHAPE || kind == Kind.OPAQUE) {
                    if (target.getColorFilter() != filter) target.setColorFilter(filter);
                    if (target.getAlpha() != alpha) {
                        if (effectiveColor != null) access.setEffectiveColor(target, effectiveColor);
                        else if (kind == Kind.COLOR) return false;
                        else target.setAlpha(alpha);
                    }
                }
            }
            for (int i = 0; i < children.length; i++) {
                Snapshot original = children[i];
                if (original == null) continue;
                boolean maskLayer = kind == Kind.RIPPLE && ((RippleDrawable) target).getId(i) == android.R.id.mask;
                Drawable child = maskLayer ? ((RippleDrawable) target).getDrawable(i) : child(access, target, kind, i);
                if (child == null || !original.transfer(access, child)) return false;
                // These parent providers consult their child objects each time they clone.
                if (child == original.drawable && (kind == Kind.LAYERS || kind == Kind.RIPPLE || kind == Kind.SELECTOR))
                    return false;
            }
            return true;
        }

        Snapshot at(long path, int depth) {
            Snapshot snapshot = this;
            for (int i = 0; i < depth && snapshot != null; i++) {
                int index = (int) (path >>> (4 * i) & 15);
                snapshot = index < snapshot.children.length ? snapshot.children[index] : null;
            }
            return snapshot;
        }

        boolean isolateLeaf(Access access, Drawable current) {
            // A nested leaf may already have been mutated by a container. The captured prior
            // ConstantState must nevertheless differ from the one that the write will change.
            if (kind == Kind.RIPPLE) return current.getConstantState() != constant;
            if (current.getConstantState() == constant) access.prepare(current, kind);
            return current.mutate() == current && current.getConstantState() != constant;
        }
    }

    private static final class Entry {
        WeakReference<Drawable> leaf;
        final Property property;
        final Value original;
        long path;
        int depth;
        Value applied;
        Value priorApplied;
        boolean pendingInvalidation;
        int targetBytes;

        Entry(WeakReference<Drawable> leaf, long path, int depth, Property property, Value original, Value applied) {
            this.leaf = leaf;
            this.path = path;
            this.depth = depth;
            this.property = property;
            this.original = original;
            this.applied = applied;
        }

        int reservedBytes() { return 192 + original.bytes() + (applied == null ? 0 : applied.bytes()) + targetBytes; }
        boolean active() { return applied != null || priorApplied != null || pendingInvalidation; }
        boolean owns(Value current) {
            return current != null && ((applied != null && applied.same(current))
                    || (priorApplied != null && priorApplied.same(current)));
        }
        boolean owns(Access access, Drawable drawable) {
            return active() && (access.matches(drawable, property, applied) || access.matches(drawable, property, priorApplied));
        }
    }

    private record Write(Entry entry, Value expected, Value target) { }

    private sealed interface Value permits Solid, Palette, Stops {
        Value map(Access access, Mapper mapper);
        boolean same(Value other);
        int bytes();
    }

    private record Solid(int color, boolean exactBase) implements Value {
        public Value map(Access access, Mapper mapper) {
            int mapped = preserveAlpha(color, mapper.map(color));
            return mapped == color ? this : new Solid(mapped, exactBase);
        }
        public boolean same(Value other) { return other instanceof Solid solid && color == solid.color; }
        public int bytes() { return 32; }
    }

    /** Independent bounded snapshot allows comparison even when host shares/mutates list arrays. */
    private record Palette(int[][] specs, int[] colors, int terms,
                           int configurations, int defaultColor) implements Value {
        public Value map(Access access, Mapper mapper) { return mapProperty(access, mapper, null); }
        Value mapProperty(Access access, Mapper mapper, Property property) {
            ColorStateList list = access.materialize(this);
            ColorStateList mapped = property == Property.STROKE ? mapper.stroke(list)
                    : property == Property.RIPPLE ? mapper.ripple(list) : mapper.map(list);
            if (mapped == null || mapped == list) return this;
            Palette replacement = access.palette(mapped);
            if (replacement == null || !Arrays.deepEquals(specs, replacement.specs)) return this;
            replacement = new Palette(replacement.specs, replacement.colors, replacement.terms,
                    configurations, replacement.defaultColor);
            for (int i = 0; i < colors.length; i++) {
                if ((colors[i] & ALPHA) != (replacement.colors[i] & ALPHA)) return this;
            }
            return same(replacement) ? this : replacement;
        }
        public boolean same(Value other) {
            return other instanceof Palette palette && Arrays.equals(colors, palette.colors)
                    && Arrays.deepEquals(specs, palette.specs);
        }
        public int bytes() { return 256 + 96 * colors.length + 16 * terms; }
        int colorForState(int[] state) {
            for (int i = 0; i < specs.length; i++) {
                if (android.util.StateSet.stateSetMatches(specs[i], state)) return colors[i];
            }
            return defaultColor;
        }
    }

    private record Stops(Value[] stops, boolean lists) implements Value {
        public Value map(Access access, Mapper mapper) {
            Value[] mapped = null;
            for (int i = 0; i < stops.length; i++) {
                Value original = stops[i];
                if (original == null) continue;
                Value result = original.map(access, mapper);
                if (result == original) continue;
                if (mapped == null) mapped = stops.clone();
                mapped[i] = result;
            }
            return mapped == null ? this : new Stops(mapped, lists);
        }
        public boolean same(Value other) {
            if (!(other instanceof Stops gradient) || lists != gradient.lists || stops.length != gradient.stops.length)
                return false;
            for (int i = 0; i < stops.length; i++) {
                Value value = stops[i];
                if (value == null ? gradient.stops[i] != null : !value.same(gradient.stops[i])) return false;
            }
            return true;
        }
        public int bytes() {
            int bytes = 96 + 16 * stops.length;
            for (Value stop : stops) if (stop != null) bytes += stop.bytes();
            return bytes;
        }
    }

    private static Stops restoreStops(Stops original, Stops applied, Stops prior, Stops live) {
        if (live == null || live.lists != original.lists || live.stops.length != original.stops.length) return null;
        Value[] restored = null;
        for (int i = 0; i < live.stops.length; i++) {
            Value current = live.stops[i];
            Value source = original.stops[i];
            if (same(source, current)) continue;
            if ((applied != null && same(current, applied.stops[i])) || (prior != null && same(current, prior.stops[i]))) {
                if (restored == null) restored = live.stops.clone();
                restored[i] = source;
            }
        }
        return restored == null ? null : new Stops(restored, live.lists);
    }

    private static boolean same(Value first, Value second) { return first == null ? second == null : first.same(second); }

    private static int preserveAlpha(int original, int mapped) { return (original & ALPHA) | (mapped & RGB); }

    /** Exact optional platform members, resolved once per worker. A denied field disables its path. */
    private static final class Access {
        final Field listColors = field(ColorStateList.class, "mColors", int[].class);
        final Field listSpecs = field(ColorStateList.class, "mStateSpecs", int[][].class);
        final Field listTheme = field(ColorStateList.class, "mThemeAttrs", int[][].class);
        final Field listConfigurations = field(ColorStateList.class, "mChangingConfigurations", int.class);
        final Field selectorState = Build.VERSION.SDK_INT >= 29 ? null
                : field(DrawableContainer.class, "mDrawableContainerState", DrawableContainer.DrawableContainerState.class);
        final Field colorState = field(ColorDrawable.class, "mColorState", null);
        final Field baseColor = member(colorState, "mBaseColor", int.class);
        final Field useColor = member(colorState, "mUseColor", int.class);
        final Field shapeState = field(GradientDrawable.class, "mGradientState", null);
        final Field stops = member(shapeState, "mGradientColors", null);
        final Field gradientDirty = field(GradientDrawable.class, "mGradientIsDirty", boolean.class);
        final Field stroke = member(shapeState, "mStrokeColors", ColorStateList.class);
        final Field strokeWidth = member(shapeState, "mStrokeWidth", int.class);
        final Field dashWidth = member(shapeState, "mStrokeDashWidth", float.class);
        final Field dashGap = member(shapeState, "mStrokeDashGap", float.class);
        final Field rippleState = field(RippleDrawable.class, "mState", null);
        final Field rippleColor = member(rippleState, "mColor", ColorStateList.class);
        final Field rippleActive = field(RippleDrawable.class, "mRippleActive", boolean.class);
        final Field ripplePending = field(RippleDrawable.class, "mHasPending", boolean.class);
        final Field rippleForeground = field(RippleDrawable.class, "mRipple", null);
        final Field rippleBackground = field(RippleDrawable.class, "mBackground", null);
        final Field rippleExiting = field(RippleDrawable.class, "mExitingRipplesCount", int.class);
        final Field rippleOverrideBounds = field(RippleDrawable.class, "mOverrideBounds", boolean.class);
        final Field rippleSoftware = field(RippleDrawable.class, "mForceSoftware", boolean.class);
        final Field rippleAdd = field(RippleDrawable.class, "mAddRipple", boolean.class);
        final Field rippleAnimations = field(RippleDrawable.class, "mRunningAnimations", ArrayList.class);
        final Field rippleBackgroundAnimation = field(RippleDrawable.class, "mBackgroundAnimation", null);
        final Field rippleBackgroundOpacity = field(RippleDrawable.class, "mBackgroundOpacity", float.class);
        final Field selectorLast = field(DrawableContainer.class, "mLastDrawable", Drawable.class);
        final Field selectorEntering = field(DrawableContainer.class, "mEnterAnimationEnd", long.class);
        final Field selectorExiting = field(DrawableContainer.class, "mExitAnimationEnd", long.class);
        final Field selectorTransition = field(AnimatedStateListDrawable.class, "mTransition", null);
        final Field mutatedColor = field(ColorDrawable.class, "mMutated", boolean.class);
        final Field mutatedShape = field(GradientDrawable.class, "mMutated", boolean.class);
        final Field mutatedLayer = field(LayerDrawable.class, "mMutated", boolean.class);
        final Field mutatedContainer = field(DrawableContainer.class, "mMutated", boolean.class);
        final Field mutatedSelector = field(StateListDrawable.class, "mMutated", boolean.class);
        final Field mutatedAnimated = field(AnimatedStateListDrawable.class, "mMutated", boolean.class);
        final Field mutatedWrapper = field(DrawableWrapper.class, "mMutated", boolean.class);
        final Field bitmapTargetDensity = field(BitmapDrawable.class, "mTargetDensity", int.class);

        int bitmapDensity(Drawable drawable) {
            if (bitmapTargetDensity == null) throw LIMIT;
            try {
                int density = bitmapTargetDensity.getInt(drawable);
                if (density <= 0) throw LIMIT;
                return density;
            } catch (IllegalAccessException unavailable) {
                throw LIMIT;
            }
        }

        void prepare(Drawable drawable, Kind kind) {
            switch (kind) {
                case COLOR -> reset(mutatedColor, drawable);
                case SHAPE -> reset(mutatedShape, drawable);
                case LAYERS, RIPPLE -> reset(mutatedLayer, drawable);
                case SELECTOR -> {
                    reset(mutatedContainer, drawable);
                    reset(mutatedSelector, drawable);
                    if (drawable.getClass() == AnimatedStateListDrawable.class) reset(mutatedAnimated, drawable);
                }
                case WRAPPER -> reset(mutatedWrapper, drawable);
                default -> { }
            }
        }

        boolean stableSelector(Drawable drawable) {
            if (selectorLast == null || selectorEntering == null || selectorExiting == null) return false;
            if (get(selectorLast, drawable) != null || (long) get(selectorEntering, drawable) != 0L
                    || (long) get(selectorExiting, drawable) != 0L) return false;
            return drawable.getClass() != AnimatedStateListDrawable.class
                    || (selectorTransition != null && get(selectorTransition, drawable) == null);
        }

        boolean stableNestedRipple(Drawable drawable) {
            if (rippleForeground == null || rippleBackground == null || rippleOverrideBounds == null
                    || get(rippleForeground, drawable) != null || get(rippleBackground, drawable) != null
                    || !Boolean.FALSE.equals(get(rippleActive, drawable))
                    || !Boolean.FALSE.equals(get(ripplePending, drawable))
                    || !Integer.valueOf(0).equals(get(rippleExiting, drawable))
                    || !Boolean.FALSE.equals(get(rippleSoftware, drawable))) return false;
            if (Build.VERSION.SDK_INT < 31) return true;
            return Boolean.FALSE.equals(get(rippleAdd, drawable))
                    && get(rippleAnimations, drawable) instanceof ArrayList<?> animations && animations.isEmpty()
                    && rippleBackgroundAnimation != null && get(rippleBackgroundAnimation, drawable) == null
                    && Float.valueOf(0f).equals(get(rippleBackgroundOpacity, drawable));
        }

        Rect rippleHotspot(Drawable drawable) {
            if (!Boolean.TRUE.equals(get(rippleOverrideBounds, drawable))) return null;
            Rect hotspot = new Rect();
            drawable.getHotspotBounds(hotspot);
            return hotspot;
        }

        private static void reset(Field field, Drawable drawable) {
            if (field != null && Boolean.TRUE.equals(get(field, drawable))) set(field, drawable, false);
        }

        Integer effectiveColor(Drawable drawable) {
            return useColor == null ? null : (Integer) get(useColor, get(colorState, drawable));
        }

        void setEffectiveColor(Drawable drawable, int argb) {
            set(useColor, get(colorState, drawable), argb);
            drawable.invalidateSelf();
        }

        DrawableContainer.DrawableContainerState selector(Drawable drawable) {
            return (DrawableContainer.DrawableContainerState) get(selectorState, drawable);
        }

        Palette palette(ColorStateList list) {
            if (list == null || list.getClass() != ColorStateList.class || listColors == null || listSpecs == null
                    || listTheme == null || get(listTheme, list) != null) return null;
            int[] colors = (int[]) get(listColors, list);
            int[][] specs = (int[][]) get(listSpecs, list);
            if (colors == null || specs == null || colors.length == 0 || specs.length != colors.length) return null;
            if (colors.length > MAX_STATES) throw LIMIT;
            int terms = 0;
            for (int[] spec : specs) {
                if (spec == null) return null;
                if (spec.length > MAX_STATE_TERMS - terms) throw LIMIT;
                terms += spec.length;
            }
            int[][] snapshot = new int[specs.length][];
            for (int i = 0; i < specs.length; i++) snapshot[i] = specs[i].clone();
            int configs = list.getChangingConfigurations();
            if (configs != 0 && listConfigurations == null) return null;
            return new Palette(snapshot, colors.clone(), terms, configs, list.getDefaultColor());
        }

        Value read(Drawable drawable, Property property) {
            return switch (property) {
                case COLOR -> {
                    Object state = get(colorState, drawable);
                    if (state != null && baseColor != null && useColor != null)
                        yield new Solid((int) get(baseColor, state), true);
                    int color = ((ColorDrawable) drawable).getColor();
                    // The public getter folds base alpha and setAlpha together. Only opaque
                    // colors are unambiguous when either private field is unavailable.
                    yield (color & ALPHA) == ALPHA ? new Solid(color, false) : null;
                }
                case FILL -> palette(((GradientDrawable) drawable).getColor());
                case STROKE -> strokeWidth == null || dashWidth == null || dashGap == null ? null
                        : palette((ColorStateList) get(stroke, get(shapeState, drawable)));
                case STOPS -> readStops(drawable);
                case RIPPLE -> palette((ColorStateList) get(rippleColor, get(rippleState, drawable)));
            };
        }

        private Stops readStops(Drawable drawable) {
            if (gradientDirty == null) return null;
            Object raw = get(stops, get(shapeState, drawable));
            if (raw instanceof int[] colors) {
                if (colors.length > MAX_STATES) throw LIMIT;
                Value[] values = new Value[colors.length];
                for (int i = 0; i < colors.length; i++) values[i] = new Solid(colors[i], true);
                return new Stops(values, false);
            }
            if (raw instanceof ColorStateList[] colors) {
                if (colors.length > MAX_STATES) throw LIMIT;
                Value[] values = new Value[colors.length];
                for (int i = 0; i < colors.length; i++) {
                    if (colors[i] != null && (values[i] = palette(colors[i])) == null) return null;
                }
                return new Stops(values, true);
            }
            return null;
        }

        boolean matches(Drawable drawable, Property property, Value expected) {
            if (expected == null) return false;
            return switch (property) {
                case COLOR -> {
                    Solid solid = (Solid) expected;
                    int color = solid.exactBase ? (int) get(baseColor, get(colorState, drawable))
                            : ((ColorDrawable) drawable).getColor();
                    yield solid.color == color;
                }
                case FILL -> matchesList((Palette) expected, ((GradientDrawable) drawable).getColor());
                case STROKE -> matchesList((Palette) expected, (ColorStateList) get(stroke, get(shapeState, drawable)));
                case RIPPLE -> matchesList((Palette) expected, (ColorStateList) get(rippleColor, get(rippleState, drawable)));
                case STOPS -> matchesStops((Stops) expected, get(stops, get(shapeState, drawable)));
            };
        }

        private boolean matchesList(Palette expected, ColorStateList actual) {
            return actual != null && actual.getClass() == ColorStateList.class && get(listTheme, actual) == null
                    && Arrays.equals(expected.colors, (int[]) get(listColors, actual))
                    && Arrays.deepEquals(expected.specs, (int[][]) get(listSpecs, actual));
        }

        private boolean matchesStops(Stops expected, Object actual) {
            int length = expected.stops.length;
            if (actual instanceof int[] colors && !expected.lists && length == colors.length) {
                for (int i = 0; i < length; i++) if (((Solid) expected.stops[i]).color != colors[i]) return false;
                return true;
            }
            if (actual instanceof ColorStateList[] colors && expected.lists && length == colors.length) {
                for (int i = 0; i < length; i++) {
                    Palette palette = (Palette) expected.stops[i];
                    if (palette == null ? colors[i] != null : !matchesList(palette, colors[i])) return false;
                }
                return true;
            }
            return false;
        }

        void write(Drawable drawable, Property property, Value value) {
            switch (property) {
                case COLOR -> {
                    Solid solid = (Solid) value;
                    if (!solid.exactBase) {
                        ((ColorDrawable) drawable).setColor(solid.color);
                        return;
                    }
                    Object state = get(colorState, drawable);
                    int effective = (int) get(useColor, state);
                    set(baseColor, state, solid.color);
                    set(useColor, state, preserveAlpha(effective, solid.color));
                    drawable.invalidateSelf();
                }
                case FILL -> ((GradientDrawable) drawable).setColor(materialize((Palette) value));
                case STROKE -> {
                    Object state = get(shapeState, drawable);
                    ((GradientDrawable) drawable).setStroke((int) get(strokeWidth, state), materialize((Palette) value),
                            (float) get(dashWidth, state), (float) get(dashGap, state));
                }
                case STOPS -> writeStops(drawable, (Stops) value);
                case RIPPLE -> ((RippleDrawable) drawable).setColor(materialize((Palette) value));
            }
        }

        private void writeStops(Drawable drawable, Stops value) {
            Object replacement;
            if (value.lists) {
                ColorStateList[] colors = new ColorStateList[value.stops.length];
                for (int i = 0; i < colors.length; i++) colors[i] = materialize((Palette) value.stops[i]);
                replacement = colors;
            } else {
                int[] colors = new int[value.stops.length];
                for (int i = 0; i < colors.length; i++) colors[i] = ((Solid) value.stops[i]).color;
                replacement = colors;
            }
            // Match the AOSP shader invalidation without resetting the host's positions or
            // converting its ColorStateList stops to ints. All stops retain their original alpha,
            // so opacity flags remain valid. The shader is rebuilt by the next draw.
            set(gradientDirty, drawable, true);
            set(stops, get(shapeState, drawable), replacement);
            drawable.invalidateSelf();
        }

        private ColorStateList materialize(Palette palette) {
            if (palette == null) return null;
            // Retain the snapshot arrays themselves for CAS; callers get independent arrays.
            int[][] specs = new int[palette.specs.length][];
            for (int i = 0; i < specs.length; i++) specs[i] = palette.specs[i].clone();
            ColorStateList list = new ColorStateList(specs, palette.colors.clone());
            if (palette.configurations != 0) set(listConfigurations, list, palette.configurations);
            return list;
        }

        private static Field member(Field owner, String name, Class<?> expected) {
            return owner == null ? null : field(owner.getType(), name, expected);
        }

        private static Field field(Class<?> owner, String name, Class<?> expected) {
            try {
                Field field = owner.getDeclaredField(name);
                if (expected != null && field.getType() != expected) return null;
                if (expected == null && name.equals("mGradientColors")
                        && field.getType() != int[].class && field.getType() != ColorStateList[].class) return null;
                field.setAccessible(true);
                return field;
            } catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
                return null;
            }
        }

        private static Object get(Field field, Object owner) {
            if (field == null || owner == null) return null;
            try {
                return field.get(owner);
            } catch (IllegalAccessException failure) {
                throw new IllegalStateException("Cannot read drawable color state", failure);
            }
        }

        private static void set(Field field, Object owner, Object value) {
            try {
                field.set(owner, value);
            } catch (IllegalAccessException failure) {
                throw new IllegalStateException("Cannot write drawable color state", failure);
            }
        }
    }

    private static final class Limit extends RuntimeException {
        Limit() { super(null, null, false, false); }
    }
}
