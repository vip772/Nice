package com.nice.mm.runtime.host.groupstatistics;

import android.database.Cursor;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;

public final class DataChecks {
    private static int assertions;
    private static void check(boolean condition, String message) {
        assertions++;
        if (!condition) throw new AssertionError(message);
    }
    private static GroupStatisticsQuery.Counts read(GroupStatisticsQuery.Database database, String group, BooleanSupplier active) {
        try { return GroupStatisticsQuery.read(database, group, active); }
        catch (Exception unavailable) { return null; }
    }
    private static GroupStatisticsQuery.Counts original(ReferenceSource source, String group) {
        var result = source.getGroupMemberStatistics(group);
        return result == null ? null : new GroupStatisticsQuery.Counts(result.male, result.female, result.unknown, result.friends);
    }
    private static GroupStatisticsQuery.Counts same(SqliteDatabase database, String group) {
        var source = new ReferenceSource(database::query);
        var before = original(source, group);
        var after = read(database, group, () -> true);
        check(Objects.equals(before, after), "Source counting semantics differ for synthetic group");
        return after;
    }
    private static void genderEquivalence() {
        var random = new Random(0x102078L);
        int cases = 0;
        for (int length = 0; length < 300; length++) {
            for (int kind = 0; kind < 8; kind++) {
                byte[] value = new byte[length]; random.nextBytes(value);
                if (length > 0 && kind != 0) value[0] = 123;
                if (length > 0 && kind != 1) value[length - 1] = 125;
                if (length >= 10 && kind > 2) {
                    int gender = switch (kind) { case 3 -> 1; case 4 -> 2; case 5 -> 0; case 6 -> -1; default -> 0x12345678; };
                    for (int index = 0; index < 4; index++) value[5 + index] = (byte) (gender >>> (24 - index * 8));
                }
                byte[] prefix = Arrays.copyOf(value, Math.min(9, value.length));
                byte[] tail = value.length == 0 ? new byte[0] : new byte[]{value[value.length - 1]};
                check(GroupStatisticsQuery.gender(prefix, tail) == ReferenceSource.gender(value),
                        "Projected gender differs from unchanged full source parser");
                cases++;
            }
        }
        check(GroupStatisticsQuery.gender(null, null) == ReferenceSource.gender(null), "Null gender semantics");
        System.out.println("PASS gender projection: " + cases + " deterministic complete/short/corrupt blob cases match extracted unchanged PL parser");
    }
    private static void sqliteSemantics() throws Exception {
        var database = new SqliteDatabase();
        var room = same(database, "room@chatroom");
        check(new GroupStatisticsQuery.Counts(4, 4, 4, 5).equals(room),
                "Independent mixed-sex/friend/self/missing-contact truth table");
        check(new GroupStatisticsQuery.Counts(4, 4, 4, 5).equals(
                        original(new ReferenceSource(database::query), "room@chatroom")),
                "Extracted PL reference independently matches the declared truth table");
        same(database, "enterprise@im.chatroom");
        check(same(database, "empty@chatroom") == null && same(database, "absent@chatroom") == null &&
                        same(database, "not-a-group") == null,
                "Empty/absent/invalid groups remain unavailable, not fabricated zero snapshots");
        int start = database.statements.size();
        var large = same(database, "large@chatroom");
        check(new GroupStatisticsQuery.Counts(1250, 1250, 2500, 5000).equals(large),
                "5000-member large group is not silently capped at historical 1000");
        var batches = database.statements.subList(start, database.statements.size()).stream()
                .filter(sql -> sql.contains("FROM rcontact r WHERE r.username IN ("))
                .toList();
        check(batches.size() == 50 && batches.stream().allMatch(sql ->
                        sql.chars().filter(c -> c == '?').count() == GroupStatisticsQuery.BATCH_SIZE),
                "Both independent source and projection execute 25 actual 200-ID batches");
        check(database.opened == database.closed, "Every source and projected SQLite cursor closes");
        System.out.println("PASS actual SQLite source/projected equivalence: independent truth table, deduplication, both group suffixes, self/friend flags, absent contacts, 5000 members and 25 x 200-ID batches per implementation");
    }
    private static final class BoundaryDatabase implements GroupStatisticsQuery.Database {
        String members;
        int queries, opened, closed, barriers;
        int failAt, nullAt, rejectBarrierAt;
        BoundaryDatabase(String members) { this.members = members; }
        public void requireCurrent() { if (++barriers == rejectBarrierAt) throw new IllegalStateException("fixture retired identity"); }
        public Cursor query(String sql, String[] arguments) {
            queries++;
            if (queries == failAt) throw new IllegalStateException("fixture SQL failure");
            if (queries == nullAt) return null;
            var rows = new ArrayList<Object[]>();
            if (sql.contains("FROM chatroom")) rows.add(new Object[]{members});
            else if (sql.startsWith("SELECT value FROM userinfo")) rows.add(new Object[]{"self"});
            opened++;
            return new Cursor() {
                int index = -1; boolean done;
                public boolean moveToFirst() { index = 0; return !rows.isEmpty(); }
                public boolean moveToNext() { return ++index < rows.size(); }
                public boolean isNull(int column) { return rows.get(index)[column] == null; }
                public String getString(int column) { return (String) rows.get(index)[column]; }
                public byte[] getBlob(int column) { return (byte[]) rows.get(index)[column]; }
                public int getInt(int column) { return Integer.parseInt(getString(column)); }
                public void close() { if (!done) { done = true; closed++; } }
            };
        }
    }
    private static void capacityAndFailure() throws Exception {
        String atTextLimit = "x;".repeat(GroupStatisticsQuery.MAX_MEMBER_CHARS / 2);
        var text = new BoundaryDatabase(atTextLimit);
        var exactText = read(text, "room@chatroom", () -> true);
        check(exactText != null && exactText.equals(new GroupStatisticsQuery.Counts(0, 0, 1, 0)),
                "Exact UTF16 input cap accepted with source empty-token and dedup semantics");
        text = new BoundaryDatabase(atTextLimit + "x");
        check(read(text, "room@chatroom", () -> true) == null && text.queries == 1,
                "Over UTF16 cap rejected without partial counts or extra queries");
        var builder = new StringBuilder();
        for (int index = 0; index < GroupStatisticsQuery.MAX_UNIQUE_MEMBERS; index++) builder.append('m').append(index).append(';');
        var exact = new BoundaryDatabase(builder.toString());
        check(read(exact, "room@chatroom", () -> true).unknown() == GroupStatisticsQuery.MAX_UNIQUE_MEMBERS,
                "Exact unique member cap accepted without source logic reduction");
        var excess = new BoundaryDatabase(builder + "extra;");
        check(read(excess, "room@chatroom", () -> true) == null && excess.queries == 1,
                "Excess unique member cap fails explicitly, not a truncated successful snapshot");
        for (int fail = 1; fail <= 3; fail++) {
            var exception = new BoundaryDatabase("one;two;"); exception.failAt = fail;
            check(read(exception, "room@chatroom", () -> true) == null, "SQL error is unavailable, not zero");
            check(exception.opened == exception.closed, "Exception path closes earlier cursors");
            var noCursor = new BoundaryDatabase("one;two;"); noCursor.nullAt = fail;
            check(read(noCursor, "room@chatroom", () -> true) == null, "Null cursor is unavailable");
            check(noCursor.opened == noCursor.closed, "Null path closes earlier cursors");
        }
        for (int barrier : new int[]{1, 2, 3, 4, 5, 6}) {
            var retired = new BoundaryDatabase("one;two;"); retired.rejectBarrierAt = barrier;
            check(read(retired, "room@chatroom", () -> true) == null && retired.opened == retired.closed,
                    "Identity retirement before/after each SQL rejects and closes cursor");
        }
        var cancel = new BoundaryDatabase("one;two;");
        var calls = new AtomicInteger();
        check(read(cancel, "room@chatroom", () -> calls.incrementAndGet() < 4) == null && cancel.opened == cancel.closed,
                "Ticket cancellation drops results and closes cursors");
        Thread.currentThread().interrupt();
        try { check(read(new BoundaryDatabase("one"), "room@chatroom", () -> true) == null, "Interrupt is not swallowed or treated as zero"); }
        finally { Thread.interrupted(); }
        var exactBytes = new SqliteDatabase();
        check(read(exactBytes, "byte-exact@chatroom", () -> true) == null && exactBytes.reads == 1 &&
                        !exactBytes.lastChatroomValueNull &&
                        exactBytes.lastChatroomValueChars == 4 * 1024 * 1024 &&
                        exactBytes.lastChatroomValueUtf8Bytes == 4 * 1024 * 1024,
                "Exact 4MiB UTF8 passes SQL byte CASE, is materialized once, then rejected by 1Mi UTF16 guard");
        var overBytes = new SqliteDatabase();
        check(read(overBytes, "byte-over@chatroom", () -> true) == null && overBytes.reads == 1 &&
                        overBytes.lastChatroomValueNull,
                "4MiB + 1 UTF8 is rejected in the same SQL read before Java materialization");
        check(exactBytes.opened == exactBytes.closed && overBytes.opened == overBytes.closed,
                "Exact/over byte-cap cursors close");
        System.out.println("PASS capacity/failure: exact/over 1Mi UTF16 and 4Mi UTF8, exact/over 32768 unique IDs, null/SQL errors, cancellation and six account/database barriers");
    }
    public static void main(String[] args) throws Exception {
        genderEquivalence(); sqliteSemantics(); capacityAndFailure();
        System.out.println("PASS data layer: " + assertions + " assertions; synthetic SQLite/explicit Cursor boundaries, not ART or real contacts");
    }
}
