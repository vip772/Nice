"""Only Android platform bodies; Compose/lifecycle/coroutines stay the original resolved classes."""
SOURCES = {
    'android/content/Context.java': '''package android.content; public class Context {
        public Context getApplicationContext() { return this; }
    }''',
    'android/view/ViewParent.java': 'package android.view; public interface ViewParent { }',
    'android/view/View.java': '''package android.view;
    public class View {
        private java.util.Map<Integer,Object> tags;
        private ViewParent parent;
        private int id;
        public Object getTag(int key) { return tags == null ? null : tags.get(key); }
        public void setTag(int key,Object value) { if(tags==null) tags=new java.util.HashMap<>(); if(value==null)tags.remove(key);else tags.put(key,value); }
        public int tagCount() { return tags==null ? 0 : tags.size(); }
        public ViewParent getParent() { return parent; }
        public void parent(ViewParent value) { parent=value; }
        public int getId() { return id; }
        public void setId(int value) { id=value; }
        public boolean fixtureAttached = true, fixtureLaidOut = true;
        public int fixtureHeight = 80;
        public static final int VISIBLE = 0, INVISIBLE = 4;
        private int visibility = VISIBLE;
        private float alpha = 1f, translationY, scaleX = 1f, scaleY = 1f;
        public boolean isAttachedToWindow() { return fixtureAttached; }
        public boolean isLaidOut() { return fixtureLaidOut; }
        public int getHeight() { return fixtureHeight; }
        public void setVisibility(int value) { visibility = value; }
        public int getVisibility() { return visibility; }
        public void setAlpha(float value) { alpha = value; }
        public float getAlpha() { return alpha; }
        public void setTranslationY(float value) { translationY = value; }
        public float getTranslationY() { return translationY; }
        public void setScaleX(float value) { scaleX = value; }
        public float getScaleX() { return scaleX; }
        public void setScaleY(float value) { scaleY = value; }
        public float getScaleY() { return scaleY; }
        public android.content.Context getContext() { return new android.content.Context(); }
        public void requestLayout() { }
        public void draw(android.graphics.Canvas canvas) { }
        public void addOnAttachStateChangeListener(OnAttachStateChangeListener listener) { }
        public void removeOnAttachStateChangeListener(OnAttachStateChangeListener listener) { }
        public interface OnAttachStateChangeListener {
            void onViewAttachedToWindow(View view);
            void onViewDetachedFromWindow(View view);
        }
    }''',
    'android/view/ViewGroup.java': '''package android.view; public class ViewGroup extends View implements ViewParent {
        private final java.util.ArrayList<View> children=new java.util.ArrayList<>();
        public boolean failRemoveOnce;
        @Override public void draw(android.graphics.Canvas canvas){dispatchDraw(canvas);}
        protected void dispatchDraw(android.graphics.Canvas canvas){for(View child:children)child.draw(canvas);}
        public void attachView(View child){children.add(child);child.parent(this);}
        public int getChildCount(){return children.size();}
        public View getChildAt(int index){return index<0||index>=children.size()?null:children.get(index);}
        public void removeView(View child){if(failRemoveOnce){failRemoveOnce=false;throw new IllegalStateException("parent removal fixture");}children.remove(child);if(child.getParent()==this)child.parent(null);}
        public static class LayoutParams { public int width,height; public LayoutParams(int w,int h){width=w;height=h;} }
    }''',
    'android/widget/FrameLayout.java': '''package android.widget;
    public class FrameLayout extends android.view.ViewGroup {
        public FrameLayout(android.content.Context context) { }
    }''',
    'android/graphics/Canvas.java': '''package android.graphics;
    /** Save-stack body only; no native recording, pixels or Compose node simulation. */
    public class Canvas {
        private int saves=1;
        public int restoreCalls;
        public int getSaveCount(){return saves;}
        public int save(){return saves++;}
        public void restoreToCount(int count){
            if(count<1||count>saves)throw new IllegalArgumentException("bad fixture save count");
            saves=count;restoreCalls++;
        }
    }''',
    'android/graphics/Bitmap.java': '''package android.graphics; public final class Bitmap {
        public enum Config { ARGB_8888 }
        private boolean recycled;
        public static Bitmap createBitmap(int width,int height,Config config){return new Bitmap();}
        public void recycle(){recycled=true;} public boolean isRecycled(){return recycled;}
    }''',
    'android/animation/ValueAnimator.java': '''package android.animation;
    public class ValueAnimator extends Animator {
        public interface AnimatorUpdateListener { void onAnimationUpdate(ValueAnimator animation); }
        public static ValueAnimator latest;
        public int starts;
        public boolean running;
        public int listeners() { return listener == null ? 0 : 1; }
        private float[] values;
        private float value;
        private AnimatorUpdateListener listener;
        public static ValueAnimator ofFloat(float... values) { latest = new ValueAnimator(); latest.setFloatValues(values); return latest; }
        public void setFloatValues(float... next) { values = next; }
        public ValueAnimator setDuration(long duration) { return this; }
        public long getDuration() { return 300L; }
        public void setInterpolator(TimeInterpolator interpolator) { }
        public TimeInterpolator getInterpolator() { return null; }
        public void addUpdateListener(AnimatorUpdateListener value) { listener = value; }
        public void removeAllUpdateListeners() { listener = null; }
        public Object getAnimatedValue() { return value; }
        public void start() { running = true; starts++; frame(0f); }
        public void cancel() { running = false; }
        public void frame(float fraction) {
            if (!running) return;
            value = values[0] + (values[1] - values[0]) * fraction;
            if (listener != null) listener.onAnimationUpdate(this);
            if (fraction == 1f) running = false;
        }
    }''',
    'android/animation/Animator.java': 'package android.animation; public class Animator { }',
    'android/view/animation/PathInterpolator.java': '''package android.view.animation;
    public class PathInterpolator implements android.animation.TimeInterpolator {
        public PathInterpolator(float x1,float y1,float x2,float y2) { }
        public float getInterpolation(float value) { return value; }
    }''',
    'android/os/Build.java': 'package android.os; public final class Build { public static final class VERSION { public static int SDK_INT=35; } }',
    'android/os/Looper.java': '''package android.os; public final class Looper {
        private static final Looper MAIN=new Looper(); public static Looper getMainLooper(){return MAIN;}
        public static Looper myLooper(){return MAIN;} public Thread getThread(){return Thread.currentThread();}
    }''',
    'android/os/Trace.java': '''package android.os; public final class Trace {
        public static void beginSection(String name){} public static void endSection(){}
        public static boolean isEnabled(){return false;}
    }''',
    'androidx/compose/ui/R.java': 'package androidx.compose.ui; public final class R { public static final class id { public static final int androidx_compose_ui_view_composition_context=123; } }',
    'androidx/core/viewtree/R.java': 'package androidx.core.viewtree; public final class R { public static final class id { public static final int view_tree_disjoint_parent=124; } }',
    'androidx/lifecycle/runtime/R.java': 'package androidx.lifecycle.runtime; public final class R { public static final class id { public static final int view_tree_lifecycle_owner=125; } }',
}
