package android.app;

import android.content.Context;
import android.content.DialogInterface;
import android.view.View;

/** Records widget input and Android's close-on-button/list selection order, not a platform window. */
public final class AlertDialog extends Dialog {
    public static AlertDialog latest;
    public static boolean failNextShow;
    public final Context context;
    public final CharSequence title, message;
    public final View content, header;
    public final CharSequence[] items;
    public final boolean[] checked;
    private final DialogInterface.OnClickListener positive, negative, choice;
    private final DialogInterface.OnMultiChoiceClickListener multi;

    private AlertDialog(Builder builder) {
        context = builder.context;
        title = builder.title;
        message = builder.message;
        content = builder.content;
        header = builder.header;
        items = builder.items;
        checked = builder.checked;
        positive = builder.positive;
        negative = builder.negative;
        choice = builder.choice;
        multi = builder.multi;
    }

    @Override public void show() {
        if (failNextShow) {
            failNextShow = false;
            throw new IllegalStateException("show fault");
        }
        super.show();
    }
    public void confirm() { click(positive, DialogInterface.BUTTON_POSITIVE); }
    public void cancelButton() { click(negative, DialogInterface.BUTTON_NEGATIVE); }
    public void choose(int index) { click(choice, index); }
    public void toggle(int index, boolean on) { checked[index] = on; multi.onClick(this, index, on); }
    private void click(DialogInterface.OnClickListener listener, int value) {
        if (listener != null) listener.onClick(this, value);
        dismiss();
    }

    public static final class Builder {
        private final Context context;
        private CharSequence title, message;
        private View content, header;
        private CharSequence[] items;
        private boolean[] checked;
        private DialogInterface.OnClickListener positive, negative, choice;
        private DialogInterface.OnMultiChoiceClickListener multi;
        public Builder(Context context) { this.context = context; }
        public Builder setTitle(CharSequence value) { title = value; return this; }
        public Builder setMessage(CharSequence value) { message = value; return this; }
        public Builder setView(View view) { content = view; return this; }
        public Builder setCustomTitle(View view) { header = view; return this; }
        public Builder setItems(CharSequence[] values, DialogInterface.OnClickListener listener) {
            items = values; choice = listener; return this;
        }
        public Builder setMultiChoiceItems(CharSequence[] values, boolean[] marked, DialogInterface.OnMultiChoiceClickListener listener) {
            items = values; checked = marked; multi = listener; return this;
        }
        public Builder setPositiveButton(CharSequence label, DialogInterface.OnClickListener listener) { positive = listener; return this; }
        public Builder setNegativeButton(CharSequence label, DialogInterface.OnClickListener listener) { negative = listener; return this; }
        public AlertDialog create() { return latest = new AlertDialog(this); }
    }
}
