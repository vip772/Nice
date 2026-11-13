package android.widget;

public class LinearLayout extends android.view.ViewGroup {
    public static final int HORIZONTAL = 0, VERTICAL = 1;
    private int orientation;

    public LinearLayout(android.content.Context context) {
        super(context);
    }

    public void setOrientation(int value) {
        orientation = value;
    }

    public int getOrientation() {
        return orientation;
    }

    public static class LayoutParams extends android.view.ViewGroup.MarginLayoutParams {
        public int gravity;
        public float weight;

        public LayoutParams(int width, int height) {
            super(width, height);
        }

        public LayoutParams(android.view.ViewGroup.LayoutParams value) {
            this(value.width, value.height);
            if (value instanceof android.view.ViewGroup.MarginLayoutParams margin) {
                leftMargin = margin.leftMargin;
                topMargin = margin.topMargin;
                rightMargin = margin.rightMargin;
                bottomMargin = margin.bottomMargin;
            }
        }

        public LayoutParams(LayoutParams value) {
            this((android.view.ViewGroup.LayoutParams) value);
            gravity = value.gravity;
            weight = value.weight;
        }
    }
}
