package android.os;

/** Main/worker identity boundary used by the real services' thread guards. */
public final class Looper {
    private static final Thread mainThread = Thread.currentThread();
    private static final Looper main = new Looper();
    private static final ThreadLocal<Boolean> control = new ThreadLocal<>();
    private Looper() { }
    public static Looper getMainLooper() { return main; }
    public static Looper myLooper() {
        return Thread.currentThread() == mainThread && !Boolean.TRUE.equals(control.get()) ? main : null;
    }
    @FunctionalInterface public interface Work { void run() throws Exception; }
    public static void worker(Work action) throws Exception {
        Boolean previous = control.get();
        control.set(true);
        try { action.run(); }
        finally { if (previous == null) control.remove(); else control.set(previous); }
    }
}
