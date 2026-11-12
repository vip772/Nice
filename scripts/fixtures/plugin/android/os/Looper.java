package android.os;
/** Deterministic local platform double; not Android Binder or scheduling. */
public final class Looper {
    private static final Looper MAIN=new Looper();
    public static Looper getMainLooper(){return MAIN;}
    public static Looper myLooper(){return MAIN;}
}