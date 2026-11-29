package com.nice.mm.runtime.host;

/** Account/writer identity boundary with deterministic acquisition-time switch injection. */
public final class HostDirectory implements AutoCloseable {
    public static String currentAccount = "fixture-account";
    public static com.nice.mm.runtime.ChatRecordDb db = com.nice.mm.runtime.ChatRecordDb.forAccount(currentAccount);
    public static com.tencent.wcdb.database.SQLiteDatabase writer = writer(currentAccount);
    public static Runnable writerLookup;
    public static RuntimeException identityFailure;
    private static com.tencent.wcdb.database.SQLiteDatabase writer(String account) {
        var result = new com.tencent.wcdb.database.SQLiteDatabase(); result.fixtureAccount = account; return result;
    }
    public static void switchAccount(String account) {
        currentAccount = account; db = com.nice.mm.runtime.ChatRecordDb.forAccount(account); writer = writer(account);
    }
    public static void reset() { writerLookup = null; identityFailure = null; switchAccount("fixture-account"); }
    public String account() { return currentAccount; }
    public Object databaseIdentity() { if (identityFailure != null) throw identityFailure; return db; }
    public Object writeDatabaseIdentity() {
        var captured = writer;
        Runnable action = writerLookup; writerLookup = null;
        if (action != null) action.run();
        return captured;
    }
    public java.util.List<String> groups() { return java.util.List.of(); }
    public String groupForRow(String value) { return "room@chatroom"; }
    public String displayName(String value) { return value; }
    public String avatarUrl(String value) { return ""; }
    public String memberDisplayName(String group, String member) { return member; }
    public java.util.List<String> members(String value) { return java.util.List.of(); }
    public void close() { }
}
