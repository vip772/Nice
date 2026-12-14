package com.nice.mm.runtime.host;
import android.app.Application;
import android.content.pm.PackageInfo;
import android.os.Build;
import com.nice.mm.core.host.HostBuildInfo;
import com.nice.mm.core.host.HostIdentity;
import com.nice.mm.core.host.HostProfile;
import com.nice.mm.runtime.host.versions.v8078.HostBuildEvidence;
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
        var identity = new HostIdentity(build, snapshot.process(), snapshot.loader(), snapshot.elements(),
                HostBuildEvidence.select(build));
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
        var sources = new ArrayList<HostIdentity.Source>();
        sources.add(source(app.getApplicationInfo().sourceDir));
        String[] splits = app.getApplicationInfo().splitSourceDirs;
        if (splits != null && splits.length > 31) throw new IllegalArgumentException("DEX source budget");
        if (splits != null) for (String split : splits) sources.add(source(split));
        ClassLoader loader = app.getClassLoader();
        var elements = new ArrayList<HostIdentity.LoaderSource>();
        boolean verified = loaderSources(loader, sources, elements);
        return new Snapshot(packageName, Build.VERSION.SDK_INT >= 28 ? Application.getProcessName() : packageName,
                versionCode(info), info.versionName == null ? "" : info.versionName, info.lastUpdateTime,
                loader, List.copyOf(sources), List.copyOf(elements), verified);
    }
    /** Only standard delegation is accounted for; custom/Tinker loader implementations stay unknown. */
    private static boolean loaderSources(ClassLoader loader, List<HostIdentity.Source> sources,
                                         ArrayList<HostIdentity.LoaderSource> elements) {
        try {
            Class<?> base = Class.forName("dalvik.system.BaseDexClassLoader");
            Class<?> dexFile = Class.forName("dalvik.system.DexFile");
            ClassLoader current = loader;
            int depth = 0;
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
                    if (!sources.contains(actual)) return false; // Extra patch, plugin or in-memory source is not base evidence.
                    elements.add(new HostIdentity.LoaderSource(current, element, actual));
                }
            }
            return !elements.isEmpty() && elements.stream().map(HostIdentity.LoaderSource::source).distinct().count() == sources.size();
        } catch (ReflectiveOperationException | java.io.IOException | RuntimeException | LinkageError unavailable) {
            return false;
        }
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
