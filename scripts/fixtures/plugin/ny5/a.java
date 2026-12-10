package ny5;
public class a {
    public static android.database.Cursor g(com.tencent.wcdb.core.Database db, String sql, Object[] values,
                                            android.os.CancellationSignal cancel) {
        return db.read.apply(sql, values);
    }
}
