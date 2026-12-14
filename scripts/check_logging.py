"""Exercise real ConfigStore/RuntimeDiagnostics and app status presentation with small Android doubles.

Usage: python3 scripts/check_logging.py --json-jar /path/to/org-json.jar
This is a JVM behavior check plus static UI wiring, not Compose rendering or device verification.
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
    'com/nice/mm/runtime/config/GroupLeaveInviteCountStore.java': '''package com.nice.mm.runtime.config;
final class GroupLeaveInviteCountStore implements AutoCloseable {
    static final Object SERIAL = new Object();
    static final String NAME = "nice-group-invite-counts-v1.db";
    GroupLeaveInviteCountStore(android.content.Context context) { throw new AssertionError("Invitation SQLite path outside logging suite"); }
    int add(String account, String room, String inviter, int delta) { throw new AssertionError(); }
    void applyReset(String epoch, java.util.Collection<String> rooms) { throw new AssertionError(); }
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
    public static final java.util.concurrent.atomic.AtomicInteger configReads = new java.util.concurrent.atomic.AtomicInteger();
    public static volatile boolean refuseDiagnosticsRead;
    public FileInputStream openRead() throws IOException {
        if (file.getName().equals("nice-config-v2.bin")) configReads.incrementAndGet();
        if (refuseDiagnosticsRead && file.getName().equals("runtime-status.json")) throw new IOException("Fixture read refused");
        return new FileInputStream(file);
    }
    public FileOutputStream startWrite() throws IOException { return new FileOutputStream(file+".new"); }
    public void finishWrite(FileOutputStream out) throws IOException {
        out.close(); Files.move(Path.of(file+".new"),file.toPath(),StandardCopyOption.REPLACE_EXISTING);
    }
    public void failWrite(FileOutputStream out) throws IOException { out.close(); Files.deleteIfExists(Path.of(file+".new")); }
    public void delete() { file.delete(); }
}''',
    'com/nice/mm/ui/FeatureStatusDisplayChecks.java': '''package com.nice.mm.ui;
import java.util.Objects;
public final class FeatureStatusDisplayChecks {
    private static void line(boolean enabled, String state, String expected) {
        String actual = FeatureStatusDisplay.line("示例功能", enabled, state);
        if (!Objects.equals(expected, actual))
            throw new AssertionError("configured=" + enabled + ", host=" + state + ": " + actual);
    }
    public static void main(String[] args) {
        for (String state : new String[]{"ENABLED", "STARTING", "STOPPING", "WAITING", null, "", "UNKNOWN", "FUTURE_STATE"}) {
            line(true, state, null);
            line(false, state, "示例功能：配置已关闭");
        }
        line(true, "DISABLED", "示例功能：微信最近反馈：已停用");
        line(false, "DISABLED", "示例功能：配置已关闭 · 微信最近反馈：已停用");
        line(true, "FAILED", "示例功能：微信最近反馈：安装或清理失败");
        line(false, "FAILED", "示例功能：配置已关闭 · 微信最近反馈：安装或清理失败");
        line(true, "UNSUPPORTED", "示例功能：微信最近反馈：当前微信构建、进程或必需能力不支持");
        line(false, "UNSUPPORTED", "示例功能：配置已关闭 · 微信最近反馈：当前微信构建、进程或必需能力不支持");
        line(true, "PARTIAL", "示例功能：微信最近反馈：部分能力不可用");
        line(false, "PARTIAL", "示例功能：配置已关闭 · 微信最近反馈：部分能力不可用");
        System.out.println("PASS: production app status display, 26 configuration/host combinations; closed configuration, disabled host, unsupported/partial capabilities and errors appear");
    }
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
    private static Bundle sequenced(String event, String session, long startedAt, long sequence, String health) {
        Bundle report = event(event);
        report.putString("session", session);
        report.putLong("startedAt", startedAt);
        report.putLong("sequence", sequence);
        report.putString("state", health);
        return report;
    }

    private static void checkFeatureSnapshots(ConfigStore store, RuntimeDiagnostics diagnostics) throws Exception {
        List<String> history = diagnostics.snapshot().getStringArrayList("logs");
        for (boolean logging : new boolean[]{false, true}) {
            store.update(ConfigSchema.LOGGING_ENABLED.id(), logging);
            for (String state : new String[]{"DISABLED", "STARTING", "WAITING", "ENABLED", "STOPPING", "FAILED", "UNSUPPORTED", "PARTIAL"}) {
                Bundle report = event("state");
                for (var feature : com.nice.mm.core.feature.FeatureDefinitions.all())
                    report.putString("feature." + feature.id(), state);
                store.report(report);
                Bundle snapshot = diagnostics.snapshot();
                for (var feature : com.nice.mm.core.feature.FeatureDefinitions.all()) {
                    if (!state.equals(snapshot.getString("feature." + feature.id())))
                        throw new AssertionError("Snapshot filtered " + feature.id() + ": " + state + ", logging=" + logging);
                }
                check(history.equals(snapshot.getStringArrayList("logs")));
            }
        }
    }

    private static void checkDiagnostics(Context context, ConfigStore store, RuntimeDiagnostics diagnostics) throws Exception {
        String session = "11111111-1111-1111-1111-111111111111";
        List<String> previous = diagnostics.snapshot().getStringArrayList("logs");
        int configReads = android.util.AtomicFile.configReads.get();
        int before = android.content.ContentResolver.notifications;
        store.report(sequenced("state", session, 100, 2, "等待微信初始化"));
        if (android.util.AtomicFile.configReads.get() != configReads)
            throw new AssertionError("State-only report reopened configuration");
        check(android.content.ContentResolver.notifications == before + 1);
        store.report(sequenced("error", session, 100, 1, "加载或功能异常"));
        store.report(sequenced("error", "22222222-2222-2222-2222-222222222222", 99, 99, "加载或功能异常"));
        if (android.content.ContentResolver.notifications != before + 1)
            throw new AssertionError("Stale reports woke status observers");
        check("等待微信初始化".equals(diagnostics.snapshot().getString("state")));
        check(previous.equals(diagnostics.snapshot().getStringArrayList("logs")));

        var config = context.getFilesDir().toPath().resolve("nice-config-v2.bin");
        byte[] invalid = {0, 1, 2};
        java.nio.file.Files.write(config, invalid);
        try { store.read(); throw new AssertionError("Fixture configuration is valid"); }
        catch (IOException expected) { }
        store.report(sequenced("loaded", session, 100, 3, "部分功能异常"));
        check("部分功能异常".equals(diagnostics.snapshot().getString("state")));
        store.report(sequenced("error", session, 100, 4, "加载或功能异常"));
        check("加载或功能异常".equals(diagnostics.snapshot().getString("state")));
        check(previous.equals(diagnostics.snapshot().getStringArrayList("logs")));
        check(Arrays.equals(invalid, java.nio.file.Files.readAllBytes(config)));

        android.util.AtomicFile.refuseDiagnosticsRead = true;
        try { diagnostics.clearEvents(); throw new AssertionError("Read I/O failure was swallowed"); }
        catch (IOException expected) { }
        finally { android.util.AtomicFile.refuseDiagnosticsRead = false; }
        check(previous.equals(diagnostics.snapshot().getStringArrayList("logs")));
        var log = context.getFilesDir().toPath().resolve("runtime-status.json");
        java.nio.file.Files.writeString(log, "{");
        diagnostics.clearEvents();
        check(diagnostics.snapshot().getStringArrayList("logs").isEmpty());
        store.report(sequenced("state", session, 100, 5, "已加载"));
        check("已加载".equals(diagnostics.snapshot().getString("state")));
        store.report(sequenced("state", session, 100, 6, "部分功能未适配"));
        check("部分功能未适配".equals(diagnostics.snapshot().getString("state")));
        store.report(sequenced("state", session, 100, 7, "部分功能可用"));
        check("部分功能可用".equals(diagnostics.snapshot().getString("state")));
        check(diagnostics.snapshot().getStringArrayList("logs").isEmpty());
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
        int readsBeforeLoaded = android.util.AtomicFile.configReads.get();
        store.report(event("loaded"));
        check(diagnostics.snapshot().getStringArrayList("logs").isEmpty());
        check("已加载".equals(diagnostics.snapshot().getString("state")));
        if (android.util.AtomicFile.configReads.get() != readsBeforeLoaded)
            throw new AssertionError("Loaded status read log configuration");
        store.report(event("error"));
        var errorsOnly = diagnostics.snapshot().getStringArrayList("logs");
        check(errorsOnly.size()==1 && errorsOnly.get(0).contains("test.error"));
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
        checkFeatureSnapshots(store, diagnostics);
        checkDiagnostics(context, store, diagnostics);
        System.out.println("PASS: error-only bounded logging, complete feature snapshots with logging on/off, loaded/state snapshot without history or config reads, configuration lock, backup/reset, stale-report suppression, and corrupt config/history faults");
    }
}''',
    # Attachment decoding has its own restore/runtime checks. Fail if this logging-only
    # fixture ever crosses that boundary instead of silently accepting media validation.
    'com/nice/mm/runtime/config/HomeBarIconMedia.java': '''package com.nice.mm.runtime.config;
public final class HomeBarIconMedia {
    public static void validateReferences(java.util.Map<String,?> values, java.util.Map<String,java.io.File> attachments) {
        for (var slot : com.nice.mm.core.feature.FloatingHomeBarSettings.SLOTS) {
            Object value = values.get(slot.icon().id());
            if (value != null && !value.equals("")) throw new AssertionError("Home bar media outside logging suite");
        }
    }
}''',
    'com/nice/mm/runtime/config/CustomAvatarMedia.java': '''package com.nice.mm.runtime.config;
public final class CustomAvatarMedia {
    public static void validateReferences(java.util.Map<String,?> values, java.util.Map<String,java.io.File> attachments) {
        Object value = values.get(com.nice.mm.core.feature.CustomFriendAvatarSettings.ENTRIES.id());
        if (value != null && !value.equals("")) throw new AssertionError("Avatar media outside logging suite");
    }
}''',
    'com/nice/mm/runtime/config/BubbleMediaValidation.java': '''package com.nice.mm.runtime.config;
public final class BubbleMediaValidation {
    public static void validateReferences(java.util.Map<String,?> values, java.util.Map<String,java.io.File> attachments) {
        if (!attachments.isEmpty()) throw new AssertionError("Bubble media outside logging suite");
    }
}''',
    'android/media/MediaExtractor.java': '''package android.media;
public final class MediaExtractor {
    public MediaExtractor() { throw new AssertionError("Audio media outside logging suite"); }
    public void setDataSource(String path) { throw new AssertionError(); }
    public int getTrackCount() { throw new AssertionError(); }
    public MediaFormat getTrackFormat(int index) { throw new AssertionError(); }
    public void release() { throw new AssertionError(); }
}''',
    'android/media/MediaFormat.java': '''package android.media;
public final class MediaFormat {
    public static final String KEY_MIME = "mime";
    public String getString(String name) { throw new AssertionError("Audio media outside logging suite"); }
}''',
    'android/database/sqlite/SQLiteException.java': '''package android.database.sqlite;
public class SQLiteException extends RuntimeException { private static final long serialVersionUID = 1L; }''',
    'com/nice/mm/runtime/host/groupbar/GroupBarStore.java': '''package com.nice.mm.runtime.host.groupbar;
public final class GroupBarStore {
    public static void validate(String text) {
        if (!text.equals("[]")) throw new AssertionError("Group validation outside logging suite");
    }
}''',
}
# Extend the local Bundle only; other suites reuse the literal and add their own getters.
fixtures['android/os/Bundle.java'] = fixtures['android/os/Bundle.java'].replace('    public void putInt', '''    public boolean getBoolean(String key) { return Boolean.TRUE.equals(values.get(key)); }
    public int getInt(String key) { return values.get(key) instanceof Number number ? number.intValue() : 0; }
    public void putInt''')
with tempfile.TemporaryDirectory(prefix='nice-logging-') as directory:
    work = Path(directory)
    for name, content in fixtures.items():
        path = work / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(content)
    sources = list(work.rglob('*.java'))
    sources += list((root / 'core/src/main/java').rglob('*.java'))
    sources += [root / 'app/src/main/java/com/nice/mm/ui/FeatureStatusDisplay.java']
    sources += [root / 'runtime/src/main/java/com/nice/mm/runtime/config' / name
                for name in ['ConfigStore.java', 'RuntimeDiagnostics.java', 'PaymentConfigProtocol.java',
                             'PaymentMediaStore.java', 'PaymentBackupArchive.java',
                             'AnalysisConfigProtocol.java', 'SnsFakeConfigProtocol.java',
                             'MemberTitleConfigProtocol.java', 'GroupLeaveMonitorConfig.java']]
    classes = work / 'classes'
    classes.mkdir()
    data = work / 'data'
    data.mkdir()
    subprocess.run(['javac', '--release', '17', '-Xlint:all', '-Werror', '-cp', str(args.json_jar),
                    '-d', str(classes), *map(str, sources)], check=True)
    subprocess.run(['java', '-cp', f'{classes}:{args.json_jar}',
                    'com.nice.mm.runtime.config.LoggingChecks', str(data)], check=True)
    subprocess.run(['java', '-cp', str(classes), 'com.nice.mm.ui.FeatureStatusDisplayChecks'], check=True)

log_page = ' '.join((root / 'app/src/main/java/com/nice/mm/ui/LogPage.kt').read_text().split())
ui_checks = {
    'page filters feature rows with the production display helper':
        'FeatureDefinitions.all().mapNotNull {' in log_page and 'FeatureStatusDisplay.line(' in log_page,
    'empty feature list omits the status card':
        'if (featureStates.isNotEmpty()) { DetailCard("功能运行状态") {' in log_page,
    'card renders the filtered feature rows':
        'featureStates.forEach { line -> Text(line,' in log_page,
}
for name, passed in ui_checks.items():
    print(f'{"PASS" if passed else "FAIL"} static UI: {name}')
if not all(ui_checks.values()):
    raise SystemExit(1)
