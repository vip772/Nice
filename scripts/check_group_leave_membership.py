"""Narrow JVM behavior fixture for the production group membership provider/runtime.

This test compiles only the two production membership classes with explicit Android/host doubles.
It does not run Gradle, an APK, WCDB, ART, or a device.
"""
from pathlib import Path
import json
import re
import sqlite3
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[1]

# Run the production projection itself: Cursor doubles cannot prove SQLite's Unicode behavior.
provider_source = (ROOT / 'runtime/src/main/java/com/nice/mm/runtime/host/groupleave/GroupLeaveMembershipProvider.java').read_text()
projection_source = re.search(r'ROOM_QUERY = (.*?);', provider_source, re.S).group(1)
room_query = ''.join(json.loads(value) for value in re.findall(r'"(?:\\.|[^"\\])*"', projection_source))
with sqlite3.connect(':memory:') as connection:
    connection.execute('CREATE TABLE chatroom(memberlist TEXT, displayname TEXT, roomdata, chatroomname TEXT)')
    samples = [
        ('00' * 1_048_576, '00' * 1_048_576),
        ('hex->' + '00' * 1_048_576, 'hex->' + '00' * 1_048_576),
        ('00' * 1_048_577, '00' * 1_048_577),
        ('\uff10\uff11', '\uff10\uff11'),
        ('\U00010000' * 2_097_158, None),
        ('00' + '\U0010ffff', None),
        (b'\x00' * 1_048_577, b'\x00' * 1_048_577),
    ]
    for value, expected in samples:
        connection.execute('DELETE FROM chatroom')
        connection.execute('INSERT INTO chatroom VALUES(?,?,?,?)', ('u1', 'Name', value, 'room@chatroom'))
        projected = connection.execute(room_query, ('room@chatroom',)).fetchone()[2]
        assert projected == expected, 'Production roomdata projection changed a valid envelope or admitted non-BMP hex'
print('PASS production SQLite projection: full hex/prefix and BMP digits preserved; non-BMP rejected before Java materialization; oversize sentinels retained', flush=True)

FIXTURES = {
    "android/os/SystemClock.java": r'''
package android.os;
public final class SystemClock {
    public static long now;
    public static long elapsedRealtime() { return now; }
}
''',
    "android/database/Cursor.java": r'''
package android.database;
public interface Cursor extends AutoCloseable {
    int FIELD_TYPE_NULL = 0, FIELD_TYPE_INTEGER = 1, FIELD_TYPE_FLOAT = 2,
        FIELD_TYPE_STRING = 3, FIELD_TYPE_BLOB = 4;
    boolean moveToFirst();
    boolean isNull(int index);
    int getType(int index);
    byte[] getBlob(int index);
    String getString(int index);
    void close();
}
''',
    "com/nice/mm/core/lifecycle/BudgetCache.java": r'''
package com.nice.mm.core.lifecycle;
import java.util.*;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.BooleanSupplier;
public final class BudgetCache<K,V> implements AutoCloseable {
    private final BooleanSupplier reject;
    private final Map<K,V> values = new LinkedHashMap<>();
    public BudgetCache(BooleanSupplier reject) { this.reject = reject; }
    public synchronized void put(K key, V value, long weight) {
        if (reject.getAsBoolean()) throw new RejectedExecutionException("fixture cache rejection");
        if (values.containsKey(key)) throw new RejectedExecutionException("fixture duplicate key");
        values.put(key, value);
    }
    public synchronized V get(K key) { return values.get(key); }
    public synchronized void remove(K key) { values.remove(key); }
    public synchronized int size() { return values.size(); }
    @Override public synchronized void close() { values.clear(); }
}
''',
    "com/nice/mm/core/feature/FeatureContext.java": r'''
package com.nice.mm.core.feature;
import com.nice.mm.core.lifecycle.BudgetCache;
import java.util.*;
public final class FeatureContext {
    public boolean active = true, rejectCache;
    public final List<Throwable> errors = new ArrayList<>();
    public final BudgetCache<String,Object> cache = new BudgetCache<>(() -> rejectCache);
    public boolean isActive() { return active; }
    @SuppressWarnings("unchecked") public <K,V> BudgetCache<K,V> cache() { return (BudgetCache<K,V>)(Object)cache; }
    public void own(AutoCloseable handle) { }
    public void report(Throwable failure) { errors.add(failure); }
    public void requestReinstallation() { errors.add(new IllegalStateException("reinstall requested")); }
}
''',
    "com/nice/mm/core/host/HostReflection.java": r'''
package com.nice.mm.core.host;
import java.lang.reflect.*;
public final class HostReflection {
    public static Method findMethod(Class<?> type, String name, Class<?>... parameters) throws Exception {
        Method method = type.getDeclaredMethod(name, parameters);
        method.setAccessible(true);
        return method;
    }
    public static Object invoke(Method method, Object receiver, Object... arguments) throws Exception {
        try { return method.invoke(receiver, arguments); }
        catch (InvocationTargetException failure) {
            Throwable cause = failure.getCause();
            if (cause instanceof Exception exception) throw exception;
            if (cause instanceof Error error) throw error;
            throw failure;
        }
    }
}
''',
    "com/nice/mm/runtime/host/HostEnvironment.java": r'''
package com.nice.mm.runtime.host;
public final class HostEnvironment { public static void requireWorker() { } }
''',
    "fixture/State.java": r'''
package fixture;
public final class State {
    public static String account = "account-a";
    public static Object database = new Database();
    public static Object writeDatabase = new Object();
    public static String room = "room@chatroom";
    public static String members = "u1;u2";
    public static String names = "A;B";
    public static Object roomData;
    public static int roomDataType;
    public static int queries, closedCursors, reinstallRequests;
    public static void reset() {
        account = "account-a"; database = new Database(); writeDatabase = new Object();
        room = "room@chatroom"; members = "u1;u2"; names = "A;B";
        roomData = null; roomDataType = android.database.Cursor.FIELD_TYPE_NULL;
        queries = 0; closedCursors = 0; reinstallRequests = 0;
    }
}
''',
    "fixture/Database.java": r'''
package fixture;
import android.database.Cursor;
public final class Database {
    public Cursor B(String sql, String[] args) {
        State.queries++;
        boolean contacts = sql.contains("FROM rcontact");
        if (contacts) return new RowCursor(new Object[]{null, null});
        if (!sql.contains("FROM chatroom")) throw new AssertionError("unexpected SQL: " + sql);
        if (args.length != 1 || !State.room.equals(args[0])) return new RowCursor();
        return new RowCursor(new Object[]{State.members, State.names, State.roomData});
    }
    private static final class RowCursor implements Cursor {
        private final Object[] row; private boolean closed;
        RowCursor(Object... row) { this.row = row; }
        public boolean moveToFirst() { return row.length != 0; }
        public boolean isNull(int index) { return row[index] == null; }
        public int getType(int index) {
            Object value = row[index];
            if (value == null) return FIELD_TYPE_NULL;
            if (value instanceof byte[]) return FIELD_TYPE_BLOB;
            return FIELD_TYPE_STRING;
        }
        public byte[] getBlob(int index) { return (byte[]) row[index]; }
        public String getString(int index) { return (String) row[index]; }
        public void close() { if (!closed) { closed = true; State.closedCursors++; } }
    }
}
''',
    "com/nice/mm/runtime/host/HostDirectory.java": r'''
package com.nice.mm.runtime.host;
import java.util.*;
public final class HostDirectory {
    public String account() { return fixture.State.account; }
    public Object databaseIdentity() { return fixture.State.database; }
    public Object writeDatabaseIdentity() { return fixture.State.writeDatabase; }
    public List<String> groups() { return List.of(fixture.State.room); }
    public String memberDisplayName(String group, String member) { return member; }
}
''',
    "MembershipChecks.java": r'''
package com.nice.mm.runtime.host.groupleave;

import android.os.SystemClock;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.runtime.host.HostDirectory;
import fixture.State;
import java.lang.reflect.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.RejectedExecutionException;

public final class MembershipChecks {
    static int checks;
    static void check(boolean value, String message) { checks++; if (!value) throw new AssertionError(message); }
    static final String ROOM = "room@chatroom";

    static byte[] varint(int value) {
        java.io.ByteArrayOutputStream output = new java.io.ByteArrayOutputStream();
        do { int next = value & 127; value >>>= 7; output.write(next | (value == 0 ? 0 : 128)); } while (value != 0);
        return output.toByteArray();
    }
    static byte[] field(int number, String value) {
        byte[] data = value.getBytes(StandardCharsets.UTF_8);
        return concat(varint(number << 3 | 2), varint(data.length), data);
    }
    static byte[] member(String id, String nick, String inviter) {
        byte[] body = concat(field(1,id), field(2,nick), inviter.isEmpty() ? new byte[0] : field(4,inviter));
        return concat(new byte[]{0x0a}, varint(body.length), body);
    }
    static byte[] roomData(String... records) {
        byte[] result = new byte[0];
        for (String record : records) {
            String[] values = record.split("\\|", -1);
            result = concat(result, member(values[0], values[1], values[2]));
        }
        return result;
    }
    static byte[] concat(byte[]... parts) {
        int size = 0; for (byte[] part : parts) size += part.length;
        byte[] result = new byte[size]; int offset = 0;
        for (byte[] part : parts) { System.arraycopy(part, 0, result, offset, part.length); offset += part.length; }
        return result;
    }
    static String hex(byte[] bytes) {
        char[] result = new char[5 + bytes.length * 2];
        "hex->".getChars(0, 5, result, 0);
        final char[] digits = "0123456789abcdef".toCharArray();
        for (int i = 0; i < bytes.length; i++) {
            int value = bytes[i] & 255;
            result[5 + i * 2] = digits[value >>> 4];
            result[6 + i * 2] = digits[value & 15];
        }
        return new String(result);
    }
    static GroupLeaveMembershipRuntime.Snapshot snapshot(List<String> members, Map<String,String> names, Map<String,String> inviters) {
        GroupLeaveMembershipRuntime.Snapshot result = GroupLeaveMembershipRuntime.canonicalSnapshot(ROOM, members, names, inviters);
        check(result != null, "canonical snapshot accepted"); return result;
    }
    static void row(String members, String names, Object roomData, int type) {
        State.members = members; State.names = names; State.roomData = roomData; State.roomDataType = type;
    }

    static void canonicalAndProvider() throws Exception {
        State.reset(); FeatureContext context = new FeatureContext(); HostDirectory directory = new HostDirectory();
        GroupLeaveMembershipProvider provider = new GroupLeaveMembershipProvider(context, directory);
        List<String> sourceMembers = new ArrayList<>(List.of("u1", "u2"));
        Map<String,String> sourceNames = new LinkedHashMap<>(Map.of("u1", "A", "u2", "B"));
        Map<String,String> sourceInviters = new LinkedHashMap<>(Map.of("u2", "inviter"));
        GroupLeaveMembershipRuntime.Snapshot canonical = snapshot(sourceMembers, sourceNames, sourceInviters);
        sourceMembers.set(0, "changed"); sourceNames.put("u1", "changed"); sourceInviters.clear();
        check(canonical.memberIds().equals(List.of("u1", "u2")), "canonical copies input list");
        check(canonical.groupNicknames().get("u1").equals("A") && canonical.inviters().containsKey("u2"), "canonical copies input maps");
        Method validate = GroupLeaveMembershipRuntime.class.getDeclaredMethod("validate", GroupLeaveMembershipRuntime.Snapshot.class);
        validate.setAccessible(true);
        check(validate.invoke(null, canonical) == canonical, "canonical validation returns same instance");

        row("u1;u2", "A;B", roomData("u2|Room B|inviter", "outsider|No|inviter"), CursorType.BLOB);
        GroupLeaveMembershipRuntime.Snapshot read = provider.read(ROOM);
        check(read != null && read.complete(), "provider complete read");
        check(read.groupNicknames().get("u2").equals("Room B") && read.inviters().get("u2").equals("inviter"), "roomdata overrides and filters members");
        FeatureContext runtimeContext = new FeatureContext();
        List<String> events = new ArrayList<>();
        GroupLeaveMembershipRuntime runtime = new GroupLeaveMembershipRuntime(runtimeContext, listener(events));
        check(runtime.observe(read) == GroupLeaveMembershipRuntime.Result.BASELINE, "provider snapshot baseline");
        Object state = runtimeContext.cache.get(ROOM);
        Field stored = state.getClass().getDeclaredField("snapshot"); stored.setAccessible(true);
        check(stored.get(state) == read, "provider canonical snapshot retained without copy");
        check(State.closedCursors == State.queries, "provider closes every cursor");
        provider.close(); runtime.close();
    }

    enum CursorType { BLOB, STRING }
    static int CursorType = android.database.Cursor.FIELD_TYPE_BLOB;

    static void separatorsAndBounds() throws Exception {
        FeatureContext context = new FeatureContext(); HostDirectory directory = new HostDirectory();
        GroupLeaveMembershipProvider provider = new GroupLeaveMembershipProvider(context, directory);
        for (char separator : new char[]{'\u0001', '\u0002', '\n', ';'}) {
            row("u1;u2;u3", "A" + separator + "B" + separator + "C" + separator, null, android.database.Cursor.FIELD_TYPE_NULL);
            var result = provider.read(ROOM);
            check(result.complete() && result.groupNicknames().equals(Map.of("u1","A","u2","B","u3","C")), "separator and trailing empty token");
        }
        StringBuilder fiveThousand = new StringBuilder();
        for (int i = 0; i < 5000; i++) { if (i > 0) fiveThousand.append(';'); fiveThousand.append('u').append(i); }
        row(fiveThousand.toString(), "", null, android.database.Cursor.FIELD_TYPE_NULL);
        var exact = provider.read(ROOM); check(exact.complete() && exact.memberIds().size() == 5000, "5000 members accepted");
        row(fiveThousand + ";u5000", "", null, android.database.Cursor.FIELD_TYPE_NULL);
        var over = provider.read(ROOM); check(!over.complete() && over.memberIds().isEmpty(), "5001 members incomplete");
        byte[] exactBlob = new byte[1024 * 1024]; exactBlob[0] = 0x10; exactBlob[1] = 0;
        row("u1", "A", exactBlob, android.database.Cursor.FIELD_TYPE_BLOB);
        check(provider.read(ROOM).complete(), "exact 1MiB roomdata remains usable");
        row("u1", "A", new byte[1024 * 1024 + 1], android.database.Cursor.FIELD_TYPE_BLOB);
        check(provider.read(ROOM).complete(), "oversized roomdata does not create false departure");
        byte[] valid = roomData("u1|Hex|inviter");
        row("u1", "A", hex(valid), android.database.Cursor.FIELD_TYPE_STRING);
        check(provider.read(ROOM).inviters().get("u1").equals("inviter"), "hex roomdata");
        row("u1", "A", hex(exactBlob), android.database.Cursor.FIELD_TYPE_STRING);
        check(provider.read(ROOM).complete(), "full 1MiB hex roomdata bound");
        row("u1", "A", "hex->" + "0".repeat(2 * 1024 * 1024 + 2), android.database.Cursor.FIELD_TYPE_STRING);
        check(provider.read(ROOM).complete() && provider.read(ROOM).inviters().isEmpty(), "hex over-limit rejected without invalidating membership");
        row("u1", "A", "hex->0g", android.database.Cursor.FIELD_TYPE_STRING);
        check(provider.read(ROOM).complete() && provider.read(ROOM).inviters().isEmpty(), "bad hex tolerated");
        row("u1", "A", new byte[]{0x0a, 0x05, 0x01}, android.database.Cursor.FIELD_TYPE_BLOB);
        check(provider.read(ROOM).complete() && provider.read(ROOM).inviters().isEmpty(), "bad proto tolerated");
        String padding = " ".repeat(300_000);
        row("u1", "Aligned", member("\u0000" + padding + "u1" + padding + "\u0000", "  Trimmed\r", " inviter "), android.database.Cursor.FIELD_TYPE_BLOB);
        var padded = provider.read(ROOM);
        check("Trimmed".equals(padded.groupNicknames().get("u1")) && "inviter".equals(padded.inviters().get("u1")), "large ASCII edge padding preserves String.trim semantics");
        String maximumNick = "\ud83d\ude00".repeat(2048);
        row("u1", "Aligned", member("u1", maximumNick, "inviter"), android.database.Cursor.FIELD_TYPE_BLOB);
        check(maximumNick.equals(provider.read(ROOM).groupNicknames().get("u1")), "4096 UTF16 nickname accepted without truncation");
        row("u1", "Aligned", member("u1", maximumNick + "X", "inviter"), android.database.Cursor.FIELD_TYPE_BLOB);
        check(provider.read(ROOM).inviters().isEmpty() && "Aligned".equals(provider.read(ROOM).groupNicknames().get("u1")), "oversize nickname invalidates roomdata without a partial decoded value");
        byte[] duplicateBody = concat(field(1,"u1"), field(2,"N".repeat(5000)), field(2,"Last"), field(4,"inviter"));
        row("u1", "Aligned", concat(new byte[]{0x0a}, varint(duplicateBody.length), duplicateBody), android.database.Cursor.FIELD_TYPE_BLOB);
        check("Last".equals(provider.read(ROOM).groupNicknames().get("u1")), "last field still replaces an earlier overweight field");
        row("u1", "Aligned", concat(member("", "N".repeat(5000), ""), member("u1", "Kept", "inviter")), android.database.Cursor.FIELD_TYPE_BLOB);
        check("inviter".equals(provider.read(ROOM).inviters().get("u1")), "ignored empty-id record does not invalidate later valid metadata");
        provider.close();
    }

    static void identityAndClosed() throws Exception {
        State.reset(); FeatureContext context = new FeatureContext(); HostDirectory directory = new HostDirectory();
        GroupLeaveMembershipProvider provider = new GroupLeaveMembershipProvider(context, directory);
        row("u1", "A", null, android.database.Cursor.FIELD_TYPE_NULL);
        context.active = false; try { provider.read(ROOM); throw new AssertionError("closed feature accepted"); }
        catch (RejectedExecutionException expected) { check(true, "feature close gate"); }
        context.active = true; State.account = "account-b";
        try { provider.read(ROOM); throw new AssertionError("account replacement accepted"); }
        catch (RejectedExecutionException expected) { check(true, "account replacement gate"); }
        State.account = "account-a"; State.database = new fixture.Database();
        try { provider.read(ROOM); throw new AssertionError("database replacement accepted"); }
        catch (RejectedExecutionException expected) { check(true, "database replacement gate"); }
        provider.close();
    }

    static GroupLeaveMembershipRuntime.Listener listener(List<String> events) {
        return new GroupLeaveMembershipRuntime.Listener() {
            public void onMemberLeft(String g, String m, String n) { events.add("left:" + m + ":" + n); }
            public void onMemberJoined(String g, String m, String i, String n) { events.add("joined:" + m + ":" + i + ":" + n); }
            public void onRoomDataChanged(String g, Map<String,String> i) { events.add("roomdata:" + i); }
            public void onWarmup(String g) { events.add("warmup"); }
        };
    }
    static void runtimeBehavior() throws Exception {
        SystemClock.now = 0;
        FeatureContext context = new FeatureContext(); List<String> events = new ArrayList<>();
        GroupLeaveMembershipRuntime runtime = new GroupLeaveMembershipRuntime(context, listener(events));
        GroupLeaveMembershipRuntime.Snapshot first = snapshot(List.of("old", "keep"), Map.of("old", "Old Nick"), Map.of());
        check(runtime.observe(first) == GroupLeaveMembershipRuntime.Result.BASELINE, "new observation baseline");
        check(events.equals(List.of("warmup")), "baseline suppresses events");
        SystemClock.now = 1_000; GroupLeaveMembershipRuntime.Snapshot during = snapshot(List.of("keep", "join"), Map.of("join", "New"), Map.of("join", "inviter"));
        check(runtime.observe(during) == GroupLeaveMembershipRuntime.Result.WARMUP, "change during warmup restarts warmup");
        check(events.equals(List.of("warmup", "warmup")), "warmup suppresses joins/leaves");
        SystemClock.now = 20_000; GroupLeaveMembershipRuntime.Snapshot changed = snapshot(List.of("keep", "joined"), Map.of("keep", "Keep", "joined", "Joined"), Map.of("joined", "inviter"));
        check(runtime.observe(changed) == GroupLeaveMembershipRuntime.Result.DIFF, "post-warmup diff");
        check(events.get(2).equals("left:join:New") && events.get(3).equals("joined:joined:inviter:Joined"), "left before join with old nickname");

        GroupLeaveMembershipRuntime.Snapshot one = snapshot(List.of("one"), Map.of(), Map.of());
        runtime.invalidate(ROOM); runtime.preload(one);
        SystemClock.now = 40_000;
        List<String> bulk = new ArrayList<>(List.of("one")); for (int i = 0; i < 10; i++) bulk.add("bulk" + i);
        check(runtime.observe(snapshot(bulk, Map.of(), Map.of())) == GroupLeaveMembershipRuntime.Result.WARMUP, "pure join bulk warmup");
        check(events.stream().noneMatch(x -> x.startsWith("joined:bulk")), "bulk join suppressed");

        GroupLeaveMembershipRuntime.Snapshot roomBase = snapshot(List.of("roomer"), Map.of(), Map.of());
        runtime.invalidate(ROOM); runtime.preload(roomBase); SystemClock.now = 60_000;
        check(runtime.roomDataChanged(snapshot(List.of("roomer"), Map.of(), Map.of("roomer", "inviter"))) == GroupLeaveMembershipRuntime.Result.UNCHANGED, "roomdata only unchanged");
        check(events.stream().anyMatch(x -> x.startsWith("roomdata:")), "roomdata flush");
        check(runtime.roomDataChanged(snapshot(List.of("roomer", "unexpected"), Map.of(), Map.of())) == GroupLeaveMembershipRuntime.Result.WARMUP, "roomdata membership change warmup");
        runtime.close();
    }

    static void rejectionAndImmutability() throws Exception {
        SystemClock.now = 100_000; FeatureContext context = new FeatureContext(); List<String> events = new ArrayList<>();
        GroupLeaveMembershipRuntime runtime = new GroupLeaveMembershipRuntime(context, listener(events));
        String group = "reject@chatroom";
        GroupLeaveMembershipRuntime.Snapshot base = GroupLeaveMembershipRuntime.canonicalSnapshot(group, List.of("u1"), Map.of("u1", "old"), Map.of());
        check(runtime.observe(base) == GroupLeaveMembershipRuntime.Result.BASELINE && runtime.hasBaseline(group), "rejection baseline");
        context.rejectCache = true;
        GroupLeaveMembershipRuntime.Snapshot next = GroupLeaveMembershipRuntime.canonicalSnapshot(group, List.of("u2"), Map.of("u2", "new"), Map.of());
        check(runtime.observe(next) == GroupLeaveMembershipRuntime.Result.INVALIDATED, "cache rejection invalidated");
        check(!runtime.hasBaseline(group), "rejection loses baseline by documented fail-closed semantics");
        check(events.stream().noneMatch(x -> x.startsWith("left:") || x.startsWith("joined:")), "rejection emits no diff");
        runtime.close();
    }

    public static void main(String[] args) throws Exception {
        canonicalAndProvider(); separatorsAndBounds(); identityAndClosed(); runtimeBehavior(); rejectionAndImmutability();
        System.out.println("PASS group membership: " + checks + " assertions; provider/canonical identity, immutable inputs, separators, bounds, roomdata/hex, identity gates, warmup/bulk/diff ordering, roomdata-only, and fail-closed cache rejection");
    }
}
''',
}

# Keep the fixture's type constants readable in the Java driver without adding Android APIs.
FIXTURES["fixture/CursorType.java"] = r'''
package fixture;
public final class CursorType { public static final int BLOB = android.database.Cursor.FIELD_TYPE_BLOB; }
'''
# The driver refers to CursorType.BLOB through an accidental local enum name in one helper;
# normalize that reference in the generated source without touching production.
FIXTURES["MembershipChecks.java"] = FIXTURES["MembershipChecks.java"].replace(
    'roomData("u2|Room B|inviter", "outsider|No|inviter"), CursorType.BLOB',
    'roomData("u2|Room B|inviter", "outsider|No|inviter"), android.database.Cursor.FIELD_TYPE_BLOB'
).replace(
    '    enum CursorType { BLOB, STRING }\n    static int CursorType = android.database.Cursor.FIELD_TYPE_BLOB;\n\n',
    ''
)

with tempfile.TemporaryDirectory(prefix="nice-group-membership-check-") as temporary:
    work = Path(temporary)
    source_paths = []
    for name, content in FIXTURES.items():
        path = work / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(content)
        source_paths.append(str(path))
    production = [
        ROOT / "runtime/src/main/java/com/nice/mm/runtime/host/groupleave/GroupLeaveMembershipRuntime.java",
        ROOT / "runtime/src/main/java/com/nice/mm/runtime/host/groupleave/GroupLeaveMembershipProvider.java",
    ]
    subprocess.run([
        "javac", "--release", "17", "-Xlint:all", "-Werror", "-d", str(work),
        *source_paths, *map(str, production)
    ], check=True, timeout=120)
    run = subprocess.run(
        ["java", "-cp", str(work), "com.nice.mm.runtime.host.groupleave.MembershipChecks"],
        text=True, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, timeout=120
    )
    print(run.stdout, end="")
    if run.returncode:
        raise SystemExit(run.returncode)
