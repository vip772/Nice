package android.widget;

public class TextView extends android.view.View {
    public enum BufferType {
        NORMAL,
        SPANNABLE,
        EDITABLE
    }

    private CharSequence text = "";
    private final android.text.TextPaint paint = new android.text.TextPaint();

    public TextView(android.content.Context context) {
        super(context);
    }

    public CharSequence getText() {
        return text;
    }

    public void setText(CharSequence value) {
        text = value;
    }

    public float getTextSize() {
        return 14;
    }

    public void setTextSize(int unit, float value) {}

    private android.content.res.ColorStateList colors;

    public void setTextColor(int value) {
        colors = new android.content.res.ColorStateList(value);
    }

    public void setTextColor(android.content.res.ColorStateList value) {
        colors = value;
    }

    public android.content.res.ColorStateList getTextColors() {
        return colors;
    }

    public android.graphics.Typeface getTypeface() {
        return null;
    }

    public void setTypeface(android.graphics.Typeface value) {}

    public int getGravity() {
        return 0;
    }

    public void setGravity(int value) {}

    public boolean getIncludeFontPadding() {
        return false;
    }

    public void setIncludeFontPadding(boolean value) {}

    public float getLineSpacingExtra() {
        return 0;
    }

    public float getLineSpacingMultiplier() {
        return 1;
    }

    public void setLineSpacing(float a, float b) {}

    public android.text.TextPaint getPaint() {
        return paint;
    }
}
