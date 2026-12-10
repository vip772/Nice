package qf5;

public interface k0 {
    default String getPath() { return null; }
    android.database.Cursor B(String sql, String[] args);
    default android.database.Cursor f(String sql, String[] args, int mode) { return B(sql, args); }
}
