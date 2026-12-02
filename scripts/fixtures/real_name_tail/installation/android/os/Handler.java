package android.os;

/** Only platform callback delivery is simulated; real KeyedCallbacks retains its accounting. */
public final class Handler {
    private final Looper looper;
    public Handler(Looper looper) {
        if (looper != Looper.getMainLooper()) throw new UnsupportedOperationException("Fixture only delivers main callbacks");
        this.looper = looper;
    }
    public Looper getLooper() { return looper; }
    public boolean post(Runnable action) { return postDelayed(action, 0L); }
    public boolean postDelayed(Runnable action, long millis) { return ManualMainQueue.enqueue(this, action, millis); }
    public void removeCallbacks(Runnable action) { ManualMainQueue.remove(this, action); }
}
