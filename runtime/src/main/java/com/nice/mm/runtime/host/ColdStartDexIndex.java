package com.nice.mm.runtime.host;

import com.nice.mm.core.host.DexLocator;
import com.nice.mm.core.host.DexQuery;
import com.nice.mm.core.host.HostIdentity;
import java.io.File;
import java.util.List;
import java.util.Map;

/** Known complete candidate sets for five cold queries on the verified 3180 base APK only. */
@SuppressWarnings("try")
final class ColdStartDexIndex implements DexLocator.Factory {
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
    static DexLocator.Factory select(HostIdentity identity, DexLocator.Factory fallback) {
        if (identity.profile() == com.nice.mm.core.host.HostProfile.V8078_3180
                && com.nice.mm.runtime.host.versions.v8078.HostBuildEvidence.select(identity.buildInfo()) == identity.profile()
                && "com.tencent.mm".equals(identity.process()))
            return new ColdStartDexIndex(identity.sources().get(0), fallback);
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

    private boolean matches() { return unchanged(); }
}
