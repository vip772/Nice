package com.nice.mm.runtime;

import android.app.Activity;
import android.os.Bundle;
import com.nice.mm.core.feature.*;
import com.nice.mm.core.host.HostCapability;
import com.nice.mm.core.host.HostProfile;
import com.nice.mm.runtime.host.versions.HostCapabilityManifest;
import com.tencent.mm.plugin.gallery.ui.AlbumPreviewUI;
import com.tencent.mm.plugin.gallery.ui.ImagePreviewUI;
import io.github.libxposed.api.XposedInterface;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.*;

/** Production manifest, registry and raw-image installer; Android and host bodies are explicit doubles. */
public final class AutoOriginalImage8080Checks {
    private static final String ID = AutoOriginalImageSettings.ID;
    private static int assertions;
    private static void check(boolean value, String reason) {
        assertions++;
        if (!value) throw new AssertionError(reason);
    }
    private static Method create(boolean preview) throws Exception {
        return (preview ? ImagePreviewUI.class : AlbumPreviewUI.class).getDeclaredMethod("onCreate", Bundle.class);
    }
    private static Activity page(boolean preview) { return preview ? new ImagePreviewUI() : new AlbumPreviewUI(); }
    private static int created(Activity page) {
        return page instanceof AlbumPreviewUI album ? album.created : ((ImagePreviewUI) page).created;
    }
    private static void hostCreate(Activity page, Bundle state) {
        if (page instanceof AlbumPreviewUI album) album.onCreate(state);
        else ((ImagePreviewUI) page).onCreate(state);
    }
    private static Object invoke(XposedInterface.Hooker hook, Method method, Activity page, Bundle state,
                                 MediaFeatureChecks.Body body) throws Throwable {
        check(hook != null, "Expected original-image native hook");
        Object[] arguments = {state};
        int[] calls = {0};
        var chain = (XposedInterface.Chain) Proxy.newProxyInstance(AutoOriginalImage8080Checks.class.getClassLoader(),
                new Class<?>[]{XposedInterface.Chain.class}, (self, event, values) -> switch (event.getName()) {
                    case "getExecutable" -> method;
                    case "getThisObject" -> page;
                    case "getArgs" -> Arrays.asList(arguments);
                    case "proceed", "proceedWith" -> {
                        Object[] actual = values == null || values.length == 0 ? arguments : (Object[]) values[values.length - 1];
                        check(++calls[0] == 1 && actual.length == 1 && actual[0] == state,
                                "Host runs once with the same saved-instance Bundle");
                        yield body.run();
                    }
                    default -> throw new AssertionError(event);
                });
        Object result = hook.intercept(chain);
        check(calls[0] == 1, "Original-image hook must not skip host creation");
        return result;
    }
    private static void creation(boolean preview, Integer source, String talker, boolean first, boolean second,
                                 boolean patch) throws Exception {
        var page = page(preview);
        var intent = page.getIntent().putExtra("GalleryUI_ToUser", talker)
                .putExtra("key_send_raw_image", first).putExtra("send_raw_img", second)
                .putExtra("key_quote_extcommon", "fixture-quote").putExtra("fixture.keep", 71);
        if (source != null) intent.putExtra("query_source_type", source);
        var state = new Bundle();
        var method = create(preview);
        Object marker = new Object();
        MediaFeatureChecks.mainThread(() -> {
            Object result = invoke(PaymentInstallationBudgetChecks.nativeHooks.get(method), method, page, state, () -> {
                check(page.getIntent() == intent, "Original Intent identity is preserved");
                check(intent.getBooleanExtra("key_send_raw_image", false) == (patch || first)
                                && intent.getBooleanExtra("send_raw_img", false) == (patch || second),
                        "Both raw flags are visible before host creation; rejected scenes retain their prior options");
                check(Objects.equals(intent.getStringExtra("GalleryUI_ToUser"), talker)
                                && intent.getIntExtra("query_source_type", -9) == (source == null ? -9 : source)
                                && intent.getIntExtra("fixture.keep", 0) == 71
                                && "fixture-quote".equals(intent.getStringExtra("key_quote_extcommon")),
                        "Chat/source/quote and unrelated extras retain their values");
                hostCreate(page, state);
                return marker;
            });
            check(result == marker && created(page) == 1, "Host result identity and once-only creation are preserved");
            return null;
        });
    }
    public static void run() throws Exception {
        var environment = HostCapabilityManifest.environment(HostProfile.V8080_3220);
        check(environment.profile() == HostProfile.V8080_3220 && environment.supports(HostCapability.AUTO_ORIGINAL_IMAGE)
                        && !environment.supports(HostCapability.LEGACY_CONTRACTS),
                "Production 8080 manifest grants original-image support without legacy adapters");
        // Exercise refusal with only the raw-image contract and directory, not a frozen list
        // of unsupported peers in the published manifest. Each peer needs its own contract.
        var rawOnly = new FeatureEnvironment(environment.profile(), Set.of(HostCapability.AUTO_ORIGINAL_IMAGE, HostCapability.DIRECTORY));
        try (var session = new MediaFeatureChecks.Session(rawOnly)) {
            for (String id : MediaFeatureChecks.IDS) session.values.put(id + ".enabled", true);
            session.apply();
            check(session.contexts.keySet().equals(Set.of(ID)), "No peer installer can borrow the raw-image contract");
            Map.of("auto_cache", HostCapability.AUTO_CACHE, "auto_merge", HostCapability.AUTO_MERGE,
                    "auto_view_original", HostCapability.AUTO_VIEW_ORIGINAL).forEach((id, contract) -> {
                var status = session.registry.featureStatuses().get(id);
                check("UNSUPPORTED".equals(status.runtimeState()) && status.missingRequired().equals(Set.of(contract)),
                        "8080 peer requires its exact contract: " + id);
            });
            check(PaymentInstallationBudgetChecks.nativeHooks.keySet().equals(Set.of(create(false), create(true)))
                    && session.errors.isEmpty(), "All requested, only raw-image supported and installed");
        }
        try (var session = new MediaFeatureChecks.Session(environment)) {
            session.set(ID, true);
            check("ENABLED".equals(session.registry.states().get(ID)), "Production 8080 manifest admits the real raw-image installer");
            check(PaymentInstallationBudgetChecks.nativeHooks.keySet().equals(Set.of(create(false), create(true))),
                    "8080 raw-image support installs exactly the two reviewed onCreate methods");
            check(PaymentInstallationBudgetChecks.budget(session.services, RuntimeServices.class, "handles") == 2
                            && PaymentInstallationBudgetChecks.budget(session.services, RuntimeServices.class, "capabilityLeases") == 0
                            && PaymentInstallationBudgetChecks.budget(session.services, RuntimeServices.class, "cacheBytes") == 0,
                    "Raw-image support needs two handles and no DEX lease or page cache");
            for (boolean preview : new boolean[]{false, true}) {
                creation(preview, 3, "wxid_fixture", false, false, true);
                creation(preview, 3, "fixture@chatroom", false, true, true);
                creation(preview, null, "wxid_fixture", false, false, true);
                creation(preview, 4, "wxid_fixture", false, false, false);
                creation(preview, 7, "wxid_fixture", true, false, false);
                creation(preview, 3, "", false, false, false);
                creation(preview, 3, " \t", false, false, false);
                creation(preview, 3, null, false, false, false);
                var page = page(preview);
                page.getIntent().putExtra("query_source_type", 3).putExtra("GalleryUI_ToUser", "wxid_fixture");
                var state = new Bundle();
                var method = create(preview);
                var hostFailure = new IllegalArgumentException("Host create sentinel");
                MediaFeatureChecks.mainThread(() -> {
                    try {
                        invoke(PaymentInstallationBudgetChecks.nativeHooks.get(method), method, page, state, () -> {
                            hostCreate(page, state); throw hostFailure;
                        });
                        throw new AssertionError("Host exception expected");
                    } catch (IllegalArgumentException failure) {
                        check(failure == hostFailure && created(page) == 1, "Host creation exception retains identity and is never retried");
                    }
                    return null;
                });
            }
            int attempts = PaymentInstallationBudgetChecks.attempts;
            session.values.put(com.nice.mm.core.config.ConfigSchema.LOGGING_ENABLED.id(), true);
            session.apply();
            check(PaymentInstallationBudgetChecks.attempts == attempts, "Unrelated settings do not reinstall the 8080 raw hooks");
            var oldContext = session.contexts.get(ID);
            var stale = PaymentInstallationBudgetChecks.nativeHooks.get(create(false));
            session.apply(new FeatureEnvironment(HostProfile.V8080_3220, Set.of(HostCapability.DEX)));
            check("UNSUPPORTED".equals(session.registry.states().get(ID))
                            && session.registry.featureStatuses().get(ID).missingRequired().equals(Set.of(HostCapability.AUTO_ORIGINAL_IMAGE))
                            && PaymentInstallationBudgetChecks.nativeHooks.isEmpty() && !oldContext.isActive(),
                    "Removing the original-image contract closes only its generation");
            var late = new AlbumPreviewUI();
            late.getIntent().putExtra("query_source_type", 3).putExtra("GalleryUI_ToUser", "wxid_fixture");
            MediaFeatureChecks.mainThread(() -> invoke(stale, create(false), late, new Bundle(), () -> {
                hostCreate(late, null); return null;
            }));
            check(!late.raw && late.created == 1, "Late callback cannot write raw flags after capability removal");
            session.apply();
            check("ENABLED".equals(session.registry.states().get(ID)) && session.contexts.get(ID) != oldContext,
                    "Restoring the production manifest creates a fresh original-image generation");
            session.apply(HostCapabilityManifest.environment(HostProfile.UNKNOWN));
            check("UNSUPPORTED".equals(session.registry.states().get(ID)) && PaymentInstallationBudgetChecks.nativeHooks.isEmpty(),
                    "Unknown profile cannot retain raw-image hooks");
            session.apply();
            session.values.put(ID + ".enabled", false); session.apply();
            check("DISABLED".equals(session.registry.states().get(ID)) && PaymentInstallationBudgetChecks.nativeHooks.isEmpty()
                            && session.errors.isEmpty(), "Explicit disable releases 8080 raw-image hooks");
        }
        System.out.println("PASS production manifest V8080 auto_original_image admission; both onCreate Intent flags/source/talker/quote filtering; "
                + "host once/result/exception; capability removal/restore/unknown/disable/late callbacks; assertions=" + assertions);
    }
}
