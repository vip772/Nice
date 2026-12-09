package com.nice.mm.runtime.host;

import com.nice.mm.core.host.DexLocator;
import com.nice.mm.core.host.DexQuery;
import com.nice.mm.core.host.HostIdentity;
import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** Known complete candidate sets for five cold queries on the verified 3180 base APK only. */
final class ColdStartDexIndex implements DexLocator.Factory {
    private static final long APK_BYTES = 280614450L;
    private static final int APK_ENTRIES = 15937;
    // In classes.dex, classes2.dex, ... order. Read existing ZIP metadata; never hash or decode DEX at startup.
    private static final long[][] DEX_ENTRIES = {
            {8908972L, 0xfd41ecc5L},
            {13123724L, 0xa5cd3980L},
            {11059772L, 0x59c46d46L},
            {11879928L, 0x6b1f3234L},
            {5879264L, 0xfb5417b7L},
            {13786416L, 0x62199634L},
            {10798024L, 0xd4da88bfL},
            {11449548L, 0x182f3155L},
            {11762936L, 0x56bdd85dL},
            {10685420L, 0x761cf479L},
            {11863292L, 0x289c607aL},
            {12657288L, 0xda3216edL},
            {10910320L, 0xce43e8e0L},
            {14338836L, 0xff9be9dcL},
            {8892244L, 0xbea0bd3dL},
            {10784612L, 0xcc5bbe7dL},
            {8050352L, 0x12dd0bceL},
    };
    private static final Map<DexQuery, List<String>> KNOWN = Map.of(
            DexQuery.stringMethods("disable_hot_update.consumer", 1, List.of(
                    "before commandNewApkMd5HardCode, response.newApkMd5 = ", ", response.fileMd5 = ")),
            List.of("Lge3/p;->c(Lcom/tencent/mm/plugin/hp/util/TinkerSyncResponse;)V"),
            DexQuery.stringMethods("disable_hot_update.upgrade", 1, List.of(
                    "null cannot be cast to non-null type com.tencent.mm.plugin.hp.util.TinkerSyncResponse",
                    "onReceiveUpgradePatch. try to start apply", "verify patch signature failed, tinker.")),
            List.of(), // Verified empty intersection, not just a missing or unverified target.
            DexQuery.stringMethods("disable_hot_update.manual", 1, List.of(
                    "start to run patch", "hot patch verfiy signature error",
                    "patch applying is blocked by TinkerEnsuranceOnFault")),
            List.of("Lov4/x;->a(Ljava/lang/String;Lcom/tencent/mm/plugin/hp/util/TinkerSyncResponse;)V"),
            DexQuery.exactMethods("fake_voice_duration.recorder", 1,
                    List.of("MicroMsg.SceneVoice.Recorder", "Stop file success: "), "boolean"),
            List.of("Lyl/x0;->stop()Z"),
            DexQuery.exactMethods("fake_scan_camera.qbar", 1,
                    List.of("MicroMsg.QBarStringHandler", "key_offline_scan_show_tips"), "void"),
            List.of("Lv74/v;->g(Landroid/app/Activity;Ljava/lang/String;IIILjava/lang/String;IILf74/d;Lcom/tencent/mm/plugin/scanner/view/s;Landroid/os/Bundle;ZIZLcom/tencent/qbar/ScanIdentifyReportInfo;Lpc5/kc0;)V"));

    private final HostIdentity.Source expected;
    private final File apk;
    private final DexLocator.Factory fallback;
    // Instance-local: DexLocator already excludes concurrent scans and is retired with the host identity.
    private Boolean verified;

    static DexLocator.Factory select(HostIdentity identity, DexLocator.Factory fallback) {
        if (identity.version() == 3180L && "com.tencent.mm".equals(identity.packageName())
                && "com.tencent.mm".equals(identity.process()) && identity.sources().size() == 1) {
            HostIdentity.Source base = identity.sources().get(0);
            if (base.size() == APK_BYTES) return new ColdStartDexIndex(base, fallback);
        }
        return fallback;
    }

    private ColdStartDexIndex(HostIdentity.Source expected, DexLocator.Factory fallback) {
        this.expected = expected;
        apk = new File(expected.path());
        this.fallback = fallback;
    }

    @Override public DexLocator.Backend open(HostIdentity.Source source) throws Exception {
        if (!expected.equals(source)) return fallback.open(source);
        return new DexLocator.Backend() {
            private DexLocator.Backend scanner;
            @Override public List<String> methods(DexQuery query) throws Exception {
                // Match the entire versioned query. A future change to any field uses the original scanner.
                List<String> candidates = KNOWN.get(query);
                if (candidates != null && matches()) return candidates;
                if (scanner == null) scanner = fallback.open(source);
                return scanner.methods(query);
            }
            @Override public void close() throws Exception {
                if (scanner != null) scanner.close();
            }
        };
    }

    private boolean unchanged() {
        return apk.length() == expected.size() && apk.lastModified() == expected.modified();
    }

    private boolean matches() {
        if (!unchanged()) return false;
        if (verified == null) verified = readInventory();
        return verified && unchanged();
    }

    private boolean readInventory() {
        try (ZipFile zip = new ZipFile(apk)) {
            if (zip.size() != APK_ENTRIES) return false;
            for (int i = 0; i < DEX_ENTRIES.length; i++) {
                String name = i == 0 ? "classes.dex" : "classes" + (i + 1) + ".dex";
                ZipEntry entry = zip.getEntry(name);
                if (entry == null || entry.getSize() != DEX_ENTRIES[i][0] || entry.getCrc() != DEX_ENTRIES[i][1])
                    return false;
            }
            return zip.getEntry("classes" + (DEX_ENTRIES.length + 1) + ".dex") == null;
        } catch (IOException unavailable) {
            return false;
        }
    }
}
