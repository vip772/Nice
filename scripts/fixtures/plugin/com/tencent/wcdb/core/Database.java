package com.tencent.wcdb.core;
public class Database {
    public String path;
    public java.util.function.BiFunction<String, Object[], android.database.Cursor> read;
    public String getPath() { return path; }
}
