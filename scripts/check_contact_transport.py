"""Run real host page + UI ResultReceiver codec across explicit local Android/host doubles.
The synchronous receiver intentionally makes the next page arrive before the previous
host task exits. Android Binder/Parcel behavior is type-checked separately by SDK checks.
"""
from pathlib import Path
import subprocess
import tempfile

root = Path(__file__).resolve().parents[1]
libs = Path('/tmp/pl-kotlin-libs')
fixtures = {
    'android/database/Cursor.java': '''package android.database;
public interface Cursor extends AutoCloseable {
    boolean moveToFirst(); boolean moveToNext(); boolean isNull(int index);
    String getString(int index); byte[] getBlob(int index); void close();
    // Paging only reads text; unrelated analysis methods stay explicitly outside this double.
    int FIELD_TYPE_INTEGER = 1, FIELD_TYPE_FLOAT = 2, FIELD_TYPE_STRING = 3;
    default int getType(int index) { throw new UnsupportedOperationException("cursor type outside paging fixture"); }
    default double getDouble(int index) { throw new UnsupportedOperationException("numeric cursor outside paging fixture"); }
    default int getColumnIndexOrThrow(String name) { throw new UnsupportedOperationException(name); }
    default long getLong(int index) { throw new UnsupportedOperationException("numeric cursor outside paging fixture"); }
    default int getInt(int index) { throw new UnsupportedOperationException("numeric cursor outside paging fixture"); }
}''',
    'android/database/SQLException.java': '''package android.database;
public class SQLException extends RuntimeException {}''',
    'android/os/Bundle.java': '''package android.os;
public class Bundle {
    private final java.util.Map<String,Object> values = new java.util.HashMap<>();
    public void putInt(String key,int value) { values.put(key,value); }
    public int getInt(String key) { return (Integer)values.getOrDefault(key,0); }
    public void putBoolean(String key,boolean value) { values.put(key,value); }
    public boolean getBoolean(String key) { return (Boolean)values.getOrDefault(key,false); }
    public void putString(String key,String value) { values.put(key,value); }
    public String getString(String key) { return (String)values.get(key); }
    public String getString(String key,String fallback) { return (String)values.getOrDefault(key,fallback); }
    public void putParcelable(String key,ResultReceiver value) { values.put(key,value); }
    @SuppressWarnings("unchecked") public <T> T getParcelable(String key) { return (T)values.get(key); }
    public void putStringArrayList(String key,java.util.ArrayList<String> value) { values.put(key,value); }
    @SuppressWarnings("unchecked") public java.util.ArrayList<String> getStringArrayList(String key) {
        return (java.util.ArrayList<String>)values.get(key);
    }
}''',
    'android/os/ResultReceiver.java': '''package android.os;
public class ResultReceiver {
    public ResultReceiver(Object handler) { }
    public void send(int code,Bundle data) { onReceiveResult(code,data); }
    protected void onReceiveResult(int code,Bundle data) { }
}''',
    'com/nice/mm/runtime/config/ReceiverTransport.java': '''package com.nice.mm.runtime.config;
public final class ReceiverTransport {
    public static android.os.ResultReceiver remote(android.os.ResultReceiver local) { return local; }
}''',
    'com/nice/mm/runtime/host/HostEnvironment.java': '''package com.nice.mm.runtime.host;
public class HostEnvironment {
    public static void requireWorker() {
        if (Thread.currentThread().getName().equals("main")) throw new IllegalStateException("main");
    }
}''',
    'b41/u1.java': '''package b41;
public class u1 { public static String l(String member,String group) { return member; } }''',
    'gp0/j1.java': '''package gp0;
public class j1 {
    public static final Storage storage = new Storage();
    public static Storage x() { return storage; }
    public static class Storage { public DB f = new DB(); }
    public static class DB {
        public String account = "alice";
        public boolean switchDuringPage, switchDatabaseDuringPage, failPage, nullPage;
        public int count = 300, queries, opened, closed, avatarChars, nameChars;
        public java.util.concurrent.CountDownLatch entered, release;
        public android.database.Cursor B(String sql,String[] args) {
            boolean page = sql.contains("ORDER BY c.username");
            if (page) {
                queries++;
                if (entered != null) entered.countDown();
                if (release != null) try { release.await(5,java.util.concurrent.TimeUnit.SECONDS); }
                    catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); }
                if (failPage) throw new IllegalStateException("host query");
                if (nullPage) return null;
            }
            var rows = new java.util.ArrayList<String[]>();
            if (page) {
                for (int i=0;i<count;i++) {
                    String id = String.format(java.util.Locale.ROOT,"id%05d",i);
                    if (id.compareTo(args[0])>0) rows.add(new String[]{id,
                        nameChars>0?"n".repeat(nameChars):"好友"+i,
                        avatarChars>0?"a".repeat(avatarChars):"https://example.invalid/"+i});
                    if (rows.size()==129) break;
                }
                if (switchDuringPage) account="bob";
                if (switchDatabaseDuringPage) storage.f=new DB();
            } else if (sql.contains("userinfo")) rows.add(new String[]{account});
            opened++;
            return new android.database.Cursor() {
                int index=-1;
                public boolean moveToFirst() { index=0;return !rows.isEmpty(); }
                public boolean moveToNext() { return ++index<rows.size(); }
                public boolean isNull(int col) { return rows.get(index)[col]==null; }
                public String getString(int col) { return rows.get(index)[col]; }
                public byte[] getBlob(int col) { return null; }
                public void close() { closed++; }
            };
        }
    }
}''',
}
with tempfile.TemporaryDirectory(prefix='nice-contact-transport-') as tmp:
    sources = []
    for name, text in fixtures.items():
        path = Path(tmp) / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text)
        sources.append(path)
    sources.extend((root / 'core/src/main/java').rglob('*.java'))
    sources.extend(root / 'runtime/src/main/java/com/nice/mm/runtime/config' / name
                   for name in ('ContactDirectoryProtocol.java', 'EmojiChoiceProtocol.java'))
    sources.extend(root / 'runtime/src/main/java/com/nice/mm/runtime/host' / name
                   for name in ('HostDirectory.java', 'HostContactPage.java', 'RoomMemberNames.java'))
    sources.extend(root / 'scripts/fixtures/directory8080' / name
                   for name in ('zp0/j1.java', 'zp0/b0.java', 'gg5/k0.java', 'ai5/b0.java', 'w41/v1.java'))
    subprocess.run(['javac', '--release', '17', '-d', tmp, *map(str, sources)], check=True)
    source = root / 'app/src/main/java/com/nice/mm/contacts'
    kotlin = [source / name for name in ('PaymentContact.kt', 'ContactSnapshotStore.kt',
                                       'ContactDirectory.kt', 'ReceiverContactDirectoryTransport.kt')]
    kotlin.append(root / 'scripts/fixtures/contacts/ContactDirectoryTransportChecks.kt')
    stdlib = libs / 'kotlin-stdlib-2.4.0.jar'
    compiler = [libs / name for name in (
        'kotlin-compiler-embeddable-2.4.0.jar', 'kotlin-stdlib-2.4.0.jar',
        'kotlin-script-runtime-2.4.0.jar', 'kotlin-daemon-embeddable-2.4.0.jar',
        'kotlin-reflect-1.6.10.jar', 'annotations-23.0.0.jar', 'kotlinx-coroutines-core-jvm-1.8.0.jar')]
    assert all(path.is_file() for path in compiler), 'Pinned Kotlin compiler dependencies unavailable'
    subprocess.run(['java', '-Xmx512m', '-cp', ':'.join(map(str, compiler)),
                    'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-no-stdlib', '-no-reflect',
                    '-jvm-target', '17', '-classpath', f'{tmp}:{stdlib}', '-d', tmp,
                    *map(str, kotlin)], check=True)
    subprocess.run(['java', '-Xmx256m', '-cp', f'{tmp}:{stdlib}',
                    'com.nice.mm.contacts.ContactDirectoryTransportChecksKt'], check=True, timeout=40)
