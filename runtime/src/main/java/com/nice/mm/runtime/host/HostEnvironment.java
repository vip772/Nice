package com.nice.mm.runtime.host;
import android.app.Application;
import android.content.pm.PackageInfo;
import android.os.Build;
import com.nice.mm.core.host.HostBuildInfo;
import com.nice.mm.core.host.HostIdentity;
import com.nice.mm.core.host.HostProfile;
import com.nice.mm.runtime.host.versions.HostBuildProfiles;
import java.io.File;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Consumer;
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
        return capture(app, null);
    }
    public static HostIdentity capture(Application app, Consumer<String> diagnostic) throws Exception {
        requireWorker();
        Inspection check = diagnostic == null ? null : new Inspection(diagnostic);
        String phase = "capture";
        try {
            Snapshot snapshot = snapshot(app, check);
            HostIdentity previous;
            synchronized (HostEnvironment.class) { previous = recent.get(); }
            if (previous != null && mismatch(snapshot, previous) == null) {
                if (check != null) check.captured(previous, true);
                return previous;
            }
            var inventory = new ArrayList<HostBuildInfo.SourceInventory>();
            for (var source : snapshot.sources()) inventory.add(inventory(source, check));
            var build = new HostBuildInfo(snapshot.packageName(), snapshot.version(), snapshot.versionName(),
                    snapshot.update(), inventory, snapshot.verified());
            var identity = new HostIdentity(build, snapshot.process(), snapshot.loader(), snapshot.elements(),
                    HostBuildProfiles.select(build));
            Inspection initial = check;
            phase = "capture_repeat";
            if (initial != null) check = new Inspection(diagnostic);
            String changed;
            try {
                changed = mismatch(snapshot(app, check), identity);
            } finally {
                // Keep framework logging outside the pair of snapshots being compared.
                if (initial != null) initial.captured(identity, false);
            }
            if (changed != null) {
                if (check != null) check.reject(phase, changed);
                throw new IllegalStateException("Host changed during capture");
            }
            synchronized (HostEnvironment.class) { recent = new WeakReference<>(identity); }
            return identity;
        } catch (Exception | LinkageError failure) {
            if (check != null) check.exception(phase, failure);
            throw failure;
        }
    }
    public static void requireCurrent(Application app, HostIdentity expected) {
        requireCurrent(app, expected, null);
    }
    public static void requireCurrent(Application app, HostIdentity expected, Consumer<String> diagnostic) {
        requireWorker();
        Inspection check = diagnostic == null ? null : new Inspection(diagnostic);
        try {
            String changed = !expected.profile().recognized() ? "initial_unknown" : mismatch(snapshot(app, check), expected);
            if (changed != null) {
                if (check != null) check.reject("recheck", changed);
                throw new IllegalStateException("Host identity changed or unsupported");
            }
        } catch (Exception | LinkageError unavailable) {
            if (check != null) check.exception("recheck", unavailable);
            throw new IllegalStateException("Host identity changed or unavailable", unavailable);
        }
    }
    /** First failing comparison, in the same order as the identity gate. */
    private static String mismatch(Snapshot now, HostIdentity expected) {
        var build = expected.buildInfo();
        if (now.loader() != expected.loader()) return "loader_instance";
        if (!now.packageName().equals(expected.packageName())) return "package";
        if (!now.process().equals(expected.process())) return "process";
        if (now.version() != expected.version()) return "version_code";
        if (!now.versionName().equals(build.versionName())) return "version_name";
        if (now.update() != expected.updateTime()) return "update_time";
        if (now.verified() != build.loaderSourcesVerified()) return "loader_verification";
        if (!now.sources().equals(expected.sources())) return "apk_source";
        if (now.elements().size() != expected.loaderSources().size()) return "element_count";
        for (int i = 0; i < now.elements().size(); i++) {
            var a = now.elements().get(i); var b = expected.loaderSources().get(i);
            if (a.loader() != b.loader()) return "element_loader_" + i;
            if (a.element() != b.element()) return "element_instance_" + i;
            if (!a.source().equals(b.source())) return "element_source_" + i;
        }
        return null;
    }
    private static Snapshot snapshot(Application app, Inspection check) throws Exception {
        String packageName = app.getPackageName();
        PackageInfo info = app.getPackageManager().getPackageInfo(packageName, 0);
        var sources = new ArrayList<HostIdentity.Source>();
        if (check != null) check.stage = "apk_source";
        sources.add(source(app.getApplicationInfo().sourceDir));
        String[] splits = app.getApplicationInfo().splitSourceDirs;
        if (splits != null && splits.length > 31) throw new IllegalArgumentException("DEX source budget");
        if (splits != null) for (String split : splits) sources.add(source(split));
        if (check != null) check.stage = "application_loader";
        ClassLoader loader = app.getClassLoader();
        if (check != null) check.loader = loader;
        var elements = new ArrayList<HostIdentity.LoaderSource>();
        boolean verified = loaderSources(loader, sources, elements, check);
        if (check != null) check.stage = "metadata";
        return new Snapshot(packageName, Build.VERSION.SDK_INT >= 28 ? Application.getProcessName() : packageName,
                versionCode(info), info.versionName == null ? "" : info.versionName, info.lastUpdateTime,
                loader, List.copyOf(sources), List.copyOf(elements), verified);
    }
    /** Only standard delegation is accounted for; custom/Tinker loader implementations stay unknown. */
    private static boolean loaderSources(ClassLoader loader, List<HostIdentity.Source> sources,
                                         ArrayList<HostIdentity.LoaderSource> elements, Inspection check) {
        try {
            if (check != null) check.stage = "loader_classes";
            Class<?> base = Class.forName("dalvik.system.BaseDexClassLoader");
            Class<?> dexFile = Class.forName("dalvik.system.DexFile");
            int depth = 0;
            for (ClassLoader current = loader; current != null; current = current.getParent()) {
                if (check != null) { check.depth = depth; check.index = -1; check.stage = "loader_type"; }
                if (++depth > 8) return refused(check, "parent_limit");
                String name = current.getClass().getName();
                if ("java.lang.BootClassLoader".equals(name)) break;
                if (!base.isInstance(current) || !("dalvik.system.PathClassLoader".equals(name)
                        || "dalvik.system.DelegateLastClassLoader".equals(name)
                        || "dalvik.system.DexClassLoader".equals(name))) return refused(check, "loader_type");
                if (check != null) check.stage = "pathList";
                Object pathList = field(base, "pathList").get(current);
                if (check != null) check.stage = "dexElements";
                Object[] entries = (Object[])field(pathList.getClass(), "dexElements").get(pathList);
                if (entries == null) return refused(check, "null_elements");
                if (entries.length > 32 - elements.size()) return refused(check, "element_limit");
                for (int i = 0; i < entries.length; i++) {
                    Object element = entries[i];
                    if (check != null) { check.index = i; check.stage = "dexFile"; }
                    Object dex = field(element.getClass(), "dexFile").get(element);
                    if (dex == null) return refused(check, "null_dex");
                    if (check != null) check.stage = "dex_name";
                    String path = (String)dexFile.getMethod("getName").invoke(dex);
                    if (check != null) {
                        check.stage = "dex_source";
                        boolean tinker = path != null && path.contains("/tinker/");
                        check.tinkerPath |= tinker;
                        check.pathKind = path == null || path.isEmpty() ? "absent"
                                : tinker ? "tinker" : path.startsWith("/") ? "absolute" : "non_absolute";
                    }
                    HostIdentity.Source actual = source(path);
                    if (!sources.contains(actual)) return refused(check, "extra_source");
                    if (check != null) check.pathKind = "declared_apk";
                    elements.add(new HostIdentity.LoaderSource(current, element, actual));
                }
            }
            if (elements.isEmpty()) return refused(check, "empty_elements");
            if (elements.stream().map(HostIdentity.LoaderSource::source).distinct().count() != sources.size())
                return refused(check, "incomplete_sources");
            if (check != null) check.loaderResult = "verified";
            return true;
        } catch (ReflectiveOperationException | java.io.IOException | RuntimeException | LinkageError unavailable) {
            if (check != null) check.loaderResult = check.stage + "_" + unavailable.getClass().getSimpleName();
            return false;
        }
    }
    private static boolean refused(Inspection check, String reason) {
        if (check != null) check.loaderResult = reason;
        return false;
    }
    private static Field field(Class<?> type, String name) throws NoSuchFieldException {
        Field field = type.getDeclaredField(name); field.setAccessible(true); return field;
    }
    private static HostBuildInfo.SourceInventory inventory(HostIdentity.Source source, Inspection check) {
        if (check != null) check.stage = "apk_inventory";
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
            if (check != null) check.inventoryError = unavailable.getClass().getSimpleName();
            return new HostBuildInfo.SourceInventory(source, List.of(), 0);
        }
    }
    /** Lives for a single worker-side check. Never send paths, loader.toString(), or exception messages. */
    private static final class Inspection {
        private final Consumer<String> sink;
        private String stage = "package_info", loaderResult = "unchecked", inventoryError = "none";
        private ClassLoader loader;
        private int depth = -1, index = -1;
        private boolean tinkerPath, rejected;
        private String pathKind = "unobserved";

        Inspection(Consumer<String> sink) { this.sink = sink; }
        void captured(HostIdentity identity, boolean cached) {
            var build = identity.buildInfo();
            var base = build.sources().get(0);
            emit("phase=capture profile=" + identity.profile().name() + " cache=" + cached
                    + " code=" + build.versionCode() + " sources=" + build.sources().size()
                    + " bytes=" + base.source().size() + " zip=" + base.archiveEntries()
                    + " dex=" + base.dexEntries().size() + " io=" + inventoryError
                    + " inventory=" + HostBuildProfiles.inventoryResult(build, identity.profile()));
        }
        void exception(String phase, Throwable failure) {
            if (!rejected) reject(phase, stage + "_" + failure.getClass().getSimpleName());
        }
        void reject(String phase, String reason) {
            rejected = true;
            emit("phase=" + phase + " reject=" + reason);
        }
        private void emit(String result) {
            try {
                StringBuilder chain = new StringBuilder();
                boolean tinkerClass = false;
                // A parent further along the chain may be unrelated to the first refusal.
                String tinkerAt = "extra_source".equals(loaderResult) && "tinker".equals(pathKind)
                        ? "extra_source" : "unobserved";
                ClassLoader current = loader;
                for (int i = 0; current != null && i < 8; i++) {
                    if (i > 0) chain.append('>');
                    String name = current.getClass().getName();
                    if (name.startsWith("com.tencent.tinker.") || name.endsWith("TinkerClassLoader")) {
                        tinkerClass = true;
                        if (i == depth && "loader_type".equals(loaderResult)) tinkerAt = "loader_type";
                    }
                    for (int j = 0; j < Math.min(80, name.length()); j++) {
                        char c = name.charAt(j);
                        chain.append(c < 128 && Character.isJavaIdentifierPart(c) && !Character.isISOControl(c) || c == '.' ? c : '_');
                    }
                    try { current = current.getParent(); }
                    catch (SecurityException denied) { chain.append(">denied"); break; }
                }
                sink.accept(result + " loader=" + loaderResult + " depth=" + depth + " index=" + index
                        + " last_dex=" + pathKind + " tinker_class=" + (tinkerClass ? "seen" : "unobserved")
                        + " tinker_path=" + (tinkerPath ? "seen" : "unobserved")
                        + " tinker_at=" + tinkerAt + " chain=" + (chain.length() == 0 ? "unobserved" : chain));
            } catch (RuntimeException | LinkageError ignored) { /* A diagnostic cannot change admission. */ }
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
