package com.tencent.wcdb.compat;

/** Explicit host declaration for API102 adapter tests; no native database execution. */
public class SQLiteDatabase {
    public int updateWithOnConflict(String table, android.content.ContentValues values,
                                    String where, String[] arguments, int conflict) {
        return 1;
    }
}
