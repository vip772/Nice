package com.nice.mm.runtime.host.frienddirect;

import android.database.Cursor;
import com.nice.mm.runtime.host.groupstatistics.GroupStatisticsQuery;
import java.io.BufferedWriter;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/** Executes production SQL verbatim against synthetic SQLite; Android Cursor remains an explicit JVM substitute. */
public final class FriendDirectQueryChecks {
    private static int assertions;
    private static final String ROOM = "target@chatroom", SELF = "self";
    private static void check(boolean value, String label) { assertions++; if (!value) throw new AssertionError(label); }
    private static final class Database implements GroupStatisticsQuery.Database {
        int opened, closed, barriers, reads;
        Runnable onRow = () -> { };
        boolean failBarrier, failRow;
        @Override public void requireCurrent() {
            barriers++;
            if (failBarrier) throw new IllegalStateException("Synthetic account changed");
        }
        @Override public Cursor query(String sql, String[] arguments) throws Exception {
            reads++;
            Process process = new ProcessBuilder("python3", System.getProperty("friend.bridge"), System.getProperty("friend.database"))
                    .redirectErrorStream(true).start();
            try (var writer = new BufferedWriter(new OutputStreamWriter(process.getOutputStream(), StandardCharsets.UTF_8))) {
                writer.write(encode(sql)); writer.newLine();
                for (String argument : arguments) { writer.write(encode(argument)); writer.newLine(); }
            }
            String output;
            try (var input = process.getInputStream()) { output = new String(input.readAllBytes(), StandardCharsets.UTF_8); }
            if (process.waitFor() != 0) throw new IllegalStateException("SQLite bridge: " + output);
            List<String[]> rows = new ArrayList<>();
            for (String line : output.split("\\R")) {
                if (line.isEmpty()) continue;
                String[] values = line.split("\\t", -1);
                for (int index = 0; index < values.length; index++) {
                    String value = values[index];
                    values[index] = value.equals("N") ? null : new String(Base64.getDecoder().decode(value.substring(1)), StandardCharsets.UTF_8);
                }
                rows.add(values);
            }
            opened++;
            return new Cursor() {
                int index = -1;
                boolean finished;
                public boolean moveToFirst() { index = 0; return !rows.isEmpty(); }
                public boolean moveToNext() { onRow.run(); if (failRow) throw new IllegalStateException("Synthetic cursor failure"); return ++index < rows.size(); }
                public boolean isNull(int column) { return rows.get(index)[column] == null; }
                public String getString(int column) { return rows.get(index)[column]; }
                public byte[] getBlob(int column) { throw new AssertionError("Friend query must not materialize BLOBs"); }
                public int getInt(int column) { return Integer.parseInt(getString(column)); }
                public void close() { if (!finished) { finished = true; closed++; } }
            };
        }
    }
    private static String encode(String value) { return Base64.getEncoder().encodeToString(value.getBytes(StandardCharsets.UTF_8)); }
    private static void expectFailure(Runnable action, String label) {
        boolean failed = false;
        try { action.run(); } catch (IllegalArgumentException expected) { failed = true; }
        check(failed, label);
    }
    public static void main(String[] ignored) throws Exception {
        Database database = new Database();
        check(FriendDirectQuery.count(database, ROOM, SELF, () -> true) == 75, "count exact current-group friendship intersection");
        var first = FriendDirectQuery.page(database, ROOM, SELF, 0, () -> true);
        check(first != null && first.entries().size() == 32 && first.more(), "first page 32 with more");
        check(first.entries().get(0).id().equals("friend000") && first.entries().get(31).id().equals("friend031"), "stable username order");
        check(first.entries().get(0).name().equals("备注零"), "friend remark takes precedence over nickname");
        check(first.entries().get(1).name().equals("备注一"), "remark remains available without a nickname");
        check(first.entries().get(2).name().equals("friend002"), "missing name uses username");
        var middle = FriendDirectQuery.page(database, ROOM, SELF, 32, () -> true);
        var last = FriendDirectQuery.page(database, ROOM, SELF, 64, () -> true);
        check(middle != null && middle.entries().size() == 32 && middle.more(), "middle page");
        check(last != null && last.entries().size() == 11 && !last.more(), "last page all members reachable");
        check(last.entries().get(10).id().equals("friend074"), "last friend preserved");
        check(FriendDirectQuery.count(database, "large@chatroom", SELF, () -> true) == 257, "large group not truncated by legacy 200-contact picker");
        var largeTail = FriendDirectQuery.page(database, "large@chatroom", SELF, 256, () -> true);
        check(largeTail != null && largeTail.entries().size() == 1 && largeTail.entries().get(0).id().equals("large256") && !largeTail.more(), "random access reaches all large-group friends");
        check(largeTail.entries().get(0).name().equals("大群好友256"), "missing remark falls back to original nickname");
        check(FriendDirectQuery.page(database, ROOM, SELF, 32, () -> true).equals(middle), "random backwards page stable");
        check(FriendDirectQuery.page(database, ROOM, SELF, 75, () -> true).entries().isEmpty(), "past final page valid empty");
        check(FriendDirectQuery.page(database, ROOM, SELF, 32768, () -> true).entries().isEmpty(), "maximum offset boundary");
        check(FriendDirectQuery.count(database, "empty@chatroom", SELF, () -> true) == 0, "valid empty room count");
        var empty = FriendDirectQuery.page(database, "empty@chatroom", SELF, 0, () -> true);
        check(empty != null && empty.entries().isEmpty() && !empty.more(), "valid empty room page");
        check(FriendDirectQuery.count(database, "missing@chatroom", SELF, () -> true) == -1, "missing room count unavailable");
        check(FriendDirectQuery.page(database, "missing@chatroom", SELF, 64, () -> true) == null, "missing room page unavailable beyond first page");
        check(FriendDirectQuery.count(database, "oversized@chatroom", SELF, () -> true) == -1, "oversized member string rejected");
        check(FriendDirectQuery.page(database, "oversized@chatroom", SELF, 0, () -> true) == null, "oversized page unavailable");
        check(FriendDirectQuery.count(database, "null@chatroom", SELF, () -> true) == -1, "null membership unavailable");
        check(FriendDirectQuery.count(database, "target@im.chatroom", SELF, () -> true) == 1, "enterprise group accepted");
        check(FriendDirectQuery.count(database, "prefix@chatroom", SELF, () -> true) == 1, "delimiter membership excludes prefix collision");
        var unicode = FriendDirectQuery.page(database, "unicode@chatroom", SELF, 0, () -> true);
        String name = unicode.entries().get(0).name();
        check(name.length() == 255 && !Character.isSurrogate(name.charAt(name.length() - 1)), "UTF16 safe name clamp");
        int reads = database.reads;
        check(FriendDirectQuery.count(database, ROOM, SELF, () -> false) == -1, "prequery cancellation count");
        check(FriendDirectQuery.page(database, ROOM, SELF, 0, () -> false) == null && database.reads == reads, "prequery cancellation no SQL");
        AtomicBoolean active = new AtomicBoolean(true);
        database.onRow = () -> active.set(false);
        check(FriendDirectQuery.page(database, ROOM, SELF, 0, active::get) == null, "cancelled page never escapes");
        database.onRow = () -> { };
        database.onRow = () -> database.failBarrier = true;
        boolean failed = false;
        try { FriendDirectQuery.page(database, ROOM, SELF, 0, () -> true); }
        catch (IllegalStateException expected) { failed = true; }
        check(failed, "account invalidation after query rejects result");
        database.failBarrier = false;
        database.onRow = () -> { };
        database.failRow = true;
        failed = false;
        try { FriendDirectQuery.page(database, ROOM, SELF, 0, () -> true); }
        catch (IllegalStateException expected) { failed = true; }
        check(failed, "cursor failure propagates");
        database.failRow = false;
        expectFailure(() -> { try { FriendDirectQuery.page(database, ROOM, SELF, -1, () -> true); } catch (RuntimeException value) { throw value; } catch (Exception value) { throw new AssertionError(value); } }, "negative offset rejected");
        expectFailure(() -> { try { FriendDirectQuery.page(database, ROOM, SELF, 32769, () -> true); } catch (RuntimeException value) { throw value; } catch (Exception value) { throw new AssertionError(value); } }, "offset over maximum rejected");
        check(database.opened == database.closed, "all cursors close on success, cancellation and exceptions");
        check(database.barriers >= database.reads * 2, "identity barriers bracket each read");
        System.out.println("PASS friend direct production query: " + assertions + " assertions; SQLite reads=" + database.reads
                + "; cursors=" + database.closed + "/" + database.opened + "; identity barriers=" + database.barriers);
    }
}
