package android.os;
public final class Binder {
    private Binder() { }
    public static int getCallingUid() { return Process.myUid(); }
    public static long clearCallingIdentity() { throw new AssertionError("unexpected host handshake"); }
    public static void restoreCallingIdentity(long token) { throw new AssertionError("unexpected host handshake"); }
}
