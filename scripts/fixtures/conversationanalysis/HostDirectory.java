package com.nice.mm.runtime.host;

import java.util.List;
import java.util.Map;

/** Synthetic directory for installer and ownership checks. Production SQL runs in the SQLite suites. */
public final class HostDirectory implements AutoCloseable {
    public Object database = new Object();
    public String user = "self";
    public int reads;
    public Runnable afterRead;
    public Object databaseIdentity() { return database; }
    public String account() { return user; }
    public void close() {}
    public List<String> members(String room) { return List.of("self", "author"); }
    public String memberDisplayName(String room, String id) { return "Member"; }
    private void read(String room, String table) {
        if (!"test@chatroom".equals(room) || !"message_2".equals(table)) throw new AssertionError("wrong partition");
        reads++;
        if (afterRead != null) afterRead.run();
    }
    public Map<String,Object> analysisSummary(String room, long a, long b, String self, String table) {
        read(room, table);
        return Map.of("historyTotal", 7L, "periodTotal", 3L, "speakers", 2L);
    }
    public List<Map<String,Object>> analysisRanking(String room, long a, long b, String self, String table) {
        read(room, table);
        return List.of(Map.of("sender", "author", "count", 2));
    }
    public List<Map<String,Object>> analysisMessages(String room, long a, long b, int limit, String table) {
        read(room, table);
        return List.of(Map.of("content", "synthetic"));
    }
}
