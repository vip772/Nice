package android.view;

public class View implements ViewParent {
    public static final int VISIBLE=0,GONE=8,NO_ID=-1;
    public interface OnAttachStateChangeListener {void onViewAttachedToWindow(View view);void onViewDetachedFromWindow(View view);}
    public final java.util.Set<OnAttachStateChangeListener> attaches=new java.util.HashSet<>();
    private final java.util.Map<Integer,Object> tags=new java.util.HashMap<>();
    public boolean failDetach;
    private final ViewTreeObserver observer=new ViewTreeObserver();public ViewTreeObserver getViewTreeObserver(){return observer;}
    public void addOnAttachStateChangeListener(OnAttachStateChangeListener listener){attaches.add(listener);}
    public void removeOnAttachStateChangeListener(OnAttachStateChangeListener listener){if(failDetach)throw new IllegalStateException("Detach fixture");attaches.remove(listener);}
    public Object getTag(int key){return tags.get(key);}public void setTag(int key,Object value){if(value==null)tags.remove(key);else tags.put(key,value);}
    public boolean attached=true;public boolean isAttachedToWindow(){return attached;}public boolean isShown(){return attached&&getVisibility()==0;}
    public int width=300,height=80,left=0,top=0,right=300,bottom=80;private int visibility;private float translationX,translationY,alpha=1;
    public int getWidth(){return width;}public int getHeight(){return height;}public int getLeft(){return left;}public int getTop(){return top;}public int getRight(){return right;}public int getBottom(){return bottom;}
    public int getMeasuredWidth(){return width;}public int getMeasuredHeight(){return height;}public void measure(int a,int b){}public void layout(int a,int b,int c,int d){left=a;top=b;right=c;bottom=d;}
    public int getVisibility(){return visibility;}public void setVisibility(int value){visibility=value;}public int getMinimumHeight(){return 0;}
    public float getAlpha(){return alpha;}public void setAlpha(float value){alpha=value;}public boolean isLayoutRequested(){return false;}
    public float getTranslationX(){return translationX;}public float getTranslationY(){return translationY;}public void setTranslationX(float value){translationX=value;}public void setTranslationY(float value){translationY=value;}
    private android.graphics.drawable.Drawable background;private int padLeft,padTop,padRight,padBottom;private int alignment;
    public android.graphics.drawable.Drawable getBackground(){return background;}
    public void setBackground(android.graphics.drawable.Drawable value){background=value;}
    public void setPadding(int a,int b,int c,int d){padLeft=a;padTop=b;padRight=c;padBottom=d;}
    public int getTextAlignment(){return alignment;}public void setTextAlignment(int value){alignment=value;}
    public int getLayoutDirection(){return 0;}
    public int getPaddingLeft(){return padLeft;}public int getPaddingRight(){return padRight;}public android.content.res.Resources getResources(){return context.getResources();}
    public boolean canScrollVertically(int direction){return false;}public void scrollBy(int a,int b){}public void requestLayout(){}public void invalidate(){}public void postInvalidateOnAnimation(){}
    public boolean postDelayed(Runnable callback,long delay){return new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(callback,delay);}
    public boolean removeCallbacks(Runnable callback){new android.os.Handler(android.os.Looper.getMainLooper()).removeCallbacks(callback);return true;}
    public <T extends View>T findViewById(int target){if(getId()==target)return (T)this;if(this instanceof ViewGroup group)for(int i=0;i<group.getChildCount();i++){T found=group.getChildAt(i).findViewById(target);if(found!=null)return found;}return null;}
    public static class MeasureSpec {public static final int UNSPECIFIED=0,AT_MOST=-2147483648;public static int makeMeasureSpec(int size,int mode){return size;}}
    public void setLongClickable(boolean value){}
    public interface OnLongClickListener {
        boolean onLongClick(View value);
    }

    public interface OnClickListener {
        void onClick(View value);
    }

    public interface OnTouchListener {
        boolean onTouch(View value, MotionEvent event);
    }

    public static final class ListenerInfo {
        public OnLongClickListener mOnLongClickListener;
        public OnTouchListener mOnTouchListener;
        public OnClickListener mOnClickListener;
    }

    public final ListenerInfo mListenerInfo = new ListenerInfo();
    private final android.content.Context context;
    private ViewParent parent;
    private static int next = 1;
    private int id;
    private Object tag;
    private CharSequence description;
    private ViewGroup.LayoutParams params;
    private boolean clickable;
    private int focusable = 16;

    public View(android.content.Context context) {
        this.context = context;
    }

    public android.content.Context getContext() {
        return context;
    }

    public static int generateViewId() {
        return next++;
    }

    public int getId() {
        return id;
    }

    public void setId(int value) {
        id = value;
    }

    public Object getTag() {
        return tag;
    }

    public void setTag(Object value) {
        tag = value;
    }

    public ViewParent getParent() {
        return parent;
    }

    public void parent(ViewParent value) {
        parent = value;
    }

    public void setOnClickListener(OnClickListener value) {
        mListenerInfo.mOnClickListener = value;
        clickable = true;
    }

    public void setOnLongClickListener(OnLongClickListener value) {
        mListenerInfo.mOnLongClickListener = value;
    }

    public void setOnTouchListener(OnTouchListener value) {
        mListenerInfo.mOnTouchListener = value;
    }

    public void setClickable(boolean value) {
        clickable = value;
    }

    public boolean isClickable() {
        return clickable;
    }

    public boolean isFocusable() {
        return focusable != 0;
    }

    public int getFocusable() {
        return focusable;
    }

    public void setFocusable(int value) {
        focusable = value;
    }

    public void setFocusable(boolean value) {
        focusable = value ? 1 : 0;
    }

    public void setContentDescription(CharSequence value) {
        description = value;
    }

    public CharSequence getContentDescription() {
        return description;
    }

    public boolean onTouchEvent(MotionEvent event) {
        return false;
    }

    public boolean post(Runnable work) {
        return new android.os.Handler(android.os.Looper.getMainLooper()).post(work);
    }

    public ViewGroup.LayoutParams getLayoutParams() {
        return params;
    }

    public void setLayoutParams(ViewGroup.LayoutParams value) {
        params = value;
    }

    public int getPaddingStart() {
        return 0;
    }

    public int getPaddingEnd() {
        return 0;
    }

    public int getPaddingTop() {return padTop;}

    public int getPaddingBottom() {return padBottom;}

    public void setPaddingRelative(int a, int b, int c, int d) {}

    public int getTextDirection() {
        return 0;
    }

    public void setTextDirection(int value) {}
}
