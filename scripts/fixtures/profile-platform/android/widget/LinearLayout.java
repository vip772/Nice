package android.widget;

public class LinearLayout extends android.view.ViewGroup {
    public static final int VERTICAL = 1;
    private int orientation = 1;

    public static class LayoutParams extends android.view.ViewGroup.LayoutParams {
        public float weight;
        public int gravity;
        public int leftMargin, topMargin, rightMargin, bottomMargin;

        public LayoutParams(int a, int b) {
            super(a, b);
        }

        public LayoutParams(LayoutParams value) {
            super(value);
            weight = value.weight;
            gravity = value.gravity;
            leftMargin = value.leftMargin;
            topMargin = value.topMargin;
            rightMargin = value.rightMargin;
            bottomMargin = value.bottomMargin;
        }

        public LayoutParams(android.view.ViewGroup.LayoutParams value) {
            super(value);
        }
    }

    public LinearLayout(android.content.Context context) {
        super(context);
    }

    public int getOrientation() {
        return orientation;
    }

    public void setOrientation(int value) {
        orientation = value;
    }
}
