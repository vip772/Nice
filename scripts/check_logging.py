"""Exercise real ConfigStore/RuntimeDiagnostics with small Android file/Bundle test doubles.

Usage: python3 scripts/check_logging.py --json-jar /path/to/org-json.jar
This is a JVM behavior check, not Android framework or device verification.
"""
import argparse
from pathlib import Path
import subprocess
import tempfile

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('--json-jar', required=True, type=Path)
args = parser.parse_args()
root = Path(__file__).resolve().parents[1]
fixtures = {
    'android/os/Bundle.java': '''package android.os;
import java.util.*;
public class Bundle {
    private final Map<String,Object> values = new HashMap<>();
    public void putString(String key, String value) { values.put(key,value); }
    public String getString(String key) { return (String)values.get(key); }
    public String getString(String key, String fallback) {
        String value=getString(key); return value==null ? fallback : value;
    }
    public void putBoolean(String key, boolean value) { values.put(key,value); }
    public void putInt(String key, int value) { values.put(key,value); }
    public void putByteArray(String key, byte[] value) { values.put(key,value); }
    public void putBundle(String key, Bundle value) { values.put(key,value); }
    public Bundle getBundle(String key) { return (Bundle)values.get(key); }
    public Object get(String key) { return values.get(key); }
    public int size() { return values.size(); }
    public boolean isEmpty() { return values.isEmpty(); }
    public boolean containsKey(String key) { return values.containsKey(key); }
    public Set<String> keySet() { return values.keySet(); }
    public long getLong(String key) {Object value=values.get(key);return value instanceof Number number?number.longValue():0L;}
    public void putLong(String key, long value) { values.put(key,value); }
    public void putStringArrayList(String key, ArrayList<String> value) { values.put(key,value); }
    public ArrayList<String> getStringArrayList(String key) {
        Object value=values.get(key);
        if (value==null) return null;
        ArrayList<String> result=new ArrayList<>();
        for (Object item : (List<?>)value) result.add((String)item);
        return result;
    }
}''',
    'android/os/ParcelFileDescriptor.java': '''package android.os;public class ParcelFileDescriptor {public static final int MODE_READ_ONLY=1;public static ParcelFileDescriptor open(java.io.File file,int mode){throw new AssertionError("Media descriptor outside logging suite");}}''',
    'android/os/Looper.java': '''package android.os;
public final class Looper {
    private static final Looper MAIN = new Looper();
    private static final ThreadLocal<Boolean> UI = ThreadLocal.withInitial(() -> false);
    public static Looper myLooper() { return UI.get() ? MAIN : null; }
    public static Looper getMainLooper() { return MAIN; }
    public static void setMain(boolean value) { UI.set(value); }
}''',
    # Deliberately rejects SQLite access: this suite exercises the actual AtomicFile owner only.
    # SQLite transaction behavior has its own SQL checks; Android execution remains pending.
    'com/nice/mm/runtime/config/PaymentAmountStore.java': '''package com.nice.mm.runtime.config;
import android.content.Context;
import com.nice.mm.core.config.ConfigSchema;
import java.util.Map;
final class PaymentAmountStore implements AutoCloseable {
    static final String NAME = "nice-payment-amount-v1.db";
    PaymentAmountStore(Context context) { throw new AssertionError("SQLite path outside this suite"); }
    byte[] readConfiguration() { throw new AssertionError(); }
    void replace(byte[] bytes, boolean clear) { throw new AssertionError(); }
    boolean record(String id, int fen, String epoch, Map<String,Object> current, ConfigSchema schema) { throw new AssertionError(); }
    boolean recordCounter(String identity, boolean success, String epoch, java.util.Map<String,Object> current, com.nice.mm.core.config.ConfigSchema schema) { throw new AssertionError("SQLite path outside this suite"); }
    String epoch() { throw new AssertionError(); }
    boolean contains(String id) { throw new AssertionError(); }
    public void close() { }
}''',
    'com/nice/mm/runtime/config/TransferRecordStore.java': """package com.nice.mm.runtime.config;
final class TransferRecordStore implements AutoCloseable {
 enum Result {ADDED,DUPLICATE,STALE}
 TransferRecordStore(android.content.Context context){throw new AssertionError("Records outside AtomicFile suite");}
 android.os.Bundle snapshot(){throw new AssertionError();}void clear(){throw new AssertionError();}
 Result record(String identity,int fen,String epoch){throw new AssertionError();}public void close(){}
}""",
    'android/net/Uri.java': '''package android.net;
public class Uri { public static Uri parse(String value) { return new Uri(); } public Uri buildUpon(){return this;} public Uri path(String value){return this;} public Uri appendPath(String value){return this;} public Uri build(){return this;} }''',
    'android/content/ContentResolver.java': '''package android.content;
public class ContentResolver {
    public java.io.InputStream openInputStream(android.net.Uri uri) { throw new AssertionError("Media import outside logging suite"); }
    public static Runnable callback;
    public static int notifications;
    public void notifyChange(android.net.Uri uri, Object observer) {
        notifications++;
        if (callback != null) callback.run();
    }
}''',
    'android/content/Context.java': '''package android.content;
public class Context {
    private final java.io.File directory;
    public Context(java.io.File directory) { this.directory=directory; }
    public Context getApplicationContext() { return this; }
    public java.io.File getFilesDir() { return directory; }
    public java.io.File getCacheDir() { java.io.File cache=new java.io.File(directory,"cache");cache.mkdirs();return cache; }
    public java.io.File getDatabasePath(String name) { return new java.io.File(directory,name); }
    public ContentResolver getContentResolver() { return new ContentResolver(); }
}''',
    'android/util/AtomicFile.java': '''package android.util;
import java.io.*;
import java.nio.file.*;
public class AtomicFile {
    private final File file;
    public AtomicFile(File file) { this.file=file; }
    public File getBaseFile() { return file; }
    public FileInputStream openRead() throws IOException { return new FileInputStream(file); }
    public FileOutputStream startWrite() throws IOException { return new FileOutputStream(file+".new"); }
    public void finishWrite(FileOutputStream out) throws IOException {
        out.close(); Files.move(Path.of(file+".new"),file.toPath(),StandardCopyOption.REPLACE_EXISTING);
    }
    public void failWrite(FileOutputStream out) throws IOException { out.close(); Files.deleteIfExists(Path.of(file+".new")); }
    public void delete() { file.delete(); }
}''',
    'com/nice/mm/runtime/config/LoggingChecks.java': '''package com.nice.mm.runtime.config;
import android.os.Bundle;
import android.content.Context;
import com.nice.mm.core.config.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
public final class LoggingChecks {
    private static void check(boolean value) { if (!value) throw new AssertionError(); }
    private static Bundle event(String event) {
        Bundle report=new Bundle(); report.putString("event",event);
        report.putString("framework","test"); report.putString("reason","test.error"); return report;
    }
    public static void main(String[] args) throws Exception {
        Context context=new Context(new File(args[0]));
        ConfigStore store=new ConfigStore(context);
        RuntimeDiagnostics diagnostics=new RuntimeDiagnostics(context);
        String key=ConfigSchema.LOGGING_ENABLED.id();
        android.os.Looper.setMain(true);
        try { store.read(); throw new AssertionError("UI read accepted"); }
        catch (RejectedExecutionException expected) { }
        try { store.update(key,true); throw new AssertionError("UI write accepted"); }
        catch (RejectedExecutionException expected) { }
        try { store.reset(); throw new AssertionError("UI reset accepted"); }
        catch (RejectedExecutionException expected) { }
        android.os.Looper.setMain(false);
        ExecutorService observer=Executors.newSingleThreadExecutor();
        android.content.ContentResolver.callback = () -> {
            Future<?> observed=observer.submit(() -> {
                try { store.read(); } catch (IOException failure) { throw new UncheckedIOException(failure); }
            });
            try { observed.get(2,TimeUnit.SECONDS); }
            catch (Exception failure) { throw new AssertionError("Observer blocked on configuration lock",failure); }
        };
        try {
            int before=android.content.ContentResolver.notifications;
            store.update(key,true);
            check(android.content.ContentResolver.notifications==before+1);
            store.reset();
            check(android.content.ContentResolver.notifications==before+2);
            try { store.update("invalid.key",true); throw new AssertionError("Unknown key accepted"); }
            catch (IllegalArgumentException expected) { }
            check(android.content.ContentResolver.notifications==before+2);
        } finally {
            android.content.ContentResolver.callback=null;
            observer.shutdownNow();
        }
        store.report(event("loaded"));
        check(diagnostics.snapshot().getStringArrayList("logs").isEmpty());
        check("已加载".equals(diagnostics.snapshot().getString("state")));
        store.update(key,true);
        store.report(event("loaded"));
        check(diagnostics.snapshot().getStringArrayList("logs").size()==1);
        store.update(key,false);
        List<String> previous=diagnostics.snapshot().getStringArrayList("logs");
        ExecutorService reports=Executors.newFixedThreadPool(4);
        try {
            List<Future<?>> pending=new ArrayList<>();
            for (int i=0;i<100;i++) pending.add(reports.submit(() -> {
                try { new ConfigStore(context).report(event("error")); }
                catch (IOException failure) { throw new UncheckedIOException(failure); }
            }));
            for (Future<?> result:pending) result.get(5,TimeUnit.SECONDS);
        } finally { reports.shutdownNow(); }
        check(previous.equals(diagnostics.snapshot().getStringArrayList("logs")));
        check("加载或功能异常".equals(diagnostics.snapshot().getString("state")));
        check(Boolean.FALSE.equals(new ConfigStore(context).read().get(key)));
        diagnostics.clearEvents();
        store.report(event("loaded"));
        check(diagnostics.snapshot().getStringArrayList("logs").isEmpty());
        check("test".equals(diagnostics.snapshot().getString("framework")));
        store.update(key,true);
        for (int i=0;i<100;i++) store.report(event("error"));
        check(diagnostics.snapshot().getStringArrayList("logs").size()==64);
        ByteArrayOutputStream backup=new ByteArrayOutputStream(); store.exportBackup(backup);
        store.reset(); check(Boolean.FALSE.equals(store.read().get(key)));
        store.restore(new ByteArrayInputStream(backup.toByteArray()));
        check(Boolean.TRUE.equals(store.read().get(key)));
        System.out.println("PASS: worker-only configuration, out-of-lock observer reentry, single commit notification/no failed-write notification, actual report persistence, disabled concurrent reports, preserved status/history, clear/re-enable, 64-event bound, backup/reset/restore");
    }
}'''
}
with tempfile.TemporaryDirectory(prefix='nice-logging-') as directory:
    work = Path(directory)
    for name, content in fixtures.items():
        path = work / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(content)
    sources = list(work.rglob('*.java'))
    sources += list((root / 'core/src/main/java').rglob('*.java'))
    sources += [root / 'runtime/src/main/java/com/nice/mm/runtime/config' / name
                for name in ['ConfigStore.java', 'RuntimeDiagnostics.java', 'PaymentConfigProtocol.java',
                             'PaymentMediaStore.java', 'PaymentBackupArchive.java']]
    classes = work / 'classes'
    classes.mkdir()
    data = work / 'data'
    data.mkdir()
    subprocess.run(['javac', '--release', '17', '-Xlint:all', '-Werror', '-cp', str(args.json_jar),
                    '-d', str(classes), *map(str, sources)], check=True)
    subprocess.run(['java', '-cp', f'{classes}:{args.json_jar}',
                    'com.nice.mm.runtime.config.LoggingChecks', str(data)], check=True)
