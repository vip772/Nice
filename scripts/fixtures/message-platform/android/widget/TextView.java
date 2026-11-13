package android.widget;

public class TextView extends android.view.View {
    private int maxWidth=Integer.MAX_VALUE;private android.text.TextUtils.TruncateAt ellipsize;
    public int getMaxWidth(){return maxWidth;}public void setMaxWidth(int value){maxWidth=value;}public void setHorizontallyScrolling(boolean value){}
    public android.text.TextUtils.TruncateAt getEllipsize(){return ellipsize;}
    private int maxLines=Integer.MAX_VALUE;public int getMaxLines(){return maxLines;}public void setMaxLines(int value){maxLines=value;}
    public void setSingleLine(boolean value){maxLines=value?1:Integer.MAX_VALUE;}public void setSingleLine(){maxLines=1;}public void setEllipsize(android.text.TextUtils.TruncateAt value){ellipsize=value;}
    public int getCurrentTextColor(){return 0;}public void setTextSize(float value){}public void setTextIsSelectable(boolean value){}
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
