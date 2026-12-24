package com.nice.mm.runtime.host;

import com.nice.mm.core.host.DexLocator;
import com.nice.mm.core.host.DexQuery;
import com.nice.mm.core.host.HostIdentity;
import com.nice.mm.core.host.HostProfile;
import java.io.File;
import java.util.List;
import java.util.Map;

/** Known complete candidate sets for six cold queries on each verified base APK. */
@SuppressWarnings("try")
final class ColdStartDexIndex implements DexLocator.Factory {
    private static final Map<DexQuery, List<String>> V8078 = Map.of(
            DexQuery.exactMethods("disable_hot_update.auto_download", 1, List.of(
                    "Tinker.SyncResponseProcessor", "Download task id is :%d", "start download patch."), "void"),
            List.of("Lge3/d0;->j()V"),
            DexQuery.stringMethods("disable_hot_update.upgrade", 2, List.of(
                    "onReceiveUpgradePatch. try to start apply", "verify patch signature failed, tinker.")),
            List.of("Lge3/d0;->e(Ljava/io/File;)V"),
            DexQuery.exactMethods("disable_hot_update.manual_download", 1, List.of(
                    "MicroMsg.Updater.ManualUpdaterProcessor", "download start", "downloadCallbackListener"), "void"),
            List.of("Lov4/x;->f(Lcom/tencent/mm/plugin/hp/util/TinkerSyncResponse;)V"),
            DexQuery.stringMethods("disable_hot_update.manual", 1, List.of("start to run patch",
                    "hot patch verfiy signature error", "patch applying is blocked by TinkerEnsuranceOnFault")),
            List.of("Lov4/x;->a(Ljava/lang/String;Lcom/tencent/mm/plugin/hp/util/TinkerSyncResponse;)V"),
            DexQuery.exactMethods("fake_voice_duration.recorder", 1,
                    List.of("MicroMsg.SceneVoice.Recorder", "Stop file success: "), "boolean"),
            List.of("Lyl/x0;->stop()Z"),
            DexQuery.exactMethods("fake_scan_camera.qbar", 1,
                    List.of("MicroMsg.QBarStringHandler", "key_offline_scan_show_tips"), "void"),
            List.of("Lv74/v;->g(Landroid/app/Activity;Ljava/lang/String;IIILjava/lang/String;IILf74/d;Lcom/tencent/mm/plugin/scanner/view/s;Landroid/os/Bundle;ZIZLcom/tencent/qbar/ScanIdentifyReportInfo;Lpc5/kc0;)V"));

    private static final Map<DexQuery, List<String>> V8080 = Map.of(
            DexQuery.exactMethods("disable_hot_update.auto_download", 1, List.of(
                    "Tinker.SyncResponseProcessor", "Download task id is :%d", "start download patch."), "void"),
            List.of("Lxf3/d0;->j()V"),
            DexQuery.stringMethods("disable_hot_update.upgrade.v8080", 1, List.of(
                    "onReceiveUpgradePatch. try to start apply", "verify patch signature failed, tinker.")),
            List.of("Lxf3/d0;->f(Ljava/io/File;)V"),
            DexQuery.exactMethods("disable_hot_update.manual_download", 1, List.of(
                    "MicroMsg.Updater.ManualUpdaterProcessor", "download start", "downloadCallbackListener"), "void"),
            List.of("Lhw4/x;->f(Lcom/tencent/mm/plugin/hp/util/TinkerSyncResponse;)V"),
            DexQuery.stringMethods("disable_hot_update.manual", 1, List.of("start to run patch",
                    "hot patch verfiy signature error", "patch applying is blocked by TinkerEnsuranceOnFault")),
            List.of("Lhw4/x;->a(Ljava/lang/String;Lcom/tencent/mm/plugin/hp/util/TinkerSyncResponse;)V"),
            DexQuery.exactMethods("fake_voice_duration.recorder", 1,
                    List.of("MicroMsg.SceneVoice.Recorder", "Stop file success: "), "boolean"),
            List.of("Lbm/y0;->stop()Z"),
            DexQuery.exactMethods("fake_scan_camera.qbar", 1,
                    List.of("MicroMsg.QBarStringHandler", "key_offline_scan_show_tips"), "void"),
            List.of("Lr84/v;->g(Landroid/app/Activity;Ljava/lang/String;IIILjava/lang/String;IILb84/d;Lcom/tencent/mm/plugin/scanner/view/s;Landroid/os/Bundle;ZIZLcom/tencent/qbar/ScanIdentifyReportInfo;Lgd5/tc0;)V"));

    private final HostIdentity.Source expected;
    private final File apk;
    private final DexLocator.Factory fallback;
    private final Map<DexQuery, List<String>> known;
    static DexLocator.Factory select(HostIdentity identity, DexLocator.Factory fallback) {
        // Base-only candidate sets are not complete after a patch.
        if (!"com.tencent.mm".equals(identity.process()) || identity.hasCodeOverlay()) return fallback;
        if (!com.nice.mm.runtime.host.versions.HostBuildProfiles.exact(identity.buildInfo(), identity.profile()))
            return fallback;
        return new ColdStartDexIndex(identity.sources().get(0), fallback,
                identity.profile() == HostProfile.V8078_3180 ? V8078 : V8080);
    }
    private ColdStartDexIndex(HostIdentity.Source expected, DexLocator.Factory fallback,
                              Map<DexQuery, List<String>> known) {
        this.expected = expected;
        apk = new File(expected.path());
        this.fallback = fallback;
        this.known = known;
    }

    @Override public DexLocator.Backend open(HostIdentity.Source source) throws Exception {
        if (!expected.equals(source)) return fallback.open(source);
        return new DexLocator.Backend() {
            private DexLocator.Backend scanner;
            @Override public List<String> methods(DexQuery query) throws Exception {
                // Match the entire versioned query. A future change to any field uses the original scanner.
                List<String> candidates = known.get(query);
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
