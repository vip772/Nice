package com.nice.mm.runtime.host;

import com.nice.mm.core.host.DexLocator;
import com.nice.mm.core.host.DexQuery;
import com.nice.mm.core.host.HostIdentity;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

/** The real factory and runtime queries, with a counting native-scanner double. */
@SuppressWarnings("try")
public final class ColdStartDexIndexChecks {
    private static final String MAIN = "com.tencent.mm";
    private static final List<String> DELEGATE = List.of("fallback");
    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
    private static DexQuery query(String type, String name) throws Exception {
        var field = Class.forName("com.nice.mm.runtime.host." + type).getDeclaredField(name);
        field.setAccessible(true);
        return (DexQuery)field.get(null);
    }
    private static HostIdentity.Source source(Path path) throws IOException {
        return new HostIdentity.Source(path.toString(), Files.size(path), Files.getLastModifiedTime(path).toMillis());
    }
    private static HostIdentity identity(HostIdentity.Source source, long version, String versionName,
                                         String process) throws IOException {
        var entries = new java.util.ArrayList<com.nice.mm.core.host.HostBuildInfo.DexEntry>();
        int count;
        try (var zip = new java.util.zip.ZipFile(source.path())) {
            count = zip.size();
            for (int i = 1; ; i++) {
                String name = i == 1 ? "classes.dex" : "classes" + i + ".dex";
                var entry = zip.getEntry(name);
                if (entry == null) break;
                entries.add(new com.nice.mm.core.host.HostBuildInfo.DexEntry(name, entry.getSize(), entry.getCrc()));
            }
        }
        var build = new com.nice.mm.core.host.HostBuildInfo(MAIN, version, versionName, 1,
                List.of(new com.nice.mm.core.host.HostBuildInfo.SourceInventory(source, entries, count)), true);
        ClassLoader loader = ColdStartDexIndexChecks.class.getClassLoader();
        return new HostIdentity(build, process, loader, List.of(new HostIdentity.LoaderSource(loader, new Object(), source)),
                com.nice.mm.runtime.host.versions.HostBuildProfiles.select(build));
    }
    private static List<String> read(DexLocator.Factory factory, HostIdentity.Source source, DexQuery query) throws Exception {
        try (var backend = factory.open(source)) { return backend.methods(query); }
    }

    private static Map<DexQuery, List<String>> expected(boolean current) throws Exception {
        var download = query("hotupdate.DisableHotUpdateAdapter", "AUTO_DOWNLOAD");
        var upgrade = query("hotupdate.DisableHotUpdateAdapter", current ? "UPGRADE_8080" : "UPGRADE_8078");
        var manual = query("hotupdate.DisableHotUpdateAdapter", "MANUAL");
        var voice = query("voice.FakeVoiceDurationAdapter", "QUERY");
        var scan = query("scan.FakeScanCameraAdapter", "QUERY");
        return Map.of(
                download, List.of(current ? "Lxf3/d0;->j()V" : "Lge3/d0;->j()V"),
                upgrade, List.of(current ? "Lxf3/d0;->f(Ljava/io/File;)V" : "Lge3/d0;->e(Ljava/io/File;)V"),
                query("hotupdate.DisableHotUpdateAdapter", "MANUAL_DOWNLOAD"),
                List.of(current ? "Lhw4/x;->f(Lcom/tencent/mm/plugin/hp/util/TinkerSyncResponse;)V"
                        : "Lov4/x;->f(Lcom/tencent/mm/plugin/hp/util/TinkerSyncResponse;)V"),
                manual, List.of(current ? "Lhw4/x;->a(Ljava/lang/String;Lcom/tencent/mm/plugin/hp/util/TinkerSyncResponse;)V"
                        : "Lov4/x;->a(Ljava/lang/String;Lcom/tencent/mm/plugin/hp/util/TinkerSyncResponse;)V"),
                voice, List.of(current ? "Lbm/y0;->stop()Z" : "Lyl/x0;->stop()Z"),
                scan, List.of(current
                        ? "Lr84/v;->g(Landroid/app/Activity;Ljava/lang/String;IIILjava/lang/String;IILb84/d;Lcom/tencent/mm/plugin/scanner/view/s;Landroid/os/Bundle;ZIZLcom/tencent/qbar/ScanIdentifyReportInfo;Lgd5/tc0;)V"
                        : "Lv74/v;->g(Landroid/app/Activity;Ljava/lang/String;IIILjava/lang/String;IILf74/d;Lcom/tencent/mm/plugin/scanner/view/s;Landroid/os/Bundle;ZIZLcom/tencent/qbar/ScanIdentifyReportInfo;Lpc5/kc0;)V"));
    }

    private static void runVersion(Path apkPath, Path replicaPath, Path differentPath,
                                   long version, String versionName) throws Exception {
        var base = source(apkPath); var replica = source(replicaPath); var different = source(differentPath);
        boolean current = version == 3220;
        Map<DexQuery, List<String>> expected = expected(current);
        var download = query("hotupdate.DisableHotUpdateAdapter", "AUTO_DOWNLOAD");
        var voice = expected.keySet().stream().filter(query -> query.id().equals("fake_voice_duration.recorder")).findFirst().orElseThrow();
        var upgrade = expected.keySet().stream().filter(query -> query.id().startsWith("disable_hot_update.upgrade")).findFirst().orElseThrow();
        var scan = query("scan.FakeScanCameraAdapter", "QUERY");
        AtomicInteger opens = new AtomicInteger(), closes = new AtomicInteger();
        DexQuery failure = DexQuery.exactMethods("cold_index.failure", 1, List.of("error"), "void");
        DexLocator.Factory scanner = ignored -> {
            opens.incrementAndGet();
            return new DexLocator.Backend() {
                @Override public List<String> methods(DexQuery query) throws IOException {
                    if (failure.equals(query)) throw new IOException("baseline scan error");
                    return expected.getOrDefault(query, DELEGATE);
                }
                @Override public void close() { closes.incrementAndGet(); }
            };
        };
        for (var q : expected.keySet()) check(read(scanner, base, q).equals(expected.get(q)), "baseline parity");
        check(opens.get() == 6 && closes.get() == 6, "six baseline scan scopes");
        opens.set(0); closes.set(0);
        var fast = ColdStartDexIndex.select(identity(base, version, versionName, MAIN), scanner);
        check(fast != scanner, "actual APK must enter candidate selection");
        for (int i = 0; i < 20; i++)
            for (var q : expected.keySet()) check(read(fast, base, q).equals(expected.get(q)), "complete real candidate set " + q.id());
        check(opens.get() == 0 && closes.get() == 0, "known cold and warm queries never open native scanners");
        // Reuse the production locator to ensure these are candidates, not a bypass of its ClassLoader checks.
        try (var locator = new DexLocator(identity(base, version, versionName, MAIN), fast, () -> {}, 16)) {
            check(locator.locateAll(voice).get(0).getDeclaringClass().getName().equals(current ? "bm.y0" : "yl.x0"), "candidate resolved normally");
            Class<?> processor = Class.forName(current ? "xf3.d0" : "ge3.d0");
            check(locator.locate(download, null).equals(processor.getMethod("j")), "real download descriptor");
            check(locator.locate(upgrade, null).equals(processor.getMethod(current ? "f" : "e", java.io.File.class)),
                    "both versions resolve the matching apply method, never the old empty result");
            check(locator.findAll(query("hotupdate.DisableHotUpdateAdapter", "MANUAL")).isEmpty(),
                    "missing class in the current loader is not exposed as a target");
        }
        check(opens.get() == 0, "normal candidate validation cannot allocate a scanner for a known APK");
        var changed = DexQuery.exactMethods(voice.id(), voice.revision(), List.of("changed anchor"), voice.returns());
        var revised = DexQuery.exactMethods(voice.id(), voice.revision() + 1, voice.anchors(), voice.returns());
        check(read(fast, base, changed).equals(DELEGATE), "same ID/revision but different query must scan");
        check(read(fast, base, revised).equals(DELEGATE), "new revision must scan");
        try { read(fast, base, failure); throw new AssertionError("scanner failure swallowed"); }
        catch (IOException e) { check("baseline scan error".equals(e.getMessage()), "unchanged error"); }
        check(opens.get() == 3 && closes.get() == 3, "all fallback backends released once");
        var otherUpgrade = query("hotupdate.DisableHotUpdateAdapter", current ? "UPGRADE_8078" : "UPGRADE_8080");
        check(read(fast, base, otherUpgrade).equals(DELEGATE), "other generation upgrade query is never fast-pathed");
        check(opens.get() == 4 && closes.get() == 4, "other generation delegates once");
        check(ColdStartDexIndex.select(identity(base, version - 1, versionName, MAIN), scanner) == scanner, "non-baseline code must scan");
        check(ColdStartDexIndex.select(identity(base, version, versionName, MAIN + ":push"), scanner) == scanner, "child process unchanged");
        var split = new HostIdentity(MAIN, MAIN, version, 1, ColdStartDexIndexChecks.class.getClassLoader(), List.of(base, replica));
        check(ColdStartDexIndex.select(split, scanner) == scanner, "split hosts unchanged");
        var revisedIdentity = identity(different, version, versionName, MAIN);
        check(revisedIdentity.profile().recognized(), "CRC change preserves family");
        var bad = ColdStartDexIndex.select(revisedIdentity, scanner);
        check(bad == scanner, "unrecognised DEX inventory must scan");
        check(read(bad, different, voice).equals(expected.get(voice)), "unrecognised DEX inventory returns scanner result");
        check(opens.get() == 5 && closes.get() == 5, "one CRC mismatch must invoke real fallback scope");
        var stale = ColdStartDexIndex.select(identity(replica, version, versionName, MAIN), scanner);
        check(read(stale, replica, voice).equals(expected.get(voice)) && opens.get() == 5, "identical central directory reaches fast path");
        Files.setLastModifiedTime(Path.of(replica.path()), FileTime.fromMillis(replica.modified() + 5000));
        check(read(stale, replica, scan).equals(expected.get(scan)), "replaced source delegates");
        check(opens.get() == 6 && closes.get() == 6, "an already-verified file still checks source identity");
        System.out.println("PASS " + versionName + ": six exact cold queries, isolated download and apply candidates, loader checks and fallback cleanup");
    }

    public static void main(String[] args) throws Exception {
        runVersion(Path.of(args[0]), Path.of(args[1]), Path.of(args[2]), 3180, "8.0.78");
        if (args.length > 3) runVersion(Path.of(args[3]), Path.of(args[4]), Path.of(args[5]), 3220, "8.0.80");
    }
}
