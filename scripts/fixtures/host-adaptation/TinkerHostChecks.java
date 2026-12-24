package com.nice.mm.runtime.host;

import android.app.Application;
import com.nice.mm.core.feature.FeatureDefinitions;
import com.nice.mm.core.feature.QuickSettingsSettings;
import com.nice.mm.core.host.HostCapability;
import com.nice.mm.core.host.DexLocator;
import com.nice.mm.core.host.DexQuery;
import com.nice.mm.core.host.HostIdentity;
import com.nice.mm.core.host.HostProfile;
import com.nice.mm.runtime.host.versions.HostCapabilityManifest;
import dalvik.system.BaseDexClassLoader.Element;
import dalvik.system.DelegateLastClassLoader;
import dalvik.system.PathClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.RejectedExecutionException;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import static com.nice.mm.runtime.host.HostEnvironmentChecks.*;

/** Real base inventories, synthetic ZIP metadata, JVM class definitions and a recording scanner. */
final class TinkerHostChecks {
    private static final String PATCH = "tinker/patch-0123abcd/dex/tinker_classN.apk";
    private static final String PATCHED = "Lprobe/Patched;->target()Z";
    private static final String ORIGINAL = "Lprobe/Base;->unchanged()Z";

    private static Element element(Path file) { return new Element(file.toString()); }

    private static void archive(Path file, String name, int bytes) throws Exception {
        Files.createDirectories(file.getParent());
        try (var zip = new ZipOutputStream(Files.newOutputStream(file))) {
            zip.putNextEntry(new ZipEntry(name));
            zip.write(new byte[bytes]);
        }
    }

    private static void entryCapabilities(HostIdentity id, boolean allowed) {
        var environment = HostCapabilityManifest.forHost(id);
        check(environment.supports(HostCapability.SETTINGS_ENTRY) == (allowed && id.exactBuild()));
        if (allowed && !id.exactBuild()) {
            check(environment.capabilities().isEmpty());
            check(!environment.canAttempt(HostCapability.LEGACY_CONTRACTS));
            check(environment.canAttempt(HostCapability.QUOTE_XIAOWEI) == (id.profile() == HostProfile.V8080_3220));
        }
        check(environment.canAttempt(HostCapability.SETTINGS_ENTRY) == allowed);
        check(environment.canAttempt(HostCapability.QUICK_TERMINATE_MENU) == allowed);
        var shortcut = FeatureDefinitions.all().stream().filter(f -> f.id().equals(QuickSettingsSettings.ID))
                .findFirst().orElseThrow();
        check(shortcut.supportsProcess(id.process()) && shortcut.requirements().declared());
        check(shortcut.requirements().contracts().stream()
                .allMatch(c -> !c.required() || environment.canAttempt(c.capability())) == allowed);
    }

    static void run(String apk78, String apk80, Path work) throws Exception {
        var app = new Application();
        Path data = work.resolve("private");
        app.info.dataDir = data.toString();
        Path patch = data.resolve(PATCH);
        archive(patch, "classes.dex", 112);
        var base = new PathClassLoader();
        var original = new Element(apk80);
        base.entries(original);
        app.loader = base;
        var bare = capture(app, apk80, 3220, "8.0.80", "com.tencent.mm");
        entryCapabilities(bare, true);
        check(bare.exactBuild() && !bare.hasCodeOverlay() && bare.dexSources().equals(bare.sources()));
        var child = new DelegateLastClassLoader(base);
        var extra = element(patch);
        child.entries(extra);
        app.loader = child;
        stale(app, bare);
        var id = HostEnvironment.capture(app);
        check(id.profile() == HostProfile.V8080_3220 && id.hasCodeOverlay() && !id.exactBuild());
        entryCapabilities(id, true);
        check(id.buildInfo().equals(bare.buildInfo()) && !id.sameRuntime(bare));
        check(id.dexSources().size() == 2 && id.dexSources().get(0).path().equals(patch.toRealPath().toString())
                && id.dexSources().get(1).equals(bare.sources().get(0)));
        check(HostEnvironment.capture(app) == id);
        HostEnvironment.requireCurrent(app, id);
        queries(app, work, bare, id, child, base, patch);
        stale(app, id);
        var changed = HostEnvironment.capture(app);
        check(changed.profile() == id.profile() && !id.sameRuntime(changed));
        base.entries(new Element(apk80));
        stale(app, changed);
        var replaced = HostEnvironment.capture(app);
        Files.setLastModifiedTime(patch, FileTime.fromMillis(Files.getLastModifiedTime(patch).toMillis() + 5000));
        stale(app, replaced);
        check(!replaced.sameRuntime(HostEnvironment.capture(app)));
        child.entries(extra, original);
        unknown(app);
        entryCapabilities(HostEnvironment.capture(app), false);
        child.entries(extra);
        base.entries();
        unknown(app);
        base.entries(original, original);
        unknown(app);
        base.entries(new Element(apk78));
        check(!capture(app, apk78, 3220, "8.0.80", "com.tencent.mm").profile().recognized());
        var older = capture(app, apk78, 3180, "8.0.78", "com.tencent.mm");
        check(older.profile() == HostProfile.V8078_3180 && older.hasCodeOverlay() && !older.exactBuild());
        entryCapabilities(older, true);
        HostEnvironment.requireCurrent(app, older);
        Path updated = work.resolve("revised-base.apk");
        archive(updated, "classes.dex", 256); // JVM ZipFile fixture, not an executable APK.
        base.entries(element(updated));
        for (var profile : List.of(HostProfile.V8078_3180, HostProfile.V8080_3220)) {
            String name = profile == HostProfile.V8078_3180 ? "8.0.78" : "8.0.80";
            int code = (int)profile.versionCode() + 1;
            var changedBase = capture(app, updated.toString(), code, name, "com.tencent.mm");
            check(changedBase.profile() == profile && changedBase.version() == code && !changedBase.exactBuild());
            entryCapabilities(changedBase, true);
            check(!capture(app, updated.toString(), code, "8.0.79", "com.tencent.mm").profile().recognized());
            app.loader = base;
            var plain = capture(app, updated.toString(), code, name + ".12", "com.tencent.mm");
            check(!plain.hasCodeOverlay() && plain.profile() == profile && !plain.exactBuild());
            entryCapabilities(plain, true);
            app.loader = child;
            stale(app, plain);
        }
        for (String entry : List.of("classes2.dex", "classes.dex", "resources.arsc")) {
            archive(updated, entry, entry.equals("classes.dex") ? 0 : 112);
            base.entries(element(updated));
            unknown(app);
        }
        base.entries(original);
        check(capture(app, apk80, 3221, "8.0.80", "com.tencent.mm").profile() == HostProfile.V8080_3220);
        check(!capture(app, apk80, 3220, "8.0.80", "other.package").profile().recognized());
        check(capture(app, apk80, 3220, "8.0.80", "com.tencent.mm").profile().recognized());
        app.info.splitSourceDirs = new String[]{apk78};
        unknown(app);
        app.info.splitSourceDirs = null;
        app.loader = new DelegateLastClassLoader(base) { };
        ((DelegateLastClassLoader)app.loader).entries(extra);
        unknown(app);
        var wrongParent = new DelegateLastClassLoader(new PathClassLoader() { });
        wrongParent.entries(extra);
        app.loader = wrongParent;
        unknown(app);
        app.loader = base;
        base.entries(extra, original);
        unknown(app);
        base.entries(original);
        app.loader = child;
        app.info.dataDir = null;
        unknown(app);
        Path alias = Files.createSymbolicLink(work.resolve("alias"), data);
        app.info.dataDir = alias.toString();
        entryCapabilities(HostEnvironment.capture(app), true);
        app.info.dataDir = data.toString();
        for (String path : List.of("wrong/" + PATCH, PATCH.replace("0123abcd", "1234"),
                PATCH.replace("dex/", "other/"), PATCH.replace("tinker_classN.apk", "classes.dex"))) {
            Path outside = data.resolve(path);
            archive(outside, "classes.dex", 112);
            child.entries(element(outside));
            unknown(app);
        }
        Path other = work.resolve("outside").resolve(PATCH);
        archive(other, "classes.dex", 112);
        child.entries(element(other));
        unknown(app);
        Files.delete(patch);
        Files.createSymbolicLink(patch, other);
        child.entries(extra);
        unknown(app);
        Files.delete(patch);
        unknown(app);
        Files.createFile(patch);
        unknown(app);
        Files.writeString(patch, "broken zip");
        unknown(app);
        archive(patch, "classes2.dex", 112);
        unknown(app);
        archive(patch, "classes.dex", 0);
        unknown(app);
        System.out.println("PASS 3180/3220 Tinker loader, revised base and labels, both entry capabilities, private path, APK/ZIP and identity checks, "
                + "wrong profile, split, parent, extra code, missing/corrupt archive and escaping symlink refusal");
    }

    private static void queries(Application app, Path work, HostIdentity bare, HostIdentity patched,
                                DelegateLastClassLoader child, PathClassLoader base, Path file) throws Exception {
        byte[] shadow = Files.readAllBytes(work.resolve("probe/Patched.class"));
        base.define(shadow);
        base.define(Files.readAllBytes(work.resolve("probe/Base.class")));
        child.define(shadow);
        var scans = new ArrayList<HostIdentity.Source>();
        var closed = new ArrayList<HostIdentity.Source>();
        var known = DexQuery.exactMethods("fake_voice_duration.recorder", 1,
                List.of("MicroMsg.SceneVoice.Recorder", "Stop file success: "), "boolean");
        var staleAnchor = DexQuery.exactMethods("probe.stale", 1, List.of("old"), "boolean");
        var mixed = DexQuery.exactMethods("probe.mixed", 1, List.of("shared"), "boolean");
        DexLocator.Factory scanner = source -> new DexLocator.Backend() {
            @Override public List<String> methods(DexQuery query) {
                scans.add(source);
                if (patched.sources().contains(source))
                    return query.equals(mixed) ? List.of(PATCHED, ORIGINAL) : List.of(PATCHED);
                return query.equals(staleAnchor) ? List.of() : List.of(PATCHED);
            }
            @Override public void close() { closed.add(source); }
        };
        check(ColdStartDexIndex.select(bare, scanner) != scanner);
        var selected = ColdStartDexIndex.select(patched, scanner);
        check(selected == scanner);
        try (var dex = new DexLocator(patched, selected, HostEnvironment::requireWorker, 8,
                () -> HostEnvironment.requireCurrent(app, patched))) {
            check(dex.locate(known, PATCHED).getDeclaringClass().getClassLoader() == child);
            check(scans.equals(patched.dexSources()) && scans.equals(closed));
            check(dex.findAll(known).size() == 1 && scans.size() == 2);
            check(dex.findAll(staleAnchor).isEmpty() && dex.findAll(staleAnchor).isEmpty() && scans.size() == 4);
            check(dex.locate(mixed, ORIGINAL).getDeclaringClass().getClassLoader() == base && scans.size() == 4);
            var both = dex.findAll(mixed);
            check(both.size() == 2 && both.get(0).getDeclaringClass().getClassLoader() == child
                    && both.get(1).getDeclaringClass().getClassLoader() == base);
            check(scans.size() == 6 && scans.equals(closed));
            child.entries(element(file));
            try {
                dex.findAll(known);
                throw new AssertionError("accepted cached result from previous patch element");
            } catch (RejectedExecutionException expected) { check(scans.size() == 6); }
        }
        System.out.println("PASS patch-first searches, shadowed anchors, base fast path, positive/negative cache, "
                + "base index isolation, scanner close and stale element invalidation");
    }
}
