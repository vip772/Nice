package android.widget;
public class TextView extends android.view.View {
    protected CharSequence text = "";
    public TextView(android.content.Context context) { }
    public void setText(CharSequence value) { text = value; }
    public CharSequence getText() { return text; }
    public int length() { return text.length(); }
    public void setTextAppearance(int style) { }
    public void setTextIsSelectable(boolean value) { }
    public void setTextSize(float value) { }
}
