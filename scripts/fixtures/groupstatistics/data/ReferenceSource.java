package com.nice.mm.runtime.host.groupstatistics;

import android.database.Cursor;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;

/**
 * De-identified reference extraction of PL WeChatContactApi statistics behavior.
 *
 * Provenance: /root/pl/app/src/main/java/t/mma/hooks/api/contact/WeChatContactApi.java
 * full-source SHA-256: 638acea367e181abababd05f65b5c958044df8d760f1da534f64b162c848cfcd
 * Extracted source anchors: getGroupMemberStatistics (lines 560-606),
 * parseLvContactProfile/readInt/readLong/readString/ensureRemaining (1584-1643),
 * LvContactProfile fields (1733-1738). This fixture intentionally omits contacts,
 * account data, logging, and unrelated API methods; the algorithm body is retained.
 */
public final class ReferenceSource {
    @FunctionalInterface
    public interface Database {
        Cursor rawQuery(String sql, String[] arguments) throws Exception;
    }

    public static final class GroupMemberStatistics {
        public final int male;
        public final int female;
        public final int unknown;
        public final int friends;
        private GroupMemberStatistics(int male, int female, int unknown, int friends) {
            this.male = male;
            this.female = female;
            this.unknown = unknown;
            this.friends = friends;
        }
        @Override public boolean equals(Object other) {
            if (!(other instanceof GroupMemberStatistics value)) return false;
            return male == value.male && female == value.female && unknown == value.unknown && friends == value.friends;
        }
        @Override public int hashCode() { return java.util.Objects.hash(male, female, unknown, friends); }
        @Override public String toString() {
            return "GroupMemberStatistics[" + male + "," + female + "," + unknown + "," + friends + "]";
        }
    }

    private final Database databaseApi;
    public ReferenceSource(Database databaseApi) { this.databaseApi = databaseApi; }

    private static boolean isGroup(String wxId) {
        return wxId != null && !wxId.isEmpty()
                && (wxId.endsWith("@chatroom") || wxId.endsWith("@im.chatroom"));
    }

    /** Extracted from PL WeChatContactApi.getGroupMemberStatistics; source semantics retained. */
    public GroupMemberStatistics getGroupMemberStatistics(String groupId) {
        if (!isGroup(groupId) || databaseApi == null) return null;
        try {
            LinkedHashSet<String> members = new LinkedHashSet<>();
            try (Cursor cursor = databaseApi.rawQuery(
                    "SELECT memberlist FROM chatroom WHERE chatroomname=? LIMIT 1", new String[]{groupId})) {
                if (cursor == null || !cursor.moveToFirst() || cursor.isNull(0)) return null;
                for (String member : cursor.getString(0).split(";")) {
                    if (member != null && !member.isEmpty()) members.add(member);
                }
            }
            if (members.isEmpty()) return null;
            String self;
            try (Cursor cursor = databaseApi.rawQuery(
                    "SELECT value FROM userinfo WHERE id=2 LIMIT 1", null)) {
                if (cursor == null || !cursor.moveToFirst()) return null;
                self = cursor.getString(0);
            }
            if (self == null || self.isEmpty()) return null;
            List<String> ids = new ArrayList<>(members);
            int male = 0, female = 0, friends = 0;
            for (int start = 0; start < ids.size(); start += 200) {
                if (Thread.currentThread().isInterrupted()) return null;
                List<String> batch = ids.subList(start, Math.min(start + 200, ids.size()));
                String placeholders = String.join(",", Collections.nCopies(batch.size(), "?"));
                String sql = "SELECT r.username,r.lvbuff,CASE WHEN r.verifyFlag=0 "
                        + "AND (r.type & 1)!=0 AND (r.type & 8)=0 AND (r.type & 32)=0 "
                        + "AND r.username NOT LIKE '%chatroom' "
                        + "AND (r.encryptUsername!='' OR r.username=(SELECT value FROM userinfo WHERE id=2)) "
                        + "THEN 1 ELSE 0 END FROM rcontact r WHERE r.username IN (" + placeholders + ")";
                try (Cursor cursor = databaseApi.rawQuery(sql, batch.toArray(new String[0]))) {
                    if (cursor == null) return null;
                    while (cursor.moveToNext()) {
                        if (Thread.currentThread().isInterrupted()) return null;
                        int gender = parseLvContactProfile(cursor.isNull(1) ? null : cursor.getBlob(1)).gender;
                        if (gender == 1) male++;
                        else if (gender == 2) female++;
                        if (!self.equals(cursor.getString(0)) && cursor.getInt(2) == 1) friends++;
                    }
                }
            }
            return new GroupMemberStatistics(male, female, members.size() - male - female, friends);
        } catch (Throwable ignored) {
            // The PL method logs here and returns null. No synthetic host text is retained.
            return null;
        }
    }

    public static int gender(byte[] lvbuff) { return parseLvContactProfile(lvbuff).gender; }

    /** Extracted parser body; malformed trailing fields preserve an already parsed gender. */
    private static LvContactProfile parseLvContactProfile(byte[] lvbuff) {
        LvContactProfile profile = new LvContactProfile();
        if (lvbuff == null || lvbuff.length < 2) return profile;
        if (lvbuff[0] != 123 || lvbuff[lvbuff.length - 1] != 125) return profile;
        try {
            ByteBuffer buffer = ByteBuffer.wrap(lvbuff);
            buffer.position(1);

            readInt(buffer);
            profile.gender = readInt(buffer);
            readString(buffer);
            readLong(buffer);
            readInt(buffer);
            readString(buffer);
            readString(buffer);
            readInt(buffer);
            readInt(buffer);
            readString(buffer);
            readString(buffer);
            profile.chatRoomNotify = readInt(buffer);
            readInt(buffer);
            readString(buffer);
            profile.province = readString(buffer);
            profile.city = readString(buffer);
        } catch (Throwable ignored) {
            // As in the extracted parser, fields parsed before a malformed suffix remain set.
        }
        return profile;
    }

    private static int readInt(ByteBuffer buffer) {
        ensureRemaining(buffer, 4);
        return buffer.getInt();
    }
    private static long readLong(ByteBuffer buffer) {
        ensureRemaining(buffer, 8);
        return buffer.getLong();
    }
    private static String readString(ByteBuffer buffer) {
        ensureRemaining(buffer, 2);
        int length = buffer.getShort() & 0xFFFF;
        if (length == 0) return "";
        if (length > 1048576) throw new IllegalStateException("string length budget");
        ensureRemaining(buffer, length);
        byte[] bytes = new byte[length];
        buffer.get(bytes);
        try { return new String(bytes, "UTF-8"); }
        catch (Throwable ignored) { return new String(bytes); }
    }
    private static void ensureRemaining(ByteBuffer buffer, int need) {
        if (buffer.remaining() < need) throw new IllegalStateException("truncated lvbuff");
    }

    private static final class LvContactProfile {
        int gender;
        Integer chatRoomNotify;
        String province = "";
        String city = "";
    }
}
