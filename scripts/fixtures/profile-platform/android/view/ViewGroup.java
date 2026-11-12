package android.view;

public class ViewGroup extends View {
    public static class LayoutParams {
        public int width, height;

        public LayoutParams(int a, int b) {
            width = a;
            height = b;
        }

        public LayoutParams(LayoutParams value) {
            this(value.width, value.height);
        }
    }

    private final java.util.List<View> children = new java.util.ArrayList<>();
    public static boolean failRemove;

    public ViewGroup(android.content.Context context) {
        super(context);
    }

    public int getChildCount() {
        return children.size();
    }

    public View getChildAt(int index) {
        return children.get(index);
    }

    public void addView(View value) {
        children.add(value);
        value.parent(this);
    }

    public void removeView(View value) {
        if (failRemove) throw new IllegalStateException("Remove fixture");
        children.remove(value);
        value.parent(null);
    }
}
