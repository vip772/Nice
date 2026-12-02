package com.nice.mm.runtime.host.groupleave;

import android.database.Cursor;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.host.HostReflection;
import com.nice.mm.runtime.host.HostDirectory;
import com.nice.mm.runtime.host.HostEnvironment;
import java.lang.ref.WeakReference;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.RejectedExecutionException;

/** Worker-only bounded reader for complete chatroom membership snapshots and detached roomdata. */
public final class GroupLeaveMembershipProvider implements AutoCloseable {
    private static final int MEMBER_TEXT_LIMIT = 262_144;
    private static final int ROOMDATA_LIMIT = 1_048_576;
    private static final int ROOMDATA_HEX_TEXT_LIMIT = 2 * ROOMDATA_LIMIT + 5; // optional hex-> prefix
    private static final int MAX_MEMBERS = 5000;
    private static final int MAX_ID = 512, MAX_NICK = 4096;
    private static final String ROOM_QUERY = "SELECT substr(memberlist,1,262145),"
            + "substr(displayname,1,262145),CASE WHEN typeof(roomdata)='text' THEN "
            // Character.digit(char,16) cannot accept surrogate halves. Reject non-BMP text in
            // SQLite before getString can double this code-point projection's UTF-16 footprint.
            + "CASE WHEN roomdata GLOB '*[\uD800\uDC00-\uDBFF\uDFFF]*' THEN NULL "
            + "ELSE substr(roomdata,1,2097158) END ELSE substr(roomdata,1,1048577) END "
            + "FROM chatroom WHERE chatroomname=? LIMIT 1";

    private final FeatureContext feature;
    private final HostDirectory directory;
    private final String initialAccount;
    private final WeakReference<Object> databaseIdentity;
    private final WeakReference<Object> writeIdentity;
    private final Method query;
    private volatile boolean closed;

    public GroupLeaveMembershipProvider(FeatureContext feature, HostDirectory directory) throws Exception {
        HostEnvironment.requireWorker();
        this.feature = java.util.Objects.requireNonNull(feature);
        this.directory = java.util.Objects.requireNonNull(directory);
        initialAccount = directory.account();
        Object db = directory.databaseIdentity();
        Object writeDb = directory.writeDatabaseIdentity();
        if (initialAccount.isBlank() || db == null || writeDb == null)
            throw new IllegalStateException("Membership database identity unavailable");
        databaseIdentity = new WeakReference<>(db);
        writeIdentity = new WeakReference<>(writeDb);
        query = HostReflection.findMethod(db.getClass(), "B", String.class, String[].class);
        if (query.getReturnType() != Cursor.class)
            throw new NoSuchMethodException("Membership query signature");
    }

    public List<String> groups() throws Exception { verify(); List<String> result = directory.groups(); verify(); return result; }
    public void verifyCurrent() throws Exception { verify(); }

    public record ContactNames(String nickname, String remark) { }

    /** Fresh bounded contact names for reply fallback; raw host contact objects never escape. */
    public ContactNames contactNames(String member) throws Exception {
        HostEnvironment.requireWorker();
        verify();
        if (!validMember(member)) throw new IllegalArgumentException("Membership contact identity");
        Object db = directory.databaseIdentity();
        String nickname = "", remark = "";
        try (Cursor cursor = (Cursor) HostReflection.invoke(query, db,
                "SELECT substr(nickname,1,4097),substr(conRemark,1,4097) FROM rcontact WHERE username=? LIMIT 1",
                new String[]{member})) {
            if (cursor != null && cursor.moveToFirst()) {
                nickname = cursor.isNull(0) ? "" : cursor.getString(0);
                remark = cursor.isNull(1) ? "" : cursor.getString(1);
                if (nickname.length() > MAX_NICK || remark.length() > MAX_NICK)
                    throw new IllegalStateException("Membership contact name capacity");
            }
        }
        verify();
        return new ContactNames(cleanContactName(nickname, member), cleanContactName(remark, member));
    }

    private static String cleanContactName(String value, String member) {
        if (value == null) return "";
        String clean = value.trim();
        return clean.equals(member) || clean.equals("null") ? "" : clean;
    }

    /** A null result means the row disappeared; incomplete snapshots must never be diffed. */
    public GroupLeaveMembershipRuntime.Snapshot read(String group) throws Exception {
        HostEnvironment.requireWorker();
        verify();
        if (!validGroup(group)) throw new IllegalArgumentException("Membership group identity");
        Object db = directory.databaseIdentity();
        boolean found = false;
        String rawMembers = null, rawNames = null;
        byte[] roomData = null;
        try (Cursor cursor = (Cursor) HostReflection.invoke(query, db, ROOM_QUERY, new String[]{group})) {
            if (cursor == null) throw new IllegalStateException("Membership cursor unavailable");
            if (cursor.moveToFirst()) {
                found = true;
                rawMembers = cursor.isNull(0) ? "" : cursor.getString(0);
                rawNames = cursor.isNull(1) ? "" : cursor.getString(1);
                if (rawMembers.length() <= MEMBER_TEXT_LIMIT && rawNames.length() <= MEMBER_TEXT_LIMIT)
                    roomData = readRoomData(cursor, 2);
            }
        }
        verify();
        if (!found) return null;
        if (rawMembers.length() > MEMBER_TEXT_LIMIT || rawNames.length() > MEMBER_TEXT_LIMIT)
            return incomplete(group);
        List<String> members = parseMembers(rawMembers);
        if (members == null || members.isEmpty()) return incomplete(group);
        var memberSet = new java.util.HashSet<>(members);
        Map<String, String> nicknames = alignedNames(members, rawNames);
        RoomData decoded = parseRoomData(roomData, memberSet);
        nicknames.putAll(decoded.nicknames());
        Map<String, String> inviters = decoded.valid() ? decoded.inviters() : Map.of();
        verify();
        var result = GroupLeaveMembershipRuntime.canonicalSnapshot(group, members, nicknames, inviters);
        return result == null ? incomplete(group) : result;
    }

    private byte[] readRoomData(Cursor cursor, int index) {
        if (cursor.isNull(index)) return null;
        int type = cursor.getType(index);
        if (type == Cursor.FIELD_TYPE_BLOB) {
            byte[] blob = cursor.getBlob(index);
            return blob == null || blob.length > ROOMDATA_LIMIT ? null : blob;
        }
        if (type == Cursor.FIELD_TYPE_STRING) {
            String text = cursor.getString(index);
            return text == null || text.length() > ROOMDATA_HEX_TEXT_LIMIT ? null : decodeHex(text);
        }
        return null;
    }

    private static List<String> parseMembers(String raw) {
        if (raw == null || raw.length() > MEMBER_TEXT_LIMIT) return null;
        var members = new ArrayList<String>();
        var unique = new LinkedHashSet<String>();
        int end = raw.length();
        while (end > 0 && raw.charAt(end - 1) == ';') end--;
        if (end == 0) return List.of();
        int start = 0;
        while (start <= end) {
            int next = raw.indexOf(';', start);
            if (next < 0 || next > end) next = end;
            String id = raw.substring(start, next).trim();
            if (!validMember(id) || !unique.add(id) || unique.size() > MAX_MEMBERS) return null;
            if (next == end) break;
            start = next + 1;
        }
        members.addAll(unique);
        return List.copyOf(members);
    }

    private static Map<String, String> alignedNames(List<String> members, String rawNames) {
        var result = new LinkedHashMap<String, String>();
        if (rawNames == null || rawNames.isEmpty() || rawNames.length() > MEMBER_TEXT_LIMIT) return result;
        char[] separators = {'\u0001', '\u0002', '\n', ';'};
        int[] counts = new int[separators.length], trailing = new int[separators.length];
        // Select the source's first matching separator without materializing up to four token lists.
        for (int i = 0; i < rawNames.length(); i++) {
            char value = rawNames.charAt(i);
            for (int s = 0; s < separators.length; s++) {
                if (value == separators[s]) { counts[s]++; trailing[s]++; }
                else trailing[s] = 0;
            }
        }
        int selected = -1;
        for (int s = 0; s < separators.length; s++)
            if (counts[s] + 1 - trailing[s] == members.size()) { selected = s; break; }
        if (selected < 0) return result;
        char separator = separators[selected];
        int start = 0;
        for (String member : members) {
            int next = rawNames.indexOf(separator, start);
            if (next < 0) next = rawNames.length();
            String name = rawNames.substring(start, next).trim();
            if (!name.isEmpty() && !name.equals(member) && validName(name)) result.put(member, name);
            start = next + 1;
        }
        return result;
    }

    private static byte[] decodeHex(String value) {
        if (value == null) return null;
        int start = 0;
        while (start < value.length() && isAsciiWhitespace(value.charAt(start))) start++;
        if (value.startsWith("hex->", start)) start += 5;
        int digits = 0;
        for (int i = start; i < value.length(); i++) {
            char c = value.charAt(i);
            if (!isAsciiWhitespace(c)) {
                if (Character.digit(c, 16) < 0 || ++digits > ROOMDATA_LIMIT * 2) return null;
            }
        }
        if (digits < 2 || (digits & 1) != 0) return null;
        byte[] bytes = new byte[digits / 2];
        int nibble = -1, offset = 0;
        for (int i = start; i < value.length(); i++) {
            char c = value.charAt(i);
            if (isAsciiWhitespace(c)) continue;
            int digit = Character.digit(c, 16);
            if (digit < 0) return null;
            if (nibble < 0) nibble = digit;
            else {
                bytes[offset++] = (byte) ((nibble << 4) | digit);
                nibble = -1;
            }
        }
        return nibble < 0 && offset == bytes.length ? bytes : null;
    }
    private static boolean isAsciiWhitespace(char value) {
        return value == ' ' || value == '\t' || value == '\n' || value == '\r' || value == '\f';
    }

    private record RoomData(Map<String, String> nicknames, Map<String, String> inviters, boolean valid) { }
    private static RoomData parseRoomData(byte[] bytes, Set<String> members) {
        if (bytes == null || bytes.length == 0) return new RoomData(Map.of(), Map.of(), false);
        if (bytes.length > ROOMDATA_LIMIT) return new RoomData(Map.of(), Map.of(), false);
        try {
            ProtoReader outer = new ProtoReader(bytes);
            var names = new LinkedHashMap<String, String>();
            var inviters = new LinkedHashMap<String, String>();
            int count = 0;
            while (!outer.end()) {
                int tag = outer.varint();
                if ((tag >>> 3) == 1 && (tag & 7) == 2) {
                    Member entry = parseMember(outer.message());
                    if (!entry.id().isEmpty()) {
                        if (++count > MAX_MEMBERS || !validMember(entry.id())) throw new IllegalArgumentException("Roomdata member capacity");
                        if (members.contains(entry.id())) {
                            if (!entry.nick().isEmpty()) names.put(entry.id(), entry.nick());
                            if (!entry.inviter().isEmpty() && !entry.id().equals(entry.inviter()))
                                inviters.put(entry.id(), entry.inviter());
                        }
                    }
                } else outer.skip(tag & 7);
            }
            return new RoomData(names, inviters, true);
        } catch (RuntimeException malformed) {
            return new RoomData(Map.of(), Map.of(), false);
        }
    }
    private record Member(String id, String nick, String inviter) { }
    private static Member parseMember(ProtoReader reader) {
        String id = "", nick = "", inviter = "";
        while (!reader.end()) {
            int tag = reader.varint();
            int field = tag >>> 3, wire = tag & 7;
            if (wire == 2 && field == 1) id = reader.text(MAX_ID);
            else if (wire == 2 && field == 2) nick = reader.text(MAX_NICK);
            else if (wire == 2 && field == 4) inviter = reader.text(MAX_ID);
            else reader.skip(wire);
        }
        if (!id.isEmpty() && (!validMember(id) || !validName(nick)
                || !inviter.isEmpty() && !validMember(inviter)))
            throw new IllegalArgumentException("Roomdata member identity");
        return new Member(id, nick, inviter);
    }
    private static final class ProtoReader {
        private final byte[] data;
        private final int limit;
        private int position;
        ProtoReader(byte[] data) { this(data, 0, data.length); }
        private ProtoReader(byte[] data, int start, int limit) { this.data = data; position = start; this.limit = limit; }
        boolean end() { return position == limit; }
        int varint() {
            long value = 0;
            for (int shift = 0; shift < 64; shift += 7) {
                if (position >= limit) throw new IllegalArgumentException("Truncated roomdata");
                int b = data[position++] & 255;
                if (shift == 63 && (b & 254) != 0) throw new IllegalArgumentException("Roomdata varint overflow");
                value |= (long)(b & 127) << shift;
                if ((b & 128) == 0) {
                    if (value < 0 || value > Integer.MAX_VALUE) throw new IllegalArgumentException("Roomdata varint limit");
                    return (int)value;
                }
            }
            throw new IllegalArgumentException("Roomdata varint limit");
        }
        ProtoReader message() {
            int length = length();
            ProtoReader result = new ProtoReader(data, position, position + length);
            position += length;
            return result;
        }
        String text(int maxChars) {
            int length = length();
            int start = position, end = position + length;
            position = end;
            // String.trim removes only U+0000..U+0020. They are single bytes in UTF-8,
            // so trimming the slice first preserves the old text semantics without a huge String.
            while (start < end && (data[start] & 255) <= 32) start++;
            while (end > start && (data[end - 1] & 255) <= 32) end--;
            if (start == end) return "";
            var output = java.nio.CharBuffer.allocate(maxChars + 1);
            var decoder = StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(java.nio.charset.CodingErrorAction.REPLACE)
                    .onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPLACE);
            var result = decoder.decode(java.nio.ByteBuffer.wrap(data, start, end - start), output, true);
            // A sentinel keeps last-field-wins and empty-member handling intact. The existing
            // identity/name validation rejects this value whenever the member is otherwise usable.
            if (result.isOverflow() || output.position() > maxChars) return "\u0000";
            output.flip();
            return output.toString();
        }
        private int length() {
            int length = varint();
            if (length < 0 || length > limit - position) throw new IllegalArgumentException("Roomdata length");
            return length;
        }
        void skip(int wire) {
            switch (wire) {
                case 0 -> varintLong();
                case 1 -> advance(8);
                case 2 -> advance(varint());
                case 5 -> advance(4);
                default -> throw new IllegalArgumentException("Unsupported roomdata wire type");
            }
        }
        private void varintLong() {
            for (int i = 0; i < 10; i++) {
                if (position >= limit) throw new IllegalArgumentException("Truncated roomdata varint");
                if ((data[position++] & 128) == 0) return;
            }
            throw new IllegalArgumentException("Roomdata varint too long");
        }
        private void advance(int count) {
            if (count < 0 || count > limit - position) throw new IllegalArgumentException("Truncated roomdata field");
            position += count;
        }
    }
    private static GroupLeaveMembershipRuntime.Snapshot incomplete(String room) {
        return new GroupLeaveMembershipRuntime.Snapshot(room, List.of(), Map.of(), Map.of(), false);
    }
    private void verify() throws Exception {
        if (closed || !feature.isActive()) throw new RejectedExecutionException("Membership provider closed");
        HostEnvironment.requireWorker();
        Object current = directory.databaseIdentity();
        Object write = directory.writeDatabaseIdentity();
        if (!initialAccount.equals(directory.account()) || databaseIdentity.get() != current || writeIdentity.get() != write) {
            feature.requestReinstallation();
            throw new RejectedExecutionException("Membership account/database replaced");
        }
    }
    private static boolean validGroup(String value) {
        return value != null && value.length() <= MAX_ID
                && (value.endsWith("@chatroom") || value.endsWith("@im.chatroom"));
    }
    private static boolean validMember(String value) {
        return value != null && !value.isBlank() && value.length() <= MAX_ID && value.indexOf('\u0000') < 0;
    }
    private static boolean validName(String value) { return value != null && value.length() <= MAX_NICK && value.indexOf('\u0000') < 0; }
    @Override public void close() { closed = true; }
}
