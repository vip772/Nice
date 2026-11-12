package android.content;

public class ClipboardManager {
    public static ClipData last;

    public void setPrimaryClip(ClipData value) {
        last = value;
    }
}
