package com.nice.mm.runtime.host.frienddirect;

import android.database.Cursor;
import com.nice.mm.runtime.host.groupstatistics.GroupStatisticsQuery;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;

/** Worker-only, target-group friend intersection. No message text, member blob, or avatar URL escapes. */
public final class FriendDirectQuery {
    public static final int PAGE_SIZE = 32;
    public static final int MAX_MEMBERS = 32768;
    public static final int MAX_ID_CHARS = 512;
    public static final int MAX_NAME_CHARS = 256;
    public record Entry(String id, String name) { }
    public record Page(List<Entry> entries, boolean more) { }

    private static final String TARGET = "WITH target AS (SELECT CASE WHEN memberlist IS NOT NULL "
            + "AND length(memberlist)<=" + GroupStatisticsQuery.MAX_MEMBER_CHARS
            + " AND length(CAST(memberlist AS BLOB))<=" + GroupStatisticsQuery.MAX_MEMBER_UTF8_BYTES
            + " THEN memberlist ELSE NULL END AS members FROM chatroom WHERE chatroomname=? LIMIT 1) ";
    private static final String FRIEND = "r.verifyFlag=0 AND (r.type & 1)!=0 AND (r.type & 8)=0 AND (r.type & 32)=0 "
            + "AND r.encryptUsername!='' AND r.username<>? "
            + "AND r.username NOT LIKE '%@chatroom' AND r.username NOT LIKE '%@im.chatroom' "
            + "AND r.username NOT LIKE 'gh!_%' ESCAPE '!' "
            + "AND r.username NOT IN ('filehelper','fmessage','tmessage','qqmail','weixin','floatbottle',"
            + "'medianote','newsapp','masssend','feedsapp','blogapp') "
            + "AND instr(';'||g.members||';',';'||r.username||';')>0";
    private static final String COUNT = TARGET
            + "SELECT CASE WHEN g.members IS NULL THEN -1 ELSE "
            + "(SELECT COUNT(*) FROM rcontact r WHERE " + FRIEND + ") END FROM target g";
    private static final String PAGE = TARGET
            + "SELECT id,name FROM (SELECT substr(r.username,1,513) AS id,"
            + "substr(CASE WHEN COALESCE(r.nickname,'')<>'' THEN r.nickname "
            + "WHEN COALESCE(r.conRemark,'')<>'' THEN r.conRemark ELSE r.username END,1,257) AS name "
            + "FROM target g CROSS JOIN rcontact r WHERE g.members IS NOT NULL AND " + FRIEND
            + " ORDER BY r.username LIMIT " + (PAGE_SIZE + 1) + " OFFSET ?) "
            + "UNION ALL SELECT NULL,NULL WHERE NOT EXISTS (SELECT 1 FROM target WHERE members IS NOT NULL)";

    private FriendDirectQuery() { }

    /** -1 means unavailable/cancelled/over capacity; zero is a verified empty intersection. */
    public static int count(GroupStatisticsQuery.Database database, String group, String self,
                            BooleanSupplier current) throws Exception {
        validate(database, group, self, current);
        if (!active(current)) return -1;
        database.requireCurrent();
        try (Cursor cursor = database.query(COUNT, new String[]{group, self})) {
            if (cursor == null || !cursor.moveToFirst() || cursor.isNull(0) || !active(current)) return -1;
            int count = cursor.getInt(0);
            return count >= 0 && count <= MAX_MEMBERS ? count : -1;
        } finally { database.requireCurrent(); }
    }

    /** A single bounded SQL page; null remains distinct from a valid empty page. */
    public static Page page(GroupStatisticsQuery.Database database, String group, String self, int offset,
                            BooleanSupplier current) throws Exception {
        validate(database, group, self, current);
        if (offset < 0 || offset > MAX_MEMBERS) throw new IllegalArgumentException("Friend page offset capacity");
        if (!active(current)) return null;
        database.requireCurrent();
        var entries = new ArrayList<Entry>(PAGE_SIZE);
        boolean more = false;
        try (Cursor cursor = database.query(PAGE, new String[]{group, self, Integer.toString(offset)})) {
            if (cursor == null) return null;
            while (cursor.moveToNext()) {
                if (!active(current) || cursor.isNull(0)) return null;
                if (offset + entries.size() >= MAX_MEMBERS) return new Page(List.copyOf(entries), false);
                if (entries.size() == PAGE_SIZE) { more = true; break; }
                String id = cursor.getString(0);
                if (id == null || id.isBlank() || id.length() > MAX_ID_CHARS || id.equals(self)
                        || id.startsWith("gh_") || id.endsWith("@chatroom") || id.endsWith("@im.chatroom"))
                    throw new IllegalStateException("Friend page identity capacity");
                String name = cursor.isNull(1) ? id : cursor.getString(1);
                if (name == null || name.isBlank()) name = id;
                if (name.length() > MAX_NAME_CHARS) {
                    int end = MAX_NAME_CHARS;
                    if (Character.isHighSurrogate(name.charAt(end - 1)) && Character.isLowSurrogate(name.charAt(end))) end--;
                    name = name.substring(0, end);
                }
                entries.add(new Entry(id, name));
            }
        } finally { database.requireCurrent(); }
        return active(current) ? new Page(List.copyOf(entries), more) : null;
    }

    private static void validate(GroupStatisticsQuery.Database database, String group, String self,
                                 BooleanSupplier current) {
        if (database == null || current == null || group == null || group.isBlank() || group.length() > MAX_ID_CHARS
                || (!group.endsWith("@chatroom") && !group.endsWith("@im.chatroom"))
                || self == null || self.isBlank() || self.length() > MAX_ID_CHARS)
            throw new IllegalArgumentException("Friend directory identity");
    }
    private static boolean active(BooleanSupplier current) {
        return !Thread.currentThread().isInterrupted() && current.getAsBoolean();
    }
}
