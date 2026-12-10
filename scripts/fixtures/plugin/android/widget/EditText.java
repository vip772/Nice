package android.widget;
import android.text.Editable;
import android.text.InputFilter;
public final class EditText extends TextView {
    public CharSequence hint;
    public int caret;
    public boolean singleLine;
    private int limit = Integer.MAX_VALUE;
    public EditText(android.content.Context context) { super(context); }
    public void setSingleLine(boolean value) { singleLine = value; }
    public void setSelection(int index) { caret = index; }
    public void setHint(CharSequence value) { hint = value; }
    public boolean requestFocus() { return true; }
    public void setInputType(int inputType) { }
    public void setFilters(InputFilter[] filters) {
        for (InputFilter filter : filters) if (filter instanceof InputFilter.LengthFilter length) limit = length.getMax();
    }
    @Override public void setText(CharSequence value) { super.setText(value.subSequence(0, Math.min(value.length(), limit))); }
    @Override public Editable getText() {
        return (Editable) java.lang.reflect.Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{Editable.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "toString" -> text.toString();
                    case "length" -> text.length();
                    default -> throw new UnsupportedOperationException(method.getName());
                });
    }
}
