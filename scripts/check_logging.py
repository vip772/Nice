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
    'android/net/Uri.java': '''package android.net;
public class Uri { public static Uri parse(String value) { return new Uri(); } }''',
    'android/content/ContentResolver.java': '''package android.content;
public class ContentResolver {
    public void notifyChange(android.net.Uri uri, Object observer) { }
}''',
    'android/content/Context.java': '''package android.content;
public class Context {
    private final java.io.File directory;
    public Context(java.io.File directory) { this.directory=directory; }
    public Context getApplicationContext() { return this; }
    public java.io.File getFilesDir() { return directory; }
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
        System.out.println("PASS: actual report persistence, disabled concurrent reports, preserved status/history, clear/re-enable, 64-event bound, backup/reset/restore");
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
                for name in ['ConfigStore.java', 'RuntimeDiagnostics.java']]
    classes = work / 'classes'
    classes.mkdir()
    data = work / 'data'
    data.mkdir()
    subprocess.run(['javac', '--release', '17', '-Xlint:all', '-Werror', '-cp', str(args.json_jar),
                    '-d', str(classes), *map(str, sources)], check=True)
    subprocess.run(['java', '-cp', f'{classes}:{args.json_jar}',
                    'com.nice.mm.runtime.config.LoggingChecks', str(data)], check=True)
