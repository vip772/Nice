package zp0;

/** Reuse the test SQL engine, never a legacy reflection declaration. A replacement
 * SQLite double must expose a new database identity even for the same account. */
public final class j1 {
    private static final b0 storage = new b0();
    private static gp0.j1.DB current;

    public static synchronized b0 x() {
        var db = gp0.j1.storage.f;
        if (db != current) {
            current = db;
            storage.f = db::B;
        }
        return storage;
    }
}
