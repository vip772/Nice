"""Color-only AOSP Android 16 semantics for Monet JVM regressions; not an ART emulator.

In particular NinePatch/DrawableContainer inherit a null public filter getter, Paint
filters are instance state, and a container's explicit filter flag wins on selection.
"""

SOURCES = {
    "android/graphics/BlendMode.java": "package android.graphics; public enum BlendMode { SRC_IN, SRC_ATOP, MULTIPLY }",
    "android/graphics/drawable/NinePatchDrawable.java": """package android.graphics.drawable;
import android.content.res.ColorStateList;
import android.content.res.Resources;
import android.graphics.*;
public class NinePatchDrawable extends Drawable {
    private NinePatchState mNinePatchState;
    private int mTargetDensity = 160;
    public void setTargetDensity(int value) { if (mTargetDensity != value) { mTargetDensity = value; invalidateSelf(); } }
    private boolean mutated;
    private Paint mPaint;
    public final String resource;
    private static final class NinePatchState extends ConstantState {
        private final String name;
        private final NinePatch mNinePatch;
        ColorStateList mTint;
        BlendMode mBlendMode = BlendMode.SRC_IN;
        NinePatchState(String name, NinePatch patch) { this.name = name; mNinePatch = patch; }
        NinePatchState(NinePatchState old) {
            this(old.name, old.mNinePatch); mTint = old.mTint; mBlendMode = old.mBlendMode;
        }
        public Drawable newDrawable(Resources resources) { return new NinePatchDrawable(name, this); }
    }
    public NinePatchDrawable() { this("unknown"); }
    public NinePatchDrawable(String name) { this(name, new NinePatchState(name, new NinePatch())); }
    private NinePatchDrawable(String name, NinePatchState state) { resource = name; mNinePatchState = state; }
    public NinePatch fixturePatch() { return mNinePatchState.mNinePatch; }
    public Paint getPaint() { if (mPaint == null) mPaint = new Paint(); return mPaint; }
    // The Android base getter is null; NinePatch does not override it there.
    @Override public ColorFilter getColorFilter() { return null; }
    @Override public void setColorFilter(ColorFilter value) { getPaint().setColorFilter(value); invalidateSelf(); }
    @Override public int getAlpha() { return mPaint == null ? 255 : mPaint.getAlpha(); }
    @Override public void setAlpha(int value) { if (mPaint != null || value != 255) { getPaint().setAlpha(value); invalidateSelf(); } }
    @Override public void setTintList(ColorStateList value) { mNinePatchState.mTint = value; invalidateSelf(); }
    @Override public void setTintBlendMode(BlendMode value) { mNinePatchState.mBlendMode = value; invalidateSelf(); }
    @Override public ColorStateList getTintList() { return mNinePatchState.mTint; }
    public BlendMode fixtureTintMode() { return mNinePatchState.mBlendMode; }
    @Override public Drawable mutate() {
        if (!mutated) { mNinePatchState = new NinePatchState(mNinePatchState); mutated = true; }
        return this;
    }
    @Override public ConstantState getConstantState() { return mNinePatchState; }
}
""",
    "android/graphics/drawable/BitmapDrawable.java": """package android.graphics.drawable;
import android.content.res.ColorStateList;
import android.content.res.Resources;
import android.graphics.*;
public class BitmapDrawable extends Drawable {
    private int mTargetDensity = 160;
    private BitmapState mBitmapState;
    private boolean mutated;
    private final Paint mPaint = new Paint();
    private static final class BitmapState extends ConstantState {
        final Bitmap mBitmap;
        ColorStateList mTint;
        BlendMode mBlendMode = BlendMode.SRC_IN;
        BitmapState(Bitmap bitmap) { mBitmap = bitmap; }
        BitmapState(BitmapState old) { this(old.mBitmap); mTint = old.mTint; mBlendMode = old.mBlendMode; }
        public Drawable newDrawable(Resources resources) { return new BitmapDrawable(this); }
    }
    public BitmapDrawable() { this(new BitmapState(new Bitmap())); }
    private BitmapDrawable(BitmapState state) { mBitmapState = state; }
    public Bitmap getBitmap() { return mBitmapState.mBitmap; }
    public Paint getPaint() { return mPaint; }
    public void setTargetDensity(int value) { mTargetDensity = value; }
    @Override public ColorFilter getColorFilter() { return mPaint.getColorFilter(); }
    @Override public void setColorFilter(ColorFilter value) { mPaint.setColorFilter(value); invalidateSelf(); }
    @Override public int getAlpha() { return mPaint.getAlpha(); }
    @Override public void setAlpha(int value) { mPaint.setAlpha(value); invalidateSelf(); }
    @Override public void setTintList(ColorStateList value) { mBitmapState.mTint = value; invalidateSelf(); }
    @Override public void setTintBlendMode(BlendMode value) { mBitmapState.mBlendMode = value; invalidateSelf(); }
    @Override public ColorStateList getTintList() { return mBitmapState.mTint; }
    @Override public ConstantState getConstantState() { return mBitmapState; }
    @Override public Drawable mutate() {
        if (!mutated) { mBitmapState = new BitmapState(mBitmapState); mutated = true; }
        return this;
    }
}
""",
}


def upgrade(sources):
    sources.update(SOURCES)
    base = "android/graphics/drawable/Drawable.java"
    sources[base] = sources[base].replace(
        "public ColorFilter getColorFilter() { return filter; }",
        "public ColorFilter getColorFilter() { return filter; } public void clearColorFilter() { setColorFilter(null); } public void setTintBlendMode(android.graphics.BlendMode value) {}",
    )
    color = "android/graphics/drawable/ColorDrawable.java"
    sources[color] = sources[color].replace(
        "int mBaseColor, mUseColor;",
        "int mBaseColor, mUseColor; android.content.res.ColorStateList mTint; android.graphics.BlendMode mBlendMode = android.graphics.BlendMode.SRC_IN;",
    ).replace(
        "public int getColor()",
        "public android.content.res.ColorStateList getTintList() { return mColorState.mTint; } public void setTintList(android.content.res.ColorStateList value) { mColorState.mTint = value; invalidateSelf(); } public void setTintBlendMode(android.graphics.BlendMode value) { mColorState.mBlendMode = value; invalidateSelf(); } public int getColor()",
    ).replace(
        "mColorState = new ColorState(mColorState.mBaseColor, mColorState.mUseColor);",
        "ColorState old = mColorState; mColorState = new ColorState(old.mBaseColor, old.mUseColor); mColorState.mTint = old.mTint; mColorState.mBlendMode = old.mBlendMode;",
    )
    gradient = "android/graphics/drawable/GradientDrawable.java"
    sources[gradient] = sources[gradient].replace(
        "public ColorStateList mSolidColors, mStrokeColors;",
        "public ColorStateList mSolidColors, mStrokeColors, mTint; public android.graphics.BlendMode mBlendMode = android.graphics.BlendMode.SRC_IN;",
    ).replace(
        "copy.mSolidColors = mSolidColors;",
        "copy.mSolidColors = mSolidColors; copy.mTint = mTint; copy.mBlendMode = mBlendMode;",
    ).replace(
        "public ColorStateList getColor()",
        "public ColorStateList getTintList() { return mGradientState.mTint; } public void setTintList(ColorStateList value) { mGradientState.mTint = value; invalidateSelf(); } public void setTintBlendMode(android.graphics.BlendMode value) { mGradientState.mBlendMode = value; invalidateSelf(); } public ColorStateList getColor()",
    )
    container = "android/graphics/drawable/DrawableContainer.java"
    sources[container] = sources[container].replace(
        "final ArrayList<Drawable> children = new ArrayList<>();",
        """android.graphics.ColorFilter mColorFilter;
        android.content.res.ColorStateList mTintList;
        android.graphics.BlendMode mBlendMode;
        boolean mHasColorFilter, mHasTintList, mHasTintMode;
        final ArrayList<Drawable> children = new ArrayList<>();""",
    ).replace(
        "specs.addAll(old.specs);",
        """specs.addAll(old.specs);
            mColorFilter = old.mColorFilter; mHasColorFilter = old.mHasColorFilter;
            mTintList = old.mTintList; mHasTintList = old.mHasTintList;
            mBlendMode = old.mBlendMode; mHasTintMode = old.mHasTintMode;""",
    ).replace(
        "public void testFadeRunning()",
        """// As on Android, setter propagation and selection-time priority differ.
    @Override public android.graphics.ColorFilter getColorFilter() { return null; }
    @Override public android.content.res.ColorStateList getTintList() { return mDrawableContainerState.mTintList; }
    @Override public void setColorFilter(android.graphics.ColorFilter value) {
        var state = mDrawableContainerState; state.mHasColorFilter = true;
        if (state.mColorFilter != value) { state.mColorFilter = value; var child = getCurrent(); if (child != null && child != this) child.setColorFilter(value); }
    }
    @Override public void setTintList(android.content.res.ColorStateList value) {
        var state = mDrawableContainerState; state.mHasTintList = true;
        if (state.mTintList != value) { state.mTintList = value; var child = getCurrent(); if (child != null && child != this) child.setTintList(value); }
    }
    @Override public void setTintBlendMode(android.graphics.BlendMode value) {
        var state = mDrawableContainerState; state.mHasTintMode = true;
        if (state.mBlendMode != value) { state.mBlendMode = value; var child = getCurrent(); if (child != null && child != this) child.setTintBlendMode(value); }
    }
    private Drawable fixtureSelected;
    protected void fixtureInitializeSelected() {
        Drawable child = getCurrent();
        if (child == null || child == this || child == fixtureSelected) return;
        fixtureSelected = child;
        var state = mDrawableContainerState;
        if (state.mHasColorFilter) child.setColorFilter(state.mColorFilter);
        else {
            if (state.mHasTintList) child.setTintList(state.mTintList);
            if (state.mHasTintMode) child.setTintBlendMode(state.mBlendMode);
        }
        child.setState(getState());
    }
    @Override public boolean setState(int[] value) {
        boolean changed = super.setState(value); fixtureInitializeSelected(); return changed;
    }
    public void testFadeRunning()""",
    )
    selector = "android/graphics/drawable/StateListDrawable.java"
    sources[selector] = sources[selector].replace(
        "child.setCallback(this);\n    }",
        "child.setCallback(this); fixtureInitializeSelected();\n    }",
    )
