package android.widget;
import android.content.Context;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
/** Records the exact text shown by the production owner; no Android UI is simulated. */
public final class Toast {
    public static final int LENGTH_SHORT = 0;
    public static final Queue<String> shown = new ConcurrentLinkedQueue<>();
    private final CharSequence text;
    private Toast(CharSequence text) { this.text = text; }
    public static Toast makeText(Context context, CharSequence text, int duration) { return new Toast(text); }
    public void show() { shown.add(text.toString()); }
}
