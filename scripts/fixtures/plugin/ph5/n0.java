package ph5;
public class n0 {
    public static final qs5.v5 INSTANCE = new qs5.v5();
    public static m service = INSTANCE;
    public static tc2.h6 favorites;
    public static tc2.x5 migration;
    public static Runnable after;
    public static m c(Class<?> type) {
        if (type == tc2.h6.class) return favorites;
        if (type == tc2.x5.class) return migration;
        if (after != null) after.run();
        return service;
    }
}
