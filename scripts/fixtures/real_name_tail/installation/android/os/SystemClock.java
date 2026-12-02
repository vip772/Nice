package android.os;

public final class SystemClock {
    private SystemClock() { }
    public static long elapsedRealtime() { return ManualMainQueue.now(); }
    public static long uptimeMillis() { return ManualMainQueue.now(); }
}
