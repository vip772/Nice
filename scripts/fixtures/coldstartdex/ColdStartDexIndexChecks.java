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
    private static final String FEATURES = "com.nice.mm.runtime.features.";
    private static final List<String> DELEGATE = List.of("fallback");
    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
    private static DexQuery query(String feature, String name) throws Exception {
        var field = Class.forName(FEATURES + feature).getDeclaredField(name);
        field.setAccessible(true);
        return (DexQuery)field.get(null);
    }
    private static HostIdentity.Source source(Path path) throws IOException {
        return new HostIdentity.Source(path.toString(), Files.size(path), Files.getLastModifiedTime(path).toMillis());
    }
    private static HostIdentity identity(HostIdentity.Source source, long version, String process) throws IOException {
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
        var build = new com.nice.mm.core.host.HostBuildInfo(MAIN, version, "8.0.78", 1,
                List.of(new com.nice.mm.core.host.HostBuildInfo.SourceInventory(source, entries, count)), true);
        ClassLoader loader = ColdStartDexIndexChecks.class.getClassLoader();
        return new HostIdentity(build, process, loader, List.of(new HostIdentity.LoaderSource(loader, new Object(), source)),
                com.nice.mm.runtime.host.versions.v8078.HostBuildEvidence.select(build));
    }
    private static List<String> read(DexLocator.Factory factory, HostIdentity.Source source, DexQuery query) throws Exception {
        try (var backend = factory.open(source)) { return backend.methods(query); }
    }

    public static void main(String[] args) throws Exception {
        var base = source(Path.of(args[0]));
        var replica = source(Path.of(args[1]));
        var different = source(Path.of(args[2]));
        var consumer = query("hotupdate.DisableHotUpdateFeature", "CONSUMER");
        var upgrade = query("hotupdate.DisableHotUpdateFeature", "UPGRADE");
        var manual = query("hotupdate.DisableHotUpdateFeature", "MANUAL");
        var voice = query("voice.FakeVoiceDurationFeature", "QUERY");
        var scan = query("scan.FakeScanCameraFeature", "QUERY");
        Map<DexQuery, List<String>> expected = Map.of(
                consumer, List.of("Lge3/p;->c(Lcom/tencent/mm/plugin/hp/util/TinkerSyncResponse;)V"),
                upgrade, List.of(),
                manual, List.of("Lov4/x;->a(Ljava/lang/String;Lcom/tencent/mm/plugin/hp/util/TinkerSyncResponse;)V"),
                voice, List.of("Lyl/x0;->stop()Z"),
                scan, List.of("Lv74/v;->g(Landroid/app/Activity;Ljava/lang/String;IIILjava/lang/String;IILf74/d;Lcom/tencent/mm/plugin/scanner/view/s;Landroid/os/Bundle;ZIZLcom/tencent/qbar/ScanIdentifyReportInfo;Lpc5/kc0;)V"));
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
        check(opens.get() == 5 && closes.get() == 5, "five baseline scan scopes");
        opens.set(0); closes.set(0);
        var fast = ColdStartDexIndex.select(identity(base, 3180, MAIN), scanner);
        check(fast != scanner, "actual APK must enter candidate selection");
        for (int i = 0; i < 20; i++)
            for (var q : expected.keySet()) check(read(fast, base, q).equals(expected.get(q)), "complete real candidate set " + q.id());
        check(opens.get() == 0 && closes.get() == 0, "known cold and warm queries never open native scanners");
        // Reuse the production locator to ensure these are candidates, not a bypass of its ClassLoader checks.
        try (var locator = new DexLocator(identity(base, 3180, MAIN), fast, () -> {}, 16)) {
            check(locator.locateAll(voice).get(0).getDeclaringClass().getName().equals("yl.x0"), "candidate resolved normally");
            check(locator.findAll(upgrade).isEmpty(), "verified absent optional query");
            check(locator.findAll(consumer).isEmpty(), "missing class in the current loader is not exposed as a target");
        }
        check(opens.get() == 0, "normal candidate validation cannot allocate a scanner for a known APK");
        var changed = DexQuery.exactMethods(voice.id(), voice.revision(), List.of("changed anchor"), voice.returns());
        var revised = DexQuery.exactMethods(voice.id(), voice.revision() + 1, voice.anchors(), voice.returns());
        check(read(fast, base, changed).equals(DELEGATE), "same ID/revision but different query must scan");
        check(read(fast, base, revised).equals(DELEGATE), "new revision must scan");
        try { read(fast, base, failure); throw new AssertionError("scanner failure swallowed"); }
        catch (IOException e) { check("baseline scan error".equals(e.getMessage()), "unchanged error"); }
        check(opens.get() == 3 && closes.get() == 3, "all fallback backends released once");
        check(ColdStartDexIndex.select(identity(base, 3179, MAIN), scanner) == scanner, "unsupported version");
        check(ColdStartDexIndex.select(identity(base, 3180, MAIN + ":push"), scanner) == scanner, "child process unchanged");
        var split = new HostIdentity(MAIN, MAIN, 3180, 1, ColdStartDexIndexChecks.class.getClassLoader(), List.of(base, replica));
        check(ColdStartDexIndex.select(split, scanner) == scanner, "split hosts unchanged");
        var bad = ColdStartDexIndex.select(identity(different, 3180, MAIN), scanner);
        check(bad == scanner, "unrecognised DEX inventory is not a recognized profile");
        check(read(bad, different, voice).equals(expected.get(voice)), "unrecognised DEX inventory returns scanner result");
        check(opens.get() == 4 && closes.get() == 4, "one CRC mismatch must invoke real fallback scope");
        var stale = ColdStartDexIndex.select(identity(replica, 3180, MAIN), scanner);
        check(read(stale, replica, voice).equals(expected.get(voice)) && opens.get() == 4, "identical central directory reaches fast path");
        Files.setLastModifiedTime(Path.of(replica.path()), FileTime.fromMillis(replica.modified() + 5000));
        check(read(stale, replica, scan).equals(expected.get(scan)), "replaced source delegates");
        check(opens.get() == 5 && closes.get() == 5, "an already-verified file still checks source identity");
        System.out.println("PASS: 5 cold queries, 5→0 scanner opens on the verified APK; real query identities, optional miss, loader checks and fallback cleanup");
    }
}
