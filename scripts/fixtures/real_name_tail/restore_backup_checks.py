"""Real ConfigStore/archive -> real RuntimeFeatures tail restore fixture.

The Android filesystem/ContentResolver and exact native/API102 boundary classes are
from the existing installation fixture. This runner compiles current production
ConfigStore/PaymentBackupArchive sources and reuses an existing production SDK output.
"""
from pathlib import Path
import os
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[3]

CONTEXT = r'''package android.content;
import java.io.File;
public class Context {
  private final File root;
  private final ContentResolver resolver = new ContentResolver();
  public Context() { this(new File(System.getProperty("nice.realtail.files", "."))); }
  public Context(File root) { this.root = root.getAbsoluteFile(); }
  public Context getApplicationContext() { return this; }
  public ClassLoader getClassLoader() { return getClass().getClassLoader(); }
  public ContentResolver getContentResolver() { return resolver; }
  public File getFilesDir() { return directory("files"); }
  public File getNoBackupFilesDir() { return directory("no-backup"); }
  public File getCacheDir() { return directory("cache"); }
  public File getDatabasePath(String name) { return new File(directory("databases"), name); }
  private File directory(String name) { File result = new File(root, name); result.mkdirs(); return result; }
}
'''

CONTEXT_WRAPPER = r'''package android.content;
public class ContextWrapper extends Context {
  private final Context baseContext;
  public ContextWrapper(Context baseContext) { this.baseContext = baseContext; }
  public Context getBaseContext() { return baseContext; }
  @Override public Context getApplicationContext() { return baseContext.getApplicationContext(); }
  @Override public ClassLoader getClassLoader() { return baseContext.getClassLoader(); }
  @Override public ContentResolver getContentResolver() { return baseContext.getContentResolver(); }
  @Override public java.io.File getFilesDir() { return baseContext.getFilesDir(); }
  @Override public java.io.File getNoBackupFilesDir() { return baseContext.getNoBackupFilesDir(); }
  @Override public java.io.File getCacheDir() { return baseContext.getCacheDir(); }
  @Override public java.io.File getDatabasePath(String name) { return baseContext.getDatabasePath(name); }
}
'''

CONTENT_RESOLVER = r'''package android.content;
import android.net.Uri;
import android.os.Bundle;
import android.database.ContentObserver;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
public final class ContentResolver {
  public Bundle call(Uri uri, String method, String argument, Bundle extras) {
    throw new AssertionError("Unexpected ContentResolver.call in backup/restore check");
  }
  public void notifyChange(Uri uri, ContentObserver observer) { }
  public InputStream openInputStream(Uri uri) throws IOException {
    if (uri == null || !"file".equals(uri.toString().split(":", 2)[0]))
      throw new IOException("Only fixture file URIs are available");
    return new FileInputStream(java.net.URI.create(uri.toString()).getPath());
  }
}
'''

ATOMIC_FILE = r'''package android.util;
import java.io.*;
import java.nio.file.*;
public final class AtomicFile {
  private final File file;
  public AtomicFile(File value) { file = value; }
  public File getBaseFile() { return file; }
  public FileInputStream openRead() throws IOException { return new FileInputStream(file); }
  public byte[] readFully() throws IOException {
    try (InputStream input = openRead()) { return input.readAllBytes(); }
  }
  public FileOutputStream startWrite() throws IOException {
    File parent = file.getParentFile();
    if (parent != null) parent.mkdirs();
    return new FileOutputStream(new File(file + ".new"));
  }
  public void finishWrite(FileOutputStream output) throws IOException {
    output.close();
    Files.move(new File(file + ".new").toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
  }
  public void failWrite(FileOutputStream output) {
    try { output.close(); } catch (IOException ignored) { }
    new File(file + ".new").delete();
  }
  public void delete() {
    file.delete();
    new File(file + ".new").delete();
    new File(file + ".bak").delete();
  }
}
'''

CHECK = r'''package com.nice.mm.runtime;
import android.app.Application;
import android.content.Context;
import android.os.Looper;
import com.nice.mm.core.config.ConfigCodec;
import com.nice.mm.core.feature.GroupRealNameTailSettings;
import com.nice.mm.runtime.config.ConfigStore;
import com.nice.mm.runtime.host.HostDirectory;
import com.nice.mm.runtime.host.HostDomains;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;

public final class RealTailBackupRestoreChecks {
  interface Work { void run() throws Exception; }
  interface Value<T> { T get() throws Exception; }
  static int assertions;
  static void check(boolean ok, String message) {
    assertions++;
    if (!ok) throw new AssertionError(message);
  }
  static void worker(Work work) throws Exception { Looper.worker(work::run); }
  static <T> T workerValue(Value<T> value) throws Exception {
    Object[] result = new Object[1];
    Looper.worker(() -> result[0] = value.get());
    @SuppressWarnings("unchecked") T cast = (T) result[0];
    return cast;
  }
  static Map<String,Object> read(ConfigStore store) throws Exception { return workerValue(store::read); }
  static byte[] corruptZip() throws IOException {
    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
      zip.putNextEntry(new ZipEntry("configuration.bin"));
      zip.write(new byte[] {1,2,3,4});
      zip.closeEntry();
    }
    return bytes.toByteArray();
  }
  static void rejected(ConfigStore store, byte[] input, Map<String,Object> expected,
                       byte[] committed, Path file, String label) throws Exception {
    boolean refused = false;
    try { worker(() -> store.restore(new ByteArrayInputStream(input))); }
    catch (IOException expectedFailure) { refused = true; }
    check(refused, label + " rejected");
    check(read(store).equals(expected), label + " preserves effective configuration");
    check(Arrays.equals(Files.readAllBytes(file), committed), label + " preserves persisted configuration bytes");
  }
  static Map<String,Object> tailConfiguration() {
    Map<String,Object> values = new LinkedHashMap<>();
    values.put(GroupRealNameTailSettings.ENABLED.id(), true);
    values.put(GroupRealNameTailSettings.MESSAGE_QUERY.id(), true);
    values.put(GroupRealNameTailSettings.VISIBLE_QUERY.id(), true);
    values.put(GroupRealNameTailSettings.GLOBAL_PREFIX_ENABLED.id(), true);
    // Keep profile/Dex work intentionally disabled; all fields are still backed up and checked.
    values.put(GroupRealNameTailSettings.SHOW_GENDER.id(), false);
    values.put(GroupRealNameTailSettings.SHOW_REGION.id(), false);
    values.put(GroupRealNameTailSettings.GLOBAL_PREFIX.id(), "校验");
    values.put(GroupRealNameTailSettings.GENDER_MALE_TEXT.id(), "男标记");
    values.put(GroupRealNameTailSettings.GENDER_FEMALE_TEXT.id(), "女标记");
    values.put(GroupRealNameTailSettings.GENDER_UNKNOWN_TEXT.id(), "未知");
    values.put(GroupRealNameTailSettings.TAIL_COLOR.id(), "#123456,#ABCDEF");
    values.put(GroupRealNameTailSettings.BRACKET_COLOR.id(), "#223344");
    values.put(GroupRealNameTailSettings.GENDER_COLOR.id(), "#334455");
    values.put(GroupRealNameTailSettings.REGION_COLOR.id(), "#445566");
    values.put(GroupRealNameTailSettings.TAIL_WEIGHT.id(), 700);
    values.put(GroupRealNameTailSettings.BRACKET_WEIGHT.id(), 600);
    values.put(GroupRealNameTailSettings.GENDER_WEIGHT.id(), 500);
    values.put(GroupRealNameTailSettings.REGION_WEIGHT.id(), 400);
    check(values.size() == 18, "fixture explicitly supplies all 18 independent settings");
    return values;
  }
  public static void main(String[] args) throws Exception {
    Path root = Path.of(args[0]).toAbsolutePath().normalize();
    Files.createDirectories(root);
    System.setProperty("nice.realtail.files", root.toString());
    NativeData.reset();
    Context context = new Context(root.toFile());
    ConfigStore store = new ConfigStore(context);
    try {
      Map<String,Object> requested = tailConfiguration();
      worker(() -> store.updateAll(requested));
      Map<String,Object> configured = read(store);
      for (var setting : GroupRealNameTailSettings.ALL_SETTINGS)
        check(Objects.equals(configured.get(setting.id()), requested.get(setting.id())),
              "real ConfigStore commits " + setting.id());
      check(Boolean.TRUE.equals(configured.get(GroupRealNameTailSettings.ENABLED.id())),
            "enabled tail is committed before export");
      ByteArrayOutputStream archive = new ByteArrayOutputStream();
      worker(() -> store.exportBackup(archive));
      byte[] backup = archive.toByteArray();
      check(backup.length > 0 && backup[0] == 'P' && backup[1] == 'K',
            "real export produces archive transport");

      // Clear through ConfigStore's own reset path; never delete a host data directory.
      worker(store::reset);
      Map<String,Object> defaults = read(store);
      for (var setting : GroupRealNameTailSettings.ALL_SETTINGS)
        check(Objects.equals(defaults.get(setting.id()), setting.defaultValue()),
              "real ConfigStore reset clears " + setting.id());
      worker(() -> store.restore(new ByteArrayInputStream(backup)));
      Map<String,Object> restored = read(store);
      for (var setting : GroupRealNameTailSettings.ALL_SETTINGS)
        check(Objects.equals(restored.get(setting.id()), configured.get(setting.id())),
              "real archive restore round-trips " + setting.id());
      check(restored.equals(configured), "full persisted map restored from the actual exported archive");

      Path configFile = context.getFilesDir().toPath().resolve("nice-config-v2.bin");
      byte[] committed = Files.readAllBytes(configFile);
      rejected(store, corruptZip(), restored, committed, configFile, "corrupt archive configuration");
      rejected(store, new byte[ConfigCodec.MAX_BYTES + 1], restored, committed, configFile,
               "oversize non-archive configuration");

      // Feed the imported persisted map (not a recreated patch) into genuine runtime registration.
      Application app = new Application();
      try (RealTailInstallationHarness harness = new RealTailInstallationHarness(app)) {
        harness.registerCapability(HostDomains.DIRECTORY, () -> new HostDirectory(app.getClassLoader()));
        harness.apply(restored);
        RealTailInstallationChecksKt.settle(harness);
        check(harness.configuration().equals(restored), "harness receives exactly the restored full map");
        check("ENABLED".equals(harness.registry.states().get(GroupRealNameTailSettings.ID)),
              "restored activation installs the real RuntimeFeatures tail owner: " + harness.errors);
        Row row = new Row("wxid_fixture_member");
        InstallationMatrixChecksKt.populate(harness, row);
        String rendered = row.getView().getText().toString();
        check(rendered.contains("校验三"), "restored prefix and queried tail render on native-name row: " + rendered);
        check(InstallationMatrixChecksKt.spans(row, "RealNameTailSpan").size() == 3,
              "restored style settings reach the actual tail span renderer");
        check(harness.errors.isEmpty(), "actual install/query/render has no harness failures: " + harness.errors);
      }
      System.out.println("PASS actual ConfigStore INCLUDE backup/reset/archive restore of 18 tail settings; corrupt ZIP and MAX_BYTES+1 rejection preserve effective and persisted configuration; restored map installs through RuntimeFeatures and renders a queried suffix (" + assertions + " assertions)");
      System.out.println("BOUNDARY current-tree ConfigStore/PaymentBackupArchive and reused RuntimeFeatures/RuntimeServices/FeatureRegistry; Android filesystem/ContentResolver and API102/native-3180, HostDirectory data, graphics/text are fixture boundaries. Gender/region remain false, so profile-on/Dex, ART/R8/device pixels and device acceptance are not claimed.");
    } finally { NativeData.reset(); }
  }
}
'''

def required(path: Path) -> Path:
    if not path.is_file():
        raise FileNotFoundError(path)
    return path


def cached(pattern: str) -> Path:
    matches = sorted(Path('/root/.gradle/caches').glob(pattern))
    if not matches:
        raise FileNotFoundError('Cached dependency missing: ' + pattern)
    return matches[0]


def main() -> None:
    installation = Path(os.environ.get(
        'NICE_REALTAIL_INSTALLATION_OUT', '/tmp/nice-realtail-profile-coexist-r2f')).resolve()
    sdk = installation / 'sdk'
    checks = installation / 'checks'
    required(sdk / 'com/nice/mm/runtime/RuntimeFeatures.class')
    required(sdk / 'com/nice/mm/runtime/config/PaymentBackupArchive.class')
    for item in ('com/nice/mm/runtime/RealTailInstallationHarness.class',
                 'com/nice/mm/runtime/InstallationMatrixChecksKt.class',
                 'com/nice/mm/runtime/RealTailInstallationChecksKt.class'):
        required(checks / item)
    android = required(Path(os.environ.get(
        'ANDROID_JAR', '/usr/lib/android-sdk/platforms/android-36/android.jar')))
    api = required(Path(os.environ.get('NICE_API102_JAR', '/tmp/nice-stage2/api102.jar')))
    libs = Path(os.environ.get('NICE_KOTLIN_LIBS', '/tmp/pl-kotlin-libs'))
    kotlin = required(libs / 'kotlin-stdlib-2.4.0.jar')
    json = cached('modules-2/files-2.1/org.json/json/20240303/*/*.jar')
    dexmaker = cached('modules-2/files-2.1/com.linkedin.dexmaker/dexmaker/2.28.3/*/*.jar')
    dexkit = cached('9.7.0/transforms/*/transformed/dexkit-2.0.1/jars/classes.jar')
    deps = [json, android, api, kotlin, dexmaker, dexkit]
    cp_sdk = os.pathsep.join(map(str, [sdk, *deps]))
    cp_fixture = os.pathsep.join(map(str, [checks, sdk, *deps]))
    javac = ['javac', '--release', '17', '-encoding', 'UTF-8']

    with tempfile.TemporaryDirectory(prefix='nice-real-tail-restore-') as temporary:
        work = Path(temporary)
        src = work / 'src'
        sources = (
            ('android/content/Context.java', CONTEXT),
            ('android/content/ContextWrapper.java', CONTEXT_WRAPPER),
            ('android/content/ContentResolver.java', CONTENT_RESOLVER),
            ('android/util/AtomicFile.java', ATOMIC_FILE),
            ('com/nice/mm/runtime/RealTailBackupRestoreChecks.java', CHECK),
        )
        for name, text in sources:
            target = src / name
            target.parent.mkdir(parents=True, exist_ok=True)
            target.write_text(text, encoding='utf-8')

        platform = work / 'platform'
        platform.mkdir()
        platform_sources = [src / 'android/content/Context.java',
                            src / 'android/content/ContextWrapper.java',
                            src / 'android/content/ContentResolver.java',
                            src / 'android/util/AtomicFile.java']
        subprocess.run([*javac, '-classpath', cp_fixture, '-d', str(platform),
                        *map(str, platform_sources)], check=True, timeout=60)

        production = work / 'production'
        production.mkdir()
        # Compile current real implementations, not a mirrored archive/config implementation.
        subprocess.run([*javac, '-classpath', cp_sdk, '-d', str(production),
                        str(ROOT / 'runtime/src/main/java/com/nice/mm/runtime/config/ConfigStore.java'),
                        str(ROOT / 'runtime/src/main/java/com/nice/mm/runtime/config/PaymentBackupArchive.java')],
                       check=True, timeout=90)

        output = work / 'check'
        output.mkdir()
        cp_compile = os.pathsep.join(map(str, [platform, production, checks, sdk, *deps]))
        subprocess.run([*javac, '-classpath', cp_compile, '-d', str(output),
                        str(src / 'com/nice/mm/runtime/RealTailBackupRestoreChecks.java')],
                       check=True, timeout=90)
        cp_run = os.pathsep.join(map(str, [output, platform, production, checks, sdk, *deps]))
        print('Reuse genuine registration/installer outputs:', installation, flush=True)
        print('Fresh javac of current ConfigStore.java and PaymentBackupArchive.java; no full SDK compile.',
              flush=True)
        data = work / 'account-data'
        subprocess.run(['java', '-Dnice.realtail.files=' + str(data), '-cp', cp_run,
                        'com.nice.mm.runtime.RealTailBackupRestoreChecks', str(data)],
                       check=True, timeout=150)


if __name__ == '__main__':
    main()
