package android.os;
/** Deterministic local platform double; not Android Binder or scheduling. */
public final class Looper {
    private static final Looper MAIN=new Looper();
    private static final Thread MAIN_THREAD=Thread.currentThread();
    public static Looper getMainLooper(){return MAIN;}
    public static Looper myLooper(){return Thread.currentThread()==MAIN_THREAD?MAIN:null;}
}