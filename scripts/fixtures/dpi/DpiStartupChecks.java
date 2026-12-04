package com.nice.mm.runtime;

import android.app.Application;
import android.content.res.Configuration;
import android.util.DisplayMetrics;
import android.view.Display;
import com.nice.mm.core.config.ConfigSchema;
import com.nice.mm.core.feature.*;
import com.nice.mm.runtime.features.dpi.DpiFeature;
import fixture.DensityHooks;
import java.util.*;

/** Smali-backed physical-density predicate with real installer/manager; not an ART exit-stack test. */
public final class DpiStartupChecks {
    private static int checks;
    private static void check(boolean value, String label) {
        checks++;
        if (!value) throw new AssertionError(label);
    }
    private static void baseline() {
        DisplayMetrics normal = new DisplayMetrics(), real = new DisplayMetrics();
        new Display().getMetrics(normal); new Display().getRealMetrics(real);
        check(normal.densityDpi == 600 && normal.density == 3.75f, "Display physical baseline must remain 600, not UI target");
        check(real.densityDpi == 600 && real.density == 3.75f, "real Display baseline remains physical");
        check(le5.f.d().densityDpi == 600, "original density getter outside mini update remains original");
    }
    private static void startup(int saved, int target) throws Exception {
        Display.deviceDpi = 600;
        le5.f.saved.densityDpi = 600; le5.f.saved.density = 3.75f; le5.f.saved.scaledDensity = 4.5f;
        le5.f.recordedDpi = saved; le5.f.densityWrites = 0; le5.f.exitRequests = 0;
        // Pre-hook cold-start check, also covers recovery from the previous release's persisted 500.
        new le5.f().l(new Configuration(), new DisplayMetrics());
        int nativeCorrections = le5.f.exitRequests;
        check(nativeCorrections == (saved != 0 && saved != 600 ? 1 : 0), "native stale-value correction is not suppressed");
        var values = new TreeMap<String,Object>(ConfigSchema.standard().defaults());
        values.put(DpiSettings.ENABLED.id(), true); values.put(DpiSettings.DPI.id(), target);
        var errors = new ArrayList<Throwable>();
        try (RuntimeServices services = new RuntimeServices(DensityHooks.api(), errors::add)) {
            var registry = new FeatureRegistry(ConfigSchema.standard(), services, "com.tencent.mm", errors::add);
            var definition = FeatureDefinitions.all().stream().filter(d -> d.id().equals(DpiSettings.ID)).findFirst().orElseThrow();
            registry.register(definition, ctx -> DpiFeature.install(ctx, new Application()));
            registry.apply(values, 3180);
            check("ENABLED".equals(registry.states().get(DpiSettings.ID)) && errors.isEmpty(), "real installer active");
            baseline();
            var wrapper = new le5.j();
            for (int i = 0; i < 20; i++) {
                wrapper.getConfiguration(); // Resource repair goes through the wrapper's native check too.
                wrapper.updateConfiguration(new Configuration(), new DisplayMetrics());
                check(wrapper.getDisplayMetrics().densityDpi == target && wrapper.getConfiguration().densityDpi == target,
                        "UI resources still scale while physical checks stay stable");
                var mini = new com.tencent.mm.plugin.appbrand.ui.w9();
                mini.c(new Configuration(), new DisplayMetrics(), true);
                check(mini.getDisplayMetrics().densityDpi == target && mini.getConfiguration().densityDpi == target,
                        "mini cache still receives its logical target");
                check(mini.getConfiguration().screenWidthDp == Math.max(1, Math.round(360f * 480 / target)),
                        "mini configuration dp is converted once, not rescaled from physical seed");
                baseline();
            }
            check(le5.f.recordedDpi == 600 && le5.f.exitRequests == nativeCorrections,
                    "no 600/target oscillation and no extra density exit requests after installing");
            var original = le5.f.class.getDeclaredMethod("d");
            DensityHooks.failTarget = original;
            try {
                new com.tencent.mm.plugin.appbrand.ui.w9().c(new Configuration(), new DisplayMetrics(), true);
                throw new AssertionError("host error swallowed");
            } catch (RuntimeException failure) {
                check(failure == DensityHooks.HOST_FAILURE, "mini update preserves host exception identity");
            } finally { DensityHooks.failTarget = null; }
            baseline(); // Exceptional mini updates must not leak the scoped original-getter conversion.
            Display.deviceDpi = 620;
            new le5.f().l(new Configuration(), new DisplayMetrics());
            check(le5.f.recordedDpi == 620 && le5.f.exitRequests == nativeCorrections + 1,
                    "a real device-density change still reaches the native listener");
            Display.deviceDpi = 600;
            registry.close();
            check(DensityHooks.hooks.isEmpty(), "all generation resources released");
        }
    }
    public static void main(String[] args) throws Exception {
        try {
            for (int saved : new int[]{0, 600, 500}) for (int target : new int[]{120, 500, 960}) startup(saved, target);
        } finally {
            Display.deviceDpi = 480;
            le5.f.saved.setTo(new DisplayMetrics());
            le5.f.recordedDpi = 0; le5.f.exitRequests = 0; le5.f.densityWrites = 0;
        }
        System.out.println("PASS DPI startup baseline/persisted predicate: " + checks
                + " assertions; 600 device vs 120/500/960 UI, empty/clean/stale state, mini cache, exception scope and real device change; explicit native predicate doubles, not ART/device acceptance");
    }
}
