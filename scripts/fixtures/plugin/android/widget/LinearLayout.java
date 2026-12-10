package android.widget;
public final class LinearLayout extends android.view.View {
    public static final int VERTICAL = 1;
    public static final class LayoutParams { public LayoutParams(int width, int height, float weight) { } }
    public final java.util.List<android.view.View> children = new java.util.ArrayList<>();
    public LinearLayout(android.content.Context context) { }
    public void setOrientation(int orientation) { }
    public void addView(android.view.View child) { children.add(child); }
    public void addView(android.view.View child, LayoutParams params) { addView(child); }
}
