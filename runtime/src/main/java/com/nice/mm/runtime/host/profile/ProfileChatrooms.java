package com.nice.mm.runtime.host.profile;

import android.database.Cursor;
import android.text.TextUtils;

import java.util.*;

/** pl/dev native roomdata/history reader. All calls are serialized on the profile worker. */
public final class ProfileChatrooms {
    private final ProfileDatabase databaseApi;
    private final ProfileResources resources;
    private boolean roomDataColumn;

    public ProfileChatrooms(ProfileDatabase database, ProfileResources resources) {
        this.databaseApi = database;
        this.resources = resources;
    }

    public static final class ProfileRoom {
        public final List<String> memberIds;

        ProfileRoom(List<String> members) {
            memberIds = members;
        }
    }

    public ProfileRoom getChatroom(String id) {
        return new ProfileRoom(getMemberIds(id));
    }

    List<String> getMemberIds(String id) {
        return databaseApi.members(id);
    }

    public String getMemberDisplayName(String group, String member) {
        return databaseApi.memberDisplayName(group, member);
    }

    public String getMemberInviter(String chatroomId, String memberWxId) {
        if (TextUtils.isEmpty(chatroomId) || TextUtils.isEmpty(memberWxId)) return "";
        RoomDataMember member = getRoomDataMembers(chatroomId).get(memberWxId);
        if (member == null || TextUtils.isEmpty(member.inviterWxId)) return "";
        String inviter = member.inviterWxId.trim();
        return memberWxId.equals(inviter) ? "" : inviter;
    }

    /**
     * Reads all known member join times for a group in one background-friendly pass. The result
     * prefers native roomdata.joinTime; history fills only members missing native time.
     */
    private static final class JoinTimeResult extends LinkedHashMap<String, Long> {
        boolean complete = true;
        final Map<String, String> sources = new LinkedHashMap<>();
    }

    public boolean isJoinTimeResultComplete(Map<String, Long> result) {
        return result instanceof JoinTimeResult && ((JoinTimeResult) result).complete;
    }

    public String memberJoinTimeSource(Map<String, Long> result, String memberId) {
        return result instanceof JoinTimeResult
                ? ((JoinTimeResult) result).sources.getOrDefault(memberId, "history")
                : "history";
    }

    /** Lightweight metadata read: never scans message history. */
    public Map<String, Long> getNativeMemberJoinTimes(String chatroomId) {
        JoinTimeResult result = new JoinTimeResult();
        for (Map.Entry<String, RoomDataMember> entry : getRoomDataMembers(chatroomId).entrySet()) {
            if (entry.getValue().joinTimeMillis > 0L) {
                result.put(entry.getKey(), entry.getValue().joinTimeMillis);
                result.sources.put(entry.getKey(), "native");
            }
        }
        return result;
    }

    public Map<String, Long> getMemberJoinTimes(String chatroomId) {
        return getMemberJoinTimes(chatroomId, Collections.emptyMap(), Collections.emptyMap());
    }

    /** Existing bindings skip history; departed memberships impose a history timestamp floor. */
    public Map<String, Long> getMemberJoinTimes(
            String chatroomId, Map<String, Long> bound, Map<String, Long> floors) {
        JoinTimeResult result = new JoinTimeResult();
        if (TextUtils.isEmpty(chatroomId) || databaseApi == null) {
            result.complete = false;
            return result;
        }
        // WeChat 8.0.78 so.b: field 5 = addChatRoomScene, field 6 = joinTime (seconds).
        // Prefer persisted member metadata; local system-message history may be incomplete.
        RoomDataReadStatus status = new RoomDataReadStatus();
        Map<String, RoomDataMember> roomMembers = getRoomDataMembers(chatroomId, status);
        if (!status.complete) result.complete = false;
        for (Map.Entry<String, RoomDataMember> entry : roomMembers.entrySet()) {
            if (entry.getValue().joinTimeMillis > floors.getOrDefault(entry.getKey(), 0L)) {
                result.put(entry.getKey(), entry.getValue().joinTimeMillis);
                result.sources.put(entry.getKey(), "native");
            }
        }
        java.util.Set<String> members = new java.util.LinkedHashSet<>(getMemberIds(chatroomId));
        members.addAll(roomMembers.keySet());
        if (members.isEmpty()) {
            result.complete = false;
            return result;
        }
        for (Map.Entry<String, Long> entry : bound.entrySet()) {
            if (members.contains(entry.getKey())
                    && entry.getValue() > floors.getOrDefault(entry.getKey(), 0L))
                result.putIfAbsent(entry.getKey(), entry.getValue());
        }
        java.util.Set<String> missingMembers = new java.util.LinkedHashSet<>(members);
        missingMembers.removeAll(result.keySet());
        if (missingMembers.isEmpty()) {
            return result;
        }
        try {
            List<String> tables = new ArrayList<>();
            String mapped = databaseApi.messageTableForTalker(chatroomId);
            if (!TextUtils.isEmpty(mapped)) tables.add(mapped);
            for (String table : databaseApi.messageTables(true)) {
                if (!tables.contains(table)) tables.add(table);
            }
            if (tables.isEmpty()) result.complete = false;
            for (String table : tables) {
                String quoted = databaseApi.quoteTable(table);
                if (TextUtils.isEmpty(quoted)) {
                    result.complete = false;
                    continue;
                }
                // Stream all matching records: a fixed oldest-20000 limit permanently
                // loses recent joins in active groups, while materializing them wastes memory.
                try (Cursor cursor =
                        databaseApi.rawQuery(
                                "SELECT type, createTime, content FROM "
                                        + quoted
                                        + " WHERE talker=? AND (type=? OR type=? OR type=? OR"
                                        + " type=? OR type=? OR type=? OR type=? OR type=? OR"
                                        + " type=?) ORDER BY createTime ASC",
                                new String[] {
                                    chatroomId,
                                    "10000",
                                    "10002",
                                    "64",
                                    "603979825",
                                    "268445456",
                                    "268445458",
                                    "285222674",
                                    "889192497",
                                    "922746929"
                                })) {
                    if (cursor == null)
                        throw new IllegalStateException("join-time cursor unavailable: " + table);
                    int contentColumn = cursor.getColumnIndexOrThrow("content");
                    int typeColumn = cursor.getColumnIndexOrThrow("type");
                    int timeColumn = cursor.getColumnIndexOrThrow("createTime");
                    while (cursor.moveToNext()) {
                        if (!resources.isActive() || Thread.currentThread().isInterrupted())
                            throw new IllegalStateException("join-time query cancelled");
                        String content = cursor.getString(contentColumn);
                        int type = cursor.getInt(typeColumn);
                        long time = cursor.getLong(timeColumn);
                        long millis = time < 100000000000L ? time * 1000L : time;
                        if (millis <= 0L) continue;
                        for (String memberWxId : missingMembers) {
                            if (TextUtils.isEmpty(content) || !content.contains(memberWxId))
                                continue;
                            if (millis <= floors.getOrDefault(memberWxId, 0L)) continue;
                            if (!isMemberJoinSystemMessage(type, content, memberWxId)) continue;
                            Long previous = result.get(memberWxId);
                            if (previous == null || millis < previous)
                                result.put(memberWxId, millis);
                        }
                    }
                } catch (Throwable error) {
                    result.complete = false;
                    resources.report(error);
                    if (!resources.isActive() || Thread.currentThread().isInterrupted())
                        throw new IllegalStateException("join-time cancelled", error);
                }
            }
        } catch (Throwable e) {
            result.complete = false;
            resources.report(e);
            // Do not discard verified native timestamps because a history fallback failed.
            if (result.isEmpty()) throw new IllegalStateException("群成员进群时间查询失败", e);
        }
        return result;
    }

    /**
     * Returns the persisted join-event time from the group's system messages, or zero when
     * unavailable.
     */
    public long getMemberJoinTime(String chatroomId, String memberWxId) {
        if (TextUtils.isEmpty(chatroomId) || TextUtils.isEmpty(memberWxId)) return 0L;
        Long time = getMemberJoinTimes(chatroomId).get(memberWxId);
        return time != null ? time : 0L;
    }

    // Compatibility: retain the permissive history matcher from 32580f7.
    private boolean isMemberJoinSystemMessage(int type, String content, String memberWxId) {
        if (TextUtils.isEmpty(content)
                || TextUtils.isEmpty(memberWxId)
                || !content.contains(memberWxId)) return false;
        String lower = content.toLowerCase();
        boolean systemType =
                ((type & 0xffff) == 10000 || (type & 0xffff) == 10002)
                        || type == 64
                        || type == 603979825
                        || type == 268445456
                        || type == 268445458
                        || type == 285222674
                        || type == 889192497
                        || type == 922746929;
        if (!systemType) return false;
        return lower.contains("加入")
                || lower.contains("邀请")
                || lower.contains("进群")
                || lower.contains("加入了群聊")
                || lower.contains("邀请加入")
                || lower.contains("addchatroommember")
                || lower.contains("invite")
                || lower.contains("sysmsgtemplate")
                || lower.contains("chatroommember")
                || lower.contains("linkname");
    }

    /** Carries completeness used by retry policy, without diagnostic statistics or hashing. */
    private static final class RoomDataReadStatus {
        boolean complete;
    }

    private Map<String, RoomDataMember> getRoomDataMembers(String chatroomId) {
        return getRoomDataMembers(chatroomId, null);
    }

    private Map<String, RoomDataMember> getRoomDataMembers(
            String chatroomId, RoomDataReadStatus status) {
        Map<String, RoomDataMember> result = new LinkedHashMap<>();
        if (TextUtils.isEmpty(chatroomId) || databaseApi == null) {
            return result;
        }
        if (!hasColumn("chatroom", "roomdata")) {
            return result;
        }
        try (Cursor cursor =
                databaseApi.rawQuery(
                        "SELECT roomdata FROM chatroom WHERE chatroomname=? LIMIT 1",
                        new String[] {chatroomId})) {
            if (cursor == null) return result;
            if (!cursor.moveToFirst()) return result;
            int column = cursor.getColumnIndexOrThrow("roomdata");
            byte[] roomData;
            if (cursor.getType(column) == Cursor.FIELD_TYPE_STRING)
                roomData = hexStringToBytes(cursor.getString(column));
            else roomData = cursor.getBlob(column);
            if (roomData == null || roomData.length == 0) {
                return result;
            }
            boolean parseFailed = false;
            if (roomData.length > 1024 * 1024)
                throw new IllegalStateException("Profile roomdata capacity");
            ProtoReader reader = new ProtoReader(roomData);
            while (!reader.isAtEnd()) {
                int tag = reader.readVarint32();
                int fieldNumber = tag >>> 3;
                int wireType = tag & 7;
                if (fieldNumber == 1 && wireType == 2) {
                    RoomDataMember member = parseRoomDataMember(reader.readBytes());
                    if (member.parseFailed) parseFailed = true;
                    if (!TextUtils.isEmpty(member.username)) {
                        if (member.username.length() > 512 || result.size() >= 5000)
                            throw new IllegalStateException("Profile member capacity");
                        result.put(member.username, member);
                    }
                } else reader.skip(wireType);
            }
            if (status != null) status.complete = !parseFailed;
        } catch (Throwable e) {
            resources.report(new IllegalStateException("Profile metadata unavailable"));
        }
        return result;
    }

    private RoomDataMember parseRoomDataMember(byte[] memberData) {
        RoomDataMember member = new RoomDataMember();
        try {
            ProtoReader reader = new ProtoReader(memberData);
            while (!reader.isAtEnd()) {
                int tag = reader.readVarint32();
                int fieldNumber = tag >>> 3;
                int wireType = tag & 7;
                if (wireType == 2 && fieldNumber == 1) {
                    member.username = reader.readString().trim();
                } else if (wireType == 2 && fieldNumber == 2) {
                    member.displayName = reader.readString().trim();
                } else if (wireType == 0 && fieldNumber == 3) {
                    member.roomFlag = reader.readVarint32();
                } else if (wireType == 2 && fieldNumber == 4) {
                    member.inviterWxId = reader.readString().trim();
                } else if (wireType == 0 && fieldNumber == 6) {
                    member.joinTimeMillis = normalizeNativeJoinTime(reader.readVarint64());
                } else {
                    reader.skip(wireType);
                }
            }
        } catch (Throwable ignored) {
            RoomDataMember failed = new RoomDataMember();
            failed.parseFailed = true;
            return failed;
        }
        return member;
    }

    private static long normalizeNativeJoinTime(long seconds) {
        // Native protocol is int32 seconds. Reject missing, corrupt and future timestamps.
        if (seconds < 946684800L
                || seconds > Integer.MAX_VALUE
                || seconds > System.currentTimeMillis() / 1000L + 86400L) return 0L;
        return seconds * 1000L;
    }

    private boolean hasColumn(String table, String column) {
        if (TextUtils.isEmpty(table) || TextUtils.isEmpty(column) || databaseApi == null)
            return false;
        if (roomDataColumn) return true;
        boolean exists = false;
        try {
            List<Map<String, Object>> rows =
                    databaseApi.query("PRAGMA table_info(" + table + ")", null);
            for (Map<String, Object> row : rows) {
                if (column.equalsIgnoreCase(str(row, "name"))) {
                    exists = true;
                    break;
                }
            }
        } catch (Throwable e) {
            resources.report(new IllegalStateException("Profile metadata unavailable"));
        }
        if (exists) {
            roomDataColumn = true;
        } else {
            roomDataColumn = false;
        }
        return exists;
    }

    private static byte[] hexStringToBytes(String value) {
        if (TextUtils.isEmpty(value)) return null;
        String s = value.trim();
        if (s.startsWith("hex->")) s = s.substring(5);
        s = s.replace(" ", "").replace("\n", "").replace("\r", "");
        if (s.length() < 2 || (s.length() & 1) != 0) return null;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            boolean hex =
                    (c >= '0' && c <= '9') || (c >= 'a' && c <= 'f') || (c >= 'A' && c <= 'F');
            if (!hex) return null;
        }
        byte[] out = new byte[s.length() / 2];
        for (int i = 0; i < out.length; i++) {
            int hi = Character.digit(s.charAt(i * 2), 16);
            int lo = Character.digit(s.charAt(i * 2 + 1), 16);
            if (hi < 0 || lo < 0) return null;
            out[i] = (byte) ((hi << 4) | lo);
        }
        return out;
    }

    private static String str(Map<String, Object> row, String key) {
        Object value = row != null ? row.get(key) : null;
        return value != null ? String.valueOf(value) : "";
    }

    private static final class RoomDataMember {
        String username = "";
        String displayName = "";
        String inviterWxId = "";
        long joinTimeMillis;
        boolean parseFailed;
        int roomFlag;
    }

    private static final class ProtoReader {
        private final byte[] data;
        private int position;

        ProtoReader(byte[] data) {
            this.data = data != null ? data : new byte[0];
        }

        boolean isAtEnd() {
            return position >= data.length;
        }

        int readVarint32() {
            long value = readVarint64();
            if (value > Integer.MAX_VALUE) {
                throw new IllegalStateException("varint过大");
            }
            return (int) value;
        }

        long readFixed64() {
            require(8);
            long result = 0L;
            for (int i = 0; i < 8; i++) {
                result |= (long) (data[position++] & 0xFF) << (i * 8);
            }
            return result;
        }

        long readVarint64() {
            long result = 0L;
            for (int shift = 0; shift < 64; shift += 7) {
                require(1);
                int b = data[position++] & 0xFF;
                result |= (long) (b & 0x7F) << shift;
                if ((b & 0x80) == 0) return result;
            }
            throw new IllegalStateException("varint异常");
        }

        String readString() {
            byte[] bytes = readBytes();
            try {
                return new String(bytes, "UTF-8");
            } catch (Throwable ignored) {
                return new String(bytes);
            }
        }

        byte[] readBytes() {
            int length = readVarint32();
            if (length < 0 || length > data.length - position) {
                throw new IllegalStateException("bytes长度异常");
            }
            byte[] bytes = new byte[length];
            System.arraycopy(data, position, bytes, 0, length);
            position += length;
            return bytes;
        }

        void skip(int wireType) {
            switch (wireType) {
                case 0:
                    readVarint64();
                    return;
                case 1:
                    skipBytes(8);
                    return;
                case 2:
                    skipBytes(readVarint32());
                    return;
                case 5:
                    skipBytes(4);
                    return;
                default:
                    throw new IllegalStateException("不支持的wireType: " + wireType);
            }
        }

        private void skipBytes(int count) {
            if (count < 0) throw new IllegalStateException("跳过长度异常");
            require(count);
            position += count;
        }

        private void require(int count) {
            if (position + count > data.length) {
                throw new IllegalStateException("protobuf长度不足");
            }
        }
    }
}
