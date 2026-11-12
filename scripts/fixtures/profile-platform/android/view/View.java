package android.view;

public class View implements ViewParent {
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

    public int getPaddingTop() {
        return 0;
    }

    public int getPaddingBottom() {
        return 0;
    }

    public void setPaddingRelative(int a, int b, int c, int d) {}

    public int getTextDirection() {
        return 0;
    }

    public void setTextDirection(int value) {}
}
