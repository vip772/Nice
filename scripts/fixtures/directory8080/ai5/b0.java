package ai5;

/** Exact 8080 wrapper shape; all reads delegate to synthetic local SQLite. */
public final class b0 implements gg5.k0 {
    public final Object a = new Object();
    public final gp0.j1.DB delegate = new gp0.j1.DB();

    @Override public android.database.Cursor B(String sql, String[] arguments) {
        android.database.Cursor cursor = delegate.B(sql, arguments);
        if (cursor == null) return null;
        return new android.database.Cursor() {
            public boolean moveToFirst() { return cursor.moveToFirst(); }
            public boolean moveToNext() { return cursor.moveToNext(); }
            public boolean isNull(int index) { return cursor.isNull(index); }
            public String getString(int index) { return cursor.getString(index); }
            public byte[] getBlob(int index) { return cursor.getBlob(index); }
            public int getColumnIndexOrThrow(String name) {
                String[] columns = sql.contains("AS historyTotal")
                        ? new String[]{"historyTotal", "periodTotal", "speakers"}
                        : new String[]{"content", "type", "createTime", "isSend"};
                for (int index = 0; index < columns.length; index++) if (columns[index].equals(name)) return index;
                throw new IllegalArgumentException(name);
            }
            public void close() { cursor.close(); }
        };
    }
}
