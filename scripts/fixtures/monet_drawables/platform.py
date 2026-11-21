"""Android JVM doubles. ConstantState deliberately mirrors late child cloning in AOSP containers."""

SOURCES = {
    "android/R.java": """package android;
public final class R { public static final class id { public static final int mask = 16908334; } }
""",
    "android/os/Build.java": """package android.os;
public final class Build { public static final class VERSION { public static int SDK_INT = 36; } }
""",
    "android/util/StateSet.java": """package android.util;
public class StateSet {
    public static boolean stateSetMatches(int[] spec, int[] state) {
        return android.content.res.ColorStateList.matches(spec, state);
    }
}
""",
    "android/graphics/ColorFilter.java": "package android.graphics; public class ColorFilter {}",
    "android/graphics/Rect.java": """package android.graphics;
public class Rect {
    public int left, top, right, bottom;
    public Rect() {} public Rect(Rect other) { this(other.left, other.top, other.right, other.bottom); }
    public Rect(int left, int top, int right, int bottom) {
        this.left = left;
        this.top = top;
        this.right = right;
        this.bottom = bottom;
    }
    @Override public boolean equals(Object other) {
        return other instanceof Rect rect && left == rect.left && top == rect.top
                && right == rect.right && bottom == rect.bottom;
    }
}
""",
    "android/content/res/ColorStateList.java": """package android.content.res;
public class ColorStateList {
    private int[] mColors;
    private int[][] mStateSpecs;
    private int[][] mThemeAttrs;
    private int mChangingConfigurations;
    public ColorStateList(int[][] specs, int[] colors) { mStateSpecs = specs; mColors = colors; }
    public static ColorStateList valueOf(int color) { return new ColorStateList(new int[][]{{}}, new int[]{color}); }
    public int getDefaultColor() {
        for (int i = 0; i < mStateSpecs.length; i++) if (mStateSpecs[i].length == 0) return mColors[i];
        return mColors[0];
    }
    public int getColorForState(int[] states, int fallback) {
        for (int i = 0; i < mColors.length; i++) if (matches(mStateSpecs[i], states)) return mColors[i];
        return fallback;
    }
    public static boolean matches(int[] spec, int[] states) {
        for (int term : spec) {
            boolean found = false;
            for (int state : states) if (state == Math.abs(term)) found = true;
            if (found != (term > 0)) return false;
        }
        return true;
    }
    public int getChangingConfigurations() { return mChangingConfigurations; }
    public int[][] testSpecs() { return mStateSpecs; }
    public int[] testColors() { return mColors; }
}
""",
    "android/graphics/drawable/Drawable.java": """package android.graphics.drawable;
import android.graphics.ColorFilter;
import android.graphics.Rect;
public class Drawable {
    public interface Callback { void invalidateDrawable(Drawable who); }
    public abstract static class ConstantState { public abstract Drawable newDrawable(); }
    private Rect bounds = new Rect();
    private int level, layoutDirection, alpha = 255;
    private int[] state = {};
    private boolean visible = true;
    private Callback callback;
    private ColorFilter filter;
    public Drawable mutate() { return this; }
    public ConstantState getConstantState() { return null; }
    public void setCallback(Callback callback) { this.callback = callback; }
    public Callback getCallback() { return callback; }
    public void invalidateSelf() { if (callback != null) callback.invalidateDrawable(this); }
    public void setBounds(Rect value) { bounds = new Rect(value); }
    public Rect getBounds() { return bounds; }
    public void setHotspotBounds(int left, int top, int right, int bottom) {}
    public void getHotspotBounds(Rect value) {}
    public boolean setLevel(int value) { level = value; return true; }
    public int getLevel() { return level; }
    public boolean setLayoutDirection(int value) { layoutDirection = value; return true; }
    public int getLayoutDirection() { return layoutDirection; }
    public void setAlpha(int value) { alpha = value; }
    public int getAlpha() { return alpha; }
    public void setColorFilter(ColorFilter value) { filter = value; }
    public ColorFilter getColorFilter() { return filter; }
    public boolean setVisible(boolean value, boolean restart) { visible = value; return true; }
    public boolean isVisible() { return visible; }
    public boolean setState(int[] value) { state = value; return true; }
    public int[] getState() { return state; }
    public Drawable getCurrent() { return this; }
}
""",
    "android/graphics/drawable/ColorDrawable.java": """package android.graphics.drawable;
public class ColorDrawable extends Drawable {
    private ColorState mColorState;
    private boolean mMutated;
    private static final class ColorState extends ConstantState {
        int mBaseColor, mUseColor;
        ColorState(int base, int use) { mBaseColor = base; mUseColor = use; }
        public Drawable newDrawable() { return new ColorDrawable(this); }
    }
    public ColorDrawable(int color) { this(new ColorState(color, color)); }
    private ColorDrawable(ColorState state) { mColorState = state; }
    public int getColor() { return mColorState.mUseColor; }
    public void setColor(int color) { mColorState.mBaseColor = mColorState.mUseColor = color; invalidateSelf(); }
    public int getAlpha() { return getColor() >>> 24; }
    public void setAlpha(int alpha) {
        int base = mColorState.mBaseColor;
        int scaled = ((base >>> 24) * (alpha + (alpha >>> 7))) >> 8;
        mColorState.mUseColor = scaled << 24 | base & 0xffffff;
    }
    public ConstantState getConstantState() { return mColorState; }
    public Drawable mutate() {
        if (!mMutated) {
            mColorState = new ColorState(mColorState.mBaseColor, mColorState.mUseColor);
            mMutated = true;
        }
        return this;
    }
}
""",
    "android/graphics/drawable/GradientDrawable.java": """package android.graphics.drawable;
import android.content.res.ColorStateList;
public class GradientDrawable extends Drawable {
    private GradientState mGradientState = new GradientState();
    private boolean mGradientIsDirty, mMutated;
    public static final class GradientState extends ConstantState {
        public ColorStateList mSolidColors, mStrokeColors;
        public ColorStateList[] mGradientColors;
        public int mStrokeWidth;
        public float mStrokeDashWidth, mStrokeDashGap, radius;
        public float[] positions;
        public Drawable newDrawable() {
            GradientDrawable drawable = new GradientDrawable();
            drawable.mGradientState = this;
            return drawable;
        }
        GradientState copy() {
            GradientState copy = new GradientState();
            copy.mSolidColors = mSolidColors;
            copy.mStrokeColors = mStrokeColors;
            copy.mGradientColors = mGradientColors == null ? null : mGradientColors.clone();
            copy.mStrokeWidth = mStrokeWidth;
            copy.mStrokeDashWidth = mStrokeDashWidth;
            copy.mStrokeDashGap = mStrokeDashGap;
            copy.radius = radius;
            copy.positions = positions == null ? null : positions.clone();
            return copy;
        }
    }
    public void setColor(ColorStateList colors) {
        mGradientState.mSolidColors = colors;
        mGradientState.mGradientColors = null;
        invalidateSelf();
    }
    public ColorStateList getColor() { return mGradientState.mSolidColors; }
    public void setStroke(int width, ColorStateList list, float dashWidth, float dashGap) {
        mGradientState.mStrokeWidth = width;
        mGradientState.mStrokeColors = list;
        mGradientState.mStrokeDashWidth = dashWidth;
        mGradientState.mStrokeDashGap = dashGap;
        invalidateSelf();
    }
    public void setTestStops(ColorStateList[] colors, float[] offsets) {
        mGradientState.mSolidColors = null;
        mGradientState.mGradientColors = colors;
        mGradientState.positions = offsets;
    }
    public GradientState getConstantState() { return mGradientState; }
    public boolean testShaderDirty() { return mGradientIsDirty; }
    public Drawable mutate() {
        if (!mMutated) { mGradientState = mGradientState.copy(); mMutated = true; }
        return this;
    }
}
""",
    "android/graphics/drawable/BitmapDrawable.java": """package android.graphics.drawable;
public class BitmapDrawable extends Drawable {
    private final ImageState image;
    private int mTargetDensity = 160;
    public BitmapDrawable(Object bitmap) { image = new ImageState(bitmap); }
    private BitmapDrawable(ImageState state) { image = state; }
    public void setTargetDensity(int density) {
        if (mTargetDensity != density) {
            mTargetDensity = density == 0 ? 160 : density;
            invalidateSelf();
        }
    }
    public int getIntrinsicWidth() { return (16 * mTargetDensity + 80) / 160; }
    private static final class ImageState extends ConstantState {
        final Object bitmap;
        ImageState(Object bitmap) { this.bitmap = bitmap; }
        public Drawable newDrawable() { return new BitmapDrawable(this); }
    }
    public Object getBitmap() { return image.bitmap; }
    public ConstantState getConstantState() { return image; }
}
""",
    "android/graphics/drawable/LayerDrawable.java": """package android.graphics.drawable;
public class LayerDrawable extends Drawable implements Drawable.Callback {
    LayerState layers;
    private boolean mMutated;
    static class LayerState extends ConstantState {
        final Drawable[] children;
        final int[] ids, starts, ends;
        LayerState(Drawable[] children) {
            this.children = children;
            ids = new int[children.length]; starts = new int[children.length]; ends = new int[children.length];
        }
        LayerState(LayerState old) {
            ids = old.ids.clone(); starts = old.starts.clone(); ends = old.ends.clone();
            children = new Drawable[old.children.length];
            for (int i = 0; i < children.length; i++) {
                Drawable previous = old.children[i];
                if (previous == null) continue;
                ConstantState state = previous.getConstantState();
                Drawable child = state == null ? previous : state.newDrawable();
                child.setBounds(previous.getBounds());
                child.setLevel(previous.getLevel());
                child.setLayoutDirection(previous.getLayoutDirection());
                children[i] = child;
            }
        }
        public Drawable newDrawable() { return new LayerDrawable(new LayerState(this)); }
    }
    public LayerDrawable(Drawable[] children) { this(new LayerState(children.clone())); }
    LayerDrawable(LayerState state) { layers = state; bind(); }
    LayerState fork(LayerState old) { return new LayerState(old); }
    private void bind() { for (Drawable child : layers.children) if (child != null) child.setCallback(this); }
    public int getNumberOfLayers() { return layers.children.length; }
    public Drawable getDrawable(int i) { return layers.children[i]; }
    public int getId(int i) { return layers.ids[i]; }
    public void setId(int i, int id) { layers.ids[i] = id; }
    public void setLayerInsetRelative(int i, int start, int top, int end, int bottom) {
        layers.starts[i] = start; layers.ends[i] = end;
    }
    public int getLayerInsetStart(int i) { return layers.starts[i]; }
    public int getLayerInsetEnd(int i) { return layers.ends[i]; }
    public Drawable findDrawableByLayerId(int id) {
        for (int i = layers.ids.length - 1; i >= 0; i--) if (layers.ids[i] == id) return layers.children[i];
        return null;
    }
    public void replace(int i, Drawable value) { layers.children[i] = value; bind(); }
    public ConstantState getConstantState() { return layers; }
    public Drawable mutate() {
        if (!mMutated) {
            layers = fork(layers);
            bind();
            for (Drawable child : layers.children) if (child != null) child.mutate();
            mMutated = true;
        }
        return this;
    }
    public void invalidateDrawable(Drawable child) { invalidateSelf(); }
}
""",
    "android/graphics/drawable/RippleDrawable.java": """package android.graphics.drawable;
import android.content.res.ColorStateList;
import android.graphics.Rect;
import java.util.ArrayList;
public class RippleDrawable extends LayerDrawable {
    private RippleState mState;
    private boolean mRippleActive, mHasPending, mOverrideBounds, mForceSoftware, mAddRipple;
    private Object mRipple, mBackground, mBackgroundAnimation;
    private int mExitingRipplesCount;
    private float mBackgroundOpacity;
    private final ArrayList<Object> mRunningAnimations = new ArrayList<>();
    private Rect hotspot = new Rect();
    public void setHotspotBounds(int left, int top, int right, int bottom) {
        mOverrideBounds = true;
        hotspot = new Rect(left, top, right, bottom);
    }
    public void getHotspotBounds(Rect value) {
        value.left = hotspot.left;
        value.top = hotspot.top;
        value.right = hotspot.right;
        value.bottom = hotspot.bottom;
    }
    public void testAnimating() { mRippleActive = true; }
    private static final class RippleState extends LayerState {
        ColorStateList mColor;
        RippleState(ColorStateList color, Drawable content, Drawable mask) {
            super(new Drawable[]{content, mask});
            mColor = color;
            ids[1] = android.R.id.mask;
        }
        RippleState(RippleState state) { super(state); mColor = state.mColor; }
        public Drawable newDrawable() { return new RippleDrawable(new RippleState(this)); }
    }
    public RippleDrawable(ColorStateList color, Drawable content, Drawable mask) {
        this(new RippleState(color, content, mask));
    }
    private RippleDrawable(RippleState state) { super(state); mState = state; }
    LayerState fork(LayerState old) { return mState = new RippleState((RippleState) old); }
    public void setColor(ColorStateList color) { mState.mColor = color; invalidateSelf(); }
    public ColorStateList testRippleColor() { return mState.mColor; }
}
""",
    "android/graphics/drawable/DrawableWrapper.java": """package android.graphics.drawable;
public abstract class DrawableWrapper extends Drawable implements Drawable.Callback {
    private Drawable child;
    private boolean mMutated;
    private WrapperState state;
    protected DrawableWrapper(Drawable drawable) { attach(drawable); }
    private void attach(Drawable drawable) {
        child = drawable;
        child.setCallback(this);
        state = new WrapperState(this, child.getConstantState());
    }
    private static final class WrapperState extends ConstantState {
        final DrawableWrapper owner;
        final ConstantState child;
        WrapperState(DrawableWrapper owner, ConstantState child) { this.owner = owner; this.child = child; }
        public Drawable newDrawable() { return owner.copy(child.newDrawable()); }
    }
    protected abstract DrawableWrapper copy(Drawable child);
    public Drawable getDrawable() { return child; }
    public ConstantState getConstantState() { return state.child == null ? null : state; }
    public Drawable mutate() {
        if (!mMutated) {
            child.mutate();
            state = new WrapperState(this, child.getConstantState());
            mMutated = true;
        }
        return this;
    }
    public void invalidateDrawable(Drawable which) { invalidateSelf(); }
}
""",
    "android/graphics/drawable/DrawableContainer.java": """package android.graphics.drawable;
import java.util.ArrayList;
public class DrawableContainer extends Drawable implements Drawable.Callback {
    private DrawableContainerState mDrawableContainerState;
    private Drawable mLastDrawable;
    private long mEnterAnimationEnd, mExitAnimationEnd;
    private boolean mMutated;
    protected DrawableContainer(DrawableContainerState state) { setStateProvider(state); }
    final void setStateProvider(DrawableContainerState state) {
        mDrawableContainerState = state;
        for (Drawable child : state.children) child.setCallback(this);
    }
    protected DrawableContainerState fork(DrawableContainerState state) {
        return new DrawableContainerState(state);
    }
    public static class DrawableContainerState extends ConstantState {
        final ArrayList<Drawable> children = new ArrayList<>();
        final ArrayList<int[]> specs = new ArrayList<>();
        DrawableContainerState() {}
        DrawableContainerState(DrawableContainerState old) {
            specs.addAll(old.specs);
            for (Drawable child : old.children) children.add(child.getConstantState().newDrawable().mutate());
        }
        public int getChildCount() { return children.size(); }
        public Drawable getChild(int i) { return children.get(i); }
        public Drawable newDrawable() { return new DrawableContainer(new DrawableContainerState(this)); }
    }
    public DrawableContainerState getConstantState() { return mDrawableContainerState; }
    public Drawable mutate() {
        if (!mMutated) { setStateProvider(fork(mDrawableContainerState)); mMutated = true; }
        return this;
    }
    public void invalidateDrawable(Drawable who) { invalidateSelf(); }
    public void testFadeRunning() { mEnterAnimationEnd = Long.MAX_VALUE; }
}
""",
    "android/graphics/drawable/StateListDrawable.java": """package android.graphics.drawable;
import android.content.res.ColorStateList;
public class StateListDrawable extends DrawableContainer {
    private boolean mMutated;
    protected static final class SelectorState extends DrawableContainerState {
        final boolean animated;
        SelectorState(boolean animated) { this.animated = animated; }
        SelectorState(SelectorState old) { super(old); animated = old.animated; }
        public Drawable newDrawable() {
            SelectorState copy = new SelectorState(this);
            return animated ? new AnimatedStateListDrawable(copy) : new StateListDrawable(copy);
        }
    }
    public StateListDrawable() { this(new SelectorState(false)); }
    protected StateListDrawable(SelectorState state) { super(state); }
    protected DrawableContainerState fork(DrawableContainerState old) {
        return new SelectorState((SelectorState) old);
    }
    public Drawable mutate() { if (!mMutated) { super.mutate(); mMutated = true; } return this; }
    public void addState(int[] spec, Drawable child) {
        getConstantState().children.add(child.mutate());
        getConstantState().specs.add(spec);
        child.setCallback(this);
    }
    public int getStateCount() { return getConstantState().getChildCount(); }
    public Drawable getStateDrawable(int i) { return getConstantState().getChild(i); }
    public Drawable getCurrent() {
        for (int i = 0; i < getStateCount(); i++) {
            if (ColorStateList.matches(getConstantState().specs.get(i), getState())) return getStateDrawable(i);
        }
        return null;
    }
}
""",
    "android/graphics/drawable/AnimatedStateListDrawable.java": """package android.graphics.drawable;
public class AnimatedStateListDrawable extends StateListDrawable {
    private boolean mMutated;
    private Object mTransition;
    public AnimatedStateListDrawable() { this(new SelectorState(true)); }
    AnimatedStateListDrawable(SelectorState state) { super(state); }
    public Drawable mutate() { if (!mMutated) { super.mutate(); mMutated = true; } return this; }
    public void testTransitionRunning() { mTransition = new Object(); }
}
""",
    "android/graphics/drawable/AnimationDrawable.java": """package android.graphics.drawable;
public class AnimationDrawable extends DrawableContainer {
    public AnimationDrawable() { super(new DrawableContainerState()); }
    public int getNumberOfFrames() { return getConstantState().getChildCount(); }
    public Drawable getFrame(int i) { return getConstantState().getChild(i); }
    public boolean isRunning() { return false; }
}
""",
}

for wrapper in ("InsetDrawable", "ScaleDrawable", "ClipDrawable", "RotateDrawable"):
    SOURCES[f"android/graphics/drawable/{wrapper}.java"] = f"""package android.graphics.drawable;
public class {wrapper} extends DrawableWrapper {{
    public {wrapper}(Drawable child) {{ super(child); }}
    protected DrawableWrapper copy(Drawable child) {{ return new {wrapper}(child); }}
}}
"""

# Android 8.1 GradientState holds raw int[] stops. The independent JVM keeps the same
# production adapter and changes just that private fixture declaration and test setter.
_gradient = "android/graphics/drawable/GradientDrawable.java"
LEGACY_SOURCES = dict(SOURCES)
LEGACY_SOURCES[_gradient] = SOURCES[_gradient].replace(
    "ColorStateList[] mGradientColors", "int[] mGradientColors"
).replace(
    "setTestStops(ColorStateList[] colors", "setTestStops(int[] colors"
)
