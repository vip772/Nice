package com.nice.mm.runtime.host;
import android.app.Application;
import android.content.pm.PackageInfo;
import android.os.Build;
import com.nice.mm.core.host.HostBuildInfo;
import com.nice.mm.core.host.HostIdentity;
import com.nice.mm.core.host.HostProfile;
import com.nice.mm.runtime.host.versions.HostBuildProfiles;
import com.nice.mm.runtime.host.versions.v8080.HostBuildEvidence;
import java.io.File;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.zip.ZipFile;
/** Worker-only build capture. Unreadable or unaccounted loader code is unsupported. */
public final class HostEnvironment {
    private HostEnvironment() { }
    private static final java.util.regex.Pattern DEX_NAME = java.util.regex.Pattern.compile("classes(?:[2-9]|[1-9][0-9]+)?\\.dex");
    private static WeakReference<HostIdentity> recent = new WeakReference<>(null);
    public static void requireWorker() {
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper())
            throw new IllegalStateException("Host service requires worker thread");
    }
    private record Snapshot(String packageName, String process, long version, String versionName, long update,
                            ClassLoader loader, List<HostIdentity.Source> sources,
                            List<HostIdentity.LoaderSource> elements, boolean verified) { }
    public static HostIdentity capture(Application app) throws Exception {
        requireWorker();
        Snapshot snapshot = snapshot(app);
        HostIdentity previous;
        synchronized (HostEnvironment.class) { previous = recent.get(); }
        if (previous != null && matches(snapshot, previous)) return previous;
        var inventory = new ArrayList<HostBuildInfo.SourceInventory>();
        for (var source : snapshot.sources()) inventory.add(inventory(source));
        var build = new HostBuildInfo(snapshot.packageName(), snapshot.version(), snapshot.versionName(),
                snapshot.update(), inventory, snapshot.verified());
        HostProfile profile = HostBuildProfiles.select(build);
        if (profile.recognized() && !snapshot.sources().contains(snapshot.elements().get(0).source())) {
            // Only read the archive directory during initial capture. Rechecks compare loader,
            // element and source identity without reopening either ZIP.
            var patch = inventory(snapshot.elements().get(0).source());
            if (patch.dexEntries().isEmpty() || !"classes.dex".equals(patch.dexEntries().get(0).name())
                    || patch.dexEntries().stream().anyMatch(entry -> entry.size() == 0)
                    || patch.dexEntries().stream().map(HostBuildInfo.DexEntry::name).distinct().count()
                            != patch.dexEntries().size()) profile = HostProfile.UNKNOWN;
        }
        var identity = new HostIdentity(build, snapshot.process(), snapshot.loader(), snapshot.elements(), profile);
        if (!matches(snapshot(app), identity)) throw new IllegalStateException("Host changed during capture");
        synchronized (HostEnvironment.class) { recent = new WeakReference<>(identity); }
        return identity;
    }
    public static void requireCurrent(Application app, HostIdentity expected) {
        requireWorker();
        try {
            if (!expected.profile().recognized() || !matches(snapshot(app), expected))
                throw new IllegalStateException("Host identity changed or unsupported");
        } catch (Exception | LinkageError unavailable) {
            throw new IllegalStateException("Host identity changed or unavailable", unavailable);
        }
    }
    private static boolean matches(Snapshot now, HostIdentity expected) {
        var build = expected.buildInfo();
        if (now.loader() != expected.loader() || !now.packageName().equals(expected.packageName())
                || !now.process().equals(expected.process()) || now.version() != expected.version()
                || !now.versionName().equals(build.versionName()) || now.update() != expected.updateTime()
                || now.verified() != build.loaderSourcesVerified() || !now.sources().equals(expected.sources())
                || now.elements().size() != expected.loaderSources().size()) return false;
        for (int i = 0; i < now.elements().size(); i++) {
            var a = now.elements().get(i); var b = expected.loaderSources().get(i);
            if (a.loader() != b.loader() || a.element() != b.element() || !a.source().equals(b.source())) return false;
        }
        return true;
    }
    private static Snapshot snapshot(Application app) throws Exception {
        String packageName = app.getPackageName();
        PackageInfo info = app.getPackageManager().getPackageInfo(packageName, 0);
        var application = app.getApplicationInfo();
        var sources = new ArrayList<HostIdentity.Source>();
        sources.add(source(application.sourceDir));
        String[] splits = application.splitSourceDirs;
        if (splits != null && splits.length > 31) throw new IllegalArgumentException("DEX source budget");
        if (splits != null) for (String split : splits) sources.add(source(split));
        ClassLoader loader = app.getClassLoader();
        var elements = new ArrayList<HostIdentity.LoaderSource>();
        long code = versionCode(info);
        String version = info.versionName == null ? "" : info.versionName;
        String dataDir = sources.size() == 1 && HostBuildEvidence.matchesMetadata(packageName, code, version)
                ? application.dataDir : null;
        boolean verified = loaderSources(loader, sources, elements, dataDir);
        return new Snapshot(packageName, Build.VERSION.SDK_INT >= 28 ? Application.getProcessName() : packageName,
                code, version, info.lastUpdateTime, loader, List.copyOf(sources), List.copyOf(elements), verified);
    }
    /** Keep declared APKs separate from the loaded ART patch. Both participate in revalidation. */
    private static boolean loaderSources(ClassLoader loader, List<HostIdentity.Source> sources,
                                         ArrayList<HostIdentity.LoaderSource> elements, String dataDir) {
        try {
            Class<?> base = Class.forName("dalvik.system.BaseDexClassLoader");
            Class<?> dexFile = Class.forName("dalvik.system.DexFile");
            ClassLoader current = loader;
            int depth = 0;
            boolean patched = false;
            for (; current != null; current = current.getParent()) {
                if (++depth > 8) return false;
                String name = current.getClass().getName();
                if ("java.lang.BootClassLoader".equals(name)) break;
                if (!base.isInstance(current) || !("dalvik.system.PathClassLoader".equals(name)
                        || "dalvik.system.DelegateLastClassLoader".equals(name)
                        || "dalvik.system.DexClassLoader".equals(name))) return false;
                Object pathList = field(base, "pathList").get(current);
                Object[] entries = (Object[])field(pathList.getClass(), "dexElements").get(pathList);
                if (entries == null || entries.length > 32 - elements.size()) return false;
                for (Object element : entries) {
                    Object dex = field(element.getClass(), "dexFile").get(element);
                    if (dex == null) return false;
                    String path = (String)dexFile.getMethod("getName").invoke(dex);
                    HostIdentity.Source actual = source(path);
                    if (!sources.contains(actual)) {
                        if (current != loader || entries.length != 1 || !tinkerSource(loader, dataDir, actual))
                            return false;
                        patched = true;
                    }
                    elements.add(new HostIdentity.LoaderSource(current, element, actual));
                }
            }
            if (patched) {
                return elements.size() == 2 && elements.get(1).loader() == loader.getParent()
                        && elements.get(1).source().equals(sources.get(0));
            }
            return !elements.isEmpty() && elements.stream().map(HostIdentity.LoaderSource::source).distinct().count() == sources.size();
        } catch (ReflectiveOperationException | java.io.IOException | RuntimeException | LinkageError unavailable) {
            return false;
        }
    }
    private static final java.util.regex.Pattern PATCH_GENERATION = java.util.regex.Pattern.compile("patch-[0-9a-f]{8}");
    /** TinkerDexLoader merges ART class and test DEXes into one archive in the app's private data. */
    private static boolean tinkerSource(ClassLoader loader, String dataDir, HostIdentity.Source actual)
            throws java.io.IOException {
        if (dataDir == null || !new File(dataDir).isAbsolute() || actual.size() == 0
                || !"dalvik.system.DelegateLastClassLoader".equals(loader.getClass().getName())) return false;
        ClassLoader parent = loader.getParent();
        if (parent == null || !"dalvik.system.PathClassLoader".equals(parent.getClass().getName())) return false;
        ClassLoader boot = parent.getParent();
        if (boot != null && !"java.lang.BootClassLoader".equals(boot.getClass().getName())) return false;
        File file = new File(actual.path()); // source() already resolved symlinks.
        File dex = file.getParentFile();
        File patch = dex == null ? null : dex.getParentFile();
        File root = patch == null ? null : patch.getParentFile();
        if (root == null || !"tinker_classN.apk".equals(file.getName()) || !"dex".equals(dex.getName())
                || !PATCH_GENERATION.matcher(patch.getName()).matches() || !"tinker".equals(root.getName())
                || root.getParentFile() == null || !file.canRead()) return false;
        // /data/data and /data/user/0 may name the same app directory. Compare the directory,
        // not a canonicalized tinker root that could itself point outside private storage.
        return java.nio.file.Files.isSameFile(root.getParentFile().toPath(), new File(dataDir).toPath());
    }
    private static Field field(Class<?> type, String name) throws NoSuchFieldException {
        Field field = type.getDeclaredField(name); field.setAccessible(true); return field;
    }
    private static HostBuildInfo.SourceInventory inventory(HostIdentity.Source source) {
        var dex = new ArrayList<HostBuildInfo.DexEntry>();
        try (ZipFile zip = new ZipFile(source.path())) {
            if (zip.size() > 65536) throw new IllegalArgumentException("ZIP entry budget");
            var entries = zip.entries();
            while (entries.hasMoreElements()) {
                var entry = entries.nextElement();
                if (!DEX_NAME.matcher(entry.getName()).matches()) continue;
                if (dex.size() == 32) throw new IllegalArgumentException("DEX entry budget");
                dex.add(new HostBuildInfo.DexEntry(entry.getName(), entry.getSize(), entry.getCrc()));
            }
            dex.sort(Comparator.comparingInt(e -> e.name().equals("classes.dex") ? 1
                    : Integer.parseInt(e.name().substring(7, e.name().length() - 4))));
            return new HostBuildInfo.SourceInventory(source, dex, zip.size());
        } catch (java.io.IOException | IllegalArgumentException unavailable) {
            return new HostBuildInfo.SourceInventory(source, List.of(), 0);
        }
    }
    @SuppressWarnings("deprecation")
    private static long versionCode(PackageInfo info) {
        return Build.VERSION.SDK_INT >= 28 ? info.getLongVersionCode() : info.versionCode;
    }
    private static HostIdentity.Source source(String path) throws java.io.IOException {
        if (path == null || path.isEmpty()) throw new IllegalArgumentException("DEX source absent");
        File file = new File(path).getCanonicalFile();
        if (!file.isFile()) throw new IllegalArgumentException("DEX source absent");
        return new HostIdentity.Source(file.getPath(), file.length(), file.lastModified());
    }
}
