package com.nice.mm.runtime.host.groupstatistics;

import android.database.Cursor;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.function.BooleanSupplier;

/** PL counting semantics with a single bounded worker snapshot and no retained contact/blob cache. */
public final class GroupStatisticsQuery {
    /** One serial query: bounded text/set/batch, CursorWindow and materialization/decoder headroom. */
    public static final long SCRATCH_BYTES = 16L * 1024 * 1024;
    public static final int MAX_MEMBER_CHARS = 1024 * 1024;
    public static final int MAX_MEMBER_UTF8_BYTES = 4 * 1024 * 1024;
    public static final int MAX_UNIQUE_MEMBERS = 32 * 1024;
    public static final int BATCH_SIZE = 200;

    public record Counts(int male, int female, int unknown, int friends) { }
    public interface Database {
        Cursor query(String sql, String[] arguments) throws Exception;
        /** Worker-only account/database identity barrier before and after every SQL cursor. */
        default void requireCurrent() throws Exception { }
    }

    private GroupStatisticsQuery() { }

    /** Null is unavailable/cancelled/over capacity, never a fabricated all-zero snapshot. */
    public static Counts read(Database database, String group, BooleanSupplier current) throws Exception {
        if (database == null || group == null ||
                (!group.endsWith("@chatroom") && !group.endsWith("@im.chatroom")) || !active(current)) return null;
        LinkedHashSet<String> members = members(database, group, current);
        if (members == null || members.isEmpty() || !active(current)) return null;
        String self;
        database.requireCurrent();
        try (Cursor cursor = database.query("SELECT value FROM userinfo WHERE id=2 LIMIT 1", new String[0])) {
            if (cursor == null || !cursor.moveToFirst()) return null;
            self = cursor.getString(0);
        } finally { database.requireCurrent(); }
        if (self == null || self.isEmpty() || !active(current)) return null;
        int male = 0, female = 0, friends = 0;
        var iterator = members.iterator();
        var batch = new ArrayList<String>(BATCH_SIZE);
        while (iterator.hasNext()) {
            if (!active(current)) return null;
            batch.clear();
            while (iterator.hasNext() && batch.size() < BATCH_SIZE) batch.add(iterator.next());
            String placeholders = String.join(",", Collections.nCopies(batch.size(), "?"));
            // Preserve the source friend CASE verbatim; only project the sex parser's used bytes.
            String sql = "SELECT r.username,substr(r.lvbuff,1,9),substr(r.lvbuff,-1,1),CASE WHEN r.verifyFlag=0 "
                    + "AND (r.type & 1)!=0 AND (r.type & 8)=0 AND (r.type & 32)=0 "
                    + "AND r.username NOT LIKE '%chatroom' "
                    + "AND (r.encryptUsername!='' OR r.username=(SELECT value FROM userinfo WHERE id=2)) "
                    + "THEN 1 ELSE 0 END FROM rcontact r WHERE r.username IN (" + placeholders + ")";
            database.requireCurrent();
            try (Cursor cursor = database.query(sql, batch.toArray(new String[0]))) {
                if (cursor == null) return null;
                while (cursor.moveToNext()) {
                    if (!active(current)) return null;
                    int gender = gender(cursor.isNull(1) ? null : cursor.getBlob(1),
                            cursor.isNull(2) ? null : cursor.getBlob(2));
                    if (gender == 1) male++;
                    else if (gender == 2) female++;
                    if (!self.equals(cursor.getString(0)) && cursor.getInt(3) == 1) friends++;
                }
            } finally { database.requireCurrent(); }
        }
        return active(current) ? new Counts(male, female, members.size() - male - female, friends) : null;
    }

    private static LinkedHashSet<String> members(Database database, String group, BooleanSupplier current) throws Exception {
        String value;
        database.requireCurrent();
        // CASE and byte length are evaluated in the same SQL read: a growing row cannot escape a preflight guard.
        String sql = "SELECT CASE WHEN length(CAST(memberlist AS BLOB))<=" + MAX_MEMBER_UTF8_BYTES
                + " THEN memberlist ELSE NULL END FROM chatroom WHERE chatroomname=? LIMIT 1";
        try (Cursor cursor = database.query(sql, new String[]{group})) {
            if (cursor == null || !cursor.moveToFirst() || cursor.isNull(0)) return null;
            value = cursor.getString(0);
        } finally { database.requireCurrent(); }
        if (value == null || value.length() > MAX_MEMBER_CHARS || !active(current)) return null;
        var members = new LinkedHashSet<String>();
        // Unlike split(";"), a separator-heavy value cannot allocate an unbounded intermediate array.
        int start = 0;
        for (int index = 0; index <= value.length(); index++) {
            if ((index & 1023) == 0 && !active(current)) return null;
            if (index != value.length() && value.charAt(index) != ';') continue;
            if (index > start) {
                members.add(value.substring(start, index));
                if (members.size() > MAX_UNIQUE_MEMBERS) return null;
            }
            start = index + 1;
        }
        return members;
    }

    /** Source reads big-endian offset 5 only after validating its outer '{' / '}' markers. */
    public static int gender(byte[] prefix, byte[] tail) {
        if (prefix == null || prefix.length < 9 || tail == null || tail.length != 1 ||
                prefix[0] != 123 || tail[0] != 125) return 0;
        return ((prefix[5] & 255) << 24) | ((prefix[6] & 255) << 16) |
                ((prefix[7] & 255) << 8) | (prefix[8] & 255);
    }

    private static boolean active(BooleanSupplier current) {
        return !Thread.currentThread().isInterrupted() && current.getAsBoolean();
    }
}
